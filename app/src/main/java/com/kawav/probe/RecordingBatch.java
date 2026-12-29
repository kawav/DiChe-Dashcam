package com.kawav.probe;

import android.content.*;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.system.*;
import com.kawav.probe.StorageIndex.Item;
import java.io.*;
import java.util.*;

/** Membership is frozen at entry. Never resolve a selection against a refreshed row number. */
final class RecordingBatch {
    static final long QUIET_MS=90_000;
    private static final java.util.regex.Pattern OUTPUT=java.util.regex.Pattern.compile("(diche|byd)_[0-9]{8}_[0-9]{6}_.*");
    final List<Item> scope=new ArrayList<>();
    final Set<Item> eligible=new LinkedHashSet<>(),picked=new LinkedHashSet<>();
    final Map<Item,String> blocked=new HashMap<>();
    boolean review,range;
    Item anchor;
    volatile boolean stop;

    RecordingBatch(List<Item> library,Timeline axis,List<Movies.Entry> exports,long now){
        Set<String> outputNames=new HashSet<>(),seen=new HashSet<>();
        for(Movies.Entry e:exports)outputNames.add(e.name.toLowerCase(Locale.ROOT));
        for(int id:axis.ids){
            Item f=library.get(id);
            scope.add(f);
            String name=f.name.toLowerCase(Locale.ROOT);
            boolean path=f.uri!=null&&"file".equals(f.uri.getScheme());
            String reason=null;
            if(f.source==null||f.uri==null||!name.endsWith(".mp4")||f.bytes<=0||f.time<=0||
                    (path&&f.stat==null))reason="无法核实";
            else if(outputNames.contains(name)||OUTPUT.matcher(name).matches())reason="导出成品";
            else if(f.time>now-QUIET_MS)reason="近期写入";
            else if(!seen.add(path?identity(f.stat):f.uri.getAuthority()+":"+DocumentsContract.getDocumentId(f.uri)))reason="重复项";
            if(reason!=null)blocked.put(f,reason);else eligible.add(f);
        }
    }
    void beginOrCancelRange(){
        if(range){cancelRange();return;}
        range=true;
        anchor=picked.size()==1?picked.iterator().next():null;
    }
    void cancelRange(){range=false;anchor=null;}
    void tap(Item f){
        if(!eligible.contains(f))return;
        if(range){
            if(anchor==null){anchor=f;return;}
            int a=scope.indexOf(anchor),b=scope.indexOf(f);
            for(int i=Math.min(a,b);i<=Math.max(a,b);i++)if(eligible.contains(scope.get(i)))picked.add(scope.get(i));
            cancelRange();
        }else if(!picked.add(f))picked.remove(f);
    }
    List<Item> selected(){
        List<Item> list=new ArrayList<>();
        for(Item f:scope)if(picked.contains(f))list.add(f);
        return list;
    }
    static Uri missingGrant(Context c,List<Item> targets){
        Set<Uri> writable=new HashSet<>();
        for(UriPermission p:c.getContentResolver().getPersistedUriPermissions())
            if(p.isWritePermission()&&p.isReadPermission())writable.add(p.getUri());
        for(Item f:targets)if(RecordingSources.tree(f.source)){
            Uri root=RecordingSources.root(f.source);
            if(!writable.contains(root))return root;
        }
        return null;
    }
    static boolean acceptGrant(Context c,Uri expected,Intent result){
        int flags=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if(result==null||expected==null||!expected.equals(result.getData())||(result.getFlags()&flags)!=flags)return false;
        try{c.getContentResolver().takePersistableUriPermission(expected,flags);return true;}
        catch(SecurityException e){return false;}
    }

    private static String identity(StructStat s){return s.st_dev+":"+s.st_ino;}
    private static String fingerprint(StructStat s,Item f)throws IOException{
        if(!OsConstants.S_ISREG(s.st_mode)||s.st_size!=f.bytes||s.st_mtime!=f.time/1000||s.st_ino==0)
            throw new IOException();
        return identity(s)+":"+s.st_ctime;
    }
    private static String inspect(Context c,Item f)throws Exception{
        if(f.time<=0||f.time>System.currentTimeMillis()-QUIET_MS||f.bytes<=0)throw new IOException();
        if("file".equals(f.uri.getScheme())){
            File file=new File(f.uri.getPath()),dir=new File(f.source);
            if(!dir.isAbsolute()||!file.getPath().startsWith(dir.getPath()+"/")||!file.getName().equals(f.name)||
                    !file.equals(file.getCanonicalFile())||file.lastModified()!=f.time)throw new IOException();
            String key=fingerprint(Os.lstat(file.getPath()),f);
            if(!key.equals(fingerprint(f.stat,f)))throw new IOException();
            if(!file.getParentFile().canWrite())throw new SecurityException();
            return key;
        }
        ContentResolver cr=c.getContentResolver();
        Uri root=RecordingSources.root(f.source);
        String id=DocumentsContract.getDocumentId(f.uri),parent=RecordingSources.doc(f.source);
        if(!DocumentsContract.buildDocumentUriUsingTree(root,id).equals(f.uri)||id.equals(parent))throw new IOException();
        if("com.android.externalstorage.documents".equals(root.getAuthority())&&
                (!id.startsWith(parent+(parent.endsWith(":")?"":"/"))||id.contains("/../")))throw new IOException();
        String[] columns={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,
                Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED,Document.COLUMN_FLAGS};
        try(Cursor row=cr.query(f.uri,columns,null,null,null)){
            if(row==null||row.getCount()!=1||!row.moveToFirst()||!id.equals(row.getString(0))||
                    !f.name.equals(row.getString(1))||row.isNull(2)||Document.MIME_TYPE_DIR.equals(row.getString(2))||
                    f.bytes!=row.getLong(3)||f.time!=row.getLong(4))throw new IOException();
            if((row.getInt(5)&Document.FLAG_SUPPORTS_DELETE)==0)throw new SecurityException();
        }
        try(ParcelFileDescriptor fd=cr.openFileDescriptor(f.uri,"r")){
            if(fd==null)throw new IOException();
            return fingerprint(Os.fstat(fd.getFileDescriptor()),f);
        }
    }
    static final class Plan {
        final Map<Item,String> checked=new LinkedHashMap<>();
        final Set<Item> deleted=new HashSet<>();
        int skipped,denied,failed;
        long bytes;
    }
    interface Progress {void update(int n,int total);}
    private boolean interrupted(){return stop||Thread.currentThread().isInterrupted();}
    Plan prepare(Context c,List<Item> targets,Progress progress){
        Plan p=new Plan();
        Set<String> seen=new HashSet<>();
        int n=0;
        for(Item f:targets){
            if(interrupted())break;
            try{
                if(!eligible.contains(f)||!picked.contains(f))throw new IOException();
                String key=inspect(c,f);
                if(!seen.add(key))throw new IOException();
                p.checked.put(f,key);
            }catch(SecurityException e){p.denied++;}
            catch(Exception e){p.skipped++;}
            progress.update(++n,targets.size());
        }
        return p;
    }
    void execute(Context c,Plan p,Progress progress){
        List<String> paths=new ArrayList<>();
        int n=0;
        for(Map.Entry<Item,String> row:p.checked.entrySet()){
            if(interrupted())break;
            Item f=row.getKey();
            try{
                if(!eligible.contains(f)||!picked.contains(f)||!row.getValue().equals(inspect(c,f)))throw new IOException();
                if(interrupted())break;
                boolean removed;
                if("file".equals(f.uri.getScheme())){
                    File file=new File(f.uri.getPath());
                    removed=file.isFile()&&file.delete();
                    if(removed)paths.add(file.getPath());
                }else removed=DocumentsContract.deleteDocument(c.getContentResolver(),f.uri);
                if(removed){p.deleted.add(f);p.bytes+=f.bytes;}else p.failed++;
            }catch(SecurityException e){p.denied++;}
            catch(IOException e){p.skipped++;}
            catch(Exception e){p.failed++;}
            progress.update(++n,p.checked.size());
        }
        if(!paths.isEmpty())try{MediaScannerConnection.scanFile(c,paths.toArray(new String[0]),null,null);}
        catch(RuntimeException ignored){} // Files are already gone. The in-app index is updated independently.
    }
}
