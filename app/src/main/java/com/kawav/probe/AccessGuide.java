package com.kawav.probe;

import android.app.AlertDialog;
import android.net.Uri;
import java.io.*;
import java.util.*;

/** One access flow shared by first run, the library and Settings. */
final class AccessGuide {
    static final String CANCELLED="已取消授权，原有设置不变。";
    static final String WRONG="请选择 Recorder，里面应有 Normal 或 Event。";
    static final String WRONG_SENTRY="请选择 SentryMode，里面应有 EVT。";
    static final String UNREADABLE="无法读取所选目录。请检查存储卡，重新选择或改用另一种方式。";
    static final String NO_PICKER="系统无法选择文件夹，请切换到右侧标签授权存储访问。";
    static final String REFUSED="未开启存储权限。可重试，或切换到「仅授权录像目录」。";
    static final String NO_SETTINGS="无法打开系统权限设置，请切换到「仅授权录像目录」。";
    private final HomeActivity a;
    private Boolean all;
    String problem="";

    AccessGuide(HomeActivity activity){a=activity;}
    static boolean needsAccess(StorageIndex index){
        return index!=null&&!index.access&&index.opened==0&&index.authorized==0;
    }
    boolean allTab(){return all!=null?all:StorageIndex.granted(a);}
    void clear(){all=null;problem="";}
    void tab(boolean value){all=value;problem="";a.render();}
    void failure(String msg){
        problem=msg;
        Events.record(a,"授权引导 "+msg);
        a.render();
    }
    void scanFailed(){failure("检查录像目录失败，请检查 SD 卡后刷新。");}
    void refresh(){problem="";a.sourceRefresh();}
    void storageResult(boolean granted,boolean previouslyGranted){
        all=granted||!previouslyGranted;
        problem=!granted&&!previouslyGranted?REFUSED:"";
        a.sourceRefresh();
    }
    void toggle(int k,boolean enabled){
        a.changeAccess(()->a.async("正在检查录像目录…",()->{
            RecordingSources next=RecordingSources.load(a);
            next.setEnabled(k,!enabled);
            next.storeSwitches(a);
            Events.record(a,"录像来源 "+RecordingSources.TYPES[k]+" enabled="+!enabled);
            return this::refresh;
        }));
    }
    void request(int target){
        a.changeAccess(()->a.pick(HomeActivity.SOURCE_TREE+target,null));
    }
    void custom(RecordingSources saved){
        String[] labels=new String[3];
        for(int i=0;i<labels.length;i++){
            int k=RecordingSources.ORDER[i];
            labels[i]=a.t(RecordingSources.LABELS[k])+"   ·   "+StorageIndex.PATHS[k];
        }
        a.alert().setTitle(a.t("选择要更改的录像来源")).setItems(labels,(d,i)->{
            int k=RecordingSources.ORDER[i];
            a.changeAccess(()->choose(k,saved.value[k]));
        }).setNegativeButton(a.t("取消"),null).show();
    }
    private void choose(int k,String current){
        if(!StorageIndex.granted(a)){request(k);return;}
        List<StorageIndex.Root> roots=StorageIndex.roots(a);
        List<String> labels=new ArrayList<>();
        labels.add(a.t("系统文件夹选择器"));
        for(StorageIndex.Root r:roots)labels.add(a.t(r.removable?"可移动存储":"共享存储")+"   "+r.dir);
        if(!current.isEmpty()&&!RecordingSources.OFF.equals(current))labels.add(a.t("恢复自动")+"   ·   "+StorageIndex.PATHS[k]);
        a.alert().setTitle(a.t(RecordingSources.LABELS[k])).setItems(labels.toArray(new String[0]),(d,i)->{
            if(i==0)request(k);
            else if(i>roots.size())select(k,"");
            else{File root=roots.get(i-1).dir;browse(k,root,root);}
        }).setNegativeButton(a.t("取消"),null).show();
    }
    private void browse(int k,File root,File dir){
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
                AlertDialog.Builder b=a.alert().setTitle(dir.getPath()).setItems(labels,(d,i)->browse(k,root,folders.get(i)))
                    .setNegativeButton(a.t("取消"),null);
                if(!root.equals(dir)){
                    b.setNeutralButton(a.t("上一级"),(d,i)->browse(k,root,dir.getParentFile()));
                    b.setPositiveButton(a.t("使用此目录"),(d,i)->select(k,dir.getPath()));
                }
                b.show();
            };
        });
    }
    void selected(int target,Uri uri){
        if(uri==null||!"content".equals(uri.getScheme())){failure(CANCELLED);return;}
        select(target,uri.toString());
    }
    private void select(int target,String path){
        a.async("正在检查录像目录…",()->{
            try{
                RecordingSources next=RecordingSources.load(a);
                if(path.isEmpty())next.value[target]="";
                else if(next.bindTarget(a,target,path)==0){
                    return ()->failure(target==RecordingSources.RECORDER?WRONG:
                            target==RecordingSources.SENTRY?WRONG_SENTRY:"所选目录与录像类型不符，请重新选择。");
                }
                next.commitSelection(a,path);
                return ()->{refresh();a.toast("已保存录像来源");};
            }catch(Exception e){
                Events.failure(a,"授权引导 检查目录",e);
                return ()->failure("目录重叠".equals(e.getMessage())?"目录重叠":UNREADABLE);
            }
        });
    }
}
