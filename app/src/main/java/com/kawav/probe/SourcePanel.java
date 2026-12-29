package com.kawav.probe;

import android.content.res.ColorStateList;
import android.os.Build;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.util.Locale;

/** Both tabs display the same live sources. Switching tabs never changes a system grant. */
final class SourcePanel {
    private final HomeActivity a;
    private final AccessGuide guide;
    private final RecordingSources saved;
    private final StorageIndex index;
    private final boolean all,full;
    private static final boolean MODERN=Build.VERSION.SDK_INT>=30;
    SourcePanel(HomeActivity activity,AccessGuide access,RecordingSources sources,StorageIndex last){
        a=activity;guide=access;saved=sources;index=last;
        folderGrants=saved.authorized(a,false);
        all=guide.allTab();full=StorageIndex.granted(a);
    }
    static String summary(HomeActivity a,StorageIndex index,RecordingSources saved,int k){
        if(index==null)return a.t("正在检查录像目录…");
        if((index.authorized&(1<<k))==0){
            if(RecordingSources.tree(saved.value[k]))return a.t("不可读，请重新授权");
            if(k!=2&&(index.authorized&3)!=0){
                String sibling=saved.value[1-k];
                if(RecordingSources.tree(sibling)&&"Recorder".equalsIgnoreCase(RecordingSources.leaf(RecordingSources.root(sibling).toString())))
                    return a.t("未找到目录");
            }
            return a.t("待授权");
        }
        if((index.enabled&(1<<k))==0)return a.t("已禁用");
        int opened=0,count=0;
        boolean denied=false;
        for(int j=0;j<index.checks.length();j++){
            JSONObject o=index.checks.optJSONObject(j);
            if(!o.optString("target").endsWith("/"+RecordingSources.TYPES[k]))continue;
            opened+=o.optInt("opened");count+=o.optInt("mp4");
            denied|=o.optInt("unreadable")>0||"partial".equals(o.optString("state"));
        }
        if(opened>0)return (denied?a.t("部分结果")+" · ":"")+String.format(Locale.ROOT,a.t(count==1?"1 条录像":"%d 条录像"),count);
        return a.t(denied?"不可读，请重新授权":"未找到目录");
    }
    private void tab(LinearLayout tabs,String label,boolean value){
        boolean selected=all==value;
        LinearLayout slot=a.group(tabs,false,false);
        Button b=a.button(slot,label,false,()->guide.tab(value));
        b.setSelected(selected);
        b.setBackground(a.fill(selected?a.SOFT:a.PANEL,12));
        b.setTextColor(selected?a.ACCENT:a.MUTED);
        View marker=new View(a);
        marker.setBackground(a.fill(selected?a.ACCENT:a.SOFT,3));
        slot.addView(marker,new LinearLayout.LayoutParams(-1,a.dp(4)));
        b.setContentDescription(a.t(label)+(selected?" · "+a.t("当前页"):""));
    }
    void draw(LinearLayout body,Runnable pickOne){
        if(index==null&&guide.problem.isEmpty()){
            a.text(body,"正在检查录像目录…",20,a.MUTED,true);
            return;
        }
        LinearLayout title=a.group(body,true,false);
        title.setGravity(Gravity.CENTER_VERTICAL);
        a.text(title,"录像来源",24,a.INK,true);
        boolean clips=index!=null&&!index.items.isEmpty();
        if(a.wide)a.button(title,"重新检测",false,guide::refresh);
        if(clips)a.button(title,a.t("查看录像")+"  ·  "+index.items.size(),true,()->a.go(0));
        else a.button(title,"单独选片",false,pickOne);
        LinearLayout tabs=a.group(body,true,false);
        tab(tabs,"仅授权录像目录",false);
        tab(tabs,MODERN?"允许访问所有文件":"允许读取存储",true);
        a.equalButtons(tabs);
        if(!guide.problem.isEmpty())a.text(body,guide.problem,16,a.DANGER,true);
        if(all)storage(body);
        else{
            if(full)a.text(body,"存储权限仍已开启。若只想访问指定目录，请先授权下方目录，再到右侧标签关闭系统权限。",16,a.DANGER,true);
            if(folderGrants==7){
                a.text(body,"三类录像都已授权。更换存储卡后，可为对应目录重新授权。",17,a.INK,true);
            }else{
                if(!full)a.text(body,folderGrants==0?"两个目录可分别授权，按需选择。没有哨兵录像可跳过 SentryMode。":
                    (folderGrants&4)==0?"行车记录仪已授权。需要哨兵录像时，再授权 SentryMode。":
                    (folderGrants&3)==0?"哨兵目录已授权。需要普通或锁定录像时，再授权 Recorder。":"已授权的目录可单独使用，缺少其他目录不影响查看。",17,a.INK,true);
                a.text(body,"点下方授权按钮，在记录仪 SD 卡进入同名目录，点「使用此文件夹」→「允许」。",16,a.MUTED,false);
            }
        }
        if(index!=null&&index.authorized!=0&&index.enabled==0)a.text(body,"请在录像来源中开启需要查看的目录。",16,a.DANGER,true);
        else if(index!=null&&index.enabled!=0&&index.opened==0)a.text(body,"请检查 SD 卡和目录名称，再点「重新检测」。",16,a.DANGER,true);
        LinearLayout cards=a.group(body,a.wide,false);
        group(cards,false);
        group(cards,true);
        if(a.wide)a.equalButtons(cards);
        if(!AccessGuide.needsAccess(index))a.text(body,"授权后默认启用。关闭仅停止扫描，保留原片和目录授权。",15,a.MUTED,false);
        LinearLayout options=a.group(body,a.wide,false);
        if(!a.wide)a.button(options,"重新检测",false,guide::refresh);
        if(clips)a.button(options,"单独选片",false,pickOne);
        a.button(options,"自定义目录",false,()->guide.custom(saved));
        if(a.wide&&options.getChildCount()>1)a.equalButtons(options);
        a.text(body,"目录名称不同？用「自定义目录」为某一类录像指定路径。",15,a.MUTED,false);
    }
    private void storage(LinearLayout body){
        LinearLayout panel=a.group(body,a.wide,true);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout detail=a.group(panel,false,false);
        a.text(detail,full?"已开启存储权限":"一次授权，自动查找三类录像",18,a.ACCENT,true);
        if(full)a.text(detail,"自动查找记录仪 SD 卡和共享存储。已指定的目录优先，可在「自定义目录」中恢复自动。",16,a.INK,false);
        else{
            a.text(detail,MODERN?"为「迪车录像」开启「允许管理所有文件」，返回后自动扫描。":"在系统权限请求中点「允许」。",16,a.INK,false);
            a.text(detail,MODERN?"此权限可读写共享存储中的其他文件。":"此权限可读取共享存储中的其他文件。",15,a.MUTED,false);
        }
        Button b=a.button(panel,full?"管理系统权限":MODERN?"打开所有文件访问设置":"允许读取存储",!full,()->a.changeAccess(a::grant));
        if(a.wide)((LinearLayout.LayoutParams)b.getLayoutParams()).weight=.55f;
    }
    private void group(LinearLayout cards,boolean sentry){
        LinearLayout panel=a.group(cards,false,true);
        a.text(panel,sentry?"哨兵模式  ·  SentryMode":"行车记录仪  ·  Recorder",20,a.INK,true);
        if(sentry)row(panel,2);
        else{row(panel,1);row(panel,0);}
        if(!all){
            if(a.wide)panel.addView(new View(a),new LinearLayout.LayoutParams(-1,0,1));
            int mask=sentry?4:3;
            boolean bound=(folderGrants&mask)!=0;
            String name=sentry?(bound?"重新授权 SentryMode":"授权 SentryMode"):(bound?"重新授权 Recorder":"授权 Recorder");
            a.button(panel,name,!bound,()->guide.request(sentry?RecordingSources.SENTRY:RecordingSources.RECORDER));
        }
    }
    private final int folderGrants;
    private void row(LinearLayout panel,int k){
        boolean allowed=index!=null&&(index.authorized&(1<<k))!=0;
        boolean enabled=allowed&&(index.enabled&(1<<k))!=0;
        String name=a.t(RecordingSources.LABELS[k]);
        String path=saved.value[k];
        if(path.isEmpty()||RecordingSources.OFF.equals(path))path=StorageIndex.PATHS[k];
        else{
            path=RecordingSources.display(path);
            if(path.startsWith("primary:"))path=a.t("共享存储")+" / "+path.substring(8);
        }
        String state=summary(a,index,saved,k);
        LinearLayout line=a.group(panel,true,false);
        line.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout label=a.group(line,false,false);
        a.text(label,name+"   ·   "+state,16,enabled?a.ACCENT:a.INK,true);
        a.text(label,path,14,a.MUTED,false);
        if(!allowed)return;
        Switch toggle=new Switch(a);
        toggle.setChecked(enabled);toggle.setShowText(false);
        toggle.setSwitchMinWidth(a.dp(58));
        toggle.setThumbTintList(ColorStateList.valueOf(enabled?a.ACCENT:a.MUTED));
        toggle.setTrackTintList(ColorStateList.valueOf((a.ACCENT&0xffffff)|(enabled?0x66000000:0x24000000)));
        toggle.setScaleX(1.12f);toggle.setScaleY(1.12f);
        toggle.setClickable(false);toggle.setFocusable(false);
        toggle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(toggle,new LinearLayout.LayoutParams(-2,a.dp(58)));
        line.setContentDescription(name+" · "+a.t(enabled?"已启用":"已禁用")+" · "+state+" · "+path);
        line.setOnClickListener(v->guide.toggle(k,enabled));
    }
}
