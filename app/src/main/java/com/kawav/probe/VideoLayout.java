package com.kawav.probe;

import android.content.*;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import java.util.*;
import org.json.JSONObject;

/** Layout is independent of the directory. Analyze on a worker, never during indexing. */
enum VideoLayout {
    SINGLE("单视角",0),QUAD("四向",4),FIVE("五向",5),UNKNOWN("待识别",0);
    final String label;
    final int views;
    VideoLayout(String label,int views){this.label=label;this.views=views;}
    static VideoLayout read(JSONObject meta){
        try{return valueOf(meta.optString("videoLayout"));}
        catch(IllegalArgumentException e){return meta.optInt("width")==3520?FIVE:UNKNOWN;}
    }
    static String key(StorageIndex.Item item){
        String id=item.uri+"|"+item.bytes+"|"+item.time;
        return UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }
    private static SharedPreferences cache(Context c){return c.getSharedPreferences("layouts-v2",0);}
    // Count only inspected clips. No paths, thumbnails or file names go into the report.
    private static final Map<String,VideoLayout> inspected=new LinkedHashMap<>();
    static synchronized void record(StorageIndex.Item item,VideoLayout layout){
        inspected.put(key(item),layout);
        if(inspected.size()>20000)inspected.remove(inspected.keySet().iterator().next());
    }
    static synchronized String counts(){
        StringBuilder line=new StringBuilder("本次进程已检查");
        for(VideoLayout v:values())line.append("  ").append(v.label).append(" ").append(Collections.frequency(inspected.values(),v));
        return line.toString();
    }
    static synchronized void correct(Context c,StorageIndex.Item item,VideoLayout value){
        String key=key(item);
        SharedPreferences.Editor edit=cache(c).edit().remove(key);
        if(value!=null)edit.putString(key,"!"+value.name());
        edit.apply();
    }
    static VideoLayout resolve(Context c,StorageIndex.Item item,MediaMetadataRetriever r,int width,int height,long duration){
        if(height!=1080)return UNKNOWN;
        if(width==3520)return FIVE;
        if(width!=1920)return UNKNOWN;
        String key=key(item);
        SharedPreferences store=cache(c);
        String stored=store.getString(key,"");
        if(!stored.isEmpty()&&(stored.startsWith("!")||item.time>0&&item.bytes>0)){
            try{return valueOf(stored.replace("!",""));}catch(IllegalArgumentException ignored){}
        }
        VideoLayout layout=sample(r,duration,item.name);
        if(layout!=UNKNOWN&&item.time>0&&item.bytes>0){
            synchronized(VideoLayout.class){
                if(!store.getString(key,"").startsWith("!"))store.edit().putString(key,layout.name()).apply();
            }
        }
        if(layout==UNKNOWN)Events.record(c,"录像布局 待识别");
        return layout;
    }
    private static final int W=480,H=270;
    // Compare the center cut to nearby parallel lines, avoiding the top status strip.
    private static double line(int[] luma,boolean vertical,int offset){
        int sum=0,step=vertical?1:W;
        int start=vertical?22:12,end=(vertical?H:W)-12;
        for(int i=start;i<end;i++){
            int p=vertical?i*W+W/2+offset:(H/2+offset)*W+i;
            sum+=Math.abs(luma[p]-luma[p-step]);
        }
        return (double)sum/(end-start);
    }
    // A reticle or test grid has a sharp center line but similar pixels on its two sides.
    private static double across(int[] pixels,boolean vertical){
        int step=vertical?1:W,total=0,count=0;
        for(int i=22;i<(vertical?H:W)-12;i++){
            int p=vertical?i*W+W/2:(H/2)*W+i;
            total+=Math.abs(pixels[p-step*4]-pixels[p+step*3]);
            count++;
        }
        return (double)total/count;
    }
    private static double seam(int[] luma,boolean vertical){
        double base=0;
        for(int d=3;d<=10;d++)base+=line(luma,vertical,d)+line(luma,vertical,-d);
        double center=line(luma,vertical,0);
        return (1+center)/(1+base/16);
    }
    static VideoLayout sample(MediaMetadataRetriever r,long duration,String name){
        int grids=0,single=0;
        int[] pixels=new int[W*H];
        for(int pct:new int[]{8,48,82}){
            if(Thread.currentThread().isInterrupted())return UNKNOWN;
            Bitmap frame=null,b=null;
            try{
                long us=duration*10*pct;
                frame=Build.VERSION.SDK_INT>=27?r.getScaledFrameAtTime(us,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,W,H):
                    r.getFrameAtTime(us,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if(frame==null)continue;
                b=Bitmap.createScaledBitmap(frame,W,H,true);
                b.getPixels(pixels,0,W,0,0,W,H);
                int bright=0;
                for(int i=0;i<pixels.length;i++){
                    int rgb=pixels[i];
                    int y=(((rgb>>16)&255)*77+((rgb>>8)&255)*150+(rgb&255)*29)>>8;
                    pixels[i]=y;if(y>32)bright++;
                }
                if(bright<500)continue;
                double x=seam(pixels,true),y=seam(pixels,false);
                boolean evt=name.regionMatches(true,0,"EVT_",0,4);
                if(across(pixels,true)<5||across(pixels,false)<5)single++;
                else if(Math.min(x,y)>(evt?1.35:1.55)&&Math.max(x,y)>2.5&&
                    line(pixels,true,0)>7&&line(pixels,false,0)>7)grids++;
                else if(Math.max(x,y)<2.45||Math.min(x,y)<1.25)single++;
            }catch(RuntimeException ignored){}finally{
                if(b!=null&&b!=frame)b.recycle();
                if(frame!=null)frame.recycle();
            }
            if(grids==2)return QUAD;
            if(single==2)return SINGLE;
        }
        return UNKNOWN;
    }
    static void describe(JSONObject data,VideoLayout layout)throws org.json.JSONException{
        data.put("videoLayout",layout.name()).put("supportedViews",layout.views).put("canSplit",layout.views>0);
    }
}
