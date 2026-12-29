package com.kawav.probe;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

final class SourcePanel {
    private final HomeActivity a;
    private RecordingSources saved;
    private StorageIndex index;
    private Dialog dialog;
    private LinearLayout body;
    private int slot;
    private void toggle(int k,boolean enabled,boolean allowed){
        if(a.busy)return;
        if(!enabled&&!allowed){choose(k);return;}
        RecordingSources next=new RecordingSources(saved);
        next.setEnabled(k,!enabled);
        a.async("正在检查录像目录…",()->{
            next.storeSwitches(a);
            Events.record(a,"录像来源 "+RecordingSources.TYPES[k]+" enabled="+!enabled);
            return a::sourceRefresh;
        });
    }
    SourcePanel(HomeActivity activity,RecordingSources sources,StorageIndex last){
        a=activity;saved=sources;index=last;
    }
    String t(String s){return a.t(s);}
    void show(){
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
        ScrollView scroll=new ScrollView(a);
        scroll.setBackgroundColor(a.BG);
        body=a.group(null,false,false);body.setPadding(a.dp(22),a.dp(20),a.dp(22),a.dp(28));
        scroll.addView(body);dialog.setContentView(scroll);
        dialog.setOnCancelListener(d->cancel());dialog.show();
        dialog.getWindow().setLayout(-1,-1);
        render();
    }
    void cancel(){dialog.dismiss();a.sourcePanel=null;}
    void update(RecordingSources sources,StorageIndex last){
        saved=sources;index=last;render();
    }
    private String summary(int k){
        int opened=0,count=0;
        boolean denied=false;
        if(index==null)return t("正在检查录像目录…");
        if((index.authorized&(1<<k))==0)return t(RecordingSources.tree(saved.value[k])?"不可读，请重新授权":"待授权");
        if((index.enabled&(1<<k))==0)return t("已禁用");
        for(int j=0;j<index.checks.length();j++){
            JSONObject o=index.checks.optJSONObject(j);
            if(!o.optString("target").endsWith("/"+RecordingSources.TYPES[k]))continue;
            opened+=o.optInt("opened");count+=o.optInt("mp4");
            denied|=o.optInt("unreadable")>0;
        }
        if(opened>0)return t(denied?"部分结果":count==0?"已连接目录，暂时没有录像":"已连接")+" · "+count;
        if(denied)return t("不可读，请重新授权");
        return t(index.access?"未找到目录":"待授权");
    }
    private void render(){
        body.removeAllViews();
        boolean full=StorageIndex.granted(a);
        LinearLayout title=a.group(body,true,false);
        title.setGravity(Gravity.CENTER_VERTICAL);
        a.text(title,"录像来源",24,a.INK,true);
        a.button(title,"重新检测",false,a::sourceRefresh);
        a.button(title,"完成",true,this::cancel);
        LinearLayout top=a.group(body,a.wide,false);top.setGravity(Gravity.CENTER_VERTICAL);
        a.text(top,full?"已开启存储权限":"仅授权录像目录",17,a.ACCENT,true);
        a.button(top,"选择录像文件夹",false,()->{cancel();a.quickFolder();});
        if(!full||android.os.Build.VERSION.SDK_INT>=30)
            a.button(top,full?"管理系统权限":android.os.Build.VERSION.SDK_INT>=30?"允许访问所有文件":"允许读取存储",false,a::grant);
        LinearLayout cards=a.group(body,a.wide,false);
        for(int k:RecordingSources.ORDER){
            LinearLayout p=a.group(cards,false,true);
            String path=saved.value[k];
            boolean auto=path.isEmpty(),off=RecordingSources.OFF.equals(path);
            boolean allowed=index!=null&&(index.authorized&(1<<k))!=0;
            boolean enabled=index!=null&&(index.enabled&(1<<k))!=0;
            LinearLayout heading=a.group(p,true,false);heading.setGravity(Gravity.CENTER_VERTICAL);
            a.text(heading,RecordingSources.LABELS[k],21,enabled?(k==0?a.DANGER:k==2?a.sentryColor():a.ACCENT):a.MUTED,true);
            Switch toggle=new Switch(a);
            toggle.setContentDescription(t(RecordingSources.LABELS[k])+" · "+t(enabled?"已启用":"已禁用"));
            toggle.setChecked(enabled);toggle.setShowText(false);
            toggle.setSwitchMinWidth(a.dp(58));toggle.setClickable(false);toggle.setFocusable(false);
            toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(enabled?a.ACCENT:a.MUTED));
            toggle.setTrackTintList(android.content.res.ColorStateList.valueOf((a.ACCENT&0xffffff)|(enabled?0x66000000:0x24000000)));
            toggle.setScaleX(1.16f);toggle.setScaleY(1.16f);
            heading.addView(toggle,new LinearLayout.LayoutParams(-2,a.dp(58)));
            heading.setOnClickListener(v->toggle(k,enabled,allowed));
            a.text(p,summary(k),17,a.INK,true);
            a.text(p,auto?"自动":off?"待授权":"自定义目录",14,a.MUTED,false);
            a.text(p,auto||off?StorageIndex.PATHS[k]:RecordingSources.display(path),16,a.INK,false);
            if(a.wide)p.addView(new View(a),new LinearLayout.LayoutParams(-1,0,1));
            a.button(p,auto||off?"选择文件夹":"更换目录",true,()->choose(k));
            Button reset=a.button(p,"恢复自动",false,()->{
                if(!full){a.toast("自动模式需要所有文件访问");return;}
                slot=k;stage("");
            });
            reset.setEnabled(!auto);reset.setAlpha(auto?.45f:1);
        }
        if(a.wide)a.equalButtons(cards);
        a.text(body,"授权后默认启用。关闭仅停止扫描，保留原片和目录授权。",16,a.MUTED,false);
        if(!full)a.text(body,"仅授权 Recorder 时，可另选 SentryMode 或 EVT 添加哨兵录像。",16,a.MUTED,false);
    }
    void storageResult(boolean granted){
        if(!granted)a.toast(AccessGuide.REFUSED);
        a.sourceRefresh();
    }
    private void choose(int k){
        slot=k;
        if(!StorageIndex.granted(a)){a.pick(HomeActivity.TREE,null);return;}
        List<StorageIndex.Root> roots=StorageIndex.roots(a);
        String[] labels=new String[roots.size()+1];
        labels[0]=t("系统文件夹选择器");
        for(int i=0;i<roots.size();i++)labels[i+1]=roots.get(i).label();
        a.alert().setTitle(t("选择文件夹")).setItems(labels,(d,i)->{
            if(i==0)a.pick(HomeActivity.TREE,null);
            else{File root=roots.get(i-1).dir;browse(root,root);}
        }).setNegativeButton(t("取消"),null).show();
    }
    private void browse(File root,File dir){
        a.async("选择文件夹",()->{
            File[] entries=dir.listFiles();
            if(entries==null)throw new IOException("不可读，请重新授权");
            List<File> folders=new ArrayList<>();
            for(File f:entries)if(f.isDirectory()&&!f.getName().equalsIgnoreCase("Android")&&!f.getName().endsWith("_split")
                    &&f.getCanonicalFile().equals(f.getAbsoluteFile()))folders.add(f);
            Collections.sort(folders,(x,y)->x.getName().compareToIgnoreCase(y.getName()));
            String[] labels=new String[folders.size()];
            for(int i=0;i<labels.length;i++)labels[i]=folders.get(i).getName()+"  /";
            return ()->{
                AlertDialog.Builder b=a.alert().setTitle(dir.getPath()).setItems(labels,(d,i)->browse(root,folders.get(i)))
                    .setNegativeButton(t("取消"),null);
                if(!root.equals(dir)){
                    b.setNeutralButton(t("上一级"),(d,i)->browse(root,dir.getParentFile()));
                    b.setPositiveButton(t("使用此目录"),(d,i)->stage(dir.getPath()));
                }
                b.show();
            };
        });
    }
    void selected(Uri uri){stage(uri.toString());}
    private void stage(String v){
        int k=slot;
        a.async("正在检查录像目录…",()->{
            RecordingSources next=new RecordingSources(saved);
            if(v.isEmpty())next.value[k]="";
            else{
                String leaf=RecordingSources.leaf(v);
                String path=v;
                if(leaf.equalsIgnoreCase("Recorder")||leaf.equalsIgnoreCase("SentryMode")){
                    path=RecordingSources.child(a,v,RecordingSources.TYPES[k]);
                    if(path==null)throw new IOException("未找到录像子目录");
                }
                next.bind(a,k,path);
            }
            next.setEnabled(k,true);
            next.commitSelection(a,v);
            return ()->{a.sourceRefresh();a.toast("已保存录像来源");};
        });
    }
}
