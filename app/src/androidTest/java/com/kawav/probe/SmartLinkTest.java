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
    static String run(Context c)throws Exception{
        InetAddress addr=null;
        for(InetAddress a:LocalServer.addresses())if(LocalServer.nic(a).startsWith("wlan")){addr=a;break;}
        check(addr!=null,"Wi-Fi");
        String pin=new Pairing.Identity().pin;
        SharedPreferences cars=LinkTrust.store(c,false),phones=LinkTrust.store(c,true);
        String old=cars.getString(pin,null);
        String hash="";
        SplitJob job=new SplitJob(c);
        AtomicReference<String> approval=new AtomicReference<>();
        try{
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
                saved.call("bye",new JSONObject());
                check(!restarted.paired(),"disconnect");
                phones.edit().remove(hash).commit();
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
                check(pair(qr).equals("ready")&&!phones.contains(hash),"session only");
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
            return "PASS smart / probe / approval / trust / restart / rejection / revoke / QR / web heartbeat";
        }finally{
            if(!hash.isEmpty())phones.edit().remove(hash).commit();
            cars.edit().putString(pin,old).commit();
        }
    }
}
