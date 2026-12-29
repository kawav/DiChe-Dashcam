package com.kawav.probe;

import java.io.*;
import java.util.regex.*;
import org.json.*;

/** A public GitHub release. Links are built from the configured repository, never from release notes. */
final class ReleaseInfo {
    private static final Pattern VERSION=Pattern.compile("v?(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})");
    private static final Pattern REPO=Pattern.compile("https://github\\.com/([\\w-]+/[\\w.-]+)/?");
    final String version,notes,page,apk,digest;
    final long size;
    private String[] localized;
    String date="";
    int code;
    int minSdk;
    String notes(int language){return localized==null?notes:localized[language];}
    boolean compatible(){return minSdk<=android.os.Build.VERSION.SDK_INT;}
    private ReleaseInfo(String version,String notes,String page,String apk,long size,String digest){
        this.size=size;this.digest=digest;
        this.version=version;this.notes=notes;this.page=page;this.apk=apk;
    }
    static boolean newer(String tag,String current){
        Matcher a=VERSION.matcher(tag),b=VERSION.matcher(current);
        if(!a.matches()||!b.matches())return false;
        for(int i=1;i<=3;i++){
            int cmp=Integer.compare(Integer.parseInt(a.group(i)),Integer.parseInt(b.group(i)));
            if(cmp!=0)return cmp>0;
        }
        return false;
    }
    static String repo(){
        Matcher m=REPO.matcher(BuildConfig.MOBILE_REPO);
        return m.matches()?m.group(1):"";
    }
    static ReleaseInfo parse(JSONObject json) throws JSONException {
        String tag=json.getString("tag_name");
        if(!VERSION.matcher(tag).matches()||json.optBoolean("prerelease")||json.optBoolean("draft"))return null;
        String v=tag.startsWith("v")?tag.substring(1):tag;
        String base="https://github.com/"+repo()+"/releases/";
        String expected="DiChe-v"+v+(BuildConfig.DEBUG?"-debug.apk":"-release.apk");
        String apk=null,digest="";long size=0;
        JSONArray assets=json.optJSONArray("assets");
        if(assets!=null)for(int i=0;i<assets.length();i++){
            JSONObject asset=assets.optJSONObject(i);
            if(asset!=null&&expected.equals(asset.optString("name"))&&"uploaded".equals(asset.optString("state"))){
                size=asset.optLong("size");
                digest=asset.optString("digest");
                apk=base+"download/"+tag+"/"+expected;
                break;
            }
        }
        String notes=json.isNull("body")?"":json.optString("body").trim();
        ReleaseInfo info=new ReleaseInfo(v,notes,base+"tag/"+tag,apk,size,digest);
        String published=json.optString("published_at");
        if(published.length()>=10&&published.substring(0,10).matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))info.date=published.substring(0,10);
        return info;
    }
    // Restore only fixed-repository metadata. Session staging rechecks the file before use.
    static ReleaseInfo cached(String version,long size,String digest){
        if(!newer(version,BuildConfig.VERSION_NAME)||repo().isEmpty())return null;
        String base="https://github.com/"+repo()+"/releases/";
        String name="DiChe-v"+version+(BuildConfig.DEBUG?"-debug.apk":"-release.apk");
        ReleaseInfo info=new ReleaseInfo(version,"",base+"tag/v"+version,base+"download/v"+version+"/"+name,size,digest);
        return info.downloadable()?info:null;
    }
    boolean downloadable(){
        return compatible() && apk!=null && size>0 && size<=128L*1024*1024 && digest.matches("sha256:[a-f0-9]{64}");
    }
    static final class Limited extends IOException {
        final long reset;
        Limited(long reset){this.reset=reset;}
    }
    private static int number(JSONObject o,String key)throws JSONException{
        Object value=o.get(key);
        if(!(value instanceof Integer n)||n<=0)throw new JSONException(key);
        return n;
    }
    static ReleaseInfo manifest(JSONObject json)throws JSONException{
        String version=json.getString("versionName");
        if(number(json,"schemaVersion")!=1||!"stable".equals(json.getString("channel"))
                ||version.startsWith("v")||!VERSION.matcher(version).matches())throw new JSONException("release");
        String date=json.getString("releaseDate");
        java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.US);
        fmt.setLenient(false);
        if(!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")||fmt.parse(date,new java.text.ParsePosition(0))==null)
            throw new JSONException("date");
        JSONObject file=json.getJSONObject("apk");
        String name="DiChe-v"+version+"-release.apk";
        int size=number(file,"size"),code=number(json,"versionCode");
        String hash=file.getString("sha256");
        if(!name.equals(file.getString("fileName"))||!hash.matches("[a-f0-9]{64}")||size>128*1024*1024
                ||newer(version,BuildConfig.VERSION_NAME)&&code<=BuildConfig.VERSION_CODE)
            throw new JSONException("APK");
        JSONObject changes=json.getJSONObject("changelog");
        String[] languages={"zh-CN","zh-TW","en"},texts=new String[3];
        for(int i=0;i<languages.length;i++){
            JSONArray lines=changes.optJSONArray(languages[i]);
            if(lines==null&&i>0){texts[i]=texts[0];continue;}
            if(lines==null||lines.length()==0||lines.length()>100)throw new JSONException("changelog");
            StringBuilder text=new StringBuilder();
            for(int n=0;n<lines.length();n++){
                if(!(lines.get(n) instanceof String line)||line.trim().isEmpty())throw new JSONException("line");
                if(n>0)text.append("\n");
                text.append("• ").append(line.trim());
            }
            texts[i]=text.toString();
        }
        String base="https://github.com/"+repo()+"/releases/";
        ReleaseInfo info=new ReleaseInfo(version,texts[0],base+"tag/v"+version,
                BuildConfig.DEBUG?null:base+"download/v"+version+"/"+name,size,"sha256:"+hash);
        info.code=code;info.date=date;info.minSdk=number(json,"minSdk");info.localized=texts;
        return info;
    }
}
