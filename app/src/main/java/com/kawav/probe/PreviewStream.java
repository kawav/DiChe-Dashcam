package com.kawav.probe;

import android.graphics.Bitmap;
import android.media.*;
import android.net.Uri;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;
import static android.media.MediaCodec.*;
import static android.media.MediaFormat.*;

/** Decode sequentially. Downsample before readback and skip late frames instead of queuing them. */
final class PreviewStream {
    private final RemoteServer server;
    private final DataOutputStream out;
    int sent;
    PreviewStream(RemoteServer server,DataOutputStream out){this.server=server;this.out=out;}
    void run(Uri source,long start,long end,int rate)throws Exception{
        MediaExtractor ex=new MediaExtractor();
        try(GlPipe gl=new GlPipe()){
            ex.setDataSource(server.ctx,source,null);
            MediaFormat format=Transcode.select(ex);
            int w=format.getInteger(KEY_WIDTH),h=format.getInteger(KEY_HEIGHT);
            int pw=960,ph=pw*h/w;
            gl.init(null,w,h,0,0,w,h,pw,ph);
            Bitmap frame=Bitmap.createBitmap(pw,ph,Bitmap.Config.ARGB_8888);
            ByteBuffer pixels=ByteBuffer.allocateDirect(pw*ph*4);
            ByteArrayOutputStream jpeg=new ByteArrayOutputStream();
            MediaCodec codec=MediaCodec.createDecoderByType(format.getString(KEY_MIME));
            try{
                codec.configure(format,gl.input,null,0);
                codec.start();
                long origin=ex.getSampleTime();
                ex.seekTo(origin+start*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                boolean eos=false;
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
                long base=-1,next=start,deadline=SystemClock.elapsedRealtime()+PlaybackRate.wall(end-start,rate)+8000;
                while(server.live()&&!Thread.currentThread().isInterrupted()){
                    if(SystemClock.elapsedRealtime()>deadline)throw new IOException("preview timeout");
                    if(!eos){
                        int i=codec.dequeueInputBuffer(2000);
                        if(i>=0){
                            long pts=ex.getSampleTime();
                            int n=pts<0?-1:ex.readSampleData(codec.getInputBuffer(i),0);
                            eos=n<0;
                            codec.queueInputBuffer(i,0,Math.max(0,n),eos?0:pts,eos?BUFFER_FLAG_END_OF_STREAM:0);
                            if(!eos)ex.advance();
                        }
                    }
                    int j=codec.dequeueOutputBuffer(info,5000);
                    if(j<0)continue;
                    long ms=(info.presentationTimeUs-origin)/1000;
                    boolean draw=info.size>0&&ms>=next&&ms<end;
                    codec.releaseOutputBuffer(j,draw);
                    if(draw){
                        if(base<0)base=SystemClock.elapsedRealtime();
                        long wait=base+PlaybackRate.wall(ms-start,rate)-SystemClock.elapsedRealtime();
                        while(wait>0&&server.live()){
                            Thread.sleep(Math.min(250,wait));
                            wait=base+PlaybackRate.wall(ms-start,rate)-SystemClock.elapsedRealtime();
                        }
                        gl.read(frame,pixels);jpeg.reset();
                        frame.compress(Bitmap.CompressFormat.JPEG,78,jpeg);
                        out.writeInt(jpeg.size());out.writeLong(ms);jpeg.writeTo(out);out.flush();sent++;
                        next=Math.max(ms+PlaybackRate.media(80,rate),start+PlaybackRate.media(SystemClock.elapsedRealtime()-base,rate));
                    }
                    if(ms>=end||(info.flags&BUFFER_FLAG_END_OF_STREAM)!=0)break;
                }
                if(sent==0)throw new IllegalStateException("empty preview");
                out.writeInt(0);out.flush();
                Events.record(server.ctx,"连续预览 frames="+sent);
            }finally{codec.release();frame.recycle();}
        }finally{ex.release();}
    }
}
