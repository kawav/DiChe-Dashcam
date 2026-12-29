package com.kawav.probe;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.*;

final class Events {
    private static final String LOG="operations.jsonl", SCAN="storage.json";
    // Only event labels and counters enter the journal, never user file names or document URIs.
    static synchronized void record(Context c,String label) {
        try {
            File file=new File(c.getFilesDir(),LOG);
            String now=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z",Locale.US).format(new Date());
            JSONObject o=new JSONObject().put("time",now).put("action",label);
            try(FileOutputStream stream=new FileOutputStream(file,file.length()<256*1024)) {
                stream.write((o.toString()+"\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch(Exception ignored) {}
    }
    static void failure(Context c,String label,Throwable e) {
        StringBuilder s=new StringBuilder(label).append(" ").append(e.getClass().getName());
        for(StackTraceElement x:e.getStackTrace())
            if(x.getClassName().startsWith("com.kawav.probe.") && x.getLineNumber()>0)
                s.append(" @ ").append(x.getFileName()).append("#").append(x.getLineNumber());
        record(c,s.toString());
    }
    static synchronized void saveScan(Context c,JSONObject data) throws IOException {
        AtomicFile a=new AtomicFile(new File(c.getFilesDir(),SCAN));
        FileOutputStream f=a.startWrite();
        try {f.write(data.toString().getBytes(StandardCharsets.UTF_8));a.finishWrite(f);}
        catch(IOException e){a.failWrite(f);throw e;}
    }
    static synchronized void clear(Context c) {
        new AtomicFile(new File(c.getFilesDir(),SCAN)).delete();
        new File(c.getFilesDir(),LOG).delete();
    }
    static synchronized String overview(Context c,File dir){
        String first="",last="",scan="—";
        try(BufferedReader br=new BufferedReader(new InputStreamReader(new FileInputStream(new File(c.getFilesDir(),LOG)),"UTF-8"))){
            for(String line;(line=br.readLine())!=null;){
                JSONObject row=new JSONObject(line);last=row.optString("time");
                if(first.isEmpty()||row.optString("action").startsWith("启动 "))first=last;
            }
        }catch(Exception ignored){}
        try{
            JSONObject data=new JSONObject(new String(new AtomicFile(new File(c.getFilesDir(),SCAN)).readFully(),"UTF-8"));
            scan=Timeline.format(data.getLong("timeMs"));
        }catch(Exception ignored){}
        android.util.DisplayMetrics dm=c.getResources().getDisplayMetrics();
        String device=android.os.Build.BRAND+" "+android.os.Build.MODEL+" · Android "+android.os.Build.VERSION.RELEASE+
            " · "+dm.widthPixels+"×"+dm.heightPixels+" · "+dm.densityDpi+" dpi";
        if(android.os.Build.VERSION.SDK_INT>=31)device+=" · "+android.os.Build.SOC_MODEL;
        android.app.ActivityManager.MemoryInfo memory=new android.app.ActivityManager.MemoryInfo();
        c.getSystemService(android.app.ActivityManager.class).getMemoryInfo(memory);
        device+=" · "+(memory.totalMem>>20)+" MiB";
        File report=new File(dir,"report.json");
        return "迪车录像 v"+BuildConfig.VERSION_NAME+"\n设备  "+device+"\n所有文件访问  "+StorageIndex.granted(c)+"\n"+VideoLayout.counts()+"\n最近操作  "+first+" → "+last+"\n最近扫描  "+scan+
            (report.exists()?"\n上次专项检测（历史）  "+Timeline.format(report.lastModified()):"")+"\n\n";
    }
    static synchronized void append(Context c,ZipOutputStream z) throws IOException {
        for(String name:new String[]{SCAN,LOG}) {
            File f=new File(c.getFilesDir(),name);
            if(!f.isFile()) continue;
            z.putNextEntry(new ZipEntry(name));
            try(InputStream in=new FileInputStream(f)) {Archive.copy(in,z,1024*1024);}
            z.closeEntry();
        }
    }
}
