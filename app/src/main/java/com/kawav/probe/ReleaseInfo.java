package com.kawav.probe;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** A public GitHub release. Links are built from the configured repository, never from release notes. */
final class ReleaseInfo {
    interface Source { ReleaseInfo latest() throws Exception; }
    private static final Pattern VERSION=Pattern.compile("v?(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})");
    private static final Pattern REPO=Pattern.compile("https://github\\.com/([\\w-]+/[\\w.-]+)/?");
    final String version,notes,page,apk;
    private ReleaseInfo(String version,String notes,String page,String apk){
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
        String apk=null;
        JSONArray assets=json.optJSONArray("assets");
        if(assets!=null)for(int i=0;i<assets.length();i++){
            JSONObject asset=assets.optJSONObject(i);
            if(asset!=null&&expected.equals(asset.optString("name"))&&"uploaded".equals(asset.optString("state"))){
                apk=base+"download/"+tag+"/"+expected;
                break;
            }
        }
        String notes=json.isNull("body")?"":json.optString("body").trim();
        return new ReleaseInfo(v,notes,base+"tag/"+tag,apk);
    }
    static ReleaseInfo latest() throws Exception {
        String repository=repo();
        if(repository.isEmpty())throw new IOException("No GitHub repository");
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.github.com/repos/"+repository+"/releases/latest").openConnection();
        try {
            c.setConnectTimeout(6000);c.setReadTimeout(9000);
            c.setUseCaches(false);c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept","application/vnd.github+json");
            c.setRequestProperty("User-Agent","DiChe-Dashcam");
            int status=c.getResponseCode();
            if(status==404)return null;
            if(status!=200)throw new IOException("HTTP "+status);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];
                for(int n;(n=in.read(buf))!=-1;){
                    if(out.size()+n>1024*1024)throw new IOException("Response too large");
                    out.write(buf,0,n);
                }
                return parse(new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8)));
            }
        } finally { c.disconnect(); }
    }
}
