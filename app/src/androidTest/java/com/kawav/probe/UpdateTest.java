package com.kawav.probe;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import org.json.*;

/** Simulated responses live in the instrumentation APK only. No requests or downloads. */
final class UpdateTest implements UpdateCheck.Transport {
    private final SmokeTest runner;
    private final Context ctx;
    private HomeActivity home;
    private final AtomicInteger calls=new AtomicInteger();
    private volatile String version="1.0.0";
    final UpdateCheck source;
    private final SharedPreferences metadata;
    UpdateTest(SmokeTest i){
        runner=i;ctx=i.getTargetContext();
        metadata=ctx.getSharedPreferences("testUpdateMetadata",0);
        metadata.edit().clear().commit();
        source=new UpdateCheck(ctx,metadata,this);
    }
    @Override public JSONObject fetch(boolean raw) throws Exception {
        if(raw)throw new IOException("offline");
        calls.incrementAndGet();
        if(version.equals("offline"))throw new IOException("offline");
        if(version.isEmpty())return null;
        return new JSONObject().put("tag_name","v"+version)
            .put("body","模拟更新 · 仅供界面测试\n\n• 优化多视角预览\n• 改进时间轴拖动体验")
            .put("assets",new JSONArray().put(new JSONObject().put("state","uploaded")
                .put("name","DiChe-v"+version+"-debug.apk").put("browser_download_url","https://example.invalid")));
    }
    private static void require(boolean b,String s) throws IOException {if(!b)throw new IOException(s);}
    private void waitFor(String step,BooleanSupplier condition) throws IOException {
        AtomicBoolean ok=new AtomicBoolean();
        for(int i=0;i<120;i++){
            runner.runOnMainSync(()->ok.set(condition.getAsBoolean()));
            if(ok.get())return;
            SystemClock.sleep(50);
        }
        throw new IOException("Timeout: "+step);
    }
    private static TextView find(View v,String text){
        if(!v.isShown())return null;
        if(v instanceof TextView t&&t.getText().toString().contains(text)
                &&!(t instanceof android.widget.Switch))return t;
        if(v instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){
            TextView hit=find(g.getChildAt(i),text);
            if(hit!=null)return hit;
        }
        return null;
    }
    private TextView find(String s){
        AlertDialog dialog=home.infoPanel.dialog;
        Window w=dialog!=null&&dialog.isShowing()?dialog.getWindow():home.getWindow();
        return find(w.getDecorView(),home.t(s));
    }
    private void click(String s)throws IOException{
        waitFor(s,()->{TextView v=find(s);return v!=null&&v.isEnabled()&&v.performClick();});
        runner.waitForIdleSync();
    }
    private void launch(boolean cached) throws Exception {
        int before=calls.get();
        home=(HomeActivity)runner.startActivitySync(new Intent(ctx,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitFor("startup",()->home.foreground&&!home.busy&&!home.infoPanel.checking());
        runner.waitForIdleSync();
        require(calls.get()==before+(cached?0:1),"repeated startup check");
    }
    private void finish() throws IOException{
        if(home==null)return;
        runner.runOnMainSync(home::finish);
        waitFor("destroy",home::isDestroyed);
        home=null;
    }
    private void capture(String name)throws IOException{
        if(!runner.captureUpdates)return;
        SystemClock.sleep(550);
        Bitmap screen=runner.getUiAutomation().takeScreenshot();
        try(FileOutputStream out=new FileOutputStream(new File(ctx.getCacheDir(),"update-"+name+".png"))){
            screen.compress(Bitmap.CompressFormat.PNG,100,out);
        }finally{screen.recycle();}
    }
    private void channels() throws Exception{
        JSONObject manifest=new JSONObject().put("schemaVersion",1).put("channel","stable")
                .put("versionName","1.0.0").put("releaseDate","2026-12-29").put("versionCode",100).put("minSdk",23)
                .put("apk",new JSONObject().put("fileName","DiChe-v1.0.0-release.apk").put("size",3)
                        .put("sha256","ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
                .put("changelog",new JSONObject().put("zh-CN",new JSONArray().put("简体"))
                    .put("zh-TW",new JSONArray().put("繁體")).put("en",new JSONArray().put("English")));
        JSONObject api=fetch(false);
        StringBuilder order=new StringBuilder();
        UpdateCheck probe=new UpdateCheck(ctx,metadata,raw->{
            order.append(raw?'R':'A');
            return raw?manifest:api;
        });
        long now=System.currentTimeMillis();
        ReleaseInfo info=probe.check(false,now).info;
        require(order.toString().equals("R")&&info.notes(1).contains("繁體")&&info.notes(2).contains("English")
                &&info.notes(0).contains("简体")&&info.apk==null,"Raw or debug isolation");
        require(probe.check(false,now+UpdateCheck.TTL-1).cached&&order.length()==1,"within TTL");
        require(!probe.check(false,now+UpdateCheck.TTL).cached&&order.length()==2,"expired");
        require(!probe.check(false,now).cached&&order.length()==3,"clock moved back");
        require(!probe.check(true,now).cached&&order.length()==4,"manual bypass");
        manifest.put("channel","beta");
        require(probe.check(true,now).info.notes.contains("模拟更新")&&order.toString().endsWith("RA"),"invalid manifest");
        manifest.put("channel","stable");
        manifest.getJSONObject("apk").put("fileName","bad.apk");
        require(probe.check(true,now).info.notes.contains("模拟更新"),"unexpected binary");
        UpdateCheck offline=new UpdateCheck(ctx,metadata,raw->{throw new java.net.SocketTimeoutException();});
        try{offline.check(true,now+1);throw new IOException("false success");}
        catch(java.net.SocketTimeoutException expected){}
        require(offline.saved().time==now&&offline.saved().info.notes.contains("模拟更新"),"failure retention");
        String key=metadata.getAll().keySet().iterator().next();
        metadata.edit().putString(key,"{broken").commit();
        require(probe.saved()==null,"cache corruption");
        UpdateCheck limited=new UpdateCheck(ctx,metadata,raw->{
            if(raw)throw new java.net.UnknownHostException();
            throw new ReleaseInfo.Limited(123);
        });
        try{limited.check(true,now);throw new IOException("limit not handled");}
        catch(ReleaseInfo.Limited expected){require(expected.reset==123,"reset");}
        metadata.edit().clear().commit();
    }
    String run() throws Exception{
        channels();
        require(ReleaseInfo.newer("v0.11.10","0.11.9")&&!ReleaseInfo.newer("v0.9.9","0.11.0")
            &&!ReleaseInfo.newer("1.0.0","1.0.0")&&!ReleaseInfo.newer("v2.0.0-rc1","0.11.0"),"semver");
        for(String key:new String[]{"draft","prerelease"})
            require(ReleaseInfo.parse(new JSONObject().put("tag_name","v1.0.0").put(key,true))==null,key);
        ReleaseInfo noApk=ReleaseInfo.parse(new JSONObject().put("tag_name","1.0.0").put("body",JSONObject.NULL));
        require(noApk.apk==null&&noApk.notes.isEmpty()&&noApk.page.endsWith("/tag/1.0.0"),"fallback");
        require(ReleaseInfo.parse(fetch(false)).apk.equals("https://github.com/"+ReleaseInfo.repo()+"/releases/download/v1.0.0/DiChe-v1.0.0-debug.apk"),"asset");
        require(UpdateApk.allowed(new java.net.URL("https://release-assets.githubusercontent.com/a"))&&
                !UpdateApk.allowed(new java.net.URL("http://github.com/a"))&&
                !UpdateApk.allowed(new java.net.URL("https://github.com.example.invalid/a")),"redirect policy");
        JSONObject asset=new JSONObject().put("state","uploaded").put("name","DiChe-v1.0.0-debug.apk")
                .put("size",3).put("digest","sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        JSONObject meta=new JSONObject().put("tag_name","v1.0.0").put("assets",new JSONArray().put(asset));
        UpdateApk test=new UpdateApk(ctx,ReleaseInfo.parse(meta));
        require(test.info.downloadable()&&!ReleaseInfo.parse(fetch(false)).downloadable(),"asset metadata");
        File sample=File.createTempFile("verify",".part",ctx.getCacheDir());
        try{
            try(FileOutputStream out=new FileOutputStream(sample)){out.write(new byte[]{97,98,99});}
            test.verifyDigest(sample);
            try(FileOutputStream out=new FileOutputStream(sample)){out.write(new byte[]{97,98,100});}
            try{test.verifyDigest(sample);throw new IOException("corruption accepted");}
            catch(UpdateApk.Invalid expected){require("文件校验失败".equals(expected.getMessage()),"digest");}
        }finally{sample.delete();}
        SharedPreferences prefs=ctx.getSharedPreferences("role",0);
        String saved=prefs.getString(AppInfoPanel.SKIP,null);
        boolean automatic=prefs.getBoolean("autoUpdateCheck",true);
        prefs.edit().remove(AppInfoPanel.SKIP).putBoolean("autoUpdateCheck",true).commit();
        try{
            launch(false);
            waitFor("banner",()->find("查看更新")!=null);
            capture("banner");
            click("查看更新");
            waitFor("notes",()->find("模拟更新")!=null);
            capture("details");
            IntentFilter filter=new IntentFilter(Intent.ACTION_VIEW);
            filter.addDataScheme("https");
            Instrumentation.ActivityMonitor monitor=runner.addMonitor(filter,null,true);
            try{
                click("打开发布页");
                require(monitor.getHits()==1,"missing digest must use release page");
            }finally{runner.removeMonitor(monitor);}
            click("跳过此版本");
            waitFor("skip",()->find("查看更新")==null&&"1.0.0".equals(prefs.getString(AppInfoPanel.SKIP,"")));
            finish();
            launch(true);click("设置");
            waitFor("persistent skip",()->find("已跳过")!=null&&find("查看更新")==null);
            click("检查更新");
            waitFor("manual override",()->find("模拟更新")!=null);
            click("跳过此版本");
            version="1.1.0";click("检查更新");
            waitFor("next version",()->find("1.1.0")!=null&&find("模拟更新")!=null);
            click("跳过此版本");
            version=BuildConfig.VERSION_NAME;click("检查更新");
            waitFor("current",()->find("已是最新版本")!=null);
            version="";click("检查更新");
            waitFor("empty",()->find("暂无正式版")!=null);
            version="offline";click("检查更新");
            waitFor("offline",()->find("无法检查更新，请联网后重试")!=null&&find("查看更新")==null);
            click("关于");click("MIT 许可证");
            waitFor("MIT",()->find("Copyright (c) 2026 kawav")!=null);
            click("返回");click("第三方许可");
            waitFor("Apache",()->find("Apache License")!=null);
            return "PASS updates: Raw, API fallback, TTL, manual refresh, failure retention, invalid cache, translations, startup, banner, notes, missing digest fallback, skip, manual, newer, current, no release, offline, licenses";
        } finally {
            prefs.edit().putString(AppInfoPanel.SKIP,saved).putBoolean("autoUpdateCheck",automatic).commit();
            finish();
        }
    }
}
