package com.kawav.probe;

import android.app.*;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Local instrumentation only. This runner is excluded from the distributed APK. */
public final class SmokeTest extends Instrumentation {
    private String suite;
    private UpdateTest updates;
    boolean captureUpdates;
    @Override public void callActivityOnCreate(Activity activity,Bundle state){
        if(updates!=null&&activity instanceof HomeActivity home)home.releaseSource=updates.source;
        super.callActivityOnCreate(activity,state);
    }
    @Override public void onCreate(Bundle args) { super.onCreate(args); captureUpdates=args!=null&&"yes".equals(args.getString("capture")); suite=args==null?null:args.getString("suite"); start(); }
    @Override public void onStart() {
        Context ctx=getTargetContext();
        Bundle out=new Bundle();
        int code=Activity.RESULT_CANCELED;
        File dir=new File(ctx.getCacheDir(),"smoke");
        dir.mkdirs();
        try {
            if("audio".equals(suite)){
                out.putString("result",LayoutTest.audio(ctx));
                finish(Activity.RESULT_OK,out);return;
            }
            if("layouts".equals(suite)){
                out.putString("result",LayoutTest.run(ctx));
                finish(Activity.RESULT_OK,out);return;
            }
            if("access".equals(suite)){
                out.putString("result",AccessTest.run(ctx));
                finish(Activity.RESULT_OK,out);return;
            }
            if("smart".equals(suite)){
                out.putString("result",SmartLinkTest.run(ctx));
                finish(Activity.RESULT_OK,out);return;
            }
            if("batch".equals(suite)){
                out.putString("result",BatchTest.run(ctx));
                finish(Activity.RESULT_OK,out);return;
            }
            if("updates".equals(suite)){
                updates=new UpdateTest(this);
                out.putString("result",updates.run());
                finish(Activity.RESULT_OK,out);return;
            }
            if("link".equals(suite)) {
                out.putString("result",LinkTest.run(ctx));
                finish(Activity.RESULT_OK,out);return;
            }
            if("transfer".equals(suite)) {
                out.putString("result",TransferTest.run(ctx));
                finish(Activity.RESULT_OK,out);return;
            }
            List<Uri> inputs=new ArrayList<>();
            for(String n:new String[]{"five.mp4","evt.mp4"}) {
                File f=new File(dir,n);
                if(f.exists()) inputs.add(Uri.fromFile(f));
            }
            out.putString("result",new Diagnostics(ctx,dir,x->{}).run(inputs,"instrumentation"));
            String json=new String(new android.util.AtomicFile(new File(dir,"report.json")).readFully(),"UTF-8");
            JSONObject data=new JSONObject(json);
            if(!data.getBoolean("complete")) throw new IOException("Incomplete report");
            int expected=inputs.size()==2?3:2;
            JSONArray checks=data.getJSONArray("checks");
            int verified=0;
            for(int i=0;i<checks.length();i++) {
                JSONObject check=checks.getJSONObject(i);
                if("verified".equals(check.optString("stage"))) {
                    if(check.getInt("encoded")<100 || check.getInt("nonIncreasingPts")!=0)
                        throw new IOException("Frame or timestamp regression");
                    verified++;
                }
            }
            if(verified!=expected) throw new IOException("verified="+verified);
            File zip=Archive.pack(ctx,dir,false,false,Collections.emptyList());
            try(ZipFile z=new ZipFile(zip)) {
                if(z.getEntry("operations.jsonl")==null || z.getEntry("report.json")==null || z.getEntry("summary.txt")==null)
                    throw new IOException("Default privacy check");
                Enumeration<? extends java.util.zip.ZipEntry> entries=z.entries();
                while(entries.hasMoreElements()) if(!Arrays.asList("report.json","summary.txt","storage.json","operations.jsonl")
                        .contains(entries.nextElement().getName())) throw new IOException("Extra entry");
            }
            zip.delete();
            File big=File.createTempFile("oversize",".tmp",dir);
            try {
                try(RandomAccessFile bytes=new RandomAccessFile(big,"rw")) {bytes.setLength(181L*1024*1024);}
                File recovered=Archive.pack(ctx,dir,false,false,Arrays.asList(
                        Uri.fromFile(big),Uri.fromFile(new File(dir,"report.json")),Uri.fromFile(new File(dir,"missing"))));
                try(ZipFile z=new ZipFile(recovered)) {
                    if(Archive.skipped(recovered,3)!=1 || z.getEntry("attachments/file-1.bin").getSize()!=big.length() || recovered.length()<=180L*1024*1024 || z.getEntry("report.json")==null ||
                            z.getEntry("attachments/file-2.bin")==null)
                        throw new IOException("Large attachment recovery");
                }
                recovered.delete();
            } finally {big.delete();}
            code=Activity.RESULT_OK;
        } catch(Exception e) { out.putString("error",Diagnostics.error(e)); }
        finish(code,out);
    }
}
