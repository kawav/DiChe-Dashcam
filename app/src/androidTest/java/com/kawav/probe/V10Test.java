package com.kawav.probe;

import android.content.Context;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

final class V10Test {
    static Movies.Entry row(Context c,Movies.Entry target)throws IOException{
        for(Movies.Entry e:Movies.recent(c))if(e.id.equals(target.id))return e;
        throw new IOException("export row missing");
    }
    private static void check(boolean ok,String label)throws IOException{if(!ok)throw new IOException("v0.10 "+label);}
    static void run(Context c,StorageIndex.Item demo)throws Exception{
        List<StorageIndex.Item> library=new ArrayList<>();
        for(int i=0;i<1200;i++){
            String date=String.format(Locale.US,"EVT_202612%02d_%02d0000_L.mp4",30-i/40,23-i%40/2);
            library.add(new StorageIndex.Item(demo.uri,date,i%3==0?"Event":"Normal",0,5,"vol"+i%2));
        }
        library.add(new StorageIndex.Item(demo.uri,"unknown.mp4","Event",0,5,"vol1"));
        JSONObject data=Timeline.page(library,new JSONObject().put("axis",true).put("offset",1150));
        Timeline remote=Timeline.remote(data,"");
        check(remote.times.size()==1201&&remote.events==401&&remote.days.size()==31,"axis");
        check(remote.days.get("2026-12-01")[0]==40&&remote.times.get(1200).startsWith(Timeline.UNKNOWN),"days");
        check(data.getJSONArray("items").getJSONObject(49).getInt("item")==1199,"seek");
        String key="2026-12-04";
        JSONObject filtered=Timeline.page(library,new JSONObject().put("axis",true).put("filter",1).put("day",key));
        check(Timeline.remote(filtered,key).times.equals(Timeline.local(library,1,key).times)&&filtered.getInt("total")==13,"day filter");
        check(LocalServer.rank("ap0")<LocalServer.rank("wlan0")&&LocalServer.rank("tun0")<0&&LocalServer.rank("rmnet0")<0,"nic rank");
        ExportStore store=ExportStore.get(c);
        Movies.Entry sample;
        try(InputStream in=c.getAssets().open("test.mp4")){sample=Movies.publish(c,"Main",in,demo.bytes,null,null);}
        boolean removed=false;
        try{
            InetAddress addr=InetAddress.getByName("127.0.0.1");
            try(WebShare web=new WebShare(c,addr,Collections.singletonList(sample))){
                String base=web.path,download=base+sample.id;
                TransferTest.get(web,base+"play/"+sample.id,null,200,sample.bytes,null);
                String head="HEAD "+download+" HTTP/1.1\r\nHost: localhost\r\n\r\n";
                try(Socket peer=new Socket(addr,web.listener.getLocalPort())){
                    peer.setSoTimeout(4000);peer.getOutputStream().write(head.getBytes("US-ASCII"));
                    BufferedReader reader=new BufferedReader(new InputStreamReader(peer.getInputStream()));
                    check(reader.readLine().contains("200 OK"),"HEAD");
                    while(!reader.readLine().isEmpty()){}
                    check(reader.read()==-1,"HEAD body");
                }
                TransferTest.get(web,base+"DiChe.apk",null,200,new File(c.getApplicationInfo().sourceDir).length(),null);
                TransferTest.get(web,download,"10-",206,sample.bytes-10,null);
                check(!row(c,sample).web,"preview or partial");
                TransferTest.get(web,download,"0-9",206,10,null);
                check(row(c,sample).web&&!row(c,sample).phone,"sent only");
            }
            store.flag(sample,"keep",true);
            check(!store.remove(sample),"protected");
            store.flag(sample,"keep",false);
            Movies.Entry changed=new Movies.Entry(sample.id,sample.name,sample.uri,sample.bytes+1,sample.sha);
            check(!store.remove(changed)&&!store.remove(Movies.testClip(c)),"size or origin");
            removed=store.remove(sample);
            check(removed,"delete");
        }finally{
            if(!removed)c.getContentResolver().delete(sample.uri,null,null);
            store.forget(sample);
        }
    }
}
