package com.kawav.probe;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.*;
import android.net.Uri;
import android.os.SystemClock;
import android.view.Surface;
import org.json.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.concurrent.TimeoutException;
import static android.media.MediaCodec.*;
import static android.media.MediaFormat.*;

final class Transcode implements AutoCloseable {
    private MediaCodec enc,dec;
    private final GlPipe gl = new GlPipe();
    private Surface surface;
    private MediaMuxer mux;
    private int track = -1, frames;
    private long last = -1;
    private int reordered;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

    static MediaFormat select(MediaExtractor e) throws IOException {
        for(int i=0;i<e.getTrackCount();i++) {
            MediaFormat f=e.getTrackFormat(i);
            if(f.getString(KEY_MIME).startsWith("video/")) {
                e.selectTrack(i);
                return f;
            }
        }
        throw new IOException("No video track");
    }
    static MediaFormat format(int w,int h) {
        MediaFormat f = createVideoFormat(MIMETYPE_VIDEO_AVC,w,h);
        f.setInteger(KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(KEY_BIT_RATE,w>1920?12000000:w>1000?6000000:2300000);
        f.setInteger(KEY_FRAME_RATE,w==960?30:25);
        f.setInteger(KEY_I_FRAME_INTERVAL,1);
        return f;
    }
    static MediaCodec encoder(int w,int h) throws Exception {
        MediaFormat f=format(w,h);
        MediaCodec c=MediaCodec.createEncoderByType(MIMETYPE_VIDEO_AVC);
        try { c.configure(f,null,null,CONFIGURE_FLAG_ENCODE); return c; }
        catch(Exception e) { c.release(); throw e; }
    }
    private AudioExport audio;
    private boolean drain(boolean end)throws IOException,InterruptedException {
        for(;;) {
            int i=enc.dequeueOutputBuffer(info,end?10000:0);
            if(i==INFO_TRY_AGAIN_LATER) return false;
            if(i==INFO_OUTPUT_FORMAT_CHANGED) {
                track=mux.addTrack(enc.getOutputFormat());
                mux.start();
            } else if(i>=0) {
                if((info.flags & BUFFER_FLAG_CODEC_CONFIG)==0 && info.size>0) {
                    if(info.presentationTimeUs<=last) reordered++;
                    last=info.presentationTimeUs;
                    mux.writeSampleData(track,enc.getOutputBuffer(i),info);
                    if(audio!=null)audio.writeUntil(mux,last);
                    frames++;
                }
                enc.releaseOutputBuffer(i,false);
                if((info.flags & BUFFER_FLAG_END_OF_STREAM)!=0) return true;
            }
        }
    }
    void run(Context ctx, Uri uri, File output, int x,int y,int w,int h,JSONObject result) throws Exception {
        cut(ctx,uri,output,x,y,w,h,result,0,5000000,null);
    }
    interface Progress { void update(long positionUs); }
    void cut(Context ctx,Uri uri,File output,int x,int y,int w,int h,JSONObject result,
             long beginUs,long endUs,Progress progress) throws Exception {
        cut(ctx,uri,output,x,y,w,h,result,beginUs,endUs,progress,w,h,0);
    }
    void cut(Context ctx,Uri uri,File output,int x,int y,int w,int h,JSONObject result,
             long beginUs,long endUs,Progress progress,int targetW,int targetH,int strip) throws Exception {
        cut(ctx,uri,output,x,y,w,h,result,beginUs,endUs,progress,targetW,targetH,strip,false);
    }
    void cut(Context ctx,Uri uri,File output,int x,int y,int w,int h,JSONObject result,
             long beginUs,long endUs,Progress progress,int targetW,int targetH,int strip,boolean sound) throws Exception {
        long start=SystemClock.elapsedRealtime();
        MediaExtractor ex=new MediaExtractor();
        try {
            ex.setDataSource(ctx,uri,null);
            MediaFormat in=select(ex);
            int sw=in.getInteger(KEY_WIDTH), sh=in.getInteger(KEY_HEIGHT);
            result.put("rect",new JSONArray(new int[]{x,y,w,h}));
            result.put("stage","encoder");
            try{enc=encoder(targetW,targetH);}
            catch(IllegalArgumentException | MediaCodec.CodecException e){
                if(targetW!=3520||targetH!=1080)throw e;
                Events.record(ctx,"原尺寸编码不可用，等比缩小");
                targetW=1760;targetH=540;
                enc=encoder(targetW,targetH);
            }
            result.put("encoder",enc.getName());
            surface=enc.createInputSurface();
            enc.start();
            mux=new MediaMuxer(output.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            result.put("stage","egl");
            gl.init(surface,sw,sh,x,y,w,h,targetW,targetH);
            if(strip>0)gl.statusStrip(targetW,targetH,strip);
            result.put("gpu",gl.renderer);
            result.put("stage","decoder");
            dec=MediaCodec.createDecoderByType(in.getString(KEY_MIME));
            result.put("decoder",dec.getName());
            dec.configure(in,gl.input,null,0);
            dec.start();
            result.put("stage","pipeline");
            boolean sent=false, decoded=false;
            MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
            long base=-1, first=ex.getSampleTime(), prev=-1, idle=SystemClock.elapsedRealtime();
            if(sound)audio=new AudioExport(ctx,uri,mux,first+beginUs,first+endUs);
            if(beginUs>0) ex.seekTo(first+beginUs,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            int drawn=0;
            boolean pastEnd=false;
            while(true) {
                if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
                long now=SystemClock.elapsedRealtime();
                if((progress==null && now-start>60000) || now-idle>30000) throw new TimeoutException("idle or total time");
                if(drain(decoded)) break;
                if(decoded) continue;
                if(!sent) {
                    int i=dec.dequeueInputBuffer(2000);
                    if(i>=0) {
                        long pts=ex.getSampleTime();
                        ByteBuffer input=dec.getInputBuffer(i);
                        int n=pts<0 || pastEnd?-1:ex.readSampleData(input,0);
                        if(n<0) {
                            dec.queueInputBuffer(i,0,0,0,BUFFER_FLAG_END_OF_STREAM);
                            sent=true;
                        } else {
                            dec.queueInputBuffer(i,0,n,pts,0);
                            ex.advance();
                        }
                    }
                }
                int j=dec.dequeueOutputBuffer(b,5000);
                if(j>=0) {
                    long position=b.presentationTimeUs-first;
                    boolean picture=b.size>0 && (b.flags&BUFFER_FLAG_CODEC_CONFIG)==0;
                    if(picture && position>=endUs) pastEnd=true;
                    boolean show=picture && position>=beginUs && position<endUs;
                    dec.releaseOutputBuffer(j,show);
                    if(show) {
                        if(base<0) base=b.presentationTimeUs;
                        long stamp=Math.max(prev+1,b.presentationTimeUs-base);
                        gl.render(stamp);
                        prev=stamp;
                        drawn++;
                        if(progress!=null && drawn%5==1) progress.update(position);
                        idle=SystemClock.elapsedRealtime();
                    }
                    if((b.flags&BUFFER_FLAG_END_OF_STREAM)!=0) {
                        decoded=true;
                        enc.signalEndOfInputStream();
                    }
                }
            }
            result.put("rendered",drawn).put("encoded",frames).put("nonIncreasingPts",reordered)
                    .put("lastPtsUs",last).put("transcodeMs",SystemClock.elapsedRealtime()-start);
            if(frames==0 || frames!=drawn) throw new IOException("Frame count mismatch");
            if(audio!=null)audio.writeUntil(mux,Long.MAX_VALUE);
            mux.stop();
            mux.release();
            mux=null;
            result.put("stage","readback");
            MediaMetadataRetriever r=new MediaMetadataRetriever();
            try {
                r.setDataSource(output.getPath());
                Bitmap image=r.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if(image==null) throw new IOException("MP4 first frame unavailable");
                result.put("readbackWidth",image.getWidth()).put("readbackHeight",image.getHeight())
                        .put("durationMs",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))
                        .put("bytes",output.length());
                boolean sized=image.getWidth()==targetW && image.getHeight()==targetH;
                image.recycle();
                if(!sized) throw new IOException("Unexpected dimensions");
                result.put("stage","verified");
            } finally { r.release(); }
        } finally { ex.release(); }
    }
    public void close() {
        if(audio!=null){audio.close();audio=null;}
        try { if(dec!=null) dec.release(); } catch(Exception ignored) {}
        try { gl.close(); } catch(Exception ignored) {}
        if(surface!=null) surface.release();
        try { if(enc!=null) enc.release(); } catch(Exception ignored) {}
        try { if(mux!=null) mux.release(); } catch(Exception ignored) {}
    }
}
