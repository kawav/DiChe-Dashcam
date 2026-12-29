package com.kawav.probe;

import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.util.*;

/** First-run car library. The phone's folder/gallery and remote modes are independent. */
final class AccessGuide {
    static final String CANCELLED="已取消选择。可重新选择 Recorder，或使用另一种方式。";
    static final String WRONG="没有找到 Normal、Event 或 EVT，请检查所选目录。";
    static final String UNREADABLE="无法读取所选目录。请检查存储卡，重新选择或改用另一种方式。";
    static final String NO_PICKER="系统无法选择文件夹。请使用存储权限自动查找，或在「管理录像目录」中浏览。";
    static final String REFUSED="未开启存储权限。可重试，或只授权 Recorder 文件夹。";
    static final String NO_SETTINGS="无法打开系统权限设置，请选择录像文件夹。";
    private final HomeActivity a;
    private String problem="";
    private boolean report,suggest;

    AccessGuide(HomeActivity activity){a=activity;}
    static boolean needsAccess(StorageIndex index){
        return index!=null&&!index.access&&index.opened==0&&index.authorized==0;
    }
    void clear(){problem="";report=false;suggest=false;}
    void failure(String msg){
        problem=msg;report=false;
        Events.record(a,"授权引导 "+msg);
        a.render();
    }
    private static final String SCAN_ERROR="检查录像目录失败，请检查 SD 卡后刷新。";
    void scanFailed(){report=false;problem=SCAN_ERROR;}
    void granted(){
        clear();report=true;
        a.sourceChanged();
    }
    void scanned(StorageIndex index){
        if(report){
            report=false;
            if(suggest&&!index.access&&!a.getSharedPreferences("role",0).getBoolean("sentryHint",false)){
                suggest=false;
                a.getSharedPreferences("role",0).edit().putBoolean("sentryHint",true).apply();
                a.alert().setTitle(a.t("已保存录像来源")).setMessage(a.t("普通录像")+" "+index.normalCount+"  ·  "+a.t("锁定视频")+" "+index.eventCount+"\n\n"+a.t("仅授权 Recorder 时，可另选 SentryMode 或 EVT 添加哨兵录像。"))
                    .setNegativeButton(a.t("稍后设置"),null).setPositiveButton(a.t("添加哨兵录像"),(d,i)->a.quickFolder()).show();
            }
            if(!index.items.isEmpty())a.toast(String.format(Locale.ROOT,a.t("授权成功，已找到 %d 条录像"),index.items.size()));
        }
        problem="";
    }
    private void step(LinearLayout box,int number,String line){
        LinearLayout row=a.group(box,true,false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView n=a.text(row,Integer.toString(number),15,a.ACCENT,true);
        int d=a.dp(a.wide?32:28);
        n.setLayoutParams(new LinearLayout.LayoutParams(d,d));
        n.setGravity(Gravity.CENTER);n.setBackground(a.fill(a.SOFT,20));
        a.text(row,line,16,a.INK,false);
        row.setPadding(0,a.dp(6),0,0);
    }
    private LinearLayout card(LinearLayout row,String title,String detail){
        LinearLayout p=a.group(row,false,true);
        a.text(p,title,21,a.INK,true);
        a.text(p,detail,16,a.MUTED,false);
        return p;
    }
    private void action(LinearLayout p,String label,boolean primary,Runnable action){
        if(a.wide)p.addView(new View(a),new LinearLayout.LayoutParams(-1,0,1));
        Button b=a.button(p,label,primary,action);
        b.setMinHeight(a.dp(60));
    }
    void draw(LinearLayout body,StorageIndex index,RecordingSources sources,Runnable pickOne,Runnable manage,Runnable refresh){
        if(index==null){
            if(problem.isEmpty())a.text(body,"正在检查录像目录…",20,a.MUTED,true);
            else{
                a.text(body,problem,18,a.DANGER,true);
                a.button(body,"刷新",true,refresh);
                a.button(body,"管理录像目录",false,manage);
            }
            return;
        }
        if(index.authorized!=0&&index.enabled==0){
            a.text(body,"录像来源已关闭",25,a.INK,true);
            a.text(body,"请在录像来源中开启需要查看的目录。",17,a.MUTED,false);
            LinearLayout row=a.group(body,a.wide,false);
            a.button(row,"管理录像目录",true,manage);
            a.button(row,"单独选片",false,pickOne);
            return;
        }
        boolean choice=needsAccess(index);
        boolean custom=!sources.legacy.isEmpty()||!sources.value[0].isEmpty()||!sources.value[1].isEmpty()||!sources.value[2].isEmpty();
        a.text(body,choice?"如何读取行车录像？":index.opened>0?"已连接目录，暂时没有录像":"已获得权限，未找到录像目录",25,a.INK,true);
        String intro=choice?(custom?"原目录暂时无法读取。请检查 SD 卡，或重新选择一种授权方式。":"任选一种即可。授权后自动扫描，无需再点保存。"):
                index.opened>0?"未发现 MP4 文件。请检查存储卡和录像目录，再点「刷新」。":
                custom?"请检查 SD 卡和自定义目录。可在「管理录像目录」中恢复自动查找。":"请检查 SD 卡中的 Recorder 和 SentryMode 目录。";
        a.text(body,problem.isEmpty()?intro:problem,17,problem.isEmpty()?a.MUTED:a.DANGER,true);
        if(choice){
            boolean full=Build.VERSION.SDK_INT>=30;
            LinearLayout row=a.group(body,a.wide,false);
            LinearLayout folder=card(row,"仅授权录像目录  ·  推荐","只读取所选文件夹，适合大多数车机。");
            step(folder,1,"在系统文件选择器中找到记录仪 SD 卡。");
            step(folder,2,"选择 Recorder、SentryMode 或其录像子目录。");
            step(folder,3,"点「使用此文件夹」，再点「允许」。");
            action(folder,"选择录像文件夹",true,a::quickFolder);
            LinearLayout all=card(row,full?"允许访问所有文件":"允许读取存储",full?
                    "无法选文件夹时使用。此权限可读写共享存储中的其他文件。":
                    "无法选文件夹时使用。此权限可读取共享存储中的其他文件。");
            step(all,1,full?"在系统设置中确认应用为「迪车录像」。":"点下方按钮，等待系统权限请求。");
            step(all,2,full?"开启「允许管理所有文件」，然后返回应用。":"在系统权限请求中点「允许」。");
            step(all,3,custom?"保留已有目录，可在目录管理中恢复自动查找。":"自动查找普通录像、锁定视频和哨兵录像。");
            action(all,full?"打开所有文件访问设置":"允许读取存储",false,a::quickGrant);
            if(a.wide)a.equalButtons(row);
        }
        if(choice){
            a.text(body,"其他操作",17,a.INK,true).setPadding(0,a.dp(12),0,0);
        }
        LinearLayout other=a.group(body,a.wide,false);
        if(!choice)a.button(other,"选择录像文件夹",true,a::quickFolder);
        a.button(other,"管理录像目录",false,manage);
        if(!choice||custom)a.button(other,"刷新",false,refresh);
        a.button(other,"单独选片",false,pickOne);
        if(a.wide)a.equalButtons(other);
        if(choice){
            for(int i=0;i<other.getChildCount();i++){
                Button b=(Button)other.getChildAt(i);
                b.setBackground(a.fill(a.PANEL,18));
                b.setTextColor(a.ACCENT);
            }
        }
        a.text(body,"普通录像 · Recorder/Normal     锁定视频 · Recorder/Event     哨兵录像 · SentryMode/EVT",15,a.MUTED,false);
    }

    void selected(Uri uri){select(uri.toString(),-1);}
    private void select(String path,int slot){
        a.async("正在检查录像目录…",()->{
            try{
                RecordingSources next=RecordingSources.load(a);
                if(slot>=0)next.bind(a,slot,path);
                else if(next.discover(a,path)==0){
                    String leaf=RecordingSources.leaf(path);
                    if(leaf.equalsIgnoreCase("Recorder")||leaf.equalsIgnoreCase("SentryMode"))return ()->failure(WRONG);
                    return ()->a.alert().setTitle(a.t("选择录像分类"))
                        .setItems(new String[]{a.t("普通录像"),a.t("锁定视频"),a.t("哨兵录像")},
                            (d,i)->select(path,RecordingSources.ORDER[i])).setNegativeButton(a.t("取消"),null).show();
                }
                if(slot>=0)next.setEnabled(slot,true);
                else for(int k:RecordingSources.ORDER)
                    if(next.value[k].equals(path))next.setEnabled(k,true);
                next.commitSelection(a,path);
                return ()->{
                    granted();
                    suggest=(next.disabled&4)==0&&(next.value[2].isEmpty()||RecordingSources.OFF.equals(next.value[2]));
                };
            }catch(Exception e){
                Events.failure(a,"授权引导 检查目录",e);
                return ()->failure("目录重叠".equals(e.getMessage())?"目录重叠":UNREADABLE);
            }
        });
    }
}
