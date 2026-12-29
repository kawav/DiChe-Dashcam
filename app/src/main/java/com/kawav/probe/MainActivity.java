package com.kawav.probe;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    static final int BG=0xff0c1524, CARD=0xff17263b, MINT=0xff65e3c4, INK=0xffeff6ff, DIM=0xffb0c3db, BLUE=0xff284059;
    static final int VIDEO=1,ATTACH=2,SAVE=3;
    final List<Uri> sources=new ArrayList<>(), extra=new ArrayList<>();
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final List<View> controls=new ArrayList<>();
    final AtomicBoolean active=new AtomicBoolean();
    LinearLayout root;
    TextView selected,status,attachments,log;
    CheckBox includeClips,includeScreen;
    Button cancel,save,saveAs;
    volatile Thread runner;
    File dir;
    String picker="内置五向测试片", fileName;
    boolean running;
    final StoragePanel storage=new StoragePanel(this);

    int dp(int v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    GradientDrawable box(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius));
        return d;
    }
    LinearLayout group(LinearLayout parent,boolean horizontal,boolean card) {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(card) {
            l.setBackground(box(CARD,18));
            l.setPadding(dp(18),dp(14),dp(18),dp(16));
        }
        if(parent!=null) add(parent,l,card?12:0);
        return l;
    }
    void add(LinearLayout p,View v,int gap) {
        boolean row=p.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?0:-1,-2,row?1:0);
        lp.topMargin=dp(gap);
        if(row && p.getChildCount()>0) lp.leftMargin=dp(10);
        p.addView(v,lp);
    }
    TextView label(LinearLayout p,String s,int sp,int color,boolean bold) {
        TextView v=new TextView(this);
        v.setText(s); v.setTextSize(sp); v.setTextColor(color);
        if(bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setLineSpacing(dp(2),1);
        add(p,v,4);
        return v;
    }
    Button button(LinearLayout p,String name,boolean main,View.OnClickListener click) {
        Button b=new Button(this);
        b.setAllCaps(false); b.setText(name); b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD); b.setTextColor(main?BG:INK);
        b.setBackground(box(main?MINT:BLUE,12)); b.setMinHeight(dp(51));
        b.setPadding(dp(8),dp(7),dp(8),dp(7));
        b.setOnClickListener(v->{Events.record(this,"点击 "+name);click.onClick(v);});
        controls.add(b); add(p,b,10);
        return b;
    }
    CheckBox option(LinearLayout p,String name,boolean checked) {
        CheckBox b=new CheckBox(this);
        b.setText(name); b.setTextColor(INK); b.setTextSize(15);
        b.setMinHeight(dp(44)); b.setChecked(checked); controls.add(b); add(p,b,2);
        return b;
    }
    @Override protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        dir=new File(getFilesDir(),"latest");
        dir.mkdirs();
        Events.record(this,"启动 "+BuildConfig.VERSION_NAME+" allFiles="+StorageIndex.granted(this));
        if(Intent.ACTION_SEND.equals(getIntent().getAction())) {
            Uri u=getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
            if(u!=null && "content".equals(u.getScheme())) {
                sources.add(u); picker="文件管理器分享";
            }
        }
        layout();
        if(new File(dir,"report.json").isFile()) {
            status.setText("发现上次记录，可直接保存或重新检测");
            summary();
        }
        storage.start();
    }
    @Override protected void onResume(){super.onResume(); storage.resume();}
    private void layout() {
        boolean wide=getResources().getConfiguration().screenWidthDp>=750;
        boolean media=includeClips!=null && includeClips.isChecked();
        boolean shot=includeScreen!=null && includeScreen.isChecked();
        String msg=status==null?"就绪  ·  请在驻车时使用":status.getText().toString();
        String last=log==null?"":log.getText().toString();
        controls.clear();
        root=group(null,false,false);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout head=group(root,false,false);
        int pad=dp(wide?24:16);
        head.setPadding(pad,dp(8),pad,dp(10));
        label(head,"迪车录像    /    诊断     "+BuildConfig.VERSION_NAME,22,INK,true);
        status=label(head,msg,16,MINT,true);
        ScrollView sc=new ScrollView(this);
        root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=group(null,wide,false);
        body.setPadding(pad,0,pad,dp(36));
        sc.addView(body);
        LinearLayout left=group(body,false,false);
        LinearLayout right=wide?group(body,false,false):left;
        storage.layout(left);
        LinearLayout choose=group(left,false,true);
        label(choose,"02   读取与裁剪测试",19,MINT,true);
        selected=label(choose,"",16,INK,true);
        LinearLayout buttons=group(choose,true,false);
        button(buttons,"系统选片",false,v->pick(VIDEO));
        button(buttons,"清空选择",false,v->{sources.clear();picker="内置五向测试片";update();});
        button(choose,"开始检测",true,v->start());
        cancel=button(choose,"停止检测",false,v->{Thread t=runner;if(t!=null)t.interrupt();});
        label(choose,"只读原片，试切开头约 5 秒。未选录像时使用内置片。",14,DIM,false);
        LinearLayout send=group(right,false,true);
        label(send,"03   保存诊断包",19,MINT,true);
        label(send,"包含操作记录、最近的扫描和检测结果。未找到录像也可保存。截图、短片和附件可选。",15,DIM,false);
        includeScreen=option(send,"附上本应用当前界面截图",shot);
        includeClips=option(send,"附上裁剪测试短片（无声）",media);
        attachments=label(send,"",14,DIM,false);
        LinearLayout fileButtons=group(send,true,false);
        button(fileButtons,"添加附件",false,v->pick(ATTACH));
        button(fileButtons,"移除附件",false,v->{extra.clear();update();});
        save=button(send,"保存 ZIP 到下载目录",true,v->export(false));
        saveAs=button(send,"另存到 U 盘或其他位置",false,v->export(true));
        LinearLayout detail=group(right,false,true);
        label(detail,"检测明细",17,INK,true);
        log=label(detail,last,14,DIM,false);
        if(last.isEmpty()) log.setText("结果会保留到下次检测。可在异常中断后重新打开应用保存。");
        button(detail,"清除本机检测记录",false,v->new AlertDialog.Builder(this)
                .setMessage("清除上次报告、临时短片和附件选择？已导出的 ZIP 保留。")
                .setPositiveButton("清除",(dialog,id)->{
                    clear(); Events.clear(this); sources.clear(); extra.clear(); picker="内置五向测试片";
                    storage.result=null;
                    log.setText(""); status.setText("已清除"); includeClips.setChecked(false);update();
                }).setNegativeButton("返回",null).show());
        setContentView(root);
        update();
    }
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c);layout(); }
    void update() {
        selected.setText(sources.isEmpty()?"尚未选择录像":picker+"   ·   已选 "+sources.size()+" / 2 段录像");
        attachments.setText("另附 "+extra.size()+" 个文件   ·   按可用空间打包，失败项跳过");
        for(View b:controls) {
            boolean enabled=!active.get();
            b.setEnabled(enabled); b.setAlpha(enabled?1f:0.42f);
        }
        cancel.setText(running?"停止当前操作":"停止检测");
        cancel.setVisibility(running?View.VISIBLE:View.GONE);
        cancel.setEnabled(running);cancel.setAlpha(1f);
        storage.update();
    }
    void note(String text) { status.setText(text); }
    private void summary() {
        try { log.setText(Archive.summary(dir)); } catch(Exception e) { log.setText(Diagnostics.error(e)); }
    }
    private void clear() {
        File[] files=dir.listFiles();
        if(files!=null) for(File f:files) f.delete();
        new File(getCacheDir(),"return.zip").delete();
    }
    private void pick(int code) {
        if(code==VIDEO && sources.size()==2) {note("已有两段，请先清空选择");return;}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(code==VIDEO?"video/*":"*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
                .putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try { startActivityForResult(i,code); }
        catch(ActivityNotFoundException | SecurityException e) {
            try {startActivityForResult(i.setAction(Intent.ACTION_GET_CONTENT),code);}
            catch(Exception second) {
                picker="无可用选择器";
                note("无法打开选择器，可从文件管理器分享视频到本应用，或用内置片");
            }
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        Events.record(this,"选择器返回 request="+request+" result="+result);
        if(result!=RESULT_OK || data==null) return;
        if(request==StoragePanel.TREE) {storage.selected(data.getData());return;}
        if(request==SAVE) {
            if(data.getData()!=null && "content".equals(data.getData().getScheme())) writeZip(data.getData());
            else note("目标不可写，请改用下载目录");
            return;
        }
        List<Uri> target=request==VIDEO?sources:extra;
        int max=request==VIDEO?2:4;
        ClipData files=data.getClipData();
        for(int k=0;k<(files==null?1:files.getItemCount());k++) {
            Uri u=files==null?data.getData():files.getItemAt(k).getUri();
            if(u!=null && "content".equals(u.getScheme()) && !target.contains(u) && target.size()<max) target.add(u);
        }
        if(request==VIDEO && !sources.isEmpty()) picker="系统选择器";
        if(target.isEmpty()) {note("没有获得可读取的文件，请换用系统文件选择器");return;}
        note(request==VIDEO?"已选择 "+target.size()+" 段，请开始检测":"已附加 "+target.size()+" 个文件，最多 4 个");
        update();
    }
    private void start() {
        if(new File(dir,"report.json").exists()) {
            new AlertDialog.Builder(this).setMessage("本次检测会替换上次记录和临时短片。已保存的 ZIP 不受影响。")
                    .setPositiveButton("重新检测",(d,i)->test()).setNegativeButton("返回",null).show();
        } else test();
    }
    private void test() {
        if(!active.compareAndSet(false,true)) return;
        running=true;
        clear();
        log.setText("");
        update();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        List<Uri> inputs=new ArrayList<>(sources);
        String selection=inputs.isEmpty()?"内置五向测试片":picker;
        Events.record(this,"开始检测 "+selection+" count="+inputs.size());
        worker.execute(()->{
            runner=Thread.currentThread();
            try {
                String result=new Diagnostics(getApplicationContext(),dir,s->runOnUiThread(()->{
                    note(s);
                })).run(inputs,selection);
                runOnUiThread(()->note(result));
            } catch(InterruptedException e) { Events.record(this,"停止检测"); runOnUiThread(()->note("已停止，可导出已有记录")); }
            catch(Exception e) {Events.failure(this,"检测中断",e);runOnUiThread(()->note("检测中断  "+Diagnostics.error(e)));}
            finally {
                runner=null;
                runOnUiThread(()->{
                    running=false; active.set(false);
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    summary();update();
                });
            }
        });
    }
    private void export(boolean custom) {
        fileName="DiChe-Probe-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+".zip";
        if(custom) {
            Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,fileName);
            try {startActivityForResult(intent,SAVE);}
            catch(Exception e) { Events.failure(this,"另存失败",e); note("无法另存，请用下载目录"); }
        } else if(Build.VERSION.SDK_INT<29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},42);
        } else writeZip(null);
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if(code==StoragePanel.READ){storage.refresh(false);return;}
        if(code==42 && results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED) writeZip(null);
        else note("无写入权限，请用另存功能");
    }
    private void writeZip(Uri destination) {
        if(!active.compareAndSet(false,true)) return;
        Bitmap shot=null;
        if(includeScreen.isChecked()) {
            try {
                shot=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);
                root.draw(new Canvas(shot));
            } catch(Exception | OutOfMemoryError e) {
                active.set(false);note("截图失败，请取消截图再保存");return;
            }
        }
        final Bitmap capture=shot;
        final boolean media=includeClips.isChecked();
        final List<Uri> attachments=new ArrayList<>(extra);
        Events.record(this,"导出开始 screen="+(capture!=null)+" clips="+media+" extras="+attachments.size());
        running=true;
        note("正在打包，请稍候…");
        update();
        worker.execute(()->{
            runner=Thread.currentThread();
            try {
                if(capture!=null) try(OutputStream out=new FileOutputStream(new File(dir,"screen.png"))) {
                    if(!capture.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException("截图失败");
                }
                File file=Archive.pack(this,dir,media,capture!=null,attachments,bytes->runOnUiThread(()->note("正在读取附件 · "+(bytes>>20)+" MiB")));
                int skipped=Archive.skipped(file,attachments.size());
                String target=Archive.publish(this,file,fileName,destination);
                Events.record(this,"导出完成 skipped="+skipped);
                runOnUiThread(()->note("已保存  "+target+(skipped>0?" · 已跳过 "+skipped+" 个附件":"")));
            } catch(Exception e) {Events.failure(this,"导出失败",e);runOnUiThread(()->note("导出失败，尝试移除附件或更换目录  "+Diagnostics.error(e)));}
            finally {
                if(capture!=null) capture.recycle();
                new File(getCacheDir(),"return.zip").delete();
                new File(dir,"screen.png").delete();
                runner=null;
                runOnUiThread(()->{running=false;active.set(false); update();});
            }
        });
    }
    @Override public void onBackPressed() {
        if(active.get()) note("请先停止检测或等待导出完成");
        else super.onBackPressed();
    }
    @Override protected void onDestroy() { worker.shutdownNow();super.onDestroy(); }
}
