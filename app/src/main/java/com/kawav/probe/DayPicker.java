package com.kawav.probe;

import android.app.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class DayPicker {
    interface Select {void apply(String day,boolean reset);}
    final HomeActivity a;
    final Timeline t;
    final Select select;
    final AlertDialog dialog;
    final LinearLayout box;
    final Calendar month=Calendar.getInstance();
    DayPicker(HomeActivity a,Timeline t,Select select){
        this.a=a;this.t=t;this.select=select;
        String key=t.selected.isEmpty()||t.selected.equals(Timeline.UNKNOWN)?(t.days.isEmpty()?t.today:t.days.lastKey()):t.selected;
        if(key.equals(Timeline.UNKNOWN))key=t.today;
        month.set(Integer.parseInt(key.substring(0,4)),Integer.parseInt(key.substring(5,7))-1,1);
        ScrollView scroll=new ScrollView(a);
        box=a.group(null,false,true);scroll.addView(box);
        dialog=a.alert().setView(scroll).create();draw();dialog.show();
        dialog.getWindow().setLayout(a.wide?a.dp(700):-1,-2);
    }
    void choose(String day,boolean reset){dialog.dismiss();select.apply(day,reset);}
    void draw(){
        box.removeAllViews();
        String ym=String.format(Locale.US,"%04d-%02d",month.get(Calendar.YEAR),month.get(Calendar.MONTH)+1);
        LinearLayout top=a.group(box,true,false);
        a.button(top,"‹",false,()->{month.add(Calendar.MONTH,-1);draw();});
        TextView title=a.text(top,ym,19,a.INK,true);title.setGravity(Gravity.CENTER);top.setGravity(Gravity.CENTER_VERTICAL);
        a.button(top,"›",false,()->{month.add(Calendar.MONTH,1);draw();});
        LinearLayout row=a.group(box,true,false);
        for(String s:(a.language==2?"Su Mo Tu We Th Fr Sa":"日 一 二 三 四 五 六").split(" "))
            a.text(row,s,14,a.MUTED,true).setGravity(Gravity.CENTER);
        int blank=month.get(Calendar.DAY_OF_WEEK)-1,max=month.getActualMaximum(Calendar.DAY_OF_MONTH);
        for(int i=0;i<((max+blank+6)/7)*7;i++){
            if(i%7==0){row=a.group(box,true,false);row.setBaselineAligned(false);}
            int n=i-blank+1;
            if(n<1||n>max){a.add(row,new View(a),0);continue;}
            String key=ym+String.format(Locale.US,"-%02d",n);
            int[] count=t.days.get(key);
            boolean on=key.equals(t.selected);
            TextView cell=a.text(row,"",14,a.INK,true);
            cell.setGravity(Gravity.CENTER);cell.setTextSize(a.wide?16:13);cell.setLineSpacing(0,1);
            cell.setMinHeight(a.dp(a.wide?54:46));cell.setIncludeFontPadding(false);
            cell.setBackground(a.fill(on?a.ACCENT:count==null?a.PANEL:a.SOFT,13));
            cell.setTextColor(on?a.BG:count!=null&&count[1]>0?a.DANGER:count!=null&&count[2]>0?a.ACCENT:a.INK);
            cell.setText(n+(count==null?"":"\n"+count[0]+(count[1]>0?"•":"")+(count[2]>0?"◆":"")));
            if(count==null)cell.setAlpha(.25f);else cell.setOnClickListener(v->choose(key,false));
        }
        a.text(box,"• "+a.t("锁定 •  哨兵 ◆")+"    /    "+a.t("下方数字为段数"),13,a.MUTED,false);
        if(t.days.containsKey(Timeline.UNKNOWN))a.button(box,"日期未知",false,()->choose(Timeline.UNKNOWN,false));
        row=a.group(box,true,false);
        a.button(row,"今天",false,()->choose(t.today,false));
        a.button(row,"全部日期",true,()->choose("",false));
        a.button(row,"重置筛选",false,()->choose("",true));
    }
}
