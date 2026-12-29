package com.kawav.probe;

import android.content.Context;
import java.io.File;
import java.util.Arrays;
import java.util.UUID;

/** Exercise the same draft logic as both pickers without touching saved folders or grants. */
final class AccessTest {
    private static void check(boolean ok,String detail){
        if(!ok)throw new AssertionError(detail);
    }
    static String run(Context ctx)throws Exception {
        StorageIndex index=new StorageIndex(ctx);
        check(!AccessGuide.needsAccess(null),"Do not prompt during startup");
        check(AccessGuide.needsAccess(index)==!index.access,"Initial permission state");
        index.opened=1;
        check(!AccessGuide.needsAccess(index),"An empty readable folder is authorized");
        RecordingSources switches=new RecordingSources();
        check(switches.enabled(0)==0&&switches.enabled(7)==7,"Permission defaults");
        for(int i:RecordingSources.ORDER){
            switches.setEnabled(i,false);
            check(switches.enabled(7)==(7^(1<<i))&&switches.enabled(1<<i)==0,"Disable source");
            switches.setEnabled(i,true);
        }
        File parent=new File(ctx.getCacheDir().getCanonicalFile(),"Recorder-"+UUID.randomUUID());
        File normal=new File(parent,"Normal"),event=new File(parent,"Event");
        check(parent.mkdir(),"Create fixture");
        try{
            RecordingSources draft=new RecordingSources();
            draft.value[0]="previous";
            check(draft.bindRecorder(ctx,parent.getPath())==0,"Unrelated folder accepted");
            check(normal.mkdir(),"Create Normal");
            RecordingSources limited=new RecordingSources();
            limited.setEnabled(1,false);
            check(limited.bindTarget(ctx,RecordingSources.RECORDER,parent.getPath())==2,"Normal-only card");
            check(limited.enabled(2)==0,"Keep explicit opt-out on reauthorization");
            check(draft.bindRecorder(ctx,parent.getPath())==1,"Normal only");
            check(Arrays.equals(draft.value,new String[]{"previous",normal.getPath(),""}),"Lost other source");
            check(event.mkdir(),"Create Event");
            check(draft.bindRecorder(ctx,parent.getPath())==2,"Both directories");
            check(draft.bindRecorder(ctx,event.getPath())==0,"Child accepted as parent");
            check(Arrays.equals(draft.value,new String[]{event.getPath(),normal.getPath(),""}),"Incorrect source mapping");
            File sentry=new File(parent,"SentryMode"),evt=new File(sentry,"EVT");
            try{
                check(evt.mkdirs(),"EVT fixture");
                RecordingSources grouped=new RecordingSources();
                check(grouped.bindTarget(ctx,RecordingSources.RECORDER,parent.getPath())==3,"Recorder group");
                check(grouped.value[2].isEmpty(),"Recorder must not include nested sentry");
                check(grouped.bindTarget(ctx,RecordingSources.SENTRY,sentry.getPath())==4,"Sentry group");
                String[] expected={event.getPath(),normal.getPath(),evt.getPath()};
                check(Arrays.equals(grouped.value,expected),"Two independent groups");
                check(grouped.bindTarget(ctx,RecordingSources.RECORDER,sentry.getPath())==0,"Wrong group");
                check(grouped.bindTarget(ctx,RecordingSources.SENTRY,normal.getPath())==0,"Wrong child");
                check(grouped.bindTarget(ctx,1,event.getPath())==0,"Wrong custom slot");
                check(grouped.bindTarget(ctx,RecordingSources.SENTRY,evt.getPath())==4,"Direct EVT");
                check(grouped.bindTarget(ctx,RecordingSources.RECORDER,event.getPath())==1,"Direct Event");
                check(Arrays.equals(grouped.value,expected),"Unrelated mappings must survive");
                check(draft.discover(ctx,parent.getPath())==3,"Combined parent");
                for(File file:new File[]{normal,event,sentry,evt})check(draft.discover(ctx,file.getPath())==1,"Direct binding");
                check(draft.value[2].equals(evt.getPath()),"EVT source");
                check(!draft.overlap(ctx),"Separate folders");
                draft.value[2]="";draft.value[0]=evt.getPath();draft.migrate();
                check(draft.value[0].isEmpty()&&draft.value[2].equals(evt.getPath()),"Migrate EVT");
                draft.value[0]=evt.getPath();check(draft.overlap(ctx),"Duplicate EVT");
                check(ClipInfo.recorded("2026-11-03-15-16-17.mp4")==ClipInfo.recorded("EVT_20261103_151617_L.mp4"),"Date");
                java.util.List<StorageIndex.Item> rows=new java.util.ArrayList<>();
                for(String group:RecordingSources.TYPES)rows.add(new StorageIndex.Item(null,"video.mp4",group,1,1,"test"));
                for(int mask=1;mask<=7;mask++){
                    org.json.JSONObject req=new org.json.JSONObject().put("three",true).put("axis",true).put("filter",mask);
                    Timeline local=Timeline.local(rows,mask,"");
                    Timeline remote=Timeline.remote(Timeline.page(rows,req),"");
                    check(local.times.size()==Integer.bitCount(mask)&&local.times.equals(remote.times)&&remote.sentry==1,"3-way filter "+mask);
                }
                check(Timeline.page(rows,new org.json.JSONObject().put("filter",1)).getInt("total")==2,"Legacy event filter");
            }finally{evt.delete();sentry.delete();}
            for(String key:new String[]{AccessGuide.CANCELLED,AccessGuide.REFUSED,
                    AccessGuide.WRONG,AccessGuide.UNREADABLE,AccessGuide.NO_SETTINGS,AccessGuide.NO_PICKER})
                check(!UiText.get(2,key).equals(key),"Missing translation");
            return "PASS access, allFiles="+index.access;
        }finally{
            normal.delete();event.delete();parent.delete();
        }
    }
}
