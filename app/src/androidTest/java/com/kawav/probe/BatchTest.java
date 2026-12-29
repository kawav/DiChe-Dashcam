package com.kawav.probe;

import android.content.Context;
import android.net.Uri;
import com.kawav.probe.StorageIndex.Item;
import java.io.*;
import java.util.*;

/** Only these synthetic, private cache files may be deleted by this test. */
final class BatchTest {
    private static void require(boolean ok,String msg)throws IOException{if(!ok)throw new IOException(msg);}
    private static File make(File root,String name,long modified)throws IOException{
        File f=new File(root,name);
        require(f.createNewFile(),"collision");
        try(FileOutputStream s=new FileOutputStream(f)){s.write(new byte[]{1,2,3,4});}
        require(f.setLastModified(modified),"timestamp");
        return f;
    }
    private static Item item(File root,File f,String group){
        return new Item(Uri.fromFile(f),f.getName(),group,f.lastModified(),f.length(),"fixture",root.getAbsolutePath());
    }
    static String run(Context c)throws Exception{
        File root=new File(c.getCacheDir(),"selection-"+UUID.randomUUID()).getCanonicalFile();
        require(root.mkdir(),"test dir");
        try{
            long now=System.currentTimeMillis(),old=now-360000;
            List<Item> rows=new ArrayList<>();
            for(int i=0;i<65;i++)rows.add(item(root,make(root,"clip"+i+".mp4",old-i*1000),i==4?"Event":"Normal"));
            File recent=make(root,"new.mp4",now),output=make(root,"saved.mp4",old);
            rows.add(item(root,recent,"Normal"));rows.add(item(root,output,"Normal"));
            rows.add(new Item(null,"remote.mp4","Normal",old,4,"remote"));
            rows.add(new Item(Uri.fromFile(output),"single.mp4","Normal",old,4,""));
            rows.add(item(root,new File(root,"clip1.mp4"),"Normal"));
            List<Movies.Entry> exports=Collections.singletonList(new Movies.Entry("test",output.getName(),Uri.fromFile(output),4,""));
            RecordingBatch b=new RecordingBatch(rows,Timeline.local(rows,3,""),exports,now);
            require(b.eligible.size()==65&&b.blocked.size()==5,"exclusions");
            RecordingBatch filtered=new RecordingBatch(rows,Timeline.local(rows,2,""),exports,now);
            require(filtered.eligible.size()==64&&!filtered.eligible.contains(rows.get(4)),"filter");
            b.tap(rows.get(62));b.beginOrCancelRange();
            require(b.anchor==rows.get(62),"one tap range");
            b.tap(rows.get(2));
            require(b.picked.size()==61&&b.selected().get(0)==rows.get(2),"reverse and offscreen");
            b.picked.clear();
            for(int i=0;i<5;i++)b.tap(rows.get(i));
            RecordingBatch.Progress silent=(n,total)->{};
            RecordingBatch.Plan p=b.prepare(c,b.selected(),silent);
            require(p.checked.size()==5,"preflight");
            File first=new File(root,"clip0.mp4");
            require(first.renameTo(new File(root,"old-copy")),"move original");
            make(root,"clip0.mp4",old); // Same name, size and mtime. Inode is different.
            File second=new File(root,"clip1.mp4");
            try(FileOutputStream s=new FileOutputStream(second,true)){s.write(8);}
            b.execute(c,p,silent);
            require(p.deleted.size()==3&&p.skipped==2&&first.exists()&&second.exists()&&recent.exists()&&output.exists(),"changed");
            require(!new File(root,"clip2.mp4").exists()&&!new File(root,"clip4.mp4").exists(),"delete");
            b.picked.clear();b.picked.addAll(rows.subList(5,10));
            RecordingBatch.Plan interrupted=b.prepare(c,b.selected(),silent);
            b.execute(c,interrupted,(n,total)->b.stop=true);
            require(interrupted.deleted.size()==1&&new File(root,"clip6.mp4").exists(),"stop");
            b.stop=false;
            Item outside=item(new File(root,"other"),first,"Normal");
            RecordingBatch other=new RecordingBatch(Collections.singletonList(outside),
                    Timeline.local(Collections.singletonList(outside),3,""),exports,now);
            other.tap(outside);
            require(other.prepare(c,other.selected(),silent).checked.isEmpty(),"outside root");
            require(first.exists(),"outside must survive");
            return "PASS batch: scope, exclusions, filters, reverse range, replacement, mutation, cancellation, deletion";
        }finally{
            File[] made=root.listFiles();
            if(made!=null)for(File f:made)f.delete();
            root.delete();
        }
    }
}
