package com.kawav.probe;

import android.app.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import com.kawav.probe.Movies.Entry;

/** Explicit selection only. The activity and storage layer both recheck before removal. */
final class Cleanup extends BaseAdapter {
    private final HomeActivity a;
    private final List<Entry> all,visible=new ArrayList<>();
    private final Set<Entry> chosen=new HashSet<>();
    private final AlertDialog dialog;
    private final Button delete,filter,select;
    private final TextView stats;
    private final ListView list;
    private int mode;
    private final String[] options={"全部成品","7 天前","30 天前","90 天前","手机已保存","网页已发送","大文件 ≥ 100 MiB","已保留"};
    Cleanup(HomeActivity activity,List<Entry> entries){
        a=activity;all=entries;
        LinearLayout box=a.group(null,false,true);
        stats=a.text(box,"",15,a.INK,true);
        LinearLayout row=a.group(box,true,false);
        filter=a.button(row,"",false,this::menu);
        select=a.button(row,"全选可清理项",false,this::toggle);
        list=new ListView(a);list.setDivider(null);list.setAdapter(this);
        box.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        row=a.group(box,true,false);
        a.button(row,"完成",false,this::close);
        delete=a.button(row,"删除",true,this::ask);
        dialog=a.alert().setView(box).create();dialog.setOnCancelListener(d->a.reloadTasks());
        dialog.show();dialog.getWindow().setLayout(a.wide?a.dp(850):-1,-1);
        update();
    }
    private void close(){dialog.dismiss();a.reloadTasks();}
    private String size(long n){return n==0?"0 MiB":a.size(n);}
    private void menu(){
        int[] modes=a.car?new int[]{0,1,2,3,4,5,6,7}:new int[]{0,1,2,3,6,7};
        String[] labels=new String[modes.length];for(int i=0;i<labels.length;i++)labels[i]=a.t(options[modes[i]]);
        a.alert().setItems(labels,(d,i)->{mode=modes[i];chosen.clear();update();list.setSelection(0);}).show();
    }
    private boolean matches(Entry e){
        if(mode>=1&&mode<=3)return e.created>0&&System.currentTimeMillis()-e.created>new int[]{0,7,30,90}[mode]*86400000L;
        return switch(mode){case 4->e.phone;case 5->e.web;case 6->e.bytes>=100L*1024*1024;case 7->e.keep;default->true;};
    }
    private boolean can(Entry e){return !e.keep&&!a.protectedNow(e);}
    private void toggle(){
        if(!chosen.isEmpty())chosen.clear();
        else for(Entry e:visible)if(can(e))chosen.add(e);
        update();
    }
    private long selectedBytes(){long bytes=0;for(Entry e:chosen)bytes+=e.bytes;return bytes;}
    private void update(){
        visible.clear();long total=0,free=0;
        for(Entry e:all){
            total+=e.bytes;
            if(!matches(e))continue;
            visible.add(e);
            if(can(e))free+=e.bytes;else chosen.remove(e);
        }
        stats.setText(a.t("管理成品")+"  "+visible.size()+" / "+all.size()+"  ·  "+size(total)+"\n"+a.t("可清理")+"  "+size(free));
        filter.setText(a.t(options[mode])+" ▾");
        select.setText(a.t(chosen.isEmpty()?"全选可清理项":"取消全选"));
        delete.setEnabled(!chosen.isEmpty());delete.setAlpha(chosen.isEmpty()?.5f:1);
        delete.setText(a.t("删除")+" "+chosen.size()+" · "+size(selectedBytes()));
        notifyDataSetChanged();
    }
    private void ask(){
        if(chosen.isEmpty())return;
        ArrayList<Entry> batch=new ArrayList<>(chosen);
        a.confirm("删除所选成品？",batch.size()+"  ·  "+size(selectedBytes())+"\n"+a.t("原始录像保持不变。"),()->{
            dialog.dismiss();
            a.async("清理成品",()->{
                long bytes=0;int done=0;
                for(Entry e:batch)if(can(e)&&ExportStore.get(a).remove(e)){bytes+=e.bytes;done++;}
                String result=a.t("已清理")+"  "+done+"/"+batch.size()+"  ·  "+size(bytes)+(done<batch.size()?"\n"+a.t("未删除项已保留，请检查文件归属、内容或共享状态。"):"");
                return ()->{a.reloadTasks();a.toast(result);};
            });
        });
    }
    public int getCount(){return visible.size();}
    public Entry getItem(int at){return visible.get(at);}
    public long getItemId(int at){return at;}
    public View getView(int at,View old,ViewGroup parent){
        LinearLayout line=(LinearLayout)old;
        if(line==null){
            line=a.group(null,false,false);
            a.text(line,"",14,a.ACCENT,true);
            LinearLayout row=a.group(line,true,false);row.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox check=new CheckBox(a);check.setTextColor(a.INK);check.setTextSize(a.wide?17:13);
            check.setMinHeight(a.dp(68));check.setButtonTintList(android.content.res.ColorStateList.valueOf(a.ACCENT));a.add(row,check,0);
            a.button(row,"保留",false,()->{}).setLayoutParams(new LinearLayout.LayoutParams(a.dp(a.wide?130:88),a.dp(52)));
        }
        Entry e=getItem(at);
        String date=Timeline.format(e.created).substring(0,10);
        TextView title=(TextView)line.getChildAt(0);title.setText(date.equals(Timeline.UNKNOWN)?a.t("日期未知"):date);
        title.setVisibility(at==0||!Timeline.format(getItem(at-1).created).startsWith(date)?View.VISIBLE:View.GONE);
        LinearLayout row=(LinearLayout)line.getChildAt(1);
        CheckBox check=(CheckBox)row.getChildAt(0);Button pin=(Button)row.getChildAt(1);
        check.setText(e.name+"\n"+size(e.bytes)+" · "+a.stateName(e)+(a.protectedNow(e)?" · "+a.t("使用中"):""));
        check.setEnabled(can(e));check.setChecked(chosen.contains(e));check.setAlpha(can(e)?1f:.6f);
        check.setOnClickListener(v->{if(!chosen.remove(e)&&can(e))chosen.add(e);update();});
        pin.setText(a.t(e.keep?"取消保留":"保留"));
        pin.setOnClickListener(v->{e.keep=!e.keep;ExportStore.get(a).flag(e,"keep",e.keep);update();});
        return line;
    }
}
