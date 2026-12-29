package com.kawav.probe;

import android.app.ActivityManager;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.content.res.Configuration;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.Surface;
import org.json.*;
import java.io.*;
import java.util.*;
import static android.media.MediaFormat.*;

final class Diagnostics {
    private final Context ctx;
    private final File dir;
    private final JSONObject data=new JSONObject();
    private final JSONArray checks=new JSONArray();
    interface Display { void show(String message); }
    private final Display display;
    private int errors;
    private static final int[][] SIZES={{3520,1080,25},{1920,1080,25},{1920,1080,30},
            {800,540,25},{800,580,25},{960,540,30}};
    Diagnostics(Context context,File folder,Display status) {
        ctx=context; dir=folder; display=status;
    }
    interface Task { void test(JSONObject o) throws Exception; }
    private void save() throws Exception {
        synchronized (Archive.class) {
            writeReport();
        }
    }
    private void writeReport() throws Exception {
        data.put("failures",errors);
        android.util.AtomicFile file=new android.util.AtomicFile(new File(dir,"report.json"));
        FileOutputStream stream=file.startWrite();
        try {
            stream.write(data.toString(2).getBytes("UTF-8"));
            file.finishWrite(stream);
        } catch(Exception e) { file.failWrite(stream); throw e; }
    }
    private void check(String label,Task task) throws Exception {
        if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
        JSONObject o=new JSONObject().put("test",label).put("state","running");
        checks.put(o);
        Events.record(ctx,"开始 "+label);
        display.show("正在检测  ·  "+label);
        save();
        long t=SystemClock.elapsedRealtime();
        try { task.test(o); o.put("state","ok"); }
        catch(InterruptedException e) { o.put("state","cancelled"); throw e; }
        catch(Exception | LinkageError e) {
            errors++;
            Events.failure(ctx,label,e);
            o.put("state","failed").put("error",error(e));
            if(e instanceof MediaCodec.CodecException)
                o.put("diagnostic",((MediaCodec.CodecException)e).getDiagnosticInfo());
        } finally {
            o.put("elapsedMs",SystemClock.elapsedRealtime()-t);
            Events.record(ctx,label+" "+o.optString("state")+" "+o.optLong("elapsedMs")+"ms");
            save();
        }
    }
    static String error(Throwable e) {
        String msg=e.toString().replaceAll("(content|file)://[^\\s]+|/storage/[^\\s]+|/data/[^\\s]+","[path]");
        StringBuilder s=new StringBuilder(msg.substring(0,Math.min(280,msg.length())));
        for(StackTraceElement x:e.getStackTrace())
            if(x.getClassName().startsWith("com.kawav.") && x.getLineNumber()>0) s.append(" @ ").append(x.getFileName()).append("#").append(x.getLineNumber());
        return s.toString();
    }
    String run(List<Uri> sources,String picker) throws Exception {
        data.put("version",BuildConfig.VERSION_NAME).put("startMs",System.currentTimeMillis())
                .put("checks",checks).put("sourceCount",sources.size())
                .put("selection",picker).put("complete",false);
        check("设备与屏幕",this::device);
        check("存储与文件选择器",this::storage);
        check("视频编解码器",this::codecs);
        check("双路编码器启动",o -> concurrent(o));
        check("带状态栏尺寸 800×580 编码器启动",o -> {
            MediaCodec c=Transcode.encoder(800,580);
            Surface s=null;
            try {
                s=c.createInputSurface(); c.start();
                o.put("encoder",c.getName());
            } finally { c.release(); if(s!=null) s.release(); }
        });
        if(sources.isEmpty()) {
            File demo=new File(ctx.getCacheDir(),"builtin.mp4");
            try(InputStream in=ctx.getAssets().open("test.mp4"); OutputStream out=new FileOutputStream(demo)) {
                Archive.copy(in,out,2000000);
            }
            sources.add(Uri.fromFile(demo));
        }
        int n=0;
        for(Uri uri:sources) {
            int id=++n;
            int[] size={0,0};
            VideoLayout[] layout={VideoLayout.UNKNOWN};
            check("样本 "+id+" · 读取轨道",o->inspect(uri,o,size));
            check("样本 "+id+" · 独立解码首帧",o->{
                MediaMetadataRetriever r=new MediaMetadataRetriever();
                try {
                    r.setDataSource(ctx,uri);
                    android.graphics.Bitmap b=r.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if(b==null) throw new IOException("No preview frame");
                    o.put("width",b.getWidth()).put("height",b.getHeight());
                    b.recycle();
                    layout[0]=size[0]==3520?VideoLayout.FIVE:size[0]==1920?VideoLayout.sample(r,Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)),""):VideoLayout.UNKNOWN;
                    VideoLayout.describe(o,layout[0]);
                } finally { r.release(); }
            });
            if(size[0]==3520 && size[1]==1080) {
                crop(uri,id,"主画面",0,0,1920,1080);
                crop(uri,id,"左上",1920,0,800,540);
            } else if(size[0]==1920 && size[1]==1080) {
                if(layout[0]==VideoLayout.QUAD)crop(uri,id,"四宫格左上",0,0,960,540);
                else crop(uri,id,"完整画面",0,0,1920,1080);
            } else if(size[0]>0) check("样本 "+id+" · 布局",o->{throw new IOException("Unsupported resolution");});
        }
        check("结束时内存与温度状态",this::memory);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        data.put("complete",true);
        save();
        return "检测结束  ·  "+(checks.length()-errors)+" 项通过，"+errors+" 项异常。请导出诊断包。";
    }
    private void crop(Uri uri,int id,String view,int x,int y,int w,int h) throws Exception {
        check("样本 "+id+" · "+view+" "+w+"×"+h,o->{
            File out=new File(dir,"sample-"+id+"-"+w+"x"+h+".mp4");
            try(Transcode engine=new Transcode()) { engine.run(ctx,uri,out,x,y,w,h,o); }
            finally { if(!"verified".equals(o.optString("stage"))) out.delete(); }
        });
    }
    private void memory(JSONObject o) throws Exception {
        ActivityManager am=(ActivityManager)ctx.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();
        am.getMemoryInfo(m);
        o.put("totalMiB",m.totalMem>>20).put("availableMiB",m.availMem>>20)
                .put("heapMiB",am.getMemoryClass()).put("lowRam",am.isLowRamDevice());
        if(Build.VERSION.SDK_INT>=29)
            o.put("thermalStatus",ctx.getSystemService(PowerManager.class).getCurrentThermalStatus());
    }
    private void device(JSONObject o) throws Exception {
        DisplayMetrics dm=ctx.getResources().getDisplayMetrics();
        Configuration c=ctx.getResources().getConfiguration();
        o.put("brand",Build.BRAND).put("manufacturer",Build.MANUFACTURER).put("model",Build.MODEL)
                .put("device",Build.DEVICE).put("board",Build.BOARD).put("hardware",Build.HARDWARE)
                .put("version",Build.VERSION.RELEASE).put("api",Build.VERSION.SDK_INT)
                .put("displayBuild",Build.DISPLAY).put("abi",new JSONArray(Build.SUPPORTED_ABIS))
                .put("cpuCount",Runtime.getRuntime().availableProcessors())
                .put("widthPx",dm.widthPixels).put("heightPx",dm.heightPixels)
                .put("densityDpi",dm.densityDpi).put("widthDp",c.screenWidthDp)
                .put("heightDp",c.screenHeightDp).put("uiMode",c.uiMode)
                .put("automotive",ctx.getPackageManager().hasSystemFeature("android.hardware.type.automotive"))
                .put("gles",ctx.getSystemService(ActivityManager.class).getDeviceConfigurationInfo().getGlEsVersion());
        if(Build.VERSION.SDK_INT>=31) o.put("soc",Build.SOC_MANUFACTURER+" "+Build.SOC_MODEL);
        memory(o);
    }
    private void storage(JSONObject o) throws Exception {
        JSONArray list=new JSONArray();
        o.put("volumes",list).put("cacheAvailableMiB",dir.getUsableSpace()>>20);
        for(File f:ctx.getExternalFilesDirs(null)) if(f!=null) {
            JSONObject v=new JSONObject(); list.put(v);
            try {
                v.put("removable",Environment.isExternalStorageRemovable(f))
                    .put("state",Environment.getExternalStorageState(f)).put("availableMiB",f.getUsableSpace()>>20);
                File test=File.createTempFile("probe",".tmp",f);
                try(FileOutputStream out=new FileOutputStream(test)) {
                    out.write(new byte[4096]); out.getFD().sync();
                    v.put("appFolderWrite",test.length()==4096);
                } finally { v.put("cleaned",test.delete()); }
            } catch(Exception e) { v.put("error",error(e)); }
        }
        for(String a:new String[]{Intent.ACTION_OPEN_DOCUMENT,Intent.ACTION_GET_CONTENT,Intent.ACTION_CREATE_DOCUMENT,Intent.ACTION_OPEN_DOCUMENT_TREE}) {
            Intent i=new Intent(a);
            if(!a.equals(Intent.ACTION_OPEN_DOCUMENT_TREE))
                i.addCategory(Intent.CATEGORY_OPENABLE).setType(a.equals(Intent.ACTION_CREATE_DOCUMENT)?"application/zip":"*/*");
            o.put(a,i.resolveActivity(ctx.getPackageManager())!=null);
        }
    }
    private void codecs(JSONObject o) throws Exception {
        JSONArray list=new JSONArray(); o.put("codecs",list);
        for(MediaCodecInfo c:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            for(String mime:c.getSupportedTypes()) {
                if(!mime.equalsIgnoreCase(MIMETYPE_VIDEO_AVC) && !mime.equalsIgnoreCase(MIMETYPE_VIDEO_HEVC)) continue;
                JSONObject d=new JSONObject().put("name",c.getName()).put("mime",mime).put("encoder",c.isEncoder());
                list.put(d);
                try {
                    if(Build.VERSION.SDK_INT>=29) d.put("hardware",c.isHardwareAccelerated()).put("software",c.isSoftwareOnly());
                    MediaCodecInfo.CodecCapabilities cap=c.getCapabilitiesForType(mime);
                    MediaCodecInfo.VideoCapabilities v=cap.getVideoCapabilities();
                    d.put("maxInstances",cap.getMaxSupportedInstances()).put("width",v.getSupportedWidths().toString())
                            .put("height",v.getSupportedHeights().toString()).put("bitrate",v.getBitrateRange().toString())
                            .put("align",v.getWidthAlignment()+"x"+v.getHeightAlignment()).put("colors",new JSONArray(cap.colorFormats));
                    JSONArray profiles=new JSONArray(); d.put("profiles",profiles);
                    for(MediaCodecInfo.CodecProfileLevel p:cap.profileLevels) profiles.put(p.profile+"/"+p.level);
                    for(int[] s:SIZES) d.put(s[0]+"x"+s[1]+"@"+s[2],v.areSizeAndRateSupported(s[0],s[1],s[2]));
                } catch(Exception e) { d.put("error",error(e)); }
            }
        }
    }
    private void concurrent(JSONObject o) throws Exception {
        List<MediaCodec> channels=new ArrayList<>();
        List<Surface> surfaces=new ArrayList<>();
        try {
            for(int[] s:new int[][]{{1920,1080},{800,540}}) {
                MediaCodec c=Transcode.encoder(s[0],s[1]);
                channels.add(c);
                surfaces.add(c.createInputSurface());
                c.start();
                o.put("started",channels.size()).put("codec"+channels.size(),c.getName());
            }
        } finally {
            for(MediaCodec c:channels) try { c.release(); } catch(Exception ignored) {}
            for(Surface s:surfaces) s.release();
        }
    }
    private void inspect(Uri uri,JSONObject o,int[] size) throws Exception {
        o.put("provider",uri.getAuthority()).put("scheme",uri.getScheme());
        try(AssetFileDescriptor fd=ctx.getContentResolver().openAssetFileDescriptor(uri,"r")) {
            if(fd!=null) o.put("bytes",fd.getLength()).put("seekable",fd.getParcelFileDescriptor().getStatSize()>=0);
        } catch(Exception e) { o.put("fdError",error(e)); }
        MediaExtractor ex=new MediaExtractor();
        try {
            ex.setDataSource(ctx,uri,null);
            JSONArray tracks=new JSONArray(); o.put("tracks",tracks);
            for(int i=0;i<ex.getTrackCount();i++) {
                MediaFormat f=ex.getTrackFormat(i);
                JSONObject t=new JSONObject().put("mime",f.getString(KEY_MIME));
                for(String key:new String[]{"width","height","frame-rate","rotation-degrees","color-range","color-standard",
                        "color-transfer","profile","level","bitrate","sample-rate","channel-count","max-input-size"})
                    if(f.containsKey(key)) try { t.put(key,f.getInteger(key)); } catch(Exception ignored) {}
                if(f.containsKey(KEY_DURATION)) t.put("durationUs",f.getLong(KEY_DURATION));
                tracks.put(t);
            }
            MediaFormat video=Transcode.select(ex);
            size[0]=video.getInteger(KEY_WIDTH); size[1]=video.getInteger(KEY_HEIGHT);
            JSONArray pts=new JSONArray();
            for(int i=0;i<50 && ex.getSampleTime()>=0;i++) { pts.put(ex.getSampleTime()); ex.advance(); }
            o.put("firstPtsUs",pts);
            ex.seekTo(3000000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            o.put("seekTo3sSyncUs",ex.getSampleTime());
        } finally { ex.release(); }
    }
}
