package com.kawav.probe;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.content.res.ColorStateList;
import java.util.Locale;
import static com.kawav.probe.UpdateFlow.State.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Keeps startup I/O off the media queue. A result changes only the banner and settings footer. */
final class AppInfoPanel {
    static final String SKIP="skippedRelease";
    private final HomeActivity a;
    private final SharedPreferences prefs;
    private final UpdateCheck source;
    private long lastSuccess;
    private boolean fromCache;
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private ReleaseInfo available;
    private String status="";
    private boolean checking,manual,inSettings,closed;
    private TextView state;
    private Button banner,checkButton;
    AlertDialog dialog;
    static final int SAVE_APK=913;
    private final UpdateFlow flow;
    private AlertDialog updateDialog;
    private TextView amount,percent;
    private ProgressBar meter,strip;
    private boolean blocked,limited;
    private long reset;
    private static final String AUTO="autoUpdateCheck";

    AppInfoPanel(HomeActivity a,SharedPreferences prefs,UpdateCheck source){
        this.a=a;this.prefs=prefs;this.source=source;
        flow=new UpdateFlow(a,prefs,this);
        available=flow.restored();
        UpdateCheck.Result saved=this.source.saved();
        if(saved!=null){
            lastSuccess=saved.time;fromCache=true;
            if(prefs.getBoolean(AUTO,true)&&ReleaseInfo.newer(saved.info.version,BuildConfig.VERSION_NAME)){
                available=saved.info;flow.available(available);
            }
        }
    }
    private String t(String s){return a.t(s);}

    void attach(LinearLayout center,boolean settings){
        inSettings=settings;state=null;checkButton=null;
        banner=a.button(center,"",true,()->details(available));
        banner.setBackgroundColor(a.ACCENT);
        ((LinearLayout.LayoutParams)banner.getLayoutParams()).topMargin=0;
        strip=bar(center,4);
        refresh();
    }
    void settings(LinearLayout body){
        LinearLayout panel=a.group(body,a.wide,true);
        panel.setBaselineAligned(false);
        LinearLayout description=a.group(panel,false,false);
        a.text(description,t("迪车录像")+"    v"+BuildConfig.VERSION_NAME,19,a.INK,true);
        android.widget.Switch auto=new android.widget.Switch(a);
        auto.setText(t("启动时检查更新"));auto.setTextSize(a.wide?17:15);auto.setTextColor(a.INK);
        auto.setMinHeight(a.dp(48));auto.setSwitchPadding(a.dp(12));
        auto.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{a.ACCENT,a.MUTED}));
        auto.setThumbTintList(ColorStateList.valueOf(a.INK));
        auto.setChecked(prefs.getBoolean(AUTO,true));
        auto.setOnCheckedChangeListener((v,checked)->prefs.edit().putBoolean(AUTO,checked).apply());
        a.add(description,auto,0);
        LinearLayout row=a.group(panel,true,false);
        a.button(row,"关于",false,this::about);
        checkButton=a.button(row,"检查更新",false,()->check(true));
        a.equalButtons(row);
        state=a.text(a.wide?description:panel,"",14,a.MUTED,false);
        refresh();
    }
    private void refresh(){
        boolean skipped=available!=null&&available.version.equals(prefs.getString(SKIP,""));
        banner.setVisibility(a.selection!=null||available==null||skipped?View.GONE:View.VISIBLE);
        if(available!=null&&flow.state==IDLE)banner.setText(t("发现新版本")+"  v"+available.version+"    ·    "+t("查看更新")+"  ›");
        strip.setVisibility(banner.getVisibility()==View.VISIBLE&&flow.state==DOWNLOAD?View.VISIBLE:View.GONE);
        if(available!=null&&flow.state!=IDLE)banner.setText(label()+"   ·   v"+available.version+"  ›");
        banner.setEnabled(!checking);
        if(checking&&available!=null)banner.setText(t("正在检查更新…"));
        if(state!=null){
            checkButton.setEnabled(!checking&&!flow.active());
            checkButton.setAlpha(checking||flow.active()?0.6f:1f);
            String msg=checking?t("正在检查更新…"):t(status);
            if(!checking&&available!=null&&status.isEmpty())
                msg=t(skipped?"已跳过":"发现新版本")+"  v"+available.version;
            if(!checking&&flow.state!=IDLE&&status.isEmpty())msg=label();
            if(reset>System.currentTimeMillis())msg+="  "+new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new java.util.Date(reset));
            if(lastSuccess>0){
                String when=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(new java.util.Date(lastSuccess));
                msg+=(msg.isEmpty()?"":"\n")+t("上次成功检查")+"  "+when+(fromCache?" · "+t("缓存"):"");
            }
            state.setText(msg);
            state.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
        }
    }
    boolean checking(){return checking;}
    void check(boolean byUser){
        if(closed||flow.active()||!byUser&&!prefs.getBoolean(AUTO,true))return;
        if(ReleaseInfo.repo().isEmpty()){
            status="未配置 GitHub 仓库";refresh();return;
        }
        manual|=byUser;
        if(checking)return;
        checking=true;limited=false;reset=0;refresh();
        boolean force=byUser;
        network.execute(()->{
            try {
                UpdateCheck.Result result=source.check(force,System.currentTimeMillis());
                a.runOnUiThread(()->{
                    if(result.cached&&manual){checking=false;check(true);return;}
                    lastSuccess=result.time;fromCache=result.cached;
                    complete(result.info,false);
                });
            }catch(Exception e){
                if(e instanceof ReleaseInfo.Limited limited){
                    Events.record(a,"检查更新 GitHub 限流");
                    a.runOnUiThread(()->{this.limited=true;reset=limited.reset;complete(null,true);});
                    return;
                }
                Events.failure(a,"检查更新",e);
                a.runOnUiThread(()->complete(null,true));
            }
        });
    }
    private void complete(ReleaseInfo info,boolean failed){
        if(closed||a.isFinishing()||a.isDestroyed())return;
        checking=false;
        boolean show=manual;
        manual=false;
        if(flow.active()){refresh();return;}
        if(failed){
            fromCache=lastSuccess>0;
            status=limited?"GitHub 请求受限，请稍后重试":"无法检查更新，请联网后重试";
        }else{
            available=info!=null&&ReleaseInfo.newer(info.version,BuildConfig.VERSION_NAME)?info:null;
            flow.available(available);
            status=info==null?"暂无正式版":available==null?"已是最新版本":!info.compatible()?"新版本需要更高的 Android 版本":"";
            Events.record(a,"检查更新 "+(available==null?status:"v"+available.version));
        }
        refresh();
        if(show&&!failed&&available!=null&&inSettings&&a.foreground&&dialog==null)details(available);
    }
    void close(){
        closed=true;flow.close();
        network.shutdownNow();
        if(dialog!=null)dialog.dismiss();
    }
    private LinearLayout sheet(){
        LinearLayout body=a.group(null,false,false);
        int pad=a.dp(a.wide?24:16);
        body.setPadding(pad,a.dp(12),pad,a.dp(16));
        body.setBackgroundColor(a.PANEL);
        return body;
    }
    private void show(LinearLayout body,LinearLayout actions,int maxWidth){
        if(dialog!=null)dialog.dismiss();
        LinearLayout root=a.group(null,false,false);
        ScrollView scroll=new ScrollView(a);
        scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
        actions.setPadding(a.dp(16),0,a.dp(16),a.dp(14));
        actions.setBackgroundColor(a.PANEL);
        root.addView(actions);
        AlertDialog next=a.alert().setView(root).create();
        dialog=next;
        next.setOnDismissListener(d->{if(dialog==next)dialog=null;});
        next.show();
        next.getWindow().setLayout(Math.min(a.dp(maxWidth),a.getResources().getDisplayMetrics().widthPixels),-2);
    }
    private LinearLayout done(){
        LinearLayout row=a.group(null,true,false);
        a.button(row,"完成",true,()->dialog.dismiss());
        return row;
    }
    private void details(ReleaseInfo info){
        if(info==null||checking)return;
        if(flow.state!=IDLE){transfer();return;}
        LinearLayout body=sheet();
        a.text(body,t("发现新版本")+"  v"+info.version,23,a.INK,true);
        a.text(body,t("当前版本")+"  v"+BuildConfig.VERSION_NAME+(info.downloadable()?"     ·     "+a.size(info.size):""),15,a.MUTED,false);
        if(!info.date.isEmpty())a.text(body,t("发布日期")+"  "+info.date,15,a.MUTED,false);
        a.text(body,"更新内容",18,a.ACCENT,true).setPadding(0,a.dp(10),0,0);
        TextView notes=a.text(body,"",16,a.INK,false);
        String content=info.notes(a.language);
        notes.setText(content.isEmpty()?t("此版本未提供更新说明"):content);
        notes.setTextIsSelectable(true);
        if(!info.downloadable())a.text(body,info.compatible()?"请前往发布页选择适用的安装包。":"新版本需要更高的 Android 版本",14,a.MUTED,false);
        LinearLayout actions=a.group(null,true,false);
        a.button(actions,"跳过此版本",false,()->{
            prefs.edit().putString(SKIP,info.version).apply();
            dialog.dismiss();refresh();
        });
        Button get=a.button(actions,info.downloadable()?"下载并安装":"打开发布页",true,()->{
            if(info.downloadable())flow.download(info);else open(info.page);
        });
        get.setOnLongClickListener(v->copy(info.apk==null?info.page:info.apk));
        a.equalButtons(actions);
        show(body,actions,670);updateDialog=dialog;
    }

    private ProgressBar bar(LinearLayout parent,int height){
        ProgressBar b=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        b.setMax(1000);b.setProgressTintList(ColorStateList.valueOf(a.ACCENT));
        b.setProgressBackgroundTintList(ColorStateList.valueOf(a.SOFT));
        parent.addView(b,-1,a.dp(height));
        return b;
    }
    boolean canLaunch(){return dialog==null||dialog==updateDialog;}
    boolean resume(){
        boolean installing=flow.state==STAGING||flow.returningFromSettings();
        flow.resume();
        return installing;
    }
    void dismissForInstaller(){
        if(dialog!=null&&dialog==updateDialog){
            dialog.dismiss();
            dialog=null;
        }
    }
    void tick(){
        if(flow.state==READY&&blocked!=a.updateBlocked())changed();
    }
    private String label(){
        return switch(flow.state){
            case DOWNLOAD -> t("正在下载更新")+"  "+ratio()/10+"%";
            case VERIFY -> t("正在校验安装包");
            case STAGING -> t("正在准备安装");
            case SAVING -> t("正在保存");
            case READY -> t(a.updateBlocked()?"任务结束后可安装":"已下载，继续安装");
            case FAILED -> t("下载失败");
            default -> "";
        };
    }
    private int ratio(){return available==null||available.size<=0?0:(int)(flow.bytes*1000/available.size);}
    void progress(){
        strip.setProgress(ratio());
        if(dialog!=null&&dialog==updateDialog&&meter!=null&&flow.state==DOWNLOAD){
            meter.setProgress(ratio());
            percent.setText(ratio()/10+"%");
            amount.setText(String.format(Locale.US,"%.2f / %.2f MiB     ·     %d KiB/s",
                    flow.bytes/1048576.0,available.size/1048576.0,flow.speed/1024));
        }
        refresh();
    }
    void changed(){
        blocked=a.updateBlocked();reset=0;
        status="";
        refresh();
        if(dialog!=null&&dialog==updateDialog){
            if(flow.state==IDLE)dialog.dismiss();
            else transfer();
        }else if(flow.state==READY&&!flow.reason.isEmpty()&&a.foreground&&dialog==null){
            transfer();
        }
    }
    private void transfer(){
        LinearLayout body=sheet();
        boolean fetching=flow.state==DOWNLOAD;
        a.text(body,(fetching?t("正在下载更新"):label())+"   v"+available.version,21,a.INK,true);
        meter=null;
        if(fetching){
            percent=a.text(body,"",34,a.ACCENT,true);
            percent.setGravity(Gravity.CENTER);
            meter=bar(body,16);
            amount=a.text(body,"",16,a.MUTED,false);
            amount.setGravity(Gravity.CENTER);
        }else if(flow.active()){
            ProgressBar spinner=bar(body,20);spinner.setIndeterminate(true);
        }
        if(!flow.reason.isEmpty())a.text(body,flow.reason,17,a.INK,false);
        LinearLayout actions=a.group(null,true,false);
        if(fetching||flow.state==VERIFY){
            a.button(actions,"取消下载",false,flow::cancel);
        }
        if(flow.state==READY||flow.state==FAILED){
            if(flow.state==READY){
                if(a.updateBlocked())a.text(body,"请先结束任务、编辑或共享",16,a.MUTED,false);
                a.button(body,"另存安装包",false,this::saveAs);
            }
            a.button(body,"打开发布页",false,()->open(available.page));
        }
        a.button(actions,"收起",flow.active(),()->dialog.dismiss());
        if(flow.state==READY){
            Button install=a.button(actions,"继续安装",true,flow::install);
            install.setEnabled(!a.updateBlocked());install.setAlpha(install.isEnabled()?1f:0.45f);
        }else if(flow.state==FAILED){
            a.button(actions,"重试",true,()->flow.download(available));
        }
        a.equalButtons(actions);
        show(body,actions,590);updateDialog=dialog;
        if(fetching)progress();
    }
    private void saveAs(){
        try{
            a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/vnd.android.package-archive")
                    .putExtra(Intent.EXTRA_TITLE,"DiChe-v"+available.version+".apk"),SAVE_APK);
        }catch(ActivityNotFoundException|SecurityException ex){a.toast("保存失败");}
    }
    void save(Intent data){if(data!=null)flow.save(data.getData());}
    private void about(){
        LinearLayout body=sheet();
        a.text(body,t("迪车录像")+"    v"+BuildConfig.VERSION_NAME,23,a.INK,true);
        a.text(body,"行车录像多视角剪裁，支持手机遥控与扫码保存。",16,a.MUTED,false);
        TextView address=a.text(body,WebShare.repo()+"  ↗",15,a.ACCENT,true);
        address.setMinHeight(a.dp(48));address.setGravity(Gravity.CENTER_VERTICAL);
        link(address,WebShare.repo());
        LinearLayout heading=a.group(body,a.wide,false);
        a.text(heading,"感谢清单",18,a.INK,true);
        TextView hint=a.text(heading,"长按复制链接，联网后打开。",14,a.MUTED,false);
        if(a.wide)hint.setGravity(Gravity.END);
        credit(body,"项目","作者或团队",null);
        credit(body,"BYD-EVT-Crop","pingxinwen","github.com/pingxinwen/BYD-EVT-Crop");
        credit(body,"ZXing Core","ZXing 团队","github.com/zxing/zxing");
        credit(body,"FFmpeg","FFmpeg 开发团队","ffmpeg.org");
        credit(body,"FFmpeg 构建","Gyan Doshi","www.gyan.dev/ffmpeg/builds/");
        credit(body,"Android","AOSP 社区","source.android.com");
        a.text(body,"FFmpeg 仅用于开发和测试。",14,a.MUTED,false);
        if(a.wide)body.setPadding(a.dp(16),a.dp(8),a.dp(16),a.dp(4));
        LinearLayout licenses=a.group(a.wide?null:body,true,false);
        a.button(licenses,"MIT 许可证",false,()->license("MIT",R.raw.mit));
        a.button(licenses,"第三方许可",false,()->license("ZXing Core",R.raw.zxing));
        if(a.wide)a.button(licenses,"完成",true,()->dialog.dismiss());
        a.equalButtons(licenses);
        show(body,a.wide?licenses:done(),1050);
    }
    private void credit(LinearLayout parent,String name,String team,String url){
        LinearLayout row=a.group(parent,true,false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        row.setBackgroundColor(url==null?a.SOFT:a.PANEL);
        boolean wide=a.wide;
        String label=url==null?"网址":wide?url+"  ↗":t("访问")+" ↗";
        String[] cells={name,team,label};
        for(int i=0;i<3;i++){
            boolean action=url!=null&&i==2;
            TextView cell=a.text(row,cells[i],wide?14:13,action?a.ACCENT:a.INK,url==null||action);
            cell.setMinHeight(a.dp(url==null?36:48));
            cell.setGravity(Gravity.CENTER_VERTICAL|(i==2&&!wide?Gravity.END:Gravity.START));
            cell.setPadding(a.dp(5),a.dp(4),a.dp(5),a.dp(4));
            cell.setLayoutParams(new LinearLayout.LayoutParams(0,-2,i<2?1:wide?2.1f:0.65f));
            if(action){
                cell.setContentDescription(t(name)+"  "+url);
                link(cell,"https://"+url);
            }
        }
        View divider=new View(a);divider.setBackgroundColor(a.SOFT);
        parent.addView(divider,-1,a.dp(1));
    }
    private void license(String name,int id){
        LinearLayout body=sheet();
        a.text(body,name,21,a.INK,true);
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(a.getResources().openRawResource(id),StandardCharsets.UTF_8))){
            StringBuilder content=new StringBuilder();
            for(String line;(line=reader.readLine())!=null;)content.append(line).append('\n');
            a.text(body,content.toString(),14,a.INK,false).setTextIsSelectable(true);
        }catch(IOException e){Events.failure(a,"许可证",e);return;}
        LinearLayout actions=a.group(null,true,false);
        a.button(actions,"返回",true,this::about);
        show(body,actions,830);
    }
    void link(TextView v,String url){
        v.setOnClickListener(x->open(url));
        v.setOnLongClickListener(x->copy(url));
    }
    private boolean copy(String url){
        a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("URL",url));
        a.toast("已复制链接");return true;
    }
    private void open(String url){
        try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException|SecurityException ex){
            a.alert().setTitle(t("无法打开浏览器")).setMessage(url)
                .setNegativeButton(t("返回"),null).setPositiveButton(t("复制链接"),(d,i)->copy(url)).show();
        }
    }
}
