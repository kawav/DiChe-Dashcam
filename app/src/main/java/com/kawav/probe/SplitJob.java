package com.kawav.probe;

import android.content.*;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.util.*;

final class SplitJob {
    static final int[][] FIVE={{0,0,1920,1080},{1920,0,800,540},{2720,0,800,540},{1920,540,800,540},{2720,540,800,540}};
    static final int[][] FOUR={{0,0,960,540},{960,0,960,540},{0,540,960,540},{960,540,960,540}};
    static final String[] LABELS={"主画面","左上","右上","左下","右下"};
    static final String[] FILE_LABELS={"Main","TL","TR","BL","BR"};
    static JSONObject inspect(Context c,Uri uri) throws Exception {
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try {
            r.setDataSource(c,uri);
            int w=Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h=Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            long ms=Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            if((w!=3520 && w!=1920) || h!=1080 || ms<=0) throw new IOException("仅支持 3520×1080 或 1920×1080");
            return new JSONObject().put("width",w).put("ms",ms);
        } finally {r.release();}
    }
    static byte[] preview(Context c,Uri uri,long ms) throws Exception {
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try {
            r.setDataSource(c,uri);
            Bitmap src=r.getFrameAtTime(ms*1000,MediaMetadataRetriever.OPTION_CLOSEST);
            if(src==null) throw new IOException("预览不可用");
            Bitmap scaled=Bitmap.createScaledBitmap(src,960,960*src.getHeight()/src.getWidth(),true);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG,84,bytes);
            scaled.recycle();src.recycle();
            return bytes.toByteArray();
        } finally {r.release();}
    }
    private final Context ctx;
    private final SharedPreferences state;
    private volatile Thread worker;
    private volatile String key="",message="暂无任务";
    private volatile int percent;
    private volatile long since;
    private final List<Movies.Entry> outputs=new ArrayList<>();
    SplitJob(Context c) {
        ctx=c.getApplicationContext();
        state=ctx.getSharedPreferences("split",0);
        if(state.getBoolean("active",false)) {
            message="上次任务意外中断，请重新选择录像";
            File partial=new File(ctx.getCacheDir(),"export.part");
            partial.delete();
            state.edit().putBoolean("active",false).apply();
            Events.record(ctx,"任务中断恢复");
        }
    }
    synchronized boolean busy(){return worker!=null;}
    synchronized void cancel(String id) {
        if(worker!=null && key.equals(id)) worker.interrupt();
    }
    synchronized JSONObject status() throws JSONException {
        JSONArray saved=new JSONArray();
        for(Movies.Entry e:outputs) saved.put(e.describe());
        long elapsed=android.os.SystemClock.elapsedRealtime()-since;
        long eta=worker==null||percent<=0?0:elapsed*(100-percent)/percent/1000;
        return new JSONObject().put("eta",eta).put("job",key).put("running",worker!=null)
                .put("percent",percent).put("message",message).put("outputs",saved);
    }
    synchronized List<Movies.Entry> results(){return new ArrayList<>(outputs);}
    synchronized void submit(String id,StorageIndex.Item item,int width,int mask,long start,long end,boolean wide,boolean status,boolean sound) throws Exception {
        if(!id.matches("[a-f0-9-]{36}")) throw new IOException("任务编号无效");
        if(id.equals(key)) return;
        if(worker!=null) throw new IOException("车机正在剪裁");
        if((width!=3520 && width!=1920) || mask<0 || mask>=(width==3520?32:16) || start<0 || end<=start)
            throw new IOException("请检查画面和时间区间");
        key=id;percent=0;since=android.os.SystemClock.elapsedRealtime();outputs.clear();message="正在检查原片";
        worker=new Thread(()->run(item,width,mask,start,end,wide,status,sound),"BYD-export");
        worker.start();
    }
    private void run(StorageIndex.Item item,int width,int mask,long start,long end,boolean wide,boolean status,boolean sound) {
        Uri uri=item.uri;
        File file=new File(ctx.getCacheDir(),"export.part");
        long then=android.os.SystemClock.elapsedRealtime();
        state.edit().putBoolean("active",true).commit();
        try {
            File original="file".equals(uri.getScheme()) ? new File(uri.getPath()):null;
            long n=original==null?0:original.length();
            ClipInfo.verify(ctx,item);
            JSONObject meta=ClipInfo.inspect(ctx,item);
            if(sound&&!meta.optBoolean("audioExport"))throw new IOException("音轨不可用");
            int views=VideoLayout.read(meta).views;
            if(meta.getInt("height")!=1080||mask>=(1<<views))throw new IOException("不支持分视角导出");
            if(meta.getInt("width")!=width || end>meta.getLong("ms")) throw new IOException("原片或时间区间变更");
            if(original!=null) {
                Thread.sleep(450);
                if(n==0 || original.length()!=n) throw new IOException("文件仍在写入或已移除");
            }
            String dimensions="";
            int count=Math.max(1,Integer.bitCount(mask));
            int[][] boxes=mask==0?new int[][]{{0,0,width,1080}}:width==3520?FIVE:FOUR;
            Events.record(ctx,"开始剪裁 job="+key+" from="+start+" to="+end+" views="+count+" ms="+(end-start));
            for(int i=0,done=0;i<boxes.length;i++) {
                if(mask!=0&&(mask&(1<<i))==0) continue;
                if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
                Framing layout=new Framing(width,mask==0?-1:i,wide,status);
                int[] box=layout.crop;
                int index=i+(width==3520?0:1);
                int outWidth=layout.width,outHeight=layout.height,strip=layout.strip;
                long estimate=(end-start)*(outWidth>1920?1600:outWidth>1000?800:320);
                if(ctx.getCacheDir().getUsableSpace()<estimate*2+(32L<<20)) throw new IOException("可用空间不足");
                final int completed=done;
                message="剪裁 "+(mask==0?"原视频":LABELS[index])+"  ·  "+(done+1)+" / "+count;
                Transcode.Progress progress=position->percent=(int)((completed*100+(position-start*1000)*100/((end-start)*1000))/count);
                boolean copied=mask==0&&OriginalTrack.copy(ctx,uri,file,start*1000,end*1000,progress,sound);
                if(!copied)try(Transcode t=new Transcode()) {
                    JSONObject info=new JSONObject();
                    t.cut(ctx,uri,file,box[0],box[1],box[2],box[3],info,start*1000,end*1000,
                            progress,outWidth,outHeight,strip,sound);
                    if(info.getInt("nonIncreasingPts")!=0) throw new IOException("输出时间戳异常");
                    outWidth=info.getInt("readbackWidth");outHeight=info.getInt("readbackHeight");
                    Events.record(ctx,"已编码 view="+(mask==0?-1:index)+" size="+outWidth+"x"+outHeight+" strip="+strip+" frames="+info.getInt("encoded")+" ms="+info.getLong("transcodeMs"));
                }
                if(mask==0)dimensions="  ·  "+outWidth+"×"+outHeight;
                try(InputStream in=new FileInputStream(file)) {
                    Movies.Entry entry=Movies.publish(ctx,mask==0?"Original":FILE_LABELS[index],in,file.length(),null,null);
                    synchronized(this){outputs.add(entry);Events.record(ctx,"任务成品 job="+key+" id="+entry.id);}
                }
                file.delete(); done++;
            }
            percent=100;message="已保存 "+count+(sound?" 段有声视频":" 段无声视频")+dimensions;
        } catch(Exception | LinkageError e) {
            boolean cancelled=e instanceof InterruptedException || Thread.currentThread().isInterrupted();
            message=cancelled?"任务已取消":("剪裁失败 · "+(e instanceof IOException && e.getMessage()!=null && e.getMessage().matches("[\\p{IsHan} 、]+")?e.getMessage():"请检查原片、空间或诊断日志"));
            Events.failure(ctx,cancelled?"取消剪裁":"剪裁失败",e);
        } finally {
            file.delete();
            state.edit().putBoolean("active",false).apply();
            Events.record(ctx,"剪裁结束 count="+outputs.size()+" ms="+(android.os.SystemClock.elapsedRealtime()-then));
            synchronized(this){worker=null;}
        }
    }
}
