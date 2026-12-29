package com.kawav.probe;

import android.content.Context;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

final class RemoteServer extends LocalServer {
    interface Approval {void request(String code);}
    final String qr;
    final String run=UUID.randomUUID().toString().substring(0,8);
    final SplitJob job;
    private final List<StorageIndex.Item> library;
    private final Approval prompt;
    private String applicant;
    private boolean allowed;
    private boolean denied;
    private String owned="";
    private final Map<String,Movies.Entry> delivered=new HashMap<>();
    synchronized boolean protects(String id){
        try {if(!owned.isEmpty()&&owned.equals(job.status().getString("job")))
            for(Movies.Entry e:job.results())if(e.id.equals(id))return true;
        }catch(Exception e){return true;}
        return false;
    }
    private final Set<String> submitted=new HashSet<>();
    RemoteServer(Context c,InetAddress addr,List<StorageIndex.Item> items,SplitJob jobs,Approval approval) throws Exception {
        this(c,addr,items,jobs,approval,new Pairing.Identity());
    }
    private RemoteServer(Context c,InetAddress addr,List<StorageIndex.Item> items,SplitJob jobs,Approval approval,Pairing.Identity identity) throws Exception {
        super(c,addr,identity.factory);
        library=new ArrayList<>(items);job=jobs;prompt=approval;
        qr="byd1|"+host+"|"+token+"|"+identity.pin+"|"+run;
        Events.record(ctx,"车机配对 "+run+" count="+library.size());
        start();
    }
    synchronized void approve(boolean accept) {
        if(applicant==null || !live() || denied) return;
        allowed=accept; denied=!accept;
        if(accept)connected();
        Events.record(ctx,"配对确认 "+run+" accepted="+allowed);
    }
    synchronized boolean paired(){return allowed;}
    private synchronized String authorize(JSONObject request) throws Exception {
        String id=request.getString("client");
        if(!live() || !token.equals(request.getString("token")) || !id.matches("[a-f0-9-]{36}")) return "denied";
        if(applicant==null && "pair".equals(request.optString("op"))) {
            applicant=id;prompt.request(id.substring(0,6));
        }
        if(!id.equals(applicant) || denied) return "denied";
        return allowed?"ready":"waiting";
    }
    private Uri item(JSONObject request) throws Exception {
        StorageIndex.Item clip=library.get(request.getInt("item"));
        ClipInfo.verify(ctx,clip);
        return clip.uri;
    }
    private synchronized JSONObject submit(JSONObject request) throws Exception {
        String id=request.getString("job");
        if(!submitted.contains(id)) {
            if(!live() || id.equals(job.status().getString("job"))) throw new IOException();
            job.submit(id,item(request),request.getInt("width"),request.getInt("mask"),request.getLong("from"),request.getLong("to"),
                    request.optBoolean("wide"),request.optBoolean("status"));
            owned=id;submitted.add(id);
        }
        return status();
    }
    private synchronized JSONObject status() throws Exception {
        JSONObject s=job.status();
        if(owned.isEmpty() || !owned.equals(s.getString("job"))) return new JSONObject().put("running",false).put("message","尚无远程任务").put("outputs",new JSONArray());
        return s;
    }
    // Send only downscaled preview frames. The client never obtains a raw-file endpoint.
    private void stream(Uri uri,long start,long end,int rate,DataOutputStream out)throws Exception{
        PreviewStream preview=new PreviewStream(this,out);
        try{preview.run(uri,start,end,rate);return;}
        catch(Exception e){
            if(preview.sent>0||!live()||Thread.currentThread().isInterrupted())throw e;
            Events.failure(ctx,"连续预览降级",e);
        }
        android.media.MediaMetadataRetriever reader=new android.media.MediaMetadataRetriever();
        try{
            reader.setDataSource(ctx,uri);
            long clock=android.os.SystemClock.elapsedRealtime();
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            int count=0;
            while(live()){
                long ms=start+PlaybackRate.media(android.os.SystemClock.elapsedRealtime()-clock,rate);
                if(ms>=end)break;
                android.graphics.Bitmap frame;
                if(android.os.Build.VERSION.SDK_INT>=27)
                    frame=reader.getScaledFrameAtTime(ms*1000,android.media.MediaMetadataRetriever.OPTION_CLOSEST,960,540);
                else{
                    android.graphics.Bitmap raw=reader.getFrameAtTime(ms*1000,android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                    if(raw==null)throw new IOException();
                    frame=android.graphics.Bitmap.createScaledBitmap(raw,960,960*raw.getHeight()/raw.getWidth(),true);
                    if(frame!=raw)raw.recycle();
                }
                if(frame==null)throw new IOException();
                buffer.reset();frame.compress(android.graphics.Bitmap.CompressFormat.JPEG,78,buffer);frame.recycle();
                out.writeInt(buffer.size());out.writeLong(ms);buffer.writeTo(out);out.flush();count++;
                long delay=PlaybackRate.wall(ms-start,rate)+125-(android.os.SystemClock.elapsedRealtime()-clock);
                if(delay>0)Thread.sleep(delay);
            }
            out.writeInt(0);out.flush();
            Events.record(ctx,"预览流 frames="+count);
        }finally{reader.release();}
    }
    @Override void serve(Socket peer) throws Exception {
        JSONObject r=Pairing.read(peer.getInputStream(),4096);
        OutputStream out=peer.getOutputStream();
        String action=r.getString("op");
        String state=authorize(r);
        JSONObject answer=new JSONObject();
        if("pair".equals(action)) {
            Pairing.write(out,answer.put("state",state));return;
        }
        if(!"ready".equals(state)) {Pairing.write(out,answer.put("error","未授权"));return;}
        try {
            switch(action) {
                case "list":
                    answer=Timeline.page(library,r);
                    break;
                case "details":
                    answer=ClipInfo.inspect(ctx,item(r));
                    break;
                case "stream":
                    Uri source=item(r);
                    long start=r.getLong("position"),end=r.getLong("end");
                    if(start<0||end<=start||end>SplitJob.inspect(ctx,source).getLong("ms"))throw new IOException();
                    int rate=r.optInt("rate",PlaybackRate.NORMAL);
                    if(rate<PlaybackRate.MIN||rate>PlaybackRate.MAX)throw new IOException();
                    Pairing.write(out,answer.put("stream",true).put("rate",rate));
                    transfers.incrementAndGet();
                    try{stream(source,start,end,rate,new DataOutputStream(out));}
                    catch(IOException disconnected){Events.record(ctx,"预览流结束");}
                    finally{transfers.decrementAndGet();}
                    return;
                case "preview":
                    Uri src=item(r);
                    answer=ClipInfo.inspect(ctx,src).put("free",ctx.getCacheDir().getUsableSpace());
                    long ms=r.optLong("position",0);
                    if(ms<0 || ms>=answer.getLong("ms")) throw new IOException();
                    answer.put("jpeg",Base64.encodeToString(SplitJob.preview(ctx,src,ms),Base64.NO_WRAP));
                    break;
                case "submit":answer=submit(r);break;
                case "status":answer=status();break;
                case "cancel":
                    synchronized(this){if(!owned.isEmpty() && owned.equals(r.getString("job"))) job.cancel(owned);}
                    answer=status();break;
                case "receipt":
                    Movies.Entry saved;
                    synchronized(this){saved=delivered.get(r.getString("id"));}
                    if(saved==null||!saved.sha.equals(r.getString("sha")))throw new IOException();
                    Movies.mark(ctx,saved,true);
                    answer.put("received",true);
                    break;
                case "download":
                    Movies.Entry selected=null;
                    synchronized(this) {
                        synchronized(job) {
                            if(!owned.isEmpty() && owned.equals(job.status().getString("job"))) {
                                for(Movies.Entry e:job.results()) if(e.id.equals(r.getString("id"))) selected=e;
                            }
                        }
                    }
                    if(selected==null) throw new IOException();
                    try(FileInputStream in=selected.open(ctx)) {
                        Pairing.write(out,selected.describe().put("receipt",true));
                        send(in,out,selected.bytes);
                        synchronized(this){delivered.put(selected.id,selected);}
                    }
                    return;
                default: throw new IOException();
            }
        } catch(Exception e) {
            Events.failure(ctx,"远程请求失败 "+run,e);
            answer=new JSONObject().put("error","车机无法处理请求，请检查录像或任务状态");
        }
        if(!action.equals("status")) Events.record(ctx,"远程 "+(answer.has("error")?"错误":action)+" "+run);
        Pairing.write(out,answer);
    }
}
