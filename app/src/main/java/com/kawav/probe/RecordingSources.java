package com.kawav.probe;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;

/** Empty means auto. A disabled slot is used only when migrating a restricted legacy source. */
final class RecordingSources {
    static final String[] TYPES={"Event","Normal","EVT"};
    static final String[] LABELS={"锁定视频","普通录像","哨兵录像"};
    static final int[] ORDER={1,0,2};
    // The first three targets are individual custom paths. The other two are SD card groups.
    static final int RECORDER=3,SENTRY=4;
    static int slot(String type){return "Event".equals(type)?0:"EVT".equals(type)?2:1;}
    static String label(String type){return LABELS[slot(type)];}
    static String leaf(String path){return display(path).replaceFirst("^.*[:/]","");}
    static final String OFF="-";
    final String[] value={"","",""};
    String legacy="";
    // Only explicit opt-outs persist. Actual permissions are evaluated on each scan.
    int disabled;
    int authorized(Context c,boolean full){
        if(full)return 7;
        int bits=0;
        for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions()){
            if(!grant.isReadPermission())continue;
            for(int k:ORDER)if(tree(value[k])&&root(value[k]).equals(grant.getUri()))bits|=1<<k;
        }
        return bits;
    }
    int enabled(int authorized){return authorized&~disabled;}
    void setEnabled(int k,boolean on){
        if(on)disabled&=~(1<<k);else disabled|=1<<k;
    }
    void storeSwitches(Context c)throws IOException{
        if(!c.getSharedPreferences(StorageIndex.PREFS,0).edit().putInt("disabled",disabled).commit())
            throw new IOException("保存失败");
    }
    RecordingSources(){}
    RecordingSources(RecordingSources original){
        System.arraycopy(original.value,0,value,0,TYPES.length);
        legacy=original.legacy;disabled=original.disabled;
    }
    static boolean tree(String v){return v.startsWith("content:");}
    static Uri root(String v){return Uri.parse(v).buildUpon().clearQuery().build();}
    static String doc(String v){
        String child=Uri.parse(v).getQueryParameter("child");
        return child==null?DocumentsContract.getTreeDocumentId(root(v)):child;
    }
    static String display(String v){
        return tree(v)?doc(v):v;
    }
    // A picker hint for the standard Android storage provider. The user still grants each tree.
    Uri initialFolder(int target){
        if(target!=RECORDER&&target!=SENTRY)return null;
        String group=target==RECORDER?"Recorder":"SentryMode";
        for(int k:target==RECORDER?ORDER:new int[]{2,1,0}){
            String path=value[k];
            if(!tree(path)||!"com.android.externalstorage.documents".equals(root(path).getAuthority()))continue;
            String id=doc(path);
            String suffix=StorageIndex.PATHS[k];
            int start=id.length()-suffix.length();
            if(start<=0||!id.regionMatches(true,start,suffix,0,suffix.length()))continue;
            if(id.charAt(start-1)!=':'&&id.charAt(start-1)!='/')continue;
            return DocumentsContract.buildDocumentUri(root(path).getAuthority(),id.substring(0,start)+group);
        }
        return null;
    }
    static String child(Context c,String parent,String name) throws IOException {
        if(!tree(parent)){
            File f=new File(parent,name);
            return f.isDirectory()&&f.getCanonicalFile().equals(f.getAbsoluteFile())?f.getPath():null;
        }
        Uri uri=DocumentsContract.buildChildDocumentsUriUsingTree(root(parent),doc(parent));
        String[] cols={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE};
        try(Cursor cursor=c.getContentResolver().query(uri,cols,null,null,null)){
            if(cursor==null)throw new IOException();
            while(cursor.moveToNext()){
                if(name.equalsIgnoreCase(cursor.getString(1))&&Document.MIME_TYPE_DIR.equals(cursor.getString(2)))
                    return root(parent).buildUpon().appendQueryParameter("child",cursor.getString(0)).build().toString();
            }
        }
        return null;
    }
    // Only update a draft. Commit it after all discovered folders pass validation.
    int bindRecorder(Context c,String parent) throws IOException {
        int count=0;
        for(int k=0;k<2;k++){
            String path=child(c,parent,TYPES[k]);
            if(path!=null){bind(c,k,path);count++;}
        }
        return count;
    }
    void bind(Context c,int slot,String path)throws IOException{
        if(!readable(c,path))throw new IOException("不可读，请重新授权");
        value[slot]=path;
    }
    // Never expand a grant for one group into the other group. Only mutate a draft.
    int bindTarget(Context c,int target,String path)throws IOException{
        String name=leaf(path);
        boolean recorder="Recorder".equalsIgnoreCase(name),sentry="SentryMode".equalsIgnoreCase(name);
        for(int k:ORDER)if(TYPES[k].equalsIgnoreCase(name)){
            if(target!=k&&target!=(k==2?SENTRY:RECORDER))return 0;
            bind(c,k,path);
            return 1<<k;
        }
        if(target==RECORDER||target==SENTRY){
            if(target==RECORDER?sentry:recorder)return 0;
            int mask=0;
            for(int k:ORDER)if((k==2)==(target==SENTRY)){
                String folder=child(c,path,TYPES[k]);
                if(folder!=null){bind(c,k,folder);mask|=1<<k;}
            }
            return mask;
        }
        if(recorder||sentry){
            if((target==2)!=sentry)return 0;
            path=child(c,path,TYPES[target]);
            if(path==null)return 0;
        }
        bind(c,target,path);
        return 1<<target;
    }
    int discover(Context c,String root)throws IOException{
        String name=leaf(root);
        for(int k=0;k<TYPES.length;k++)if(name.equalsIgnoreCase(TYPES[k])){
            bind(c,k,root);return 1;
        }
        String recorder=child(c,root,"Recorder"),sentry=child(c,root,"SentryMode");
        int count=bindRecorder(c,recorder==null?root:recorder);
        String evt=child(c,sentry==null?root:sentry,"EVT");
        if(evt!=null){bind(c,2,evt);count++;}
        return count;
    }
    void migrate(){
        String path=display(value[0]).replace(':','/').toLowerCase(Locale.ROOT);
        if(path.endsWith("/sentrymode/evt")&&value[2].isEmpty()){
            value[2]=value[0];value[0]="";
        }
    }
    static boolean readable(Context c,String v){
        try {
            if(!tree(v))return new File(v).list()!=null;
            Uri uri=DocumentsContract.buildChildDocumentsUriUsingTree(root(v),doc(v));
            try(Cursor cursor=c.getContentResolver().query(uri,new String[]{Document.COLUMN_DOCUMENT_ID},null,null,null)){
                return cursor!=null&&cursor.getCount()>=0;
            }
        }catch(Exception e){return false;}
    }
    static RecordingSources load(Context c){
        SharedPreferences p=c.getSharedPreferences(StorageIndex.PREFS,0);
        RecordingSources s=new RecordingSources();
        s.disabled=p.getInt("disabled",0);
        if(p.contains(TYPES[0])){
            for(int i=0;i<TYPES.length;i++)s.value[i]=p.getString(TYPES[i],"");
            if(!p.contains(TYPES[2]))s.migrate();
            return s;
        }
        String old=StorageIndex.saved(c);
        if(old.isEmpty())return s;
        s.legacy=old;
        try{
            if(s.discover(c,old)>0)s.legacy="";
        }catch(Exception e){Arrays.fill(s.value,OFF);}
        // Do not drop a legacy grant until the user saves a verified replacement.
        return s;
    }
    static String identity(String v) throws IOException{
        if(tree(v)){
            String id=doc(v);
            if(!"com.android.externalstorage.documents".equals(root(v).getAuthority()))return root(v).getAuthority()+":"+id;
            int split=id.indexOf(':');
            if(split>=0){
                String volume=id.substring(0,split);
                String base="primary".equalsIgnoreCase(volume)?android.os.Environment.getExternalStorageDirectory().getPath():"/storage/"+volume;
                return new File(base,id.substring(split+1)).getCanonicalPath();
            }
        }
        return new File(v).getCanonicalPath();
    }
    private List<String> paths(Context c,int k)throws IOException{
        List<String> paths=new ArrayList<>();
        String v=value[k];
        if(v.isEmpty()){
            for(StorageIndex.Root r:StorageIndex.roots(c))paths.add(identity(new File(r.dir,StorageIndex.PATHS[k]).getPath()));
        }else if(!OFF.equals(v)) paths.add(identity(v));
        return paths;
    }
    boolean overlap(Context c)throws IOException{
        List<String> earlier=new ArrayList<>();
        for(int k=0;k<TYPES.length;k++){
            List<String> current=paths(c,k);
            for(String a:current)for(String b:earlier)
                if(a.equalsIgnoreCase(b)||a.regionMatches(true,0,b+"/",0,b.length()+1)||b.regionMatches(true,0,a+"/",0,a.length()+1))return true;
            earlier.addAll(current);
        }
        return false;
    }
    Set<Uri> grants(){
        Set<Uri> out=new HashSet<>();
        for(String v:value)if(tree(v))out.add(root(v));
        if(tree(legacy))out.add(root(legacy));
        return out;
    }
    static String mobileFolder(Context c){
        return c.getSharedPreferences(StorageIndex.PREFS,0).getString("mobileFolder","");
    }
    static void setMobileFolder(Context c,Uri uri) throws IOException {
        String old=mobileFolder(c);
        String next=uri==null?"":uri.toString();
        if(uri!=null)c.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        c.getSharedPreferences(StorageIndex.PREFS,0).edit().putString("mobileFolder",next).apply();
        if(tree(old))release(c,Collections.singleton(root(old)),load(c));
    }
    static void release(Context c,Collection<Uri> old,RecordingSources keep){
        Set<Uri> retained=keep.grants();
        String mobile=mobileFolder(c);
        if(tree(mobile))retained.add(root(mobile));
        for(Uri uri:old)if(!retained.contains(uri)){
            try{c.getContentResolver().releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}
            catch(SecurityException ignored){}
        }
    }
    void commitSelection(Context c,String selected)throws IOException{
        Uri uri=tree(selected)?root(selected):null;
        boolean held=false;
        if(uri!=null){
            for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())
                if(grant.isReadPermission()&&uri.equals(grant.getUri()))held=true;
            c.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        try{save(c);}
        catch(IOException|RuntimeException ex){
            if(uri!=null&&!held)try{c.getContentResolver().releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(SecurityException ignored){}
            throw ex;
        }
    }
    void save(Context c) throws IOException {
        if(overlap(c))throw new IOException("目录重叠");
        Set<Uri> previous=load(c).grants();
        String old=StorageIndex.saved(c);
        if(tree(old))previous.add(root(old));
        if(!c.getSharedPreferences(StorageIndex.PREFS,0).edit().putInt("disabled",disabled).putString(TYPES[0],value[0])
            .putString(TYPES[1],value[1]).putString(TYPES[2],value[2]).remove(StorageIndex.KEY).commit())throw new IOException("保存失败");
        legacy="";
        release(c,previous,this);
    }
}
