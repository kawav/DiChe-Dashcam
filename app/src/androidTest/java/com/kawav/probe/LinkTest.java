package com.kawav.probe;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.net.*;
import java.util.concurrent.atomic.AtomicReference;
import org.json.*;

/** Exercises real TLS, authorization and the encoder on a dedicated test AVD. */
final class LinkTest {
    private static void check(boolean value,String where) throws IOException {
        if(!value) throw new IOException("LinkTest: "+where);
    }
    private static void denied(Pairing client,String op,JSONObject request) throws Exception {
        try {client.call(op,request);}
        catch (IOException expected){return;}
        throw new IOException("Unexpected access: "+op);
    }
    private static JSONObject request() throws Exception {
        return new JSONObject().put("job",UUID.randomUUID().toString()).put("item",0)
                .put("width",3520).put("mask",31).put("from",1300).put("to",2500);
    }
    static String run(Context c) throws Exception {
        Movies.Entry demo=Movies.testClip(c);
        StorageIndex.Item clip=new StorageIndex.Item(Uri.fromFile(new File(demo.uri.getPath()).getCanonicalFile()),"demo.mp4","Normal",0,demo.bytes,"AVD");
        SplitJob jobs=new SplitJob(c);
        AtomicReference<String> prompt=new AtomicReference<>();
        InetAddress addr=InetAddress.getByName(wifi());
        SharedPreferences prefs=c.getSharedPreferences("movies",0);
        String before=prefs.getString("list","[]");
        File png=File.createTempFile("pair",".png",c.getCacheDir());
        V10Test.run(c,clip);
        List<StorageIndex.Item> library=new ArrayList<>();
        library.add(clip);
        for(int i=0;i<51;i++)library.add(new StorageIndex.Item(Uri.fromFile(new File(demo.uri.getPath()).getCanonicalFile()),"E"+i+".mp4","Event",0,demo.bytes,"AVD"));
        check(ClipInfo.recorded("EVT_20240101_120000_L_00001.mp4")==ClipInfo.recorded("V5IN1H-2024-01-01-12-00-00-001.mp4")
            &&ClipInfo.recorded("EVT_20240101_120000_L_00001.mp4")>0&&ClipInfo.recorded("EVT_20240230_120000_X.mp4")==0,"dates");
        RecordingSources config=new RecordingSources();
        config.value[0]="/storage/test/Test";config.value[1]="/storage/test/Test/child";
        check(config.overlap(c),"nested source");
        config.value[1]="/storage/test/Test2";
        check(!config.overlap(c),"separate sources");
        try(RemoteServer server=new RemoteServer(c,addr,library,jobs,prompt::set)) {
            try(FileOutputStream out=new FileOutputStream(png)){Codes.render(server.qr).compress(Bitmap.CompressFormat.PNG,100,out);}
            Pairing client=new Pairing(c,Codes.read(c,Uri.fromFile(png)));
            check(client.call("pair",new JSONObject()).getString("state").equals("waiting"),"waiting");
            check(client.code.equals(prompt.get()),"verification code");
            denied(client,"list",new JSONObject());
            server.approve(true);
            check(client.call("pair",new JSONObject()).getString("state").equals("ready"),"approved");
            Pairing other=new Pairing(c,server.qr);
            check(other.call("pair",new JSONObject()).getString("state").equals("denied"),"QR replay");
            denied(other,"list",new JSONObject());
            check(client.call("list",new JSONObject()).getInt("total")==52,"library");
            JSONObject page=client.call("list",new JSONObject().put("filter",1).put("offset",50));
            check(page.getInt("total")==51&&page.getJSONArray("items").length()==1&&
                page.getJSONArray("items").getJSONObject(0).getInt("item")==51,"stable filtered id");
            denied(client,"preview",new JSONObject().put("item",52));
            denied(other,"details",new JSONObject().put("item",0));
            denied(other,"stream",new JSONObject().put("item",0).put("position",0).put("end",500));
            check(client.call("details",new JSONObject().put("item",0)).getInt("width")==3520,"details");
            long[] last={-1};int[] frames={0};
            try(Pairing.Stream pipe=client.new Stream()){
                pipe.play(0,200,1600,PlaybackRate.NORMAL,(ms,bytes)->{
                    Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                    if(ms<200||ms>=1600||ms<=last[0]||b==null||b.getWidth()>960)throw new AssertionError("invalid frame");
                    int top=b.getPixel(660,70),bottom=b.getPixel(660,215);
                    if(Color.green(top)<Color.red(top)||Color.red(bottom)<Color.green(bottom))throw new AssertionError("orientation");
                    b.recycle();last[0]=ms;frames[0]++;return true;
                });
            }
            check(frames[0]>1,"continuous preview");
            check(Arrays.equals(Framing.views(0),new int[]{-1}),"original only");
            check(Arrays.equals(Framing.views(18),new int[]{-1,1,4}),"sparse views");
            check(PlaybackRate.step(10,1)==12&&PlaybackRate.step(10,-1)==8,"0.2 step");
            check(PlaybackRate.step(1,-1)==1&&PlaybackRate.step(2,-1)==1&&PlaybackRate.step(1,1)==2
                    &&PlaybackRate.step(50,1)==50&&PlaybackRate.step(42,0)==10,"rate bounds");
            denied(client,"stream",new JSONObject().put("item",0).put("position",0).put("end",500).put("rate",51));
            for(int rate:new int[]{1,50}){
                long[] first={-1},lastMs={-1};
                try(Pairing.Stream pipe=client.new Stream()){
                    pipe.play(0,0,rate==1?160:4000,rate,(ms,bytes)->{
                        if(first[0]<0)first[0]=android.os.SystemClock.elapsedRealtime();
                        lastMs[0]=ms;return true;
                    });
                }
                long wall=android.os.SystemClock.elapsedRealtime()-first[0];
                check(rate==1?lastMs[0]>=80&&wall>=700:lastMs[0]>2000&&wall<2600,"preview speed "+rate+" wall "+wall+" ms "+lastMs[0]);
            }
            denied(client,"submit",request().put("from",3000));
            JSONObject req=request();
            client.call("submit",req);
            client.call("submit",req);
            long limit=android.os.SystemClock.elapsedRealtime()+120000;
            JSONObject state;
            do {
                Thread.sleep(400);
                state=client.call("status",new JSONObject());
                check(android.os.SystemClock.elapsedRealtime()<limit,"timeout");
            } while(state.getBoolean("running"));
            check(state.getJSONArray("outputs").length()==5 && state.getInt("percent")==100,"export "+state.optString("message"));
            int[] colors={0x273855,0x249674,0x80aff5,0xff8742,0x8c5bc1};
            int i=0;
            for(Movies.Entry saved:jobs.results()){
                android.media.MediaMetadataRetriever reader=new android.media.MediaMetadataRetriever();
                try {
                    reader.setDataSource(c,saved.uri);
                    int duration=Integer.parseInt(reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
                    check(Math.abs(duration-1200)<=45,"duration");
                    int width=Integer.parseInt(reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                    check(width==SplitJob.FIVE[i][2],"view width");
                } finally {reader.release();}
                byte[] jpeg=SplitJob.preview(c,saved.uri,0);
                Bitmap frame=BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
                int pixel=frame.getPixel(73,frame.getHeight()-73);
                frame.recycle();
                for(int shift:new int[]{0,8,16}) check(Math.abs(((pixel>>shift)&255)-((colors[i]>>shift)&255))<42,"view "+i);
                i++;
            }
            Movies.Entry sent=jobs.results().get(0);
            denied(client,"receipt",sent.describe());
            client.call("download",new JSONObject().put("id",sent.id));
            Movies.Entry received=Movies.recent(c).get(0);
            check(received.sha.equals(sent.sha)&&!received.id.equals(sent.id),"saved copy");
            check(ExportStore.get(c).remove(received),"remove verified copy");
            denied(client,"receipt",sent.describe().put("sha","incorrect"));
            check(V10Test.row(c,sent).phone,"receipt");
            denied(client,"download",new JSONObject().put("id","other"));
            denied(client,"submit",request().put("mask",-1));
            check(client.call("list",new JSONObject()).optBoolean("framing"),"framing support");
            for(int mode=0;mode<=4;mode++){
                for(Movies.Entry e:jobs.results()){c.getContentResolver().delete(e.uri,null,null);ExportStore.get(c).forget(e);}
                boolean wide=(mode&1)!=0, strip=(mode&2)!=0;
                JSONObject next=request().put("mask",mode%4==0?0:2).put("wide",wide).put("status",strip);
                if(mode==4)next.put("from",1000).put("to",3000);
                client.call("submit",next);
                while(jobs.busy()){
                    Thread.sleep(200);
                    check(android.os.SystemClock.elapsedRealtime()<limit,"framing timeout");
                }
                check(jobs.results().size()==1,"mode "+mode+" "+jobs.status().getString("message"));
                android.media.MediaMetadataRetriever r=new android.media.MediaMetadataRetriever();
                try{
                    r.setDataSource(c,jobs.results().get(0).uri);
                    Bitmap frame=r.getFrameAtTime(600000,android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                    boolean scaled=mode==0&&frame!=null&&frame.getWidth()==1760;
                    int w=scaled?1760:mode%4==0?3520:wide?1920:800,h=scaled?540:wide||mode%4==0?1080:580;
                    check(frame!=null&&frame.getWidth()==w&&frame.getHeight()==h,"dimensions "+mode);
                    check(Math.abs(Integer.parseInt(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION))-(mode==4?2000:1200))<=45,"trim "+mode);
                    if(mode%4==0){
                        color(frame,61,400,colors[0]);
                        color(frame,w-70,h-80,colors[4]);
                    }else{
                        color(frame,w/2+41,16,strip?0xe9eef7:colors[1]);
                        color(frame,75,h-76,colors[1]);
                    }
                    frame.recycle();
                }finally{r.release();}
            }
            return "PASS TLS / 1201 timestamps / QR APK / web status / receipts / protected cleanup / 0.1x-5x / filtered views / full frame / 16:9 / 800x580 / live strip / QR / approval / replay / duplicate / 5 crops / folders / dates / paging / preview frames="+frames[0];
        } finally {
            png.delete();
            prefs.edit().putString("list",before).commit();
            for(Movies.Entry e:jobs.results()){c.getContentResolver().delete(e.uri,null,null);ExportStore.get(c).forget(e);}
        }
    }
    private static void color(Bitmap frame,int x,int y,int expected)throws IOException{
        int pixel=frame.getPixel(x,y);
        for(int shift:new int[]{0,8,16})check(Math.abs(((pixel>>shift)&255)-((expected>>shift)&255))<42,"pixel "+x+","+y+" "+Integer.toHexString(pixel));
    }
    private static String wifi() throws Exception {
        for(InetAddress a:Collections.list(NetworkInterface.getByName("wlan0").getInetAddresses()))
            if(a instanceof Inet4Address && a.isSiteLocalAddress())return a.getHostAddress();
        throw new IOException("No Wi-Fi");
    }
}
