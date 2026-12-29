package com.kawav.probe;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ServerSocketFactory;

final class WebShare extends LocalServer {
    volatile long viewed,playing;
    private final Map<java.util.concurrent.atomic.AtomicLong,Long> sending=new java.util.concurrent.ConcurrentHashMap<>();
    boolean visible(){return transferring()||ConnectionMonitor.recent(viewed,16000);}
    String activity(){
        for(Map.Entry<java.util.concurrent.atomic.AtomicLong,Long> e:sending.entrySet())
            return "  "+(100*e.getKey().get()/Math.max(1,e.getValue()))+"%";
        return "";
    }
    final List<Movies.Entry> files;
    final String path,url;
    WebShare(Context ctx,InetAddress addr,List<Movies.Entry> items) throws Exception {
        super(ctx,addr,ServerSocketFactory.getDefault());
        files=new ArrayList<>(items);
        path="/"+token+"/";
        url="http://"+host+path;
        start();
    }
    static long[] range(String value,long bytes) {
        if(value==null) return new long[]{0,bytes-1};
        Matcher m=Pattern.compile("bytes=(\\d*)-(\\d*)").matcher(value);
        if(!m.matches()) return null;
        try {
            long start=m.group(1).isEmpty()?Math.max(0,bytes-Long.parseLong(m.group(2))):Long.parseLong(m.group(1));
            long end=m.group(2).isEmpty() || m.group(1).isEmpty()?bytes-1:Math.min(bytes-1,Long.parseLong(m.group(2)));
            return start<=end?new long[]{start,end}:null;
        } catch(NumberFormatException e){return null;}
    }
    private static void headers(OutputStream out,String status,String extra,long length) throws IOException {
        out.write(("HTTP/1.1 "+status+"\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n"+
                "X-Content-Type-Options: nosniff\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; media-src 'self'; script-src 'self'; connect-src 'self'; frame-ancestors 'none'\r\n"+
                extra+"Content-Length: "+length+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
    }
    static String repo(){return BuildConfig.MOBILE_REPO.isEmpty()?"https://github.com/kawav?tab=repositories":BuildConfig.MOBILE_REPO;}
    static String repoLabel(){return BuildConfig.MOBILE_REPO.isEmpty()?"作者的公开仓库":"项目仓库";}
    String apkUrl(){return url+"DiChe.apk";}
    private String t(String s){return UiText.get(ctx.getSharedPreferences("role",0).getInt("language",0),s);}
    private static String esc(String s){return android.text.TextUtils.htmlEncode(s);}
    private static String size(Movies.Entry e){return String.format(Locale.US,"%.1f MiB",e.bytes/1048576.0);}
    private byte[] page(int index) {
        StringBuilder b=new StringBuilder("""
            <!doctype html><html><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">
            <style>
            :root{color-scheme:light dark;--bg:#f2f7f7;--card:white;--fg:#122f33;--dim:#516970;--accent:#006c62}
            @media(prefers-color-scheme:dark){:root{--bg:#101d22;--card:#1e3037;--fg:#eef7fa;--dim:#b5cad2;--accent:#78e2cf}}
            body{background:var(--bg);color:var(--fg);font:16px/1.45 system-ui;max-width:42em;margin:auto;padding:20px}
            h1{font-size:22px;display:flex;justify-content:space-between}strong,a{color:var(--accent)}
            p,small{color:var(--dim)}a{display:block;text-decoration:none;overflow-wrap:anywhere;padding:15px 16px;background:var(--card);border-radius:16px;margin:10px 0}
            video{width:100%;max-height:55vh;aspect-ratio:16/9;background:#081314;border-radius:18px}
            .save{text-align:center;background:var(--accent);color:var(--bg);font-weight:bold}
            footer{margin-top:32px;border-top:1px solid var(--dim);padding:18px 0}b{overflow-wrap:anywhere}
            </style><script defer src="./live.js"></script>
            """);
        b.append("<title>").append(t("迪车录像")).append("</title><h1>").append(t("迪车录像")).append("<strong>").
            append(index+1).append(" / ").append(files.size()).append("</strong></h1>");
        Movies.Entry e=files.get(index);
        b.append("<video controls playsinline preload=metadata src='./play/").append(e.id).append("'></video><p><b>")
            .append(esc(e.name)).append("</b></p><a class=save download href='./").append(e.id).append("?d=")
            .append(UUID.randomUUID()).append("'>↓　").append(t("下载当前视频")).append("　").append(size(e)).append("</a><small>")
            .append(t("若浏览器无法播放，请下载查看。iPhone 可在「文件」中打开。")).append("</small>");
        if(files.size()>1)b.append("<h3>").append(t("切换视频")).append("</h3>");
        for(int i=0;i<files.size();i++)if(i!=index){
            Movies.Entry other=files.get(i);
            b.append("<a href='?v=").append(i).append("'>▶　").append(esc(other.name)).append("　<small>").append(size(other)).append("</small></a>");
        }
        return b.append("<footer><strong>").append(t("迪车录像")).append("　v").append(BuildConfig.VERSION_NAME).append("</strong><p>")
            .append(t("行车录像多视角剪裁，支持手机遥控与扫码保存。")).append("</p><a href='./DiChe.apk'>↓　")
            .append(t("下载 Android 应用")).append("</a><a rel=noreferrer href='").append(esc(repo())).append("'>↗　")
            .append(t(repoLabel())).append("<br><small>").append(esc(repo())).append("</small></a><small>")
            .append(t("长按复制链接，联网后打开。")).append("</small></footer></html>").toString().getBytes(StandardCharsets.UTF_8);
    }
    // Merge only completed attachment ranges for a single download link and peer.
    private final Map<String,TreeMap<Long,Long>> parts=new LinkedHashMap<>();
    private synchronized void delivered(Movies.Entry e,String key,long[] range){
        TreeMap<Long,Long> map=parts.get(key);
        if(map==null){
            if(parts.size()>=128)parts.remove(parts.keySet().iterator().next());
            map=new TreeMap<>();parts.put(key,map);
        }
        long start=range[0],end=range[1];
        Map.Entry<Long,Long> prev=map.floorEntry(start);
        if(prev!=null&&prev.getValue()+1>=start)start=prev.getKey();
        Map.Entry<Long,Long> next;
        while((next=map.ceilingEntry(start))!=null&&next.getKey()<=end+1){
            end=Math.max(end,next.getValue());map.remove(next.getKey());
        }
        if(start==0&&end==e.bytes-1){
            parts.remove(key);Movies.mark(ctx,e,false);
        }else if(map.size()<512)map.put(start,end);
    }
    @Override void serve(Socket s) throws Exception {
        s.setSoTimeout(4000);
        try {respond(s);}
        catch(SocketTimeoutException timeout){Events.record(ctx,"网页等待请求头超时");}
        catch(SocketException closed){Events.record(ctx,"网页对端关闭");}
    }
    private void respond(Socket s)throws Exception{
        InputStream in=new BufferedInputStream(s.getInputStream());
        OutputStream out=s.getOutputStream();
        StringBuilder head=new StringBuilder();
        for(int i=0;i<16384;i++) {
            int c=in.read(); if(c==-1) return;
            head.append((char)c);
            int n=head.length();
            if(c==10 && n>=4 && head.substring(n-4).equals("\r\n\r\n")) break;
        }
        if(!head.toString().endsWith("\r\n\r\n")) return;
        String[] lines=head.toString().split("\r\n");
        String[] req=lines[0].split(" ");
        if(req.length!=3 || !("HEAD".equals(req[0]) || "GET".equals(req[0]))) {
            headers(out,"405 Method Not Allowed","Allow: GET, HEAD\r\n",0);return;
        }
        boolean body=req[0].equals("GET");
        String r=null;
        for(String line:lines) if(line.regionMatches(true,0,"Range:",0,6)) r=line.substring(6).trim();
        if(req[1].startsWith(path)){
            String target=req[1].substring(path.length());
            if(!files.isEmpty()&&target.equals("live.js")){
                byte[] js=("const v=document.querySelector('video');function beat(){if(!document.hidden)"+
                    "fetch(v.paused?'./active':'./playing',{cache:'no-store'}).catch(()=>{});}"+
                    "v.onplaying=v.onpause=beat;document.addEventListener('visibilitychange',beat);setInterval(beat,5000);beat();").getBytes(StandardCharsets.US_ASCII);
                headers(out,"200 OK","Content-Type: application/javascript\r\n",js.length);
                if(body)out.write(js);
                return;
            }
            if(!files.isEmpty()&&(target.equals("active")||target.equals("playing"))){
                if(body){
                    viewed=android.os.SystemClock.elapsedRealtime();
                    playing=target.equals("playing")?viewed:0;
                }
                headers(out,"204 No Content","",0);return;
            }
            if(!files.isEmpty()&&(target.isEmpty()||target.matches("\\?v=[0-9]{1,8}"))){
                int idx=target.isEmpty()?0:Integer.parseInt(target.substring(3));
                if(idx<files.size()){
                    byte[] data=page(idx);
                    headers(out,"200 OK","Content-Type: text/html; charset=utf-8\r\n",data.length);
                    if(body){out.write(data);connected();viewed=android.os.SystemClock.elapsedRealtime();}
                    return;
                }
            }
            if(target.equals("DiChe.apk")&&ctx.getApplicationInfo().splitSourceDirs==null){
                File apk=new File(ctx.getApplicationInfo().sourceDir);
                try(FileInputStream src=new FileInputStream(apk)){
                    file(out,src,apk.length(),r,body,"application/vnd.android.package-archive","DiChe-v"+BuildConfig.VERSION_NAME+".apk",false);
                    if(body)connected();
                }
                return;
            }
            for(Movies.Entry e:files){
                boolean play=target.equals("play/"+e.id);
                if(!play&&!target.equals(e.id)&&!target.matches(Pattern.quote(e.id)+"\\?d=[a-f0-9-]{36}"))continue;
                Events.record(ctx,"网页 "+req[0]+" "+(play?"预览":"下载")+" id="+e.id+" range="+(r!=null));
                try(FileInputStream src=e.open(ctx)){
                    if(src.getChannel().size()!=e.bytes){headers(out,"410 Gone","",0);return;}
                    long[] sent=file(out,src,e.bytes,r,body,"video/mp4",e.name,play);
                    if(!play&&sent!=null&&live())delivered(e,s.getInetAddress().getHostAddress()+"/"+target,sent);
                }catch(FileNotFoundException missing){headers(out,"410 Gone","",0);}
                return;
            }
        }
        headers(out,"404 Not Found","",0);
    }
    private long[] file(OutputStream out,FileInputStream src,long bytes,String r,boolean body,String type,String name,boolean inline)throws IOException{
        long[] range=range(r,bytes);
        if(range==null){headers(out,"416 Range Not Satisfiable","Content-Range: bytes */"+bytes+"\r\n",0);return null;}
        long length=range[1]-range[0]+1;
        String extra="Content-Type: "+type+"\r\nAccept-Ranges: bytes\r\nContent-Disposition: "+(inline?"inline":"attachment")
            +"; filename=\""+name.replaceAll("[^A-Za-z0-9_.-]","_")+"\"\r\n";
        if(r!=null)extra+="Content-Range: bytes "+range[0]+"-"+range[1]+"/"+bytes+"\r\n";
        src.getChannel().position(range[0]);
        headers(out,r==null?"200 OK":"206 Partial Content",extra,length);
        if(!body)return null;
        java.util.concurrent.atomic.AtomicLong progress=new java.util.concurrent.atomic.AtomicLong();
        if(!inline)sending.put(progress,length);
        try{send(src,out,length,progress);}
        finally{sending.remove(progress);viewed=android.os.SystemClock.elapsedRealtime();}
        return range;
    }
}
