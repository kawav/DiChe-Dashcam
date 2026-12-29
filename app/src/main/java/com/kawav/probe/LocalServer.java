package com.kawav.probe;

import android.content.Context;
import java.util.concurrent.atomic.AtomicInteger;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ServerSocketFactory;

abstract class LocalServer implements Closeable {
    static List<InetAddress> addresses() throws SocketException {
        List<InetAddress> result=new ArrayList<>();
        for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if(!n.isUp() || n.isLoopback() || n.isPointToPoint() || rank(n.getName())<0) continue;
            for(InetAddress a:Collections.list(n.getInetAddresses())) {
                if(a instanceof Inet4Address && a.isSiteLocalAddress()) result.add(a);
            }
        }
        return result;
    }
    static int rank(String name){
        String n=name.toLowerCase(Locale.ROOT);
        if(n.matches("(rmnet|ccmni|pdp|wwan|tun|tap|wg|ipsec|vpn|p2p|dummy|v4-|clat|usbmodem).*"))return -1;
        if(n.matches("(swlan|softap|ap|wlan[1-9]|bridge|br[0-9]).*"))return 0;
        if(n.startsWith("wlan")||n.startsWith("wifi"))return 1;
        if(n.startsWith("eth"))return 2;
        return 3;
    }
    static String nic(InetAddress a){
        try {return NetworkInterface.getByInetAddress(a).getName();}catch(Exception e){return "";}
    }
    static String network(InetAddress a){
        String ip=a.getHostAddress();
        return nic(a)+"/"+ip.substring(0,ip.lastIndexOf('.')+1);
    }
    static List<InetAddress> candidates(Context c)throws SocketException{
        List<InetAddress> list=addresses();
        String last=c.getSharedPreferences("lan",0).getString("last","");
        String ip=c.getSharedPreferences("lan",0).getString("ip","");
        Map<InetAddress,Integer> ranks=new HashMap<>();
        for(InetAddress a:list){
            int score=last.equals(network(a))?(ip.equals(a.getHostAddress())?-3:-2):rank(nic(a));
            Events.record(c,"候选接口 "+nic(a)+" priority="+score);
            ranks.put(a,score);
        }
        Collections.sort(list,(a,b)->Integer.compare(ranks.get(a),ranks.get(b)));
        return list;
    }
    final AtomicInteger transfers=new AtomicInteger();
    volatile boolean reached;
    synchronized void connected(){
        if(reached)return;
        reached=true;
        if(address.isLoopbackAddress())return;
        ctx.getSharedPreferences("lan",0).edit().putString("last",network(address)).putString("ip",address.getHostAddress()).apply();
        Events.record(ctx,"首次接入 "+iface);
    }
    boolean transferring(){return transfers.get()>0;}
    private LocalServer attached;
    synchronized void attach(LocalServer other){
        if(!live())other.close();else attached=other;
    }
    final String token=UUID.randomUUID().toString().replace("-","");
    final Context ctx;
    final ServerSocket listener;
    final InetAddress address;
    final String iface;
    final String host;
    private final Set<Socket> active=Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final ExecutorService pool=Executors.newFixedThreadPool(8);
    LocalServer(Context c,InetAddress addr,ServerSocketFactory factory) throws IOException {
        ctx=c.getApplicationContext();
        listener=factory.createServerSocket(0,4,addr);
        listener.setSoTimeout(1000);
        address=addr;iface=nic(addr);
        host=addr.getHostAddress()+":"+listener.getLocalPort();
    }
    final void start() {
        Events.record(ctx,"开启 "+getClass().getSimpleName()+" "+iface);
        new Thread(()->{
            try {
                while(live()) {
                    if(!address.isLoopbackAddress()&&!addresses().contains(address))break;
                    try {
                        Socket s=listener.accept();
                        if(!live() || active.size()>=8) {s.close(); continue;}
                        active.add(s);
                        if(!live()) {active.remove(s);s.close();continue;}
                        pool.execute(()->{
                            try(Socket peer=s) {
                                peer.setSoTimeout(15000);
                                if(live()) serve(peer);
                            } catch(Exception e){if(live()) {
                                Events.failure(ctx,"处理连接",e);
                            }}
                            finally {active.remove(s);}
                        });
                    } catch(SocketTimeoutException ignored) {}
                }
            } catch(Exception e){if(live()) Events.failure(ctx,"监听失败",e);}
            finally {close();}
        },"BYD-listen").start();
    }
    abstract void serve(Socket peer) throws Exception;
    boolean live(){return !listener.isClosed();}
    @Override public synchronized void close() {
        if(!listener.isClosed()) Events.record(ctx,"关闭 "+getClass().getSimpleName());
        try{listener.close();}catch(IOException ignored){}
        for(Socket s:active) try{s.close();}catch(IOException ignored){}
        pool.shutdownNow();
        if(attached!=null)attached.close();
    }
    void send(InputStream in,OutputStream out,long length) throws IOException {
        send(in,out,length,null);
    }
    void send(InputStream in,OutputStream out,long length,java.util.concurrent.atomic.AtomicLong progress) throws IOException {
        transfers.incrementAndGet();
        try {
            byte[] buffer=new byte[65536];
            long remaining=length;
            while(remaining>0 && live()) {
                int n=in.read(buffer,0,(int)Math.min(remaining,buffer.length));
                if(n<0) throw new EOFException();
                out.write(buffer,0,n);remaining-=n;
                if(progress!=null)progress.set(length-remaining);
            }
            if(remaining>0)throw new InterruptedIOException();
            out.flush();
            Events.record(ctx,"发送完成 bytes="+(length-remaining));
        }finally{transfers.decrementAndGet();}
    }
}
