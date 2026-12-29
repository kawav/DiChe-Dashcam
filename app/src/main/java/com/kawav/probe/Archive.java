package com.kawav.probe;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Archive {
    static long copy(InputStream from,OutputStream to,long max) throws IOException {
        return copy(from,to,max,null);
    }
    interface Progress { void update(long bytes); }
    static long copy(InputStream from,OutputStream to,long max,Progress observer) throws IOException {
        byte[] buf=new byte[65536]; long total=0;
        int n;
        while((n=from.read(buf))!=-1) {
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException("已取消");
            total+=n;
            if(observer!=null && total/(4<<20)!=(total-n)/(4<<20)) observer.update(total);
            if(total>max) throw new IOException("超过附件大小限制");
            to.write(buf,0,n);
        }
        return total;
    }
    static synchronized String summary(File dir) throws Exception {
        android.util.AtomicFile json=new android.util.AtomicFile(new File(dir,"report.json"));
        JSONObject o=new JSONObject(new String(json.readFully(),"UTF-8"));
        StringBuilder sb=new StringBuilder("迪车录像  /  最近一次视频检测   v"+o.optString("version")+"\n");
        sb.append(o.optBoolean("complete")?"检测结束":"检测中断，以下为已有数据").append("\n");
        JSONArray tests=o.getJSONArray("checks");
        for(int i=0;i<tests.length();i++) {
            JSONObject t=tests.getJSONObject(i);
            sb.append(t.getString("state").equals("ok")?"✓  ":"!  ").append(t.getString("test"));
            if(t.has("encoded")) sb.append("   ").append(t.optInt("encoded")).append(" 帧");
            if(t.has("elapsedMs")) sb.append("   ").append(t.optLong("elapsedMs")).append(" ms");
            if(t.has("error")) sb.append("\n").append(t.optString("error"));
            sb.append("\n");
        }
        return sb.toString();
    }
    private static void add(ZipOutputStream z,String name,InputStream in,long limit) throws IOException {
        try(InputStream data=in) {
            z.putNextEntry(new ZipEntry(name));
            copy(data,z,limit);
            z.closeEntry();
        }
    }
    static File pack(Context ctx,File dir,boolean clips,boolean screen,List<Uri> extras) throws Exception {
        return pack(ctx,dir,clips,screen,extras,null);
    }
    static File pack(Context ctx,File dir,boolean clips,boolean screen,List<Uri> extras,Progress observer) throws Exception {
        File zip=new File(ctx.getCacheDir(),"return.zip");
        try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))) {
            z.setLevel(1);
            boolean report=new File(dir,"report.json").isFile();
            String text=Events.overview(ctx,dir)+(report?summary(dir):"未运行视频检测。请查看目录检查和操作记录。");
            add(z,"summary.txt",new ByteArrayInputStream(text.getBytes("UTF-8")),1024*1024);
            if(report) add(z,"report.json",new FileInputStream(new File(dir,"report.json")),2048*1024);
            File[] contents=dir.listFiles();
            if(contents!=null) for(File f:contents) {
                String n=f.getName();
                if((clips && n.matches("sample-[12]-[0-9]+x[0-9]+[.]mp4")) || (screen && n.equals("screen.png")))
                    add(z,n,new FileInputStream(f),24*1024*1024);
            }
            int id=0;
            for(Uri u:extras) {
                id++;
                // Finish reading each attachment before starting a ZIP entry so failure is recoverable.
                File tmp=File.createTempFile("attachment",".tmp",ctx.getCacheDir());
                try {
                    String mime;
                    try(InputStream in=ctx.getContentResolver().openInputStream(u);
                        OutputStream out=new FileOutputStream(tmp)) {
                        mime=ctx.getContentResolver().getType(u);
                        try (android.content.res.AssetFileDescriptor afd=ctx.getContentResolver().openAssetFileDescriptor(u,"r")) {
                            long bytes=afd==null?-1:afd.getLength();
                            if(bytes>0 && bytes>(tmp.getUsableSpace()-(32L<<20))/2)
                                throw new IOException("可用空间不足");
                        }
                        copy(in,out,Math.max(0,(tmp.getUsableSpace()-(32L<<20))/2),observer);
                    } catch(Exception e) {
                        if(Thread.currentThread().isInterrupted()) throw e;
                        Events.failure(ctx,"跳过附件 "+id+" 空间不足或读取失败",e);
                        continue;
                    }
                    String ext="video/mp4".equals(mime)?".mp4":"image/png".equals(mime)?".png":"image/jpeg".equals(mime)?".jpg":
                        "text/plain".equals(mime)?".txt":"application/json".equals(mime)?".json":".bin";
                    z.setLevel(0);
                    add(z,"attachments/file-"+id+ext,new FileInputStream(tmp),Long.MAX_VALUE);
                    z.setLevel(1);
                } finally {tmp.delete();}
            }
            Events.append(ctx,z);
        }
        try(ZipFile file=new ZipFile(zip)) {
            if(file.getEntry("summary.txt")==null) throw new IOException("ZIP 未完成");
        }
        return zip;
    }
    static int skipped(File archive,int count) throws IOException {
        try(ZipFile z=new ZipFile(archive)) {
            Enumeration<? extends ZipEntry> contents=z.entries();
            while(contents.hasMoreElements()) if(contents.nextElement().getName().startsWith("attachments/")) count--;
        }
        return count;
    }
    static String publish(Context ctx,File zip,String name,Uri chosen) throws Exception {
        ContentResolver cr=ctx.getContentResolver();
        Uri dest=chosen;
        File legacy=null;
        String path="Download/"+name;
        if(dest==null && Build.VERSION.SDK_INT>=29) {
            ContentValues cv=new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
            cv.put(MediaStore.MediaColumns.MIME_TYPE,"application/zip");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/");
            cv.put(MediaStore.MediaColumns.IS_PENDING,1);
            dest=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);
            if(dest==null) throw new IOException("下载目录不可用");
        } else if(dest==null) {
            File downloads=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            downloads.mkdirs();
            legacy=new File(downloads,name);
            if(!legacy.createNewFile()) throw new IOException("重名，请重新保存");
        }
        try {
            try(InputStream input=new FileInputStream(zip);
                OutputStream output=legacy!=null?new FileOutputStream(legacy):cr.openOutputStream(dest,"w")) {
                if(output==null) throw new IOException("无法写入目标");
                copy(input,output,Long.MAX_VALUE);
            }
            if(chosen==null && legacy==null && Build.VERSION.SDK_INT>=29) {
                ContentValues done=new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING,0);
                if(cr.update(dest,done,null,null)!=1) throw new IOException("下载目录发布失败");
            }
            return chosen==null?path:"所选位置 · "+name;
        } catch(Exception e) {
            if(legacy!=null) legacy.delete();
            else if(chosen==null) cr.delete(dest,null,null);
            throw e;
        }
    }
}
