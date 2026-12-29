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
    private final RecordingSources original,draft;
    private final Set<Uri> pending=new HashSet<>();
    private final StorageIndex index;
    private AlertDialog dialog;
    private LinearLayout body;
    private int slot;
    SourcePanel(HomeActivity activity,RecordingSources saved,StorageIndex last){
        a=activity;original=saved;draft=new RecordingSources(saved);index=last;
    }
    String t(String s){return a.t(s);}
    void show(){
        dialog=a.alert().create();
        ScrollView scroll=new ScrollView(a);
        body=a.group(null,false,false);body.setPadding(a.dp(18),a.dp(8),a.dp(18),a.dp(18));body.setBackgroundColor(a.BG);
        scroll.addView(body);dialog.setView(scroll);
        dialog.setOnCancelListener(d->cancel());dialog.show();
        dialog.getWindow().setLayout(-1,-2);
        render();
    }
    void cancel(){
        if(!pending.isEmpty())RecordingSources.release(a,pending,original);
        pending.clear();if(dialog!=null)dialog.dismiss();a.sourcePanel=null;
    }
    private String summary(int k){
        String v=draft.value[k];
        StringBuilder result=new StringBuilder(v.isEmpty()?t("自动")+" · "+StorageIndex.PATHS[k]:v.equals("-")?t("待授权"):RecordingSources.display(v));
        if(!v.equals(original.value[k]))return result+"\n"+t("待保存");
        if(index==null||v.equals("-"))return result.toString();
        for(int j=0;j<index.checks.length();j++){
            JSONObject o=index.checks.optJSONObject(j);
            String target=o.optString("target");
            if(!target.endsWith("/"+RecordingSources.TYPES[k]))continue;
            String state=o.optString("state");
            String msg=switch(state){
                case "ok" -> t("已连接")+" · "+o.optInt("mp4")+" MP4";
                case "partial" -> t("部分结果");
                case "permission" -> t("待授权");
                case "missing_or_inaccessible" -> t("未找到目录");
                default -> t("不可读，请重新授权");
            };
            result.append("\n").append(t(target.split("/")[0])).append("  ·  ").append(msg);
        }
        return result.toString();
    }
    private void render(){
        body.removeAllViews();
        a.text(body,"录像来源",23,a.INK,true);
        LinearLayout top=a.group(body,true,false);
        a.button(top,"选择 Recorder 文件夹",false,()->choose(-1));
        a.button(top,StorageIndex.granted(a)?"重新检测":"允许所有文件访问",false,()->{
            if(StorageIndex.granted(a)){
                if(!Arrays.equals(draft.value,original.value)){a.toast("待保存");return;}
                cancel();a.sourceChanged();
            }
            else a.confirm("允许所有文件访问","此权限允许读写共享存储。应用仅扫描录像目录，也可返回选择文件夹。",a::grant);
        });
        if(!original.legacy.isEmpty()){
            a.text(body,t("旧目录待归类")+" · "+RecordingSources.display(original.legacy),16,a.MUTED,false);
            LinearLayout row=a.group(body,true,false);
            for(int k=0;k<2;k++){int n=k;a.button(row,k==0?"设为紧急录像":"设为普通录像",false,()->{slot=n;stage(original.legacy);});}
        }
        LinearLayout row=a.group(body,a.wide,false);
        for(int k=0;k<2;k++){
            int n=k;
            LinearLayout p=a.group(row,false,true);
            a.text(p,t(k==0?"紧急录像":"普通录像")+"   "+RecordingSources.TYPES[k],19,a.INK,true);
            a.text(p,summary(k),15,a.MUTED,false);
            LinearLayout controls=a.group(p,true,false);
            a.button(controls,"选择文件夹",true,()->choose(n));
            a.button(controls,"恢复自动",false,()->{draft.value[n]="";render();});
        }
        LinearLayout buttons=a.group(body,true,false);
        a.button(buttons,"取消",false,()->{if(!a.busy)cancel();});
        a.button(buttons,"保存并刷新",true,this::save);
    }
    private void save(){
        RecordingSources change=new RecordingSources(draft);
        if(Arrays.equals(change.value,original.value)){cancel();return;}
        if(a.busy)return;
        a.async("保存并刷新",()->{
            for(int k=0;k<2;k++){
                String v=change.value[k];
                if(v.equals(original.value[k]))continue;
                if(v.isEmpty()&&!StorageIndex.granted(a))throw new IOException("自动模式需要所有文件访问");
                if(!v.isEmpty()&&!RecordingSources.readable(a,v))throw new IOException("不可读，请重新授权");
            }
            change.save(a);
            return ()->{
                RecordingSources.release(a,pending,change);pending.clear();
                dialog.dismiss();a.sourcePanel=null;a.sourceChanged();
            };
        });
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
    void selected(Uri uri){
        try{
            boolean had=false;
            for(UriPermission grant:a.getContentResolver().getPersistedUriPermissions())if(uri.equals(grant.getUri())&&grant.isReadPermission())had=true;
            a.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(!had)pending.add(uri);
            stage(uri.toString());
        }catch(SecurityException e){a.toast("不可读，请重新授权");}
    }
    private void stage(String v){
        int k=slot;
        a.async("选择文件夹",()->{
            RecordingSources next=new RecordingSources(draft);
            if(k<0){
                boolean found=false;
                for(int i=0;i<2;i++){
                    String path=RecordingSources.child(a,v,i);
                    if(path!=null){found=true;next.value[i]=path;}
                }
                if(!found)throw new IOException("未找到录像子目录");
            }else{
                if(!RecordingSources.readable(a,v))throw new IOException("不可读，请重新授权");
                next.value[k]=v;
            }
            return ()->{
                System.arraycopy(next.value,0,draft.value,0,2);
                render();
            };
        });
    }
}
