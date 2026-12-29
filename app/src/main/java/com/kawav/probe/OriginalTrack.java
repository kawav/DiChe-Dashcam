package com.kawav.probe;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.Build;
import java.io.*;
import java.nio.ByteBuffer;

/** Never include hidden pre-roll from outside the requested interval. */
final class OriginalTrack {
    static boolean copy(Context ctx,Uri uri,File output,long from,long to,Transcode.Progress progress,boolean sound)
            throws InterruptedException {
        MediaExtractor ex=new MediaExtractor();
        MediaMuxer mux=null;
        AudioExport audio=null;
        try{
            ex.setDataSource(ctx,uri,null);
            MediaFormat fmt=Transcode.select(ex);
            long base=ex.getSampleTime();
            long begin=base+from;
            if(from!=0)ex.seekTo(begin,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            if(ex.getSampleTime()!=begin||(ex.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)==0)return false;
            mux=new MediaMuxer(output.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int track=mux.addTrack(fmt);
            if(sound)audio=new AudioExport(ctx,uri,mux,begin,base+to);
            mux.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            ByteBuffer buf=ByteBuffer.allocateDirect(8*1024*1024);
            long last=-1;
            while(ex.getSampleTime()>=0&&ex.getSampleTime()<base+to){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                long pts=ex.getSampleTime()-begin;
                // MP4 muxing with reordered presentation times requires Android 7.1+.
                if(pts<0||(pts<last&&Build.VERSION.SDK_INT<25))return false;
                buf.clear();
                int size=ex.readSampleData(buf,0);
                if(size<=0||size>buf.capacity())return false;
                boolean key=(ex.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0;
                info.set(0,size,pts,key?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);
                mux.writeSampleData(track,buf,info);
                if(audio!=null)audio.writeUntil(mux,pts);
                last=Math.max(last,pts);
                progress.update(from+last);
                if(!ex.advance())break;
            }
            if(audio!=null)audio.writeUntil(mux,Long.MAX_VALUE);
            mux.stop();
            mux.release();mux=null;
            MediaMetadataRetriever r=new MediaMetadataRetriever();
            try{
                r.setDataSource(output.getPath());
                long duration=Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                if(Math.abs(duration*1000-(to-from))>45000)return false;
                android.graphics.Bitmap frame=r.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if(frame==null)return false;
                frame.recycle();
                Events.record(ctx,"原视频封装 ms="+duration);
                return true;
            }finally{r.release();}
        }catch(IOException|RuntimeException e){
            Events.failure(ctx,"原视频转编码",e);
            return false;
        }finally{
            if(audio!=null)audio.close();
            ex.release();
            if(mux!=null)try{mux.release();}catch(RuntimeException ignored){}
        }
    }
}
