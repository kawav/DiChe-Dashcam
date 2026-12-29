package com.kawav.probe;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class StoragePanel {
    static final int TREE=41, READ=43;
    final MainActivity a;
    TextView permission, counts;
    Button videos;
    StorageIndex result;
    boolean awaiting;
    StoragePanel(MainActivity activity) {a=activity;}

    void layout(LinearLayout parent) {
        LinearLayout box=a.group(parent,false,true);
        a.label(box,"01   记录仪目录",19,MainActivity.MINT,true);
        permission=a.label(box,"",15,MainActivity.DIM,false);
        LinearLayout row=a.group(box,true,false);
        a.button(row,"所有文件访问",false,v->settings());
        a.button(row,"只授权文件夹",false,v->choose());
        LinearLayout browse=a.group(box,true,false);
        a.button(browse,"浏览存储",false,v->roots());
        a.button(browse,"临时查默认目录",false,v->remember(""));
        counts=a.label(box,"",15,MainActivity.INK,true);
        LinearLayout scan=a.group(box,true,false);
        a.button(scan,"刷新目录",false,v->refresh(true));
        videos=a.button(scan,"选择录像",true,v->list());
    }
    private String temporary;
    void update() {
        String saved=(temporary==null?"":temporary);
        String mode=temporary==null?"沿用车机录像来源":saved.isEmpty()?"默认三目录":
                saved.startsWith("content:")?"已指定系统授权文件夹":"已指定本地目录";
        permission.setText("所有文件访问"+(StorageIndex.granted(a)?"已开启":"未开启")+"   ·   "+mode);
        if(result==null) counts.setText("授权后自动查找，可随时刷新");
        else {
            counts.setText("共 "+result.items.size()+" 段   ·   普通 "+result.normalCount+"   ·   锁定 "+result.eventCount+"   ·   哨兵 "+result.sentryCount+
                    (result.partial?"   ·   部分结果":"")+(result.denied>0?"   ·   有目录不可读":""));
        }
        boolean enabled=!a.active.get() && result!=null && !result.items.isEmpty();
        videos.setEnabled(enabled); videos.setAlpha(enabled?1f:0.45f);
    }
    void start() {
        refresh(false);
    }
    void resume() {
        if(awaiting) {
            awaiting=false;
            Events.record(a,"从设置返回 access="+StorageIndex.granted(a));
            refresh(false);
        }
        a.update();
    }
    void settings() {
        Events.record(a,"打开所有文件访问设置");
        if(Build.VERSION.SDK_INT<30) {
            if(StorageIndex.granted(a)) refresh(false);
            else a.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},READ);
            return;
        }
        new AlertDialog.Builder(a).setTitle("允许直接访问共享存储")
            .setMessage("Android 的此项权限允许读写共享存储。本应用只读取录像，自动扫描默认或指定目录。也可以返回并只授权 Recorder 文件夹。")
            .setNegativeButton("返回",null).setPositiveButton("打开设置",(d,i)->{
                try {
                    awaiting=true;
                    a.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:"+a.getPackageName())));
                } catch(Exception e) {
                    Events.failure(a,"专用授权页不可用",e);
                    try {a.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
                    catch(Exception ex) {
                        awaiting=false;Events.failure(a,"授权列表不可用",ex);
                        a.note("车机没有提供授权入口，请点「只授权文件夹」");
                    }
                }
            }).show();
    }
    void choose() {
        Events.record(a,"请求选择目录");
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),TREE);
        } catch(Exception e) {
            Events.failure(a,"目录选择器不可用",e); a.note("目录选择器不可用，请尝试所有文件访问或单独选片");
        }
    }
    void selected(Uri uri) {
        if(uri==null || !"content".equals(uri.getScheme())) {a.note("无有效的文件夹授权");return;}
        remember(uri.toString());
    }
    void remember(String folder) {
        temporary=folder;
        Events.record(a,folder.isEmpty()?"默认双目录":folder.startsWith("content:")?"系统授权目录":"指定本地路径");
        a.sources.clear(); a.picker="内置五向测试片";
        refresh(true);
    }
    interface Work { Runnable run() throws Exception; }
    void background(String title,Work job) {
        if(!a.active.compareAndSet(false,true)) return;
        a.update();a.note(title);Events.record(a,title);
        a.worker.execute(()->{
            Runnable done;
            try {done=job.run();}
            catch(Exception e) {
                Events.failure(a,title,e);
                done=()->a.note("读取失败 · "+e.getClass().getSimpleName()+"，请检查授权和存储卡");
            }
            Runnable complete=done;
            a.runOnUiThread(()->{
                a.active.set(false);
                if(a.isFinishing() || a.isDestroyed()) return;
                a.update();
                // A just-dismissed parent dialog may still own focus when a fast listing completes.
                complete.run();
            });
        });
    }
    void refresh(boolean show) {
        if(a.active.get()) return;
        result=null;
        background("正在扫描录像目录…",()->{
            StorageIndex scan=new StorageIndex(a,temporary);
            scan.scan();
            return ()->{
                result=scan;
                a.update();
                if(scan.items.isEmpty()) {
                    if(!scan.access && !scan.folder.startsWith("content:")) a.note("请先开启所有文件访问，或只授权 Recorder 文件夹");
                    else if(scan.opened>0) a.note("目录已打开，未找到 MP4。请检查录像目录");
                    else a.note("目录不存在或不可读，请检查存储卡，或改用「只授权文件夹」");
                } else {
                    a.note("已找到 "+scan.items.size()+" 段，选择已录完的文件进行检测");
                    if(show) list();
                }
            };
        });
    }
    void list() {
        if(result==null || result.items.isEmpty()) return;
        List<StorageIndex.Item> items=result.items;
        String[] names=new String[items.size()];
        boolean[] checked=new boolean[items.size()];
        SimpleDateFormat fmt=new SimpleDateFormat("MM-dd HH:mm",Locale.US);
        for(int i=0;i<items.size();i++) {
            StorageIndex.Item f=items.get(i);
            names[i]=f.category()+"   ·   "+f.name+"\n"+(f.time>0?fmt.format(new Date(f.time))+"   ":"")+
                    (f.bytes>=0?String.format(Locale.US,"%.1f MiB",f.bytes/1048576.0):"大小未知");
            checked[i]=a.sources.contains(f.uri);
        }
        List<Uri> pending=new ArrayList<>(a.sources);
        new AlertDialog.Builder(a).setTitle("最近修改优先   ·   最多两段")
            .setMultiChoiceItems(names,checked,(d,which,on)->{
                Uri u=items.get(which).uri;
                if(!on) pending.remove(u);
                else if(pending.size()>=2) {
                    ((AlertDialog)d).getListView().setItemChecked(which,false);
                    Toast.makeText(a,"最多两段，请先取消之前的选择",Toast.LENGTH_SHORT).show();
                } else pending.add(u);
            }).setNegativeButton("取消",null).setPositiveButton("确认选择",(d,i)->confirm(pending)).show();
    }
    void confirm(List<Uri> pending) {
        if(pending.isEmpty()) {
            a.sources.clear();a.picker="内置五向测试片";a.update();a.note("已取消选择");return;
        }
        background("验证录像读取权限…",()->{
            for(Uri u:pending) StorageIndex.probe(a,u);
            String method="本地直读";
            for(Uri u:pending) if(!"file".equals(u.getScheme())) {
                method=(temporary==null?"":temporary).startsWith("content:")?"授权文件夹":"系统选片";
            }
            final String source=method;
            Events.record(a,method+" 读文件成功 "+pending.size());
            return ()->{
                a.sources.clear(); a.sources.addAll(pending); a.picker=source;
                a.note("读取成功 · 已选 "+pending.size()+" 段，可开始检测");a.update();
            };
        });
    }
    void roots() {
        if(!StorageIndex.granted(a)) {a.note("请先开启所有文件访问，或用「只授权文件夹」");return;}
        background("查找存储卷…",()->{
            List<StorageIndex.Root> volumes=StorageIndex.roots(a);
            String[] labels=new String[volumes.size()];
            for(int i=0;i<labels.length;i++) labels[i]=volumes.get(i).label();
            return ()->new AlertDialog.Builder(a).setTitle("本地存储   ·   只读浏览")
                    .setItems(labels,(d,i)->browse(volumes.get(i).dir,volumes.get(i).dir))
                    .setNegativeButton("返回",null).setPositiveButton("输入路径",(d,i)->manual(volumes)).show();
        });
    }
    void manual(List<StorageIndex.Root> volumes) {
        EditText text=new EditText(a);
        text.setSingleLine(true);text.setHint("/storage/…/Recorder");
        String old=(temporary==null?"":temporary);
        if(old.startsWith("/")) text.setText(old);
        new AlertDialog.Builder(a).setTitle("输入共享存储中的完整目录").setView(text)
            .setNegativeButton("取消",null).setPositiveButton("打开",(d,i)->{
                try {
                    File dir=new File(text.getText().toString().trim()).getCanonicalFile();
                    for(StorageIndex.Root r:volumes) if(dir.equals(r.dir)||dir.getPath().startsWith(r.dir.getPath()+"/")) {
                        browse(r.dir,dir);return;
                    }
                    a.note("请输入已挂载存储卷中的目录");
                } catch(IOException e){ a.note("路径无效"); }
            }).show();
    }
    void browse(File root,File dir) {
        background("读取文件列表…",()->{
            File[] files=dir.listFiles();
            if(files==null) throw new IOException("Cannot list directory");
            List<File> dirs=new ArrayList<>(),leaves=new ArrayList<>();
            for(File f:files) {
                if(f.isDirectory()) dirs.add(f); else if(f.isFile()) leaves.add(f);
            }
            Comparator<File> byName=(x,y)->x.getName().compareToIgnoreCase(y.getName());
            Collections.sort(dirs,byName);Collections.sort(leaves,byName);
            int folders=dirs.size();
            dirs.addAll(leaves);
            String[] labels=new String[dirs.size()];
            for(int i=0;i<labels.length;i++) labels[i]=(i<folders?"目录  /  ":"文件  ·  ")+dirs.get(i).getName();
            Events.record(a,"浏览成功 folders="+folders+" files="+leaves.size());
            return ()->{
                a.note("目录 "+folders+" 个，文件 "+leaves.size()+" 个");
                new AlertDialog.Builder(a).setTitle(dir.getPath()).setItems(labels,(d,i)->{
                    File f=dirs.get(i);
                    try {
                        if(!f.getCanonicalPath().startsWith(root.getPath()+"/")) {a.note("超出当前存储卷");return;}
                    } catch(IOException e){a.note("路径不可用");return;}
                    if(i<folders) browse(root,f);
                    else if(f.getName().toLowerCase(Locale.ROOT).endsWith(".mp4")) {
                        List<Uri> picked=new ArrayList<>(a.sources);
                        if(!picked.contains(Uri.fromFile(f))) picked.add(Uri.fromFile(f));
                        if(picked.size()>2) a.note("最多两段，请先清空选择"); else confirm(picked);
                    } else background("只读测试文件首字节…",()->{
                        StorageIndex.probe(a,Uri.fromFile(f));
                        Events.record(a,"普通文件读取成功");
                        return ()->a.note("文件可读，未保存内容");
                    });
                }).setPositiveButton("设为录像目录",(d,i)->remember(dir.getPath()))
                  .setNegativeButton("关闭",null)
                  .setNeutralButton("上一级",(d,i)->{if(dir.equals(root)) roots();else browse(root,dir.getParentFile());}).show();
            };
        });
    }
}
