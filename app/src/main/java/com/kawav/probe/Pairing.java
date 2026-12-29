package com.kawav.probe;

import android.content.Context;
import android.security.keystore.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import javax.net.ssl.*;
import org.json.*;

/** QR pins a vehicle certificate for one session. Never modifies process-wide trust settings. */
final class Pairing {
    private static final String ALIAS="byd-link-v2";
    private static String fingerprint(X509Certificate cert) throws GeneralSecurityException {
        return Movies.hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
    }
    static final class Identity {
        final SSLServerSocketFactory factory;
        final String pin;
        Identity() throws Exception {
            KeyStore store=KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if(!store.containsAlias(ALIAS)) {
                KeyPairGenerator gen=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
                gen.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                        // Conscrypt computes the handshake digest before passing it to the Keystore signer.
                        .setDigests(KeyProperties.DIGEST_NONE,KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512).build());
                gen.generateKeyPair();
            }
            pin=fingerprint((X509Certificate)store.getCertificate(ALIAS));
            // Restrict TLS to this identity even when the app has other keys in AndroidKeyStore.
            X509Certificate cert=(X509Certificate)store.getCertificate(ALIAS);
            PrivateKey key=(PrivateKey)store.getKey(ALIAS,null);
            X509KeyManager km=new X509KeyManager(){
                public String[] getClientAliases(String type,Principal[] issuers){return null;}
                public String chooseClientAlias(String[] types,Principal[] issuers,Socket s){return null;}
                public String[] getServerAliases(String type,Principal[] issuers){return "EC".equals(type)?new String[]{ALIAS}:null;}
                public String chooseServerAlias(String type,Principal[] issuers,Socket s){return "EC".equals(type)?ALIAS:null;}
                public PrivateKey getPrivateKey(String id){return ALIAS.equals(id)?key:null;}
                public X509Certificate[] getCertificateChain(String id){return ALIAS.equals(id)?new X509Certificate[]{cert}:null;}
            };
            SSLContext context=SSLContext.getInstance("TLS");
            context.init(new KeyManager[]{km},null,null);
            factory=context.getServerSocketFactory();
        }
    }
    static JSONObject read(InputStream in,int max) throws Exception {
        DataInputStream src=new DataInputStream(in);
        int size=src.readInt();
        if(size<2 || size>max) throw new IOException("消息过大");
        byte[] data=new byte[size];src.readFully(data);
        return new JSONObject(new String(data,StandardCharsets.UTF_8));
    }
    static void write(OutputStream out,JSONObject data) throws Exception {
        byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
        DataOutputStream dest=new DataOutputStream(out);
        dest.writeInt(bytes.length);dest.write(bytes);dest.flush();
    }
    final String client=UUID.randomUUID().toString();
    final String token,run,pin;
    volatile String code;
    String credential;
    private boolean remembered,sendName;
    boolean discovered,automatic;
    long latency;
    final InetSocketAddress address;
    final SSLSocketFactory factory;
    final Context ctx;
    Pairing(Context c,String qr) throws Exception {
        if(!qr.matches("byd1\\|[0-9.]{7,15}:\\d{1,5}\\|[a-f0-9]{32}\\|[a-f0-9]{64}\\|[a-f0-9]{8}"))
            throw new IOException("请扫描车机上的 Android 配对码");
        String[] parts=qr.split("\\|");
        String[] ip=parts[1].split(":");
        InetAddress a=InetAddress.getByName(ip[0]);
        if(!(a instanceof Inet4Address) || !a.isSiteLocalAddress() || !a.getHostAddress().equals(ip[0])) throw new IOException("无效地址");
        address=new InetSocketAddress(a,Integer.parseInt(ip[1]));
        ctx=c.getApplicationContext();token=parts[2];code=client.substring(0,6);run=parts[4];
        pin=parts[3];
        credential=LinkTrust.known(ctx,pin);
        remembered=!credential.isEmpty();
        if(credential.isEmpty())credential=LinkTrust.random()+LinkTrust.random();
        SSLContext ssl=SSLContext.getInstance("TLS");
        ssl.init(null,new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] certs,String auth) throws CertificateException {throw new CertificateException();}
            public void checkServerTrusted(X509Certificate[] chain,String auth) throws CertificateException {
                try {
                    if(chain.length==0 || !parts[3].equals(fingerprint(chain[0]))) throw new CertificateException("车机身份不符");
                } catch(GeneralSecurityException e){throw new CertificateException(e);}
            }
        }},null);
        factory=ssl.getSocketFactory();
    }
    static Pairing nearby(Context ctx,String host,String pin,String run) throws Exception {
        Pairing link=new Pairing(ctx,"byd1|"+host+"|"+LinkTrust.random()+"|"+pin+"|"+run);
        link.discovered=true;
        link.code=LinkTrust.code(pin,run,link.client,link.credential);
        return link;
    }
    private void connect(SSLSocket socket,int timeout)throws IOException{
        ConnectionMonitor.route(ctx,address.getAddress(),socket);
        socket.connect(address,timeout);
    }
    interface Frames {boolean show(long ms,byte[] jpeg);}
    final class Stream implements AutoCloseable {
        private final SSLSocket socket;
        Stream()throws IOException{socket=(SSLSocket)factory.createSocket();}
        void play(int id,long start,long end,int rate,Frames frames)throws Exception{
            connect(socket,5500);socket.setSoTimeout(9000);socket.startHandshake();
            write(socket.getOutputStream(),new JSONObject().put("op","stream").put("client",client).put("token",token)
                    .put("item",id).put("position",start).put("end",end).put("rate",rate));
            DataInputStream in=new DataInputStream(socket.getInputStream());
            JSONObject ack=read(in,4096);
            if(!ack.optBoolean("stream")||ack.optInt("rate",PlaybackRate.NORMAL)!=rate)throw new IOException();
            while(true){
                int size=in.readInt();
                if(size==0)return;
                if(size<0||size>1024*1024)throw new IOException();
                long ms=in.readLong();
                byte[] jpeg=new byte[size];in.readFully(jpeg);
                if(!frames.show(ms,jpeg))return;
            }
        }
        public void close(){try{socket.close();}catch(IOException ignored){}}
    }
    JSONObject call(String action,JSONObject body) throws Exception {return call(action,body,null);}
    JSONObject call(String action,JSONObject body,Archive.Progress progress) throws Exception {
        try(SSLSocket socket=(SSLSocket)factory.createSocket()) {
            boolean probe=action.equals("hello");
            boolean auth=action.equals("pair");
            int timeout=probe?1800:auth||action.equals("status")?3000:5500;
            connect(socket,timeout);
            socket.setSoTimeout(timeout==5500?20000:timeout);
            socket.startHandshake();
            if(auth)body.put("credential",credential).put("auto",automatic).put("run",run);
            boolean naming=sendName&&"status".equals(action);
            if(naming)body.put("device",LinkTrust.deviceName(ctx));
            write(socket.getOutputStream(),probe?new JSONObject().put("op","hello").put("run",run):
                    body.put("op",auth&&discovered?"join":action).put("token",token).put("client",client));
            InputStream in=socket.getInputStream();
            JSONObject reply=read(in,1024*1024);
            if(reply.has("error")) throw new IOException(reply.getString("error"));
            if(naming)sendName=false;
            if(auth&&reply.optBoolean("smart")){
                code=LinkTrust.code(pin,run,client,credential);
                if("ready".equals(reply.optString("state")))synchronized(LinkTrust.class){
                    // A delayed reply from a forgotten connection must not restore it.
                    if(remembered&&!credential.equals(LinkTrust.known(ctx,pin)))throw new IOException("配对已结束，请重新选择车机");
                    if(reply.optBoolean("remember")){
                        LinkTrust.remember(ctx,false,pin,credential,reply.optString("device"),address.getAddress().getHostAddress());
                        remembered=true;sendName=reply.has("device");
                    }else if(remembered){
                        LinkTrust.forget(ctx,false,pin);remembered=false;
                    }
                }
            }
            if(action.equals("download")) {
                Movies.Entry saved=Movies.publish(ctx,"Mobile",in,reply.getLong("bytes"),reply.getString("sha"),progress);
                if(reply.optBoolean("receipt"))try{
                    call("receipt",new JSONObject().put("id",reply.getString("id")).put("sha",saved.sha));
                }catch(Exception e){Events.failure(ctx,"手机已保存，回执失败",e);}
            }
            return reply;
        }
    }
}
