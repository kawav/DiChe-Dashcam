package com.kawav.probe;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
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
    private final ReleaseInfo.Source source;
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private ReleaseInfo available;
    private String status="";
    private boolean checking,manual,inSettings,closed;
    private TextView state;
    private Button banner,checkButton;
    AlertDialog dialog;

    AppInfoPanel(HomeActivity a,SharedPreferences prefs,ReleaseInfo.Source source){
        this.a=a;this.prefs=prefs;this.source=source;
    }
    private String t(String s){return a.t(s);}

    void attach(LinearLayout center,boolean settings){
        inSettings=settings;state=null;checkButton=null;
        banner=a.button(center,"",true,()->details(available));
        banner.setBackgroundColor(a.ACCENT);
        ((LinearLayout.LayoutParams)banner.getLayoutParams()).topMargin=0;
        refresh();
    }
    void settings(LinearLayout body){
        LinearLayout panel=a.group(body,a.wide,true);
        panel.setBaselineAligned(false);
        LinearLayout description=a.group(panel,false,false);
        a.text(description,t("迪车录像")+"    v"+BuildConfig.VERSION_NAME,19,a.INK,true);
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
        if(available!=null)banner.setText(t("发现新版本")+"  v"+available.version+"    ·    "+t("查看更新")+"  ›");
        if(state!=null){
            checkButton.setEnabled(!checking);
            checkButton.setAlpha(checking?0.6f:1f);
            String msg=checking?t("正在检查更新…"):t(status);
            if(!checking&&available!=null&&status.isEmpty())
                msg=t(skipped?"已跳过":"发现新版本")+"  v"+available.version;
            state.setText(msg);
            state.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
        }
    }
    void check(boolean byUser){
        if(ReleaseInfo.repo().isEmpty()){
            status="未配置 GitHub 仓库";refresh();return;
        }
        manual|=byUser;
        if(checking)return;
        checking=true;refresh();
        network.execute(()->{
            try {
                ReleaseInfo info=source.latest();
                a.runOnUiThread(()->complete(info,false));
            }catch(Exception e){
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
        if(failed)status="无法检查更新，请联网后重试";
        else {
            available=info!=null&&ReleaseInfo.newer(info.version,BuildConfig.VERSION_NAME)?info:null;
            status=info==null?"暂无正式版":available==null?"已是最新版本":"";
            Events.record(a,"检查更新 "+(available==null?status:"v"+available.version));
        }
        refresh();
        if(show&&!failed&&available!=null&&inSettings&&a.foreground&&dialog==null)details(available);
    }
    void close(){
        closed=true;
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
        if(info==null)return;
        LinearLayout body=sheet();
        a.text(body,t("发现新版本")+"  v"+info.version,23,a.INK,true);
        a.text(body,t("当前版本")+"  v"+BuildConfig.VERSION_NAME,15,a.MUTED,false);
        a.text(body,"更新内容",18,a.ACCENT,true).setPadding(0,a.dp(10),0,0);
        TextView notes=a.text(body,"",16,a.INK,false);
        notes.setText(info.notes.isEmpty()?t("此版本未提供更新说明"):info.notes);
        notes.setTextIsSelectable(true);
        if(info.apk==null)a.text(body,"请前往发布页选择适用的安装包。",14,a.MUTED,false);
        LinearLayout actions=a.group(null,true,false);
        a.button(actions,"跳过此版本",false,()->{
            prefs.edit().putString(SKIP,info.version).apply();
            dialog.dismiss();refresh();
        });
        Button get=a.button(actions,info.apk==null?"打开发布页":"下载更新",true,()->open(info.apk==null?info.page:info.apk));
        get.setOnLongClickListener(v->copy(info.apk==null?info.page:info.apk));
        a.equalButtons(actions);
        show(body,actions,670);
    }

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
