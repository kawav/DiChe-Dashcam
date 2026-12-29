package com.kawav.probe;

import android.content.Context;
import android.net.nsd.*;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Solicited discovery only. A multicast query contains no device or user data.
 * Only a pinned TLS round trip can promote a reply to the nearby list. */
final class DeviceDiscovery implements Closeable {
    private static final int PORT=43726;
    private static final String TYPE="_diche._udp.",QUERY="DiChe/1?",REPLY="DiChe/1!";
    interface Listener {
        void reachable(Pairing link);
        void issue(String message);
        void betterAddress(InetAddress addr);
    }
    private final Context ctx;
    private final RemoteServer car;
    private final Listener listener;
    private final ExecutorService probes=Executors.newSingleThreadExecutor();
    private final Map<String,Long> attempts=new LinkedHashMap<>();
    private final Set<InetAddress> fallback=Collections.synchronizedSet(new HashSet<>());
    private final NsdManager nsd;
    private NsdManager.RegistrationListener registration;
    private NsdManager.DiscoveryListener search;
    private volatile MulticastSocket socket;
    private volatile boolean stopped;
    private volatile String error="";
    private String endpoint="";
    DeviceDiscovery(Context c,RemoteServer server,Listener listener){
        ctx=c.getApplicationContext();car=server;this.listener=listener;
        nsd=ctx.getSystemService(NsdManager.class);
        new Thread(this::run,"DiChe-discovery").start();
    }
    private void warn(String msg){
        if(!stopped&&!error.equals(msg)){error=msg;listener.issue(msg);}
    }
    private synchronized void startNsd(){
        if(stopped||nsd==null)return;
        try{
            if(car!=null){
                NsdServiceInfo info=new NsdServiceInfo();
                info.setServiceName("DiChe-"+car.run);info.setServiceType(TYPE);info.setPort(PORT);
                registration=new NsdManager.RegistrationListener(){
                    public void onServiceRegistered(NsdServiceInfo i){}
                    public void onRegistrationFailed(NsdServiceInfo i,int e){}
                    public void onServiceUnregistered(NsdServiceInfo i){}
                    public void onUnregistrationFailed(NsdServiceInfo i,int e){}
                };
                nsd.registerService(info,NsdManager.PROTOCOL_DNS_SD,registration);
            }else{
                search=new NsdManager.DiscoveryListener(){
                    public void onDiscoveryStarted(String t){}
                    public void onDiscoveryStopped(String t){}
                    public void onStartDiscoveryFailed(String t,int e){}
                    public void onStopDiscoveryFailed(String t,int e){}
                    public void onServiceLost(NsdServiceInfo i){}
                    public void onServiceFound(NsdServiceInfo i){
                        if(stopped||!i.getServiceName().startsWith("DiChe-"))return;
                        try{nsd.resolveService(i,new NsdManager.ResolveListener(){
                            public void onResolveFailed(NsdServiceInfo s,int e){}
                            public void onServiceResolved(NsdServiceInfo s){
                                InetAddress ip=s.getHost();
                                if(!stopped&&ip instanceof Inet4Address&&ip.isSiteLocalAddress()&&fallback.size()<12)fallback.add(ip);
                            }
                        });}catch(RuntimeException ignored){}
                    }
                };
                nsd.discoverServices(TYPE,NsdManager.PROTOCOL_DNS_SD,search);
            }
        }catch(RuntimeException unavailable){Events.failure(ctx,"NSD 不可用",unavailable);}
    }
    private synchronized void stopNsd(){
        try{
            if(search!=null)nsd.stopServiceDiscovery(search);
            if(registration!=null)nsd.unregisterService(registration);
        }catch(RuntimeException ignored){}
        search=null;registration=null;
    }
    @Override public void close(){
        stopped=true;
        MulticastSocket s=socket;if(s!=null)s.close();
        probes.shutdownNow();stopNsd();
    }
    private void run(){
        WifiManager.MulticastLock lock=null;
        try{
            try{
                lock=ctx.getSystemService(WifiManager.class).createMulticastLock("DiChe:link");
                lock.acquire();
            }catch(RuntimeException ignored){}
            startNsd();
            if(car==null){
                List<LinkTrust.Saved> saved=LinkTrust.list(ctx,false);
                String last=saved.isEmpty()?"":saved.get(0).ip;
                if(last.isEmpty())last=ctx.getSharedPreferences("lan",0).getString("peer","");
                if(last.matches("[0-9.]{7,15}")){
                    InetAddress cached=InetAddress.getByName(last);
                    if(cached.isSiteLocalAddress())fallback.add(cached);
                }
            }
            while(!stopped){
                try{exchange();}
                catch(Exception e){
                    if(!stopped){
                        Events.failure(ctx,"自动发现",e);
                        warn(e instanceof SecurityException?ConnectionMonitor.PERMISSION:"自动发现不可用，请改用扫码");
                        Thread.sleep(3000);
                    }
                }
            }
        }catch(Exception ignored){}
        finally{stopNsd();if(lock!=null&&lock.isHeld())lock.release();}
    }
    private void exchange()throws Exception{
        InetAddress group=InetAddress.getByName("239.255.43.26");
        try(MulticastSocket s=new MulticastSocket(null);
            DatagramSocket sender=car==null?null:new DatagramSocket(new InetSocketAddress(car.address,0))){
            socket=s;
            s.setReuseAddress(true);s.setBroadcast(true);s.setTimeToLive(1);
            s.bind(new InetSocketAddress(car==null?0:PORT));s.setSoTimeout(450);
            long next=0;
            List<InetAddress> local=Collections.emptyList();
            Set<String> joined=new HashSet<>();
            byte[] bytes=new byte[256];
            while(!stopped){
                long now=SystemClock.elapsedRealtime();
                if(now>=next){
                    next=now+2000;
                    local=LocalServer.addresses();
                    boolean wireless=ConnectionMonitor.wifi(ctx);
                    for(InetAddress a:local)if(LocalServer.rank(LocalServer.nic(a))<2)wireless=true;
                    if(car==null&&!wireless)
                        warn(ConnectionMonitor.OFFLINE);
                    else if(error.equals(ConnectionMonitor.OFFLINE))warn("");
                    for(InetAddress a:local){
                        NetworkInterface nic=NetworkInterface.getByInetAddress(a);
                        if(nic==null)continue;
                        try{
                            if(car!=null){
                                if(joined.add(nic.getName()))s.joinGroup(new InetSocketAddress(group,PORT),nic);
                            }else{
                                s.setNetworkInterface(nic);
                                send(s,group,PORT,QUERY);
                                for(InterfaceAddress ia:nic.getInterfaceAddresses()){
                                    if(ia.getBroadcast()!=null&&ia.getAddress().equals(a))send(s,ia.getBroadcast(),PORT,QUERY);
                                }
                            }
                        }catch(IOException ignored){}
                    }
                    if(car==null){
                        synchronized(fallback){for(InetAddress address:fallback)send(s,address,PORT,QUERY);}
                    }
                }
                DatagramPacket p=new DatagramPacket(bytes,bytes.length);
                try{s.receive(p);}catch(SocketTimeoutException timeout){continue;}
                InetAddress source=p.getAddress();
                if(!(source instanceof Inet4Address)||!source.isSiteLocalAddress()||local.contains(source))continue;
                String data=new String(bytes,0,p.getLength(),StandardCharsets.US_ASCII);
                if(car!=null&&QUERY.equals(data)&&car.live()){
                    InetAddress match=best(local,source);
                    if(match==null)continue;
                    if(!match.equals(car.address)&&!car.paired()&&!car.pending())listener.betterAddress(match);
                    else send(sender,source,p.getPort(),REPLY+car.run+" "+car.listener.getLocalPort()+" "+car.pin);
                }else if(car==null&&data.startsWith(REPLY)&&best(local,source)!=null){
                    String payload=data.substring(REPLY.length());
                    if(payload.matches("[a-f0-9]{8} [0-9]{1,5} [a-f0-9]{64}"))probe(source,payload.split(" "));
                }
            }
        }
    }
    static InetAddress best(List<InetAddress> local,InetAddress peer)throws SocketException{
        InetAddress best=null;int longest=0;
        for(InetAddress a:local){
            NetworkInterface nic=NetworkInterface.getByInetAddress(a);
            if(nic==null)continue;
            for(InterfaceAddress ia:nic.getInterfaceAddresses()){
                int bits=ia.getNetworkPrefixLength();
                if(bits<=longest||!a.equals(ia.getAddress()))continue;
                int mask=-1<<(32-bits);
                int mine=java.nio.ByteBuffer.wrap(a.getAddress()).getInt();
                int other=java.nio.ByteBuffer.wrap(peer.getAddress()).getInt();
                if((mine&mask)==(other&mask)){best=a;longest=bits;}
            }
        }
        return best;
    }
    private static void send(DatagramSocket s,InetAddress address,int port,String msg){
        byte[] data=msg.getBytes(StandardCharsets.US_ASCII);
        try{s.send(new DatagramPacket(data,data.length,address,port));}catch(IOException ignored){}
    }
    private void probe(InetAddress source,String[] fields){
        String host=source.getHostAddress()+":"+fields[1];
        long now=SystemClock.elapsedRealtime();
        Iterator<Long> it=attempts.values().iterator();
        while(it.hasNext())if(now-it.next()>=3000)it.remove();
        if(attempts.size()>=8||attempts.containsKey(host)||stopped)return;
        attempts.put(host,now);
        probes.execute(()->{
            if(stopped)return;
            try{
                Pairing link=Pairing.nearby(ctx,host,fields[2],fields[0]);
                long start=SystemClock.elapsedRealtime();
                org.json.JSONObject reply=link.call("hello",new org.json.JSONObject());
                if(!fields[0].equals(reply.optString("run"))||reply.optInt("protocol")!=1){warn(ConnectionMonitor.VERSION);return;}
                link.latency=SystemClock.elapsedRealtime()-start;
                if(stopped)return;
                if(!endpoint.equals(host)){
                    endpoint=host;Events.record(ctx,"自动发现 TLS 已验证");
                }
                listener.reachable(link);
            }catch(Exception e){if(!stopped){if(error.isEmpty())Events.failure(ctx,"发现验证",e);warn(ConnectionMonitor.reason(ctx,e));}}
        });
    }
}
