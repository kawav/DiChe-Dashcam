package com.kawav.probe;

import android.content.*;
import android.os.SystemClock;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Metadata only. URLs and APK trust never come from the cache. */
final class UpdateCheck {
    interface Transport { JSONObject fetch(boolean raw) throws Exception; }
    static final long TTL=6*60*60*1000L;
    private final Context context;
    private final SharedPreferences prefs;
    private final Transport transport;
    private final String key;
    static final class Result {
        final ReleaseInfo info;
        final long time;
        final boolean cached;
        Result(ReleaseInfo info,long time,boolean cached){this.info=info;this.time=time;this.cached=cached;}
        boolean fresh(long now){return time>0&&now>=time&&now-time<TTL;}
    }
    UpdateCheck(Context ctx,SharedPreferences prefs,Transport source){
        context=ctx.getApplicationContext();
        this.prefs=prefs;
        key="latest.v1."+ReleaseInfo.repo()+"."+BuildConfig.VERSION_CODE;
        transport=source!=null?source:this::request;
    }
    Result saved(){
        String text=prefs.getString(key,"");
        if(!text.isEmpty())try{
            JSONObject record=new JSONObject(text);
            ReleaseInfo info=decode(record.getBoolean("raw"),record.getJSONObject("reply"));
            return new Result(info,record.getLong("time"),true);
        }catch(JSONException|RuntimeException ex){
            prefs.edit().remove(key).apply();
            Events.record(context,"更新 缓存损坏");
        }
        return null;
    }
    private ReleaseInfo decode(boolean raw,JSONObject json)throws JSONException{
        if(raw)return ReleaseInfo.manifest(json);
        ReleaseInfo info=ReleaseInfo.parse(json);
        if(info==null)throw new JSONException("not stable");
        return info;
    }
    Result check(boolean manual,long now)throws Exception{
        Result previous=saved();
        if(!manual&&previous!=null&&previous.fresh(now)){
            Events.record(context,"更新 缓存命中 v"+previous.info.version);
            return previous;
        }
        for(boolean raw:new boolean[]{true,false}){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            String channel=raw?"Raw":"API";
            long start=SystemClock.elapsedRealtime();
            try{
                JSONObject reply=transport.fetch(raw);
                if(reply==null){
                    if(raw)throw new IOException("missing manifest");
                    prefs.edit().remove(key).apply();
                    return new Result(null,now,false);
                }
                ReleaseInfo info=decode(raw,reply);
                if(raw&&(ReleaseInfo.newer(BuildConfig.VERSION_NAME,info.version)
                        ||previous!=null&&ReleaseInfo.newer(previous.info.version,info.version)))
                    throw new JSONException("stale");
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                JSONObject record=new JSONObject().put("time",now).put("raw",raw)
                        .put("reply",raw?reply:compact(reply,info));
                // This preferences file is dedicated to the current repository/build.
                prefs.edit().clear().putString(key,record.toString()).apply();
                Events.record(context,"更新 "+channel+" v"+info.version+" "+(SystemClock.elapsedRealtime()-start)+"ms");
                return new Result(info,now,false);
            }catch(Exception e){
                Events.record(context,"更新 "+channel+" "+e.getClass().getSimpleName()+" "+(SystemClock.elapsedRealtime()-start)+"ms"+(raw?" 回退 API":""));
                if(!raw)throw e;
            }
        }
        throw new IOException();
    }
    // Avoid persisting the API response's account data and unrelated attachments.
    private static JSONObject compact(JSONObject json,ReleaseInfo info)throws JSONException{
        JSONObject data=new JSONObject().put("tag_name",json.getString("tag_name"))
                .put("body",info.notes).put("published_at",info.date);
        if(info.apk!=null)data.put("assets",new JSONArray().put(new JSONObject().put("state","uploaded")
                .put("name",info.apk.substring(info.apk.lastIndexOf('/')+1)).put("digest",info.digest).put("size",info.size)));
        return data;
    }
    private JSONObject request(boolean raw)throws Exception{
        String repo=ReleaseInfo.repo();
        if(repo.isEmpty())throw new IOException("repository");
        String url=raw?"https://raw.githubusercontent.com/"+repo+"/main/version.json":
                "https://api.github.com/repos/"+repo+"/releases/latest";
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        try{
            c.setConnectTimeout(raw?3500:6000);c.setReadTimeout(raw?4500:9000);
            c.setUseCaches(false);c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept",raw?"*/*":"application/vnd.github+json");
            c.setRequestProperty("User-Agent","DiChe-Dashcam");
            c.setRequestProperty("Cache-Control","no-cache");
            int status=c.getResponseCode();
            Events.record(context,"更新 "+(raw?"Raw":"API")+" HTTP "+status);
            if(!raw&&status==404)return null;
            if(status==429||status==403&&"0".equals(c.getHeaderField("X-RateLimit-Remaining"))){
                long reset=0;
                try{reset=Long.parseLong(c.getHeaderField("X-RateLimit-Reset"))*1000;}catch(NumberFormatException ignored){}
                throw new ReleaseInfo.Limited(reset);
            }
            if(status!=200)throw new IOException("HTTP "+status);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];
                for(int n;(n=in.read(buf))!=-1;){
                    if(out.size()+n>(raw?65536:1024*1024))throw new IOException("Response too large");
                    out.write(buf,0,n);
                }
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }finally{c.disconnect();}
    }
}
