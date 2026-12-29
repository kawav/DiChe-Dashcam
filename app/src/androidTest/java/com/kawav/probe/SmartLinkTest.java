package com.kawav.probe;

import android.content.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Emulator fixture. Only touches the test peer's entry, restoring prior state on exit. */
final class SmartLinkTest {
    static void check(boolean ok,String name)throws IOException{
        if(!ok)throw new IOException("SmartLink: "+name);
    }
    static String pair(Pairing p)throws Exception{return p.call("pair",new JSONObject()).getString("state");}
    static Pairing client(Context c,RemoteServer car)throws Exception{
        return Pairing.nearby(c,car.host,car.pin,car.run);
    }
    static LinkTrust.Saved saved(Context c,boolean car,String id)throws IOException{
        for(LinkTrust.Saved entry:LinkTrust.list(c,car))if(entry.id.equals(id))return entry;
        throw new IOException("Missing saved connection");
    }
    private static void listTest(Context c,boolean car)throws Exception{
        String a=LinkTrust.hash(LinkTrust.random()),b=LinkTrust.hash(LinkTrust.random());
        SharedPreferences store=LinkTrust.store(c,car);
        try{
            store.edit().putString(a,"legacy").apply();
            check(saved(c,car,a).title("Car").startsWith("Car · "),"legacy entry");
            LinkTrust.remember(c,car,a,"first","Test\nUnit","192.168.1.2");
            LinkTrust.Saved first=saved(c,car,a);
            check(first.title("").matches("Test Unit · [A-F0-9]{6}"),"name and suffix");
            LinkTrust.remember(c,car,b,"second","Test Unit","192.168.1.2");
            LinkTrust.remember(c,car,a,"first","Test Unit","192.168.1.3");
            check(saved(c,car,a).suffix.equals(first.suffix)&&saved(c,car,a).ip.endsWith(".3"),"stable name after address change");
            LinkTrust.forget(c,car,b);
            check(!store.contains(b)&&store.contains(a)&&!LinkTrust.details(c,car).contains(b+".ip"),"remove just one");
        }finally{LinkTrust.forget(c,car,a);LinkTrust.forget(c,car,b);}
    }
    static String run(Context c)throws Exception{
        InetAddress addr=null;
        for(InetAddress a:LocalServer.addresses())if(LocalServer.nic(a).startsWith("wlan")){addr=a;break;}
        check(addr!=null,"Wi-Fi");
        String pin=new Pairing.Identity().pin;
        SharedPreferences cars=LinkTrust.store(c,false),phones=LinkTrust.store(c,true);
        String old=cars.getString(pin,null);
        SharedPreferences lan=c.getSharedPreferences("lan",0);
        String last=lan.getString("peer",null);
        SharedPreferences meta=LinkTrust.details(c,false);
        Map<String,?> originalMeta=meta.getAll();
        String suffix="";
        String hash="";
        SplitJob job=new SplitJob(c);
        AtomicReference<String> approval=new AtomicReference<>();
        try{
            listTest(c,true);listTest(c,false);
            cars.edit().remove(pin).commit();
            try(RemoteServer server=new RemoteServer(c,addr,Collections.emptyList(),job,approval::set)){
                Pairing p=client(c,server);
                check(p.call("hello",new JSONObject()).getInt("protocol")==1&&!server.paired(),"probe");
                try{p.call("status",new JSONObject());throw new AssertionError("probe granted access");}
                catch(IOException expected){}
                check(pair(p).equals("waiting")&&p.code.equals(approval.get()),"matching code");
                String original=p.credential;
                hash=LinkTrust.hash(original);
                server.approve(true,true);
                check(pair(p).equals("ready")&&cars.contains(pin)&&phones.contains(hash),"remember");
                p.call("status",new JSONObject());
                check(saved(c,false,pin).device.equals(LinkTrust.deviceName(c))&&saved(c,true,hash).device.equals(LinkTrust.deviceName(c)),"names exchanged");
                suffix=saved(c,false,pin).suffix;
                check(server.seen>0&&server.paired(),"liveness");
                Pairing stranger=client(c,server);
                stranger.credential=LinkTrust.random()+LinkTrust.random();
                stranger.automatic=true;
                check(pair(stranger).equals("manual"),"invalid credential refused");
                check(pair(p).equals("ready"),"original still connected");
            }
            approval.set(null);
            try(RemoteServer restarted=new RemoteServer(c,addr,Collections.emptyList(),job,approval::set)){
                Pairing saved=client(c,restarted);
                saved.automatic=true;
                check(pair(saved).equals("ready")&&approval.get()==null,"resume");
                check(saved(c,false,pin).suffix.equals(suffix),"same name on reconnect");
                saved.call("bye",new JSONObject());
                check(!restarted.paired(),"disconnect");
                LinkTrust.forget(c,true,hash);
                check(pair(saved).equals("manual")&&!restarted.paired(),"revoked");
                saved.automatic=false;
                check(pair(saved).equals("waiting"),"new approval required");
                restarted.approve(false);
                check(pair(saved).equals("denied"),"rejected");
            }
            try(RemoteServer temp=new RemoteServer(c,addr,Collections.emptyList(),job,approval::set)){
                Pairing qr=new Pairing(c,temp.qr);
                check(pair(qr).equals("waiting")&&qr.code.equals(approval.get()),"QR");
                temp.approve(true,false);
                check(pair(qr).equals("ready")&&!phones.contains(hash)&&!cars.contains(pin),"session only");
            }
            try(WebShare web=new WebShare(c,InetAddress.getByName("127.0.0.1"),Collections.singletonList(Movies.testClip(c)))){
                TransferTest.get(web,"/active",null,404,0,null);
                check(!web.visible(),"invalid heartbeat");
                TransferTest.get(web,web.path,null,200,-1,null);
                TransferTest.get(web,web.path+"live.js",null,200,-1,null);
                TransferTest.get(web,web.path+"playing",null,204,0,null);
                check(web.visible()&&web.playing!=0,"playing");
                TransferTest.get(web,web.path+"active",null,204,0,null);
                check(web.visible()&&web.playing==0,"paused");
                web.viewed-=20000;
                check(!web.visible()&&web.live(),"background does not stop sharing");
            }
            return "PASS smart / two saved peers / legacy / names / approval / restart / rejection / revoke / QR / web heartbeat";
        }finally{
            if(!hash.isEmpty())LinkTrust.forget(c,true,hash);
            LinkTrust.forget(c,false,pin);
            SharedPreferences.Editor restore=meta.edit();
            for(Map.Entry<String,?> e:originalMeta.entrySet())if(e.getKey().startsWith(pin+".")){
                if(e.getValue() instanceof Long time)restore.putLong(e.getKey(),time);
                else restore.putString(e.getKey(),(String)e.getValue());
            }
            restore.commit();
            lan.edit().putString("peer",last).commit();
            cars.edit().putString(pin,old).commit();
        }
    }
}
