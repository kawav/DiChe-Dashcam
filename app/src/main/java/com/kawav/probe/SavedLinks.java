package com.kawav.probe;

import android.app.AlertDialog;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** The Connect page and the Settings shortcut share the same per-device removal flow. */
final class SavedLinks {
    private final HomeActivity h;
    private final SmartLink smart;
    private LinearLayout rows;
    private Button toggle;
    private Boolean expanded;
    private int revision;
    private String active="";
    private boolean connected;

    SavedLinks(HomeActivity home,SmartLink smart){h=home;this.smart=smart;}
    private String t(String s){return h.t(s);}
    void reset(){rows=null;toggle=null;}
    void attach(LinearLayout parent){
        LinearLayout title=h.group(parent,true,false);
        title.setGravity(Gravity.CENTER_VERTICAL);
        h.text(title,h.car?"手机互联":"连接车机",24,h.INK,true);
        toggle=h.button(title,"已保存的连接",false,()->{
            expanded=rows.getVisibility()!=View.VISIBLE;
            draw();
        });
        rows=h.group(parent,false,false);
        draw();
    }
    private String current(){
        if(!h.car)return h.phone==null?"":h.phone.pin;
        return h.server instanceof RemoteServer r?r.peer():"";
    }
    private boolean online(){
        if(!h.car)return h.phone!=null&&!h.waiting&&!smart.lost;
        return h.server instanceof RemoteServer r&&r.paired()&&ConnectionMonitor.recent(r.seen,10000);
    }
    void refresh(){
        if(rows!=null&&(revision!=LinkTrust.revision||!active.equals(current())||connected!=online()))draw();
    }
    private void draw(){
        revision=LinkTrust.revision;active=current();connected=online();
        List<LinkTrust.Saved> list=LinkTrust.list(h,h.car);
        // Keep a waiting or download QR fully visible until the user expands the list.
        boolean show=expanded!=null?expanded:!list.isEmpty()&&list.size()<=2&&(!h.car||h.qr==null);
        toggle.setText(String.format(Locale.ROOT,t("已保存的连接  %d  %s"),list.size(),show?"▴":"▾"));
        toggle.setSelected(show);
        rows.removeAllViews();
        rows.setVisibility(show?View.VISIBLE:View.GONE);
        if(show)populate(rows,list,null);
    }
    void manage(){
        ScrollView scroll=new ScrollView(h);
        LinearLayout content=h.group(null,false,false);
        content.setPadding(h.dp(14),0,h.dp(14),h.dp(12));
        scroll.addView(content);
        AlertDialog dialog=h.alert().setTitle(t("已保存的连接")).setView(scroll)
                .setNegativeButton(t("返回"),null).create();
        populate(content,LinkTrust.list(h,h.car),dialog);
        dialog.show();
    }
    private String title(LinkTrust.Saved link){return link.title(t(h.car?"手机":"车机"));}
    String label(boolean car,String id){
        if(!LinkTrust.store(h,car).contains(id))return "";
        return new LinkTrust.Saved(LinkTrust.details(h,car),id).title(t(car?"手机":"车机"));
    }
    private void populate(LinearLayout parent,List<LinkTrust.Saved> list,AlertDialog dialog){
        if(list.isEmpty()){
            h.text(parent,"暂无已保存的连接。配对时在车机勾选「记住此设备」即可保存。",16,h.MUTED,false);
            return;
        }
        SimpleDateFormat date=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.ROOT);
        for(LinkTrust.Saved link:list){
            boolean now=link.id.equals(current())&&online();
            LinearLayout row=h.group(parent,true,true);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout info=h.group(row,false,false);
            h.text(info,title(link),18,h.INK,true);
            String status=t(now?"已连接":"未连接");
            if(!link.ip.isEmpty())status+="   ·   "+link.ip;
            if(link.time>0){
                if(!h.wide)h.text(info,status,14,now?h.ACCENT:h.MUTED,now);
                status=(h.wide?status+"   ·   ":"")+t("上次连接")+"  "+date.format(new Date(link.time));
            }
            h.text(info,status,14,now?h.ACCENT:h.MUTED,false);
            Button remove=h.button(row,"删除",false,()->confirm(link,dialog));
            remove.setTextColor(h.DANGER);
            remove.setContentDescription(t("删除")+" "+title(link));
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)remove.getLayoutParams();
            lp.weight=0;lp.width=h.dp(h.wide?150:82);lp.topMargin=0;
        }
    }
    private void confirm(LinkTrust.Saved link,AlertDialog dialog){
        boolean car=h.car,disconnect=link.id.equals(current());
        String detail=title(link)+"\n\n"+t(disconnect?"将断开当前连接，未完成的传输会中断。下次连接需要重新配对。":"仅删除本机的这条配对记录，下次连接需要重新配对。");
        AlertDialog prompt=h.alert().setTitle(t("删除已保存的连接？")).setMessage(detail)
            .setNegativeButton(t("取消"),null).setPositiveButton(t(disconnect?"断开并删除":"删除"),(d,i)->{
                if(h.car!=car)return;
                if(!disconnect&&link.id.equals(current())){confirm(link,dialog);return;}
                if(dialog!=null)dialog.dismiss();
                smart.forget(link.id);
            }).show();
        for(int which:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_POSITIVE}){
            Button button=prompt.getButton(which);
            button.setMinHeight(h.dp(h.wide?60:48));
            button.setMinWidth(h.dp(h.wide?136:84));
            button.setTextSize(h.wide?19:16);
            button.setTextColor(which==AlertDialog.BUTTON_POSITIVE?h.DANGER:h.ACCENT);
        }
    }
}
