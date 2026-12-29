package com.kawav.probe;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import org.json.*;
import java.io.*;
import java.util.*;
import java.security.MessageDigest;

/** Published items come only from successful copies. No file names supplied by remote clients. */
final class Movies {
    static final String DIR="Movies/DiChe_split";
    static final class Entry {
        final String id,name;
        final Uri uri;
        final long bytes;
        final String sha;
        long created=System.currentTimeMillis();
        boolean keep,web,phone;
        Entry(String id,String name,Uri uri,long bytes,String sha) {
            this.id=id;this.name=name;this.uri=uri;this.bytes=bytes;this.sha=sha;
        }
        JSONObject describe() throws JSONException {
            return new JSONObject().put("id",id).put("name",name).put("bytes",bytes).put("sha",sha);
        }
        FileInputStream open(Context ctx) throws IOException {
            ParcelFileDescriptor fd=ctx.getContentResolver().openFileDescriptor(uri,"r");
            if(fd==null) throw new FileNotFoundException();
            return new ParcelFileDescriptor.AutoCloseInputStream(fd);
        }
    }
    static String hex(byte[] bytes) {
        StringBuilder out=new StringBuilder();
        for(byte b:bytes) out.append(String.format(Locale.ROOT,"%02x",b&255));
        return out.toString();
    }
    static Entry testClip(Context c) throws Exception {
        File demo=new File(c.getCacheDir(),"test-share.mp4");
        try(InputStream input=c.getAssets().open("test.mp4");OutputStream out=new FileOutputStream(demo)) {
            Archive.copy(input,out,2000000);
        }
        return new Entry("demo","DiChe_demo.mp4",Uri.fromFile(demo),demo.length(),"");
    }
    static List<Entry> recent(Context c){return ExportStore.get(c).list();}
    static final java.util.concurrent.atomic.AtomicLong changes=new java.util.concurrent.atomic.AtomicLong();
    static void mark(Context c,Entry e,boolean phone){
        ExportStore.get(c).flag(e,phone?"phone":"web",true);
        changes.incrementAndGet();
        Events.record(c,(phone?"手机已保存":"网页已发送")+" id="+e.id);
    }
    static Entry publish(Context c,String label,InputStream input,long bytes,String expected,Archive.Progress progress) throws Exception {
        ContentResolver cr=c.getContentResolver();
        String id=UUID.randomUUID().toString();
        String name="DiChe_"+new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date())+"_"+label+"_"+id.substring(0,6)+".mp4";
        Uri uri;
        File local=null;
        if(Build.VERSION.SDK_INT>=29) {
            ContentValues values=new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,DIR);
            values.put(MediaStore.MediaColumns.MIME_TYPE,"video/mp4");
            values.put(MediaStore.MediaColumns.IS_PENDING,1);
            uri=cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values);
            if(uri==null) throw new IOException("无法写入相册");
        } else {
            File folder=new File(c.getExternalFilesDir(Environment.DIRECTORY_MOVIES),"DiChe_split");
            folder.mkdirs();
            local=new File(folder,name);
            if(!local.createNewFile()) throw new IOException("无法建立文件");
            uri=Uri.fromFile(local);
        }
        try {
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(OutputStream out=cr.openOutputStream(uri,"w")) {
                if(out==null) throw new IOException("无法保存成品");
                long copied=Archive.copy(new java.security.DigestInputStream(input,md),out,bytes,progress);
                if(copied!=bytes || bytes==0) throw new EOFException("传输不完整");
            }
            String sha=hex(md.digest());
            if(expected!=null && !sha.equals(expected)) throw new IOException("校验失败");
            Entry entry=new Entry(id,name,uri,bytes,sha);
            if(Build.VERSION.SDK_INT>=29) {
                ContentValues done=new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING,0);
                if(cr.update(uri,done,null,null)!=1) throw new IOException("成品发布失败");
            }
            ExportStore.get(c).add(entry);
            changes.incrementAndGet();
            Events.record(c,"保存成品 id="+id+" bytes="+bytes);
            return entry;
        } catch(Exception e) {
            if(local!=null) local.delete(); else cr.delete(uri,null,null);
            throw e;
        }
    }
}
