package com.kawav.probe;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.provider.DocumentsContract;
import java.io.*;
import java.text.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class ClipInfo {
    private static final Pattern NAME=Pattern.compile("^(?:(?:V5IN1H-)?(\\d{4}-\\d{2}-\\d{2}-\\d{2}-\\d{2}-\\d{2})(?:-|\\.)|EVT_(\\d{8}_\\d{6})(?:_|\\.))",Pattern.CASE_INSENSITIVE);
    static long recorded(String name){
        Matcher m=NAME.matcher(name);
        if(!m.find())return 0;
        String raw=m.group(1)==null?m.group(2):m.group(1);
        SimpleDateFormat f=new SimpleDateFormat(m.group(1)==null?"yyyyMMdd_HHmmss":"yyyy-MM-dd-HH-mm-ss",Locale.US);
        f.setLenient(false);
        try{return f.parse(raw).getTime();}catch(ParseException e){return 0;}
    }
    static long sortTime(StorageIndex.Item i){return i.recorded>0?i.recorded:i.time;}
    static void verify(Context c,StorageIndex.Item item)throws IOException{
        if(item==null)return;
        long size,time;
        if("file".equals(item.uri.getScheme())){
            File f=new File(item.uri.getPath());
            if(!f.isFile()||!f.canRead()||!f.equals(f.getCanonicalFile()))throw new IOException("录像不可用");
            size=f.length();time=f.lastModified();
        }else{
            try(Cursor cur=c.getContentResolver().query(item.uri,item.time>0?new String[]{OpenableColumns.SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED}:new String[]{OpenableColumns.SIZE},null,null,null)){
                if(cur==null||!cur.moveToFirst())throw new IOException("录像不可用");
                size=cur.isNull(0)?-1:cur.getLong(0);time=item.time>0?cur.getLong(1):0;
            }
        }
        if((item.bytes>=0&&size>=0&&size!=item.bytes)||(item.time>0&&time>0&&time!=item.time))throw new IOException("录像已变化，请刷新");
    }
    static JSONObject inspect(Context c,StorageIndex.Item item)throws Exception{
        Uri uri=item.uri;
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try {
            r.setDataSource(c,uri);
            JSONObject o=new JSONObject().put("width",Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)))
                .put("height",Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))).put("ms",Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)))
                .put("mime",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE))
                .put("audio",false).put("audioExport",false);
            VideoLayout layout=VideoLayout.resolve(c,item,r,o.getInt("width"),o.getInt("height"),o.getLong("ms"));
            VideoLayout.describe(o,layout);VideoLayout.record(item,layout);
            android.media.MediaExtractor extractor=new android.media.MediaExtractor();
            try{
                extractor.setDataSource(c,uri,null);
                for(int i=0;i<extractor.getTrackCount();i++){
                    String mime=extractor.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);
                    if(mime!=null&&mime.startsWith("video/"))o.put("codec",mime.substring(6));
                    if(mime!=null&&mime.startsWith("audio/")&&!mime.equals("audio/unknown"))o.put("audio",true);
                }
                int audio=AudioExport.find(extractor);
                if(audio>=0){
                    extractor.selectTrack(audio);
                    boolean samples=extractor.getSampleTrackIndex()>=0;
                    o.put("audio",samples).put("audioExport",samples);
                }
            }catch(Exception ignored){}finally{extractor.release();}
            return o;
        }finally{r.release();}
    }
}
