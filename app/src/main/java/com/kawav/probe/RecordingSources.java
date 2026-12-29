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
    static final String[] TYPES={"Event","Normal"};
    static final String OFF="-";
    final String[] value={"",""};
    String legacy="";
    RecordingSources(){}
    RecordingSources(RecordingSources original){
        System.arraycopy(original.value,0,value,0,2);
        legacy=original.legacy;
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
    static String child(Context c,String parent,int k) throws IOException {
        if(!tree(parent)){
            File f=new File(parent,TYPES[k]);
            return f.isDirectory()&&f.getCanonicalFile().equals(f.getAbsoluteFile())?f.getPath():null;
        }
        Uri uri=DocumentsContract.buildChildDocumentsUriUsingTree(root(parent),doc(parent));
        String[] cols={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE};
        try(Cursor cursor=c.getContentResolver().query(uri,cols,null,null,null)){
            if(cursor==null)throw new IOException();
            while(cursor.moveToNext()){
                if(TYPES[k].equalsIgnoreCase(cursor.getString(1))&&Document.MIME_TYPE_DIR.equals(cursor.getString(2)))
                    return root(parent).buildUpon().appendQueryParameter("child",cursor.getString(0)).build().toString();
            }
        }
        return null;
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
        if(p.contains(TYPES[0])){
            for(int i=0;i<2;i++)s.value[i]=p.getString(TYPES[i],"");
            return s;
        }
        String old=StorageIndex.saved(c);
        if(old.isEmpty())return s;
        Arrays.fill(s.value,OFF);
        s.legacy=old;
        try{
            String path=display(old);
            String name=path.substring(Math.max(path.lastIndexOf('/'),path.lastIndexOf(':'))+1);
            for(int i=0;i<2;i++){
                if(name.equalsIgnoreCase(TYPES[i]))s.value[i]=old;
                else if(name.equalsIgnoreCase("Recorder")){
                    String child=child(c,old,i);
                    if(child!=null)s.value[i]=child;
                }
            }
            if(!OFF.equals(s.value[0])||!OFF.equals(s.value[1]))s.legacy="";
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
        List<String> right=paths(c,1);
        for(String a:paths(c,0))for(String b:right)
            if(a.equalsIgnoreCase(b)||a.regionMatches(true,0,b+"/",0,b.length()+1)||b.regionMatches(true,0,a+"/",0,a.length()+1))return true;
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
    void save(Context c) throws IOException {
        if(overlap(c))throw new IOException("目录重叠");
        Set<Uri> previous=load(c).grants();
        String old=StorageIndex.saved(c);
        if(tree(old))previous.add(root(old));
        if(!c.getSharedPreferences(StorageIndex.PREFS,0).edit().putString(TYPES[0],value[0])
            .putString(TYPES[1],value[1]).remove(StorageIndex.KEY).commit())throw new IOException("保存失败");
        legacy="";
        release(c,previous,this);
    }
}
