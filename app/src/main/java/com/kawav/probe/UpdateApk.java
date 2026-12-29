package com.kawav.probe;

import android.app.PendingIntent;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import android.os.SystemClock;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** One user-requested transfer. Only the private, verified file can reach a package session. */
final class UpdateApk {
    interface Progress { void show(long bytes,long speed); }
    static final class Invalid extends IOException {
        Invalid(String reason){super(reason);}
    }
    private final Context ctx;
    private final File dir,part;
    final File apk;
    final ReleaseInfo info;
    volatile boolean cancelled;
    private volatile HttpsURLConnection connection;

    UpdateApk(Context context,ReleaseInfo info){
        ctx=context.getApplicationContext(); this.info=info;
        dir=new File(ctx.getCacheDir(),"updates");
        part=new File(dir,"update.apk.part");
        apk=new File(dir,"update.apk");
    }
    void cancel(){
        cancelled=true;
        HttpsURLConnection c=connection;
        if(c!=null)new Thread(c::disconnect,"cancel-apk").start();
    }
    private void check() throws InterruptedIOException {
        if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    static boolean allowed(URL url){
        String h=url.getHost();
        return "https".equals(url.getProtocol()) && url.getUserInfo()==null
                && (url.getPort()==-1||url.getPort()==443)
                && (h.equals("github.com")||h.endsWith(".githubusercontent.com"));
    }
    private void fetch(Progress progress) throws IOException {
        URL url=new URL(info.apk);
        for(int hop=0;hop<=5;hop++){
            check();
            if(!allowed(url))throw new Invalid("下载地址无效");
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
            connection=c;
            try{
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(10000);c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent","DiChe-Dashcam");
                c.setRequestProperty("Accept-Encoding","identity");
                c.setUseCaches(false);
                int status=c.getResponseCode();
                if(status==301||status==302||status==303||status==307||status==308){
                    String to=c.getHeaderField("Location");
                    if(to==null)throw new Invalid("下载地址无效");
                    url=new URL(url,to);
                    continue;
                }
                if(status!=200){
                    Events.record(ctx,"更新下载 HTTP "+status);
                    throw new IOException("HTTP "+status);
                }
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(part)){
                    byte[] buf=new byte[32768];
                    long count=0,start=SystemClock.elapsedRealtime(),last=0;
                    int milestone=25;
                    for(int n;(n=in.read(buf))!=-1;){
                        check();
                        count+=n;
                        if(count>info.size)throw new Invalid("文件大小不符");
                        out.write(buf,0,n);
                        long now=SystemClock.elapsedRealtime();
                        if(now-last>=120||count==info.size){
                            progress.show(count,count*1000/Math.max(1,now-start));last=now;
                        }
                        if(count*100>=info.size*milestone){
                            Events.record(ctx,"更新下载 "+milestone+"%");milestone+=25;
                        }
                    }
                    if(count!=info.size)throw new IOException("short download");
                }
                return;
            } finally {connection=null;c.disconnect();}
        }
        throw new Invalid("下载地址无效");
    }
    void obtain(Progress progress,Runnable verifying) throws Exception {
        if(!info.downloadable())throw new Invalid("无法校验安装包");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new Invalid("无法写入更新缓存");
        if(dir.getUsableSpace()<info.size*2)throw new Invalid("存储空间不足");
        apk.delete();
        try{
            for(int attempt=0;;attempt++){
                try {fetch(progress);break;}
                catch(Invalid bad){throw bad;}
                catch(IOException error){
                    check();
                    if(attempt>=2)throw error;
                    Events.record(ctx,"更新下载重试 "+(attempt+1));
                    Thread.sleep(750L*(attempt+1));
                    check();progress.show(0,0);
                }
            }
            check();verifying.run();
            verifyDigest(part);
            check();
            if(!part.renameTo(apk))throw new Invalid("无法写入更新缓存");
            verifyIdentity();
            check();
        }catch(Exception e){apk.delete();throw e;}
        finally {part.delete();}
    }
    void verifyDigest(File file) throws Exception {
        if(!info.downloadable()||file.length()!=info.size)throw new Invalid("文件大小不符");
        MessageDigest hash=MessageDigest.getInstance("SHA-256");
        try(FileInputStream in=new FileInputStream(file)){
            byte[] buf=new byte[32768];
            for(int n;(n=in.read(buf))!=-1;){check();hash.update(buf,0,n);}
        }
        StringBuilder hex=new StringBuilder("sha256:");
        for(byte b:hash.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
        if(!info.digest.contentEquals(hex))throw new Invalid("文件校验失败");
    }
    @SuppressWarnings("deprecation")
    private static Set<Signature> signers(PackageInfo pkg){
        Signature[] keys=Build.VERSION.SDK_INT>=28?
                (pkg.signingInfo==null?null:pkg.signingInfo.getApkContentsSigners()):pkg.signatures;
        return keys==null?Collections.emptySet():new HashSet<>(Arrays.asList(keys));
    }
    @SuppressWarnings("deprecation")
    void verifyIdentity() throws Invalid {
        PackageManager pm=ctx.getPackageManager();
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if(candidate==null||!ctx.getPackageName().equals(candidate.packageName))throw new Invalid("安装包不匹配");
        long code=Build.VERSION.SDK_INT>=28?candidate.getLongVersionCode():candidate.versionCode;
        if(!info.version.equals(candidate.versionName)||code<=BuildConfig.VERSION_CODE||(info.code>0&&info.code!=code)
                ||!ReleaseInfo.newer(info.version,BuildConfig.VERSION_NAME))throw new Invalid("版本不匹配");
        try{
            Set<Signature> ours=signers(pm.getPackageInfo(ctx.getPackageName(),flags));
            if(ours.isEmpty()||!ours.equals(signers(candidate)))throw new Invalid("签名不匹配");
        }catch(PackageManager.NameNotFoundException e){throw new Invalid("签名不匹配");}
        Events.record(ctx,"更新校验通过 SHA-256 包名 版本 签名 v"+info.version);
    }
    // Stage off the UI thread. Hand off only after checking the foreground and work state again.
    int stage() throws Exception {
        verifyDigest(apk);verifyIdentity();
        PackageInstaller pi=ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        params.setSize(info.size);
        int id=pi.createSession(params);
        try(PackageInstaller.Session session=pi.openSession(id);
            InputStream in=new FileInputStream(apk);OutputStream out=session.openWrite("base.apk",0,info.size)){
            byte[] buf=new byte[32768];
            for(int n;(n=in.read(buf))!=-1;){check();out.write(buf,0,n);}
            session.fsync(out);
            return id;
        } catch(Exception e){abandon(id);throw e;}
    }
    void abandon(int id){
        try{ctx.getPackageManager().getPackageInstaller().abandonSession(id);}
        catch(RuntimeException ignored){}
    }
    void commit(int id) throws IOException {
        Intent callback=new Intent(ctx,InstallResult.class).setAction(ctx.getPackageName()+".INSTALL_RESULT");
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
        PendingIntent result=PendingIntent.getBroadcast(ctx,id,callback,flags);
        try(PackageInstaller.Session session=ctx.getPackageManager().getPackageInstaller().openSession(id)){
            session.commit(result.getIntentSender());
        }
    }
}
