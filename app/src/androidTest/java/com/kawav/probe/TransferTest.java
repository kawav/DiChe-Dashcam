package com.kawav.probe;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

final class TransferTest {
    static void check(boolean ok) throws Exception { if(!ok) throw new IOException("Unexpected sharing result"); }
    static void get(WebShare share,String path,String range,int status,long length,MessageDigest digest) throws Exception {
        try(Socket s=new Socket(share.listener.getInetAddress(),share.listener.getLocalPort())){
            s.setSoTimeout(20000);
            String req="GET "+path+" HTTP/1.1\r\nHost: "+share.host+"\r\n"+(range==null?"":"Range: bytes="+range+"\r\n")+"\r\n";
            s.getOutputStream().write(req.getBytes(StandardCharsets.US_ASCII));
            InputStream in=new BufferedInputStream(s.getInputStream());
            StringBuilder header=new StringBuilder();
            while(true){
                int c=in.read();check(c!=-1 && header.length()<8192);header.append((char)c);
                if(c=='\n' && header.toString().endsWith("\r\n\r\n"))break;
            }
            check(header.toString().startsWith("HTTP/1.1 "+status+" "));
            long total=0;byte[] buf=new byte[65536];
            for(int n;(n=in.read(buf))!=-1;){if(digest!=null)digest.update(buf,0,n);total+=n;}
            check(total==length || (length==-1 && total>0));
        }
    }
    static String run(Context ctx) throws Exception {
        File test=File.createTempFile("share-test",".tmp",ctx.getCacheDir());
        try {
            int size=181*1024*1024;
            MessageDigest original=MessageDigest.getInstance("SHA-256");
            Random r=new Random(42);
            try(FileOutputStream out=new FileOutputStream(test)){
                byte[] buf=new byte[65536];
                for(int i=0;i<size;i+=buf.length){r.nextBytes(buf);out.write(buf);original.update(buf);}
            }
            String hash=Movies.hex(original.digest());
            Movies.Entry item=new Movies.Entry("test","test.mp4",Uri.fromFile(test),size,hash);
            WebShare share=new WebShare(ctx,InetAddress.getByName("127.0.0.1"),Collections.singletonList(item));
            try {
                String path=share.path+item.id;
                get(share,share.path,null,200,-1,null);
                get(share,"/other",null,404,0,null);
                get(share,path,"-9",206,9,null);
                get(share,path,"1-0",416,0,null);
                get(share,path,size+"-",416,0,null);
                MessageDigest sink=MessageDigest.getInstance("SHA-256");
                get(share,path,"0-1234566",206,1234567,sink);
                get(share,path,"1234567-",206,size-1234567,sink);
                check(hash.equals(Movies.hex(sink.digest())));
                get(share,path,null,200,size,sink);
                check(hash.equals(Movies.hex(sink.digest())));
            } finally {share.close();}
            check(!share.live());
            return "PASS 181 MiB + SHA256 HTTP 200/206/404/416";
        } finally {test.delete();}
    }
}
