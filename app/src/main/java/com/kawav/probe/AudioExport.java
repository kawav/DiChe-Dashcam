package com.kawav.probe;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Pass through complete AAC access units inside the selected video interval. */
final class AudioExport implements AutoCloseable {
    private final MediaExtractor reader=new MediaExtractor();
    private final MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
    private final ByteBuffer buffer=ByteBuffer.allocateDirect(256*1024);
    private final long begin,end,frameUs;
    private final int track;
    private long last=-1;
    static int find(MediaExtractor ex){
        for(int i=0;i<ex.getTrackCount();i++){
            MediaFormat f=ex.getTrackFormat(i);
            if(MediaFormat.MIMETYPE_AUDIO_AAC.equals(f.getString(MediaFormat.KEY_MIME))
                    &&f.containsKey(MediaFormat.KEY_SAMPLE_RATE)&&f.getInteger(MediaFormat.KEY_SAMPLE_RATE)>0
                    &&f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)&&f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)>0
                    &&f.containsKey("csd-0"))return i;
        }
        return -1;
    }
    AudioExport(Context c,Uri uri,MediaMuxer mux,long begin,long end)throws IOException{
        this.begin=begin;this.end=end;
        try{
            reader.setDataSource(c,uri,null);
            int index=find(reader);
            if(index<0)throw new IOException("音轨不可用");
            MediaFormat format=reader.getTrackFormat(index);
            frameUs=1024000000L/format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            reader.selectTrack(index);
            reader.seekTo(begin,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            while(reader.getSampleTrackIndex()>=0&&reader.getSampleTime()<begin)if(!reader.advance())break;
            if(reader.getSampleTime()<0||reader.getSampleTime()+frameUs>end)throw new IOException("所选区间没有可用声音");
            track=mux.addTrack(format);
        }catch(IOException|RuntimeException e){close();throw e;}
    }
    void writeUntil(MediaMuxer mux,long videoUs)throws InterruptedException,IOException{
        while(true){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            long pts=reader.getSampleTime();
            if(pts<begin||pts+frameUs>end||pts-begin>videoUs)return;
            if(pts>last){
                buffer.clear();
                int size=reader.readSampleData(buffer,0);
                if(size<=0)throw new IOException("音轨不可用");
                info.set(0,size,pts-begin,MediaCodec.BUFFER_FLAG_KEY_FRAME);
                mux.writeSampleData(track,buffer,info);
                last=pts;
            }
            if(!reader.advance())return;
        }
    }
    @Override public void close(){reader.release();}
}
