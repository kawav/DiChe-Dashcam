package com.kawav.probe;

import java.util.*;
import java.text.SimpleDateFormat;
import org.json.*;

/** Compact vehicle-local timestamps let a phone seek outside the loaded 50-item page. */
final class Timeline {
    static final String UNKNOWN="0000-00-00";
    static String format(long ms){
        return ms<=0?UNKNOWN+" 00:00:00":new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US).format(new Date(ms));
    }
    final TreeMap<String,int[]> days=new TreeMap<>();
    final List<String> times=new ArrayList<>();
    final List<Integer> ids=new ArrayList<>();
    final String selected;
    String today=format(System.currentTimeMillis()).substring(0,10);
    int events,normal,sentry;
    boolean three=true;
    int enabled=7;
    int count(int k){return k==0?events:k==1?normal:sentry;}
    Timeline(String day){selected=day;}
    private void include(String stamp,int bit,int id){
        String day=stamp.substring(0,10);
        int[] count=days.get(day);
        if(count==null)days.put(day,count=new int[3]);
        count[0]++;if(bit==1)count[1]++;if(bit==4)count[2]++;
        if(selected.isEmpty()||selected.equals(day)){
            times.add(stamp);ids.add(id);
        }
    }
    static Timeline local(List<StorageIndex.Item> library,int mask,String day){
        Timeline t=new Timeline(day);
        for(int i=0;i<library.size();i++){
            StorageIndex.Item item=library.get(i);
            int bit=1<<RecordingSources.slot(item.group);
            if(bit==1)t.events++;else if(bit==4)t.sentry++;else t.normal++;
            if((mask&bit)!=0)t.include(item.stamp,bit,i);
        }
        return t;
    }
    static Timeline remote(JSONObject data,String day)throws JSONException{
        Timeline t=new Timeline(day);
        t.events=data.getInt("events");t.normal=data.getInt("normal");
        t.three=data.has("sentry");t.enabled=data.optInt("enabled",t.three?7:3);t.sentry=data.optInt("sentry");
        t.today=data.getString("today");
        String axis=data.getString("axis");
        for(int i=0;i+20<=axis.length();i+=20)t.include(axis.substring(i,i+19),axis.charAt(i+19)-'0',i/20);
        if(t.times.size()!=data.getInt("total"))throw new JSONException("timeline");
        return t;
    }
    static JSONObject page(List<StorageIndex.Item> library,JSONObject req)throws JSONException{
        int mask=req.optInt("filter",req.optBoolean("three")?7:3),offset=Math.max(0,req.optInt("offset"));
        String day=req.optString("day","");
        StringBuilder axis=req.optBoolean("axis")?new StringBuilder():null;
        JSONArray items=new JSONArray();
        boolean three=req.optBoolean("three");
        int total=0,events=0,sentry=0;
        for(int i=0;i<library.size();i++){
            StorageIndex.Item e=library.get(i);
            String kind=!three&&e.group.equals("EVT")?"Event":e.group;
            int bit=1<<RecordingSources.slot(kind);
            if(bit==1)events++;else if(bit==4)sentry++;
            if((mask&bit)==0)continue;
            if(axis!=null)axis.append(e.stamp).append(bit);
            if(!e.stamp.startsWith(day)||total++<offset||items.length()>=50)continue;
            items.put(new JSONObject().put("name",e.name).put("group",kind+"  ·  "+e.volume).put("kind",kind)
                .put("volume",e.volume).put("time",e.time).put("bytes",e.bytes).put("item",i));
        }
        JSONObject out=new JSONObject().put("items",items).put("total",total).put("events",events).put("normal",library.size()-events-sentry)
            .put("stream",true).put("framing",true).put("speed",true);
        if(three)out.put("sentry",sentry);
        if(axis!=null)out.put("axis",axis.toString()).put("today",format(System.currentTimeMillis()).substring(0,10));
        return out;
    }
}
