package com.kawav.probe;

import android.content.*;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.concurrent.*;

/** UI-thread state machine. No automatic installs on cold start or after the user cancels. */
final class UpdateFlow {
    enum State { IDLE, DOWNLOAD, VERIFY, READY, STAGING, FAILED, SAVING }
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final String CACHED="verifiedUpdate";
    private final HomeActivity a;
    private final SharedPreferences prefs;
    private final AppInfoPanel panel;
    private UpdateApk task;
    private int session=-1;
    private boolean permissionTrip,closed;
    State state=State.IDLE;
    String reason="";
    long bytes,speed;

    UpdateFlow(HomeActivity a,SharedPreferences prefs,AppInfoPanel panel){
        this.a=a;this.prefs=prefs;this.panel=panel;
        String cached=prefs.getString(CACHED,"");
        File dir=new File(a.getCacheDir(),"updates");
        boolean remove=!ReleaseInfo.newer(cached,BuildConfig.VERSION_NAME);
        if(remove&&!cached.isEmpty()){
            Events.record(a,"升级完成 v"+BuildConfig.VERSION_NAME);
            prefs.edit().remove(CACHED).remove("verifiedCode").remove("verifiedDigest").remove("verifiedSize").apply();
        }
        io.execute(()->{
            new File(dir,"update.apk.part").delete();
            if(remove&&new File(dir,"update.apk").delete())Events.record(a,"已清理更新缓存");
        });
    }
    ReleaseInfo restored(){
        ReleaseInfo info=ReleaseInfo.cached(prefs.getString(CACHED,""),prefs.getLong("verifiedSize",0),prefs.getString("verifiedDigest",""));
        if(info!=null)info.code=prefs.getInt("verifiedCode",0);
        available(info);
        return state==State.READY?info:null;
    }
    void available(ReleaseInfo info){
        if(active())return;
        task=null;state=State.IDLE;reason="";
        if(info!=null&&info.downloadable()&&info.version.equals(prefs.getString(CACHED,""))
                &&info.digest.equals(prefs.getString("verifiedDigest",""))){
            UpdateApk saved=new UpdateApk(a,info);
            if(saved.apk.isFile()&&saved.apk.length()==info.size){task=saved;state=State.READY;}
        }
    }
    boolean active(){
        return state==State.DOWNLOAD||state==State.VERIFY||state==State.STAGING||state==State.SAVING;
    }
    private void change(State next,String msg){
        state=next;reason=msg;
        if(!closed)panel.changed();
    }
    private void post(UpdateApk job,Runnable action){
        a.runOnUiThread(()->{if(!closed&&task==job&&!a.isDestroyed())action.run();});
    }
    void download(ReleaseInfo info){
        if(closed||active()||!info.downloadable())return;
        prefs.edit().remove(CACHED).remove(AppInfoPanel.SKIP).apply();
        UpdateApk job=new UpdateApk(a,info);task=job;
        Events.record(a,"开始下载更新 v"+info.version);
        bytes=speed=0;change(State.DOWNLOAD,"");
        io.execute(()->{
            try{
                job.obtain((n,s)->post(job,()->{bytes=n;speed=s;panel.progress();}),
                        ()->post(job,()->change(State.VERIFY,"")));
                post(job,()->{
                    prefs.edit().putString(CACHED,info.version).putInt("verifiedCode",info.code).putString("verifiedDigest",info.digest).putLong("verifiedSize",info.size).apply();
                    change(State.READY,"");
                    if(canLaunch())install();
                });
            }catch(Exception ex){
                if(job.cancelled)return;
                Events.failure(a,"下载更新",ex);
                post(job,()->failure(ex));
            }
        });
    }
    private void failure(Exception ex){
        String reason=ex instanceof UpdateApk.Invalid?ex.getMessage():"下载失败，请检查网络";
        Events.record(a,"更新失败 "+reason);
        change(State.FAILED,reason);
    }
    void cancel(){
        if(state!=State.DOWNLOAD&&state!=State.VERIFY)return;
        UpdateApk job=task;
        job.cancel();task=null;
        io.execute(()->job.apk.delete());
        Events.record(a,"取消下载更新");
        change(State.IDLE,"");
    }
    private boolean canLaunch(){
        return !closed&&a.foreground&&!a.isFinishing()&&!a.updateBlocked()&&panel.canLaunch();
    }
    private boolean permitted(){
        return Build.VERSION.SDK_INT<26||a.getPackageManager().canRequestPackageInstalls();
    }
    void install(){
        if(state!=State.READY||permissionTrip||!canLaunch())return;
        try{
            if(!permitted()){
                Intent settings=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+a.getPackageName()));
                Events.record(a,"请求安装权限");
                a.startActivity(settings);
                permissionTrip=true;
                return;
            }
        }catch(RuntimeException ex){change(State.READY,"无法打开安装权限设置");return;}
        change(State.STAGING,"");
        UpdateApk job=task;
        io.execute(()->{
            try{
                int id=job.stage();
                a.runOnUiThread(()->{
                    if(!canLaunch()||job!=task){
                        job.abandon(id);
                        if(!closed)change(State.READY,"");
                        return;
                    }
                    session=id;InstallResult.owner=new WeakReference<>(this);
                    try{
                        job.commit(id);
                        Events.record(a,"已提交系统安装器");
                    }catch(Exception ex){
                        job.abandon(id);session=-1;
                        Events.failure(a,"安装请求",ex);
                        change(State.READY,"无法启动系统安装器");
                    }
                });
            }catch(Exception ex){
                Events.failure(a,"准备安装",ex);
                if(ex instanceof UpdateApk.Invalid){
                    job.apk.delete();prefs.edit().remove(CACHED).apply();
                    post(job,()->failure(ex));
                }else post(job,()->change(State.READY,"无法启动系统安装器"));
            }
        });
    }
    boolean returningFromSettings(){return permissionTrip;}
    void resume(){
        if(!permissionTrip)return;
        permissionTrip=false;
        try{
            if(permitted()){
                Events.record(a,"已允许安装应用");
                if(canLaunch())install();
                else change(State.READY,"");
            }else change(State.READY,"请允许安装应用后重试");
        }catch(RuntimeException e){change(State.READY,"无法打开安装权限设置");}
    }
    void result(int id,int status,Intent confirmation){
        if(closed||id!=session||session<0)return;
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            if(confirmation!=null&&canLaunch()){
                try{
                    panel.dismissForInstaller();
                    a.startActivity(confirmation);
                    Events.record(a,"已打开安装确认");
                    return;
                }catch(RuntimeException ex){Events.failure(a,"打开安装确认",ex);}
            }
            task.abandon(id);session=-1;
            change(State.READY,"无法启动系统安装器");
            return;
        }
        session=-1;
        if(status==PackageInstaller.STATUS_SUCCESS){change(State.IDLE,"");return;}
        change(State.READY,switch(status){
            case PackageInstaller.STATUS_FAILURE_ABORTED -> "已取消安装";
            case PackageInstaller.STATUS_FAILURE_STORAGE -> "存储空间不足";
            case PackageInstaller.STATUS_FAILURE_BLOCKED -> "系统限制安装";
            default -> "安装失败";
        });
    }
    void save(Uri uri){
        if(state!=State.READY||uri==null||!"content".equals(uri.getScheme()))return;
        UpdateApk job=task;
        change(State.SAVING,"");
        io.execute(()->{
            try{
                job.verifyDigest(job.apk);job.verifyIdentity();
                try(InputStream in=new FileInputStream(job.apk);OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException();
                    byte[] buf=new byte[32768];
                    for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);
                }
                post(job,()->change(State.READY,"已保存到本机"));
            }catch(Exception ex){post(job,()->change(State.READY,"保存失败"));}
        });
    }
    void close(){
        closed=true;
        if(task!=null&&active())task.cancel();
        if(InstallResult.owner.get()==this)InstallResult.owner.clear();
    }
}
