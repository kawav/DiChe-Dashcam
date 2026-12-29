package com.kawav.probe;

import android.content.Context;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.graphics.Bitmap;
import java.io.*;
import org.json.JSONObject;

/** Opt-in instrumentation. Inputs and output stay in the test application's cache. */
final class LayoutTest {
    static String audio(Context ctx)throws Exception{
        File dir=new File(ctx.getCacheDir(),"layouts").getCanonicalFile();
        File source=new File(dir,"AAC.mp4");
        Uri uri=Uri.fromFile(source);
        StorageIndex.Item clip=new StorageIndex.Item(uri,"test.mp4","Event",0,source.length(),"private");
        if(!ClipInfo.inspect(ctx,clip).getBoolean("audioExport")){
            android.media.MediaExtractor ex=new android.media.MediaExtractor();
            try{
                ex.setDataSource(source.getPath());
                throw new IOException("AAC detection "+ex.getTrackCount()+" "+ex.getTrackFormat(1));
            }finally{ex.release();}
        }
        StringBuilder log=new StringBuilder("PASS ");
        for(boolean copy:new boolean[]{true,false})for(boolean sound:new boolean[]{true,false}){
            File out=new File(dir,(copy?"copy":"crop")+(sound?"-aac":"-mute")+".mp4");
            try{
                if(copy){
                    if(!OriginalTrack.copy(ctx,uri,out,0,2000000,x->{},sound))throw new IOException("copy");
                }else try(Transcode tc=new Transcode()){
                    tc.cut(ctx,uri,out,1920,0,800,540,new JSONObject(),1234000,3234000,null,800,540,0,sound);
                }
                android.media.MediaExtractor probe=new android.media.MediaExtractor();
                try{
                    probe.setDataSource(out.getPath());
                    int track=AudioExport.find(probe);
                    if(sound!=(track>=0))throw new IOException("audio toggle");
                    log.append(out.getName());
                    if(sound){
                        probe.selectTrack(track);
                        long first=probe.getSampleTime(),last=-1;
                        do{
                            long pts=probe.getSampleTime();
                            if(pts<=last)throw new IOException("audio PTS");
                            last=pts;
                        }while(probe.advance());
                        if(first<0||first>30000||last<1940000||last>=2000000)throw new IOException("timestamps "+first+" "+last);
                        log.append(" ").append(first).append("..").append(last);
                    }
                    log.append(" ");
                }finally{probe.release();}
            }finally{out.delete();}
        }
        return log.toString();
    }
    static String run(Context ctx)throws Exception{
        File dir=new File(ctx.getCacheDir(),"layouts").getCanonicalFile();
        StringBuilder result=new StringBuilder();
        for(VideoLayout expected:new VideoLayout[]{VideoLayout.SINGLE,VideoLayout.QUAD,VideoLayout.FIVE}){
            File file=new File(dir,expected.name()+".mp4");
            if(!file.isFile())throw new IOException("Missing private fixture "+expected);
            Uri uri=Uri.fromFile(file);
            for(String name:new String[]{"renamed.mp4",expected==VideoLayout.QUAD?"EVT_20261103_151617_L.mp4":"2026-11-03-15-16-17.mp4"}){
                StorageIndex.Item item=new StorageIndex.Item(uri,name,"Event",0,file.length(),"private");
                JSONObject details=ClipInfo.inspect(ctx,item);
                if(details.optBoolean("audioExport"))throw new IOException("Unexpected audio");
                if(VideoLayout.read(details)!=expected)throw new IOException("Expected "+expected+" got "+details);
            }
            result.append(expected).append(" named+renamed ");
            int[][] boxes=expected==VideoLayout.QUAD?SplitJob.FOUR:new int[][]{{0,0,1920,1080}};
            for(int[] box:boxes){
                File output=new File(dir,"output.mp4");
                try{
                    JSONObject data=new JSONObject();
                    try(Transcode engine=new Transcode()){
                        engine.cut(ctx,uri,output,box[0],box[1],box[2],box[3],data,1000000,3000000,null);
                    }
                    MediaMetadataRetriever before=new MediaMetadataRetriever(),after=new MediaMetadataRetriever();
                    try{
                        before.setDataSource(ctx,uri);after.setDataSource(output.getPath());
                        Bitmap original=before.getFrameAtTime(1100000,MediaMetadataRetriever.OPTION_CLOSEST);
                        Bitmap clip=after.getFrameAtTime(100000,MediaMetadataRetriever.OPTION_CLOSEST);
                        int error=0,n=0;
                        if(clip.getWidth()!=box[2]||clip.getHeight()!=box[3])throw new IOException("size");
                        for(int y=10;y<box[3];y+=13)for(int x=10;x<box[2];x+=13){
                            int a=original.getPixel(x+box[0],y+box[1]),b=clip.getPixel(x,y);
                            for(int k=0;k<24;k+=8){error+=Math.abs(((a>>k)&255)-((b>>k)&255));n++;}
                        }
                        original.recycle();clip.recycle();
                        if(error/n>22||Math.abs(data.getLong("durationMs")-2000)>180||
                           data.getInt("nonIncreasingPts")!=0||!"verified".equals(data.getString("stage")))throw new IOException("frame error="+error/n+" "+data);
                        result.append(box[2]+"x"+box[3]+"/"+data.getLong("durationMs")+"ms/"+data.getInt("encoded")+"f/MAE"+error/n+" ");
                    }finally{before.release();after.release();}
                }finally{output.delete();}
            }
        }
        return "PASS "+result;
    }
}
