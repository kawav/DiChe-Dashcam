package com.kawav.probe;

import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.os.storage.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import org.json.*;
import java.io.*;
import java.util.*;

final class StorageIndex {
    static final String[] PATHS={"Recorder/Event","Recorder/Normal","SentryMode/EVT"};
    static final int MAX_DIRS=500, MAX_ITEMS=20000;
    static final String PREFS="source", KEY="folder";

    static boolean granted(Context c) {
        return Build.VERSION.SDK_INT>=30 ? Environment.isExternalStorageManager()
                : c.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)==PackageManager.PERMISSION_GRANTED;
    }
    static String saved(Context c) {
        return c.getSharedPreferences(PREFS,0).getString(KEY,"");
    }
    static final class Root {
        final File dir;
        final boolean removable;
        Root(File file,boolean external) {dir=file;removable=external;}
        String label(){return (removable?"可移动存储":"共享存储")+"   "+dir;}
    }
    private static void put(Map<String,Root> out,File f,boolean removable) {
        if(f==null) return;
        try {
            File canonical=f.getCanonicalFile();
            if(!out.containsKey(canonical.getPath())) out.put(canonical.getPath(),new Root(canonical,removable));
        } catch(IOException | SecurityException ignored) {}
    }
    static List<Root> roots(Context ctx) {
        Map<String,Root> roots=new LinkedHashMap<>();
        if(Build.VERSION.SDK_INT>=30) try {
            for(StorageVolume v:ctx.getSystemService(StorageManager.class).getStorageVolumes())
                put(roots,v.getDirectory(),v.isRemovable());
        } catch(RuntimeException ignored) {}
        put(roots,Environment.getExternalStorageDirectory(),false);
        try {
            for(File dir:ctx.getExternalFilesDirs(null)) if(dir!=null) {
                String path=dir.getAbsolutePath();
                int i=path.indexOf("/Android/data/");
                if(i>0) put(roots,new File(path.substring(0,i)),Environment.isExternalStorageRemovable(dir));
            }
        } catch(RuntimeException ignored) {}
        // Some head units expose mounted cards here without an app-specific directory.
        File[] mounts=new File("/storage").listFiles();
        if(mounts!=null) for(File f:mounts)
            if(!f.getName().equals("emulated") && !f.getName().equals("self") && f.isDirectory()) put(roots,f,true);
        List<Root> list=new ArrayList<>(roots.values());
        Collections.sort(list,(a,b)->Boolean.compare(b.removable,a.removable));
        return list;
    }
    static final class Item {
        final Uri uri;
        final String name,group,volume,stamp;
        final long time,bytes,recorded;
        // Only locally indexed recordings carry a deletion scope. Picked and remote items never do.
        final String source;
        final android.system.StructStat stat;
        Item(Uri u,String n,String g,long t,long size,String volume){this(u,n,g,t,size,volume,null);}
        Item(Uri u,String n,String g,long t,long size,String volume,String source){
            uri=u;name=n;group=g;time=t;bytes=size;recorded=ClipInfo.recorded(n);
            this.volume=volume;this.source=source;stamp=Timeline.format(ClipInfo.sortTime(this));
            android.system.StructStat snapshot=null;
            if(source!=null&&"file".equals(uri.getScheme()))try{
                snapshot=android.system.Os.lstat(uri.getPath());
            }catch(android.system.ErrnoException ignored){} // Still allow read-only browsing.
            stat=snapshot;
        }
        String category(){return group+"  ·  "+volume;}
    }
    final List<Item> items=new ArrayList<>();
    final JSONArray checks=new JSONArray();
    final Set<String> seen=new HashSet<>();
    final Set<String> videos=new HashSet<>();
    int authorized,enabled;
    int eventCount,normalCount,sentryCount;
    final Context ctx;
    final String folder;
    final boolean access;
    int denied,opened,entries;
    boolean partial;
    private String volume="指定",source;
    private final String temporary;
    StorageIndex(Context c){this(c,null);}
    StorageIndex(Context c,String temporary) {
        this.temporary=temporary;
        ctx=c.getApplicationContext();
        folder=temporary==null?saved(ctx):temporary;
        access=granted(ctx);
    }
    private boolean stop() {
        if(Thread.currentThread().isInterrupted() || seen.size()>=MAX_DIRS || entries>=MAX_ITEMS) partial=true;
        return partial;
    }
    private static boolean video(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".mp4");
    }
    private void file(Uri uri,String name,String category,long modified,long size) {
        if(video(name) && videos.add(uri.toString())) {
            if("指定".equals(category)&&temporary!=null&&RecordingSources.tree(temporary)){
                category=name.toUpperCase(Locale.ROOT).startsWith("EVT_")?"EVT":"Normal";
            }
            items.add(new Item(uri,name,category,modified,size,volume,source));
            if("Event".equals(category)) eventCount++;
            if("Normal".equals(category)) normalCount++;
            if("EVT".equals(category)) sentryCount++;
        }
    }
    private void walk(File dir,String category,int depth) throws IOException {
        if(stop()) return;
        if(depth>10) {partial=true;return;}
        if(!seen.add(dir.getCanonicalPath())) return;
        File[] children=dir.listFiles();
        if(children==null) { denied++; return; }
        opened++;
        for(File f:children) {
            if(stop()) return;
            entries++;
            String n=f.getName();
            if(f.isDirectory()) {
                if(!n.equalsIgnoreCase("Android") && !n.endsWith("_split") && f.getCanonicalFile().equals(f.getAbsoluteFile()))
                    walk(f,category,depth+1);
            } else if(video(n) && f.isFile() && f.getCanonicalFile().equals(f.getAbsoluteFile()))
                file(Uri.fromFile(f),n,category,f.lastModified(),f.length());
        }
    }
    private void tree(Uri root,String doc,String category,int depth) throws IOException {
        if(stop()) return;
        if(depth>10) {partial=true;return;}
        if(!seen.add(root.getAuthority()+":"+doc)) return;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(root,doc);
        String[] projection={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE,Document.COLUMN_LAST_MODIFIED,Document.COLUMN_SIZE};
        Map<String,String> dirs=new LinkedHashMap<>();
        try(Cursor cur=ctx.getContentResolver().query(children,projection,null,null,null)) {
            if(cur==null) throw new IOException("No document cursor");
            opened++;
            while(!stop() && cur.moveToNext()) {
                entries++;
                String id=cur.getString(0), name=cur.getString(1);
                if(id==null || name==null) continue;
                if(Document.MIME_TYPE_DIR.equals(cur.getString(2))) {
                    if(!name.endsWith("_split") && !name.equalsIgnoreCase("Android")) dirs.put(id,temporary==null?category:categoryFor(name,category));
                } else if(video(name)) {
                    file(DocumentsContract.buildDocumentUriUsingTree(root,id),name,category,
                            cur.getLong(3),cur.isNull(4)?-1:cur.getLong(4));
                }
            }
        }
        for(Map.Entry<String,String> d:dirs.entrySet()) {
            if(stop()) break;
            try {tree(root,d.getKey(),d.getValue(),depth+1);}
            catch(Exception e) {denied++; Events.failure(ctx,"子目录不可读",e);}
        }
    }
    private void inspect(String label,File dir,String binding,String type) throws JSONException {
        source=binding==null?dir.getAbsolutePath():binding;
        volume=label.split("/")[0];
        JSONObject result=new JSONObject().put("target",label);
        int before=items.size(), start=opened, failed=denied;
        checks.put(result);
        try {
            if(binding!=null) {
                tree(RecordingSources.root(binding),RecordingSources.doc(binding),type,0);
            } else {
                result.put("exists",dir.exists()).put("canRead",dir.canRead());
                if(!dir.isDirectory()) {result.put("state","missing_or_inaccessible");return;}
                if(!dir.getCanonicalFile().equals(dir.getAbsoluteFile()))throw new IOException();
                walk(dir,type,0);
            }
            result.put("state",partial?"partial":opened>start?"ok":"unreadable");
        } catch(Exception e) {
            denied++;
            result.put("state","failed").put("exception",e.getClass().getSimpleName());
            Events.failure(ctx,label,e);
        } finally {
            result.put("mp4",items.size()-before).put("opened",opened-start).put("unreadable",denied-failed);
            Events.record(ctx,"目录检查 "+label+" "+result.optString("state")+" MP4="+(items.size()-before));
        }
    }
    private String categoryFor(String name,String fallback){
        for(String type:RecordingSources.TYPES)if(type.equalsIgnoreCase(name))return type;
        return fallback;
    }
    void scan() throws Exception {
        RecordingSources sources=RecordingSources.load(ctx);
        if(temporary!=null && !temporary.isEmpty()){
            boolean tree=RecordingSources.tree(temporary);
            inspect("临时",tree?null:new File(temporary),tree?temporary:null,tree?categoryFor(RecordingSources.doc(temporary).replaceFirst("^.*[:/]",""),"指定"):"指定");
        }else{
            authorized=sources.authorized(ctx,access);
            enabled=sources.enabled(authorized);
            List<Root> roots=roots(ctx);
            boolean truncated=false;
            for(int k=0;k<PATHS.length;k++){
                String v=temporary==null?sources.value[k]:"",type=RecordingSources.TYPES[k];
                seen.clear(); entries=0;partial=false;
                if(temporary==null&&(enabled&(1<<k))==0){
                    checks.put(new JSONObject().put("target",PATHS[k]).put("state",
                        (authorized&(1<<k))!=0?"disabled":RecordingSources.tree(v)?"revoked":"permission"));
                    continue;
                }
                if(access&&RecordingSources.OFF.equals(v))v="";
                if(v.isEmpty()){
                    int i=0;
                    for(Root r:roots){
                        String label=(r.removable?"可移动":"共享")+(++i);
                        if(access)inspect(label+"/"+PATHS[k],new File(r.dir,PATHS[k]),null,type);
                        else checks.put(new JSONObject().put("target",label+"/"+PATHS[k]).put("state","permission"));
                    }
                }else if(!RecordingSources.OFF.equals(v)){
                    boolean tree=RecordingSources.tree(v);
                    inspect("指定/"+type,tree?null:new File(v),tree?v:null,type);
                }
                truncated|=partial;
            }
            partial=truncated;
        }
        Collections.sort(items,(a,b)->{
            int cmp=Long.compare(ClipInfo.sortTime(b),ClipInfo.sortTime(a));
            if(cmp==0)cmp=Boolean.compare(b.volume.startsWith("可移动"),a.volume.startsWith("可移动"));
            if(cmp==0)cmp=a.volume.compareTo(b.volume);
            return cmp!=0?cmp:a.uri.toString().compareTo(b.uri.toString());
        });
        JSONObject out=new JSONObject().put("allFiles",access).put("api",Build.VERSION.SDK_INT)
                .put("authorized",authorized).put("enabled",enabled)
                .put("sentry",sentryCount).put("event",eventCount).put("normal",normalCount)
                .put("timeMs",System.currentTimeMillis()).put("checks",checks).put("truncated",partial)
                .put("files",items.size()).put("unreadable",denied).put("directories",opened);
        Events.saveScan(ctx,out);
    }
    static void probe(Context c,Uri u) throws IOException {
        try(InputStream s=c.getContentResolver().openInputStream(u)) {
            if(s==null || s.read()==-1) throw new EOFException("Empty or inaccessible file");
        }
    }
}
