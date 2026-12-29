package com.kawav.probe;

import android.graphics.*;
import android.view.*;
import android.widget.*;

/** Fast seek over virtual rows. The bubble belongs to the overlay, not a recycled row. */
final class TimeList extends FrameLayout {
    interface Label {String at(int row);}
    final ListView list;
    final TextView bubble;
    final HomeActivity a;
    final Rail rail;
    final Label label;
    float fraction;
    boolean dragging;
    TimeList(HomeActivity activity,View header,BaseAdapter adapter,Label label,int position,int top){
        super(activity);a=activity;this.label=label;
        list=new ListView(a);list.setDivider(null);list.setVerticalScrollBarEnabled(false);
        if(header!=null)list.addHeaderView(header,null,false);
        list.setSelector(android.R.color.transparent);
        list.setAdapter(adapter);
        list.setPadding(a.dp(a.wide?22:12),0,a.dp(a.wide?52:36),a.dp(12));
        addView(list,new LayoutParams(-1,-1));
        bubble=new TextView(a);bubble.setTextSize(a.wide?21:16);bubble.setTextColor(a.BG);
        bubble.setBackground(a.fill(a.ACCENT,20));bubble.setPadding(a.dp(16),a.dp(10),a.dp(16),a.dp(10));
        bubble.setVisibility(INVISIBLE);
        LayoutParams bp=new LayoutParams(-2,-2,Gravity.END|Gravity.TOP);bp.rightMargin=a.dp(a.wide?54:39);
        addView(bubble,bp);
        rail=new Rail();addView(rail,new LayoutParams(a.dp(a.wide?52:36),-1,Gravity.END));
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int state){}
            public void onScroll(AbsListView v,int first,int visible,int total){
                if(dragging||visible==0)return;
                boolean can=v.canScrollVertically(1)||v.canScrollVertically(-1);
                rail.setVisibility(can?VISIBLE:INVISIBLE);
                fraction=!v.canScrollVertically(1)?1f:Math.min(1f,first/(float)Math.max(1,total-visible+1));
                rail.invalidate();
            }
        });
        if(position!=0||top!=0)list.setSelectionFromTop(Math.min(position,list.getCount()-1),top);
    }
    final class Rail extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final int h=a.dp(a.wide?68:54);
        Rail(){super(a);setContentDescription(a.t("拖动按时间定位"));setClickable(true);}
        @Override protected void onDraw(Canvas c){
            float x=getWidth()/2f,y=h/2f+fraction*(getHeight()-h);
            p.setColor(a.SOFT);c.drawRoundRect(x-a.dp(3),0,x+a.dp(3),getHeight(),a.dp(4),a.dp(4),p);
            p.setColor(a.ACCENT);float w=a.dp(dragging?16:a.wide?14:11);
            c.drawRoundRect(x-w,y-h/2f,x+w,y+h/2f,w,w,p);
            p.setColor(a.BG);p.setStrokeWidth(a.dp(2));
            for(int i=-1;i<=1;i++)c.drawLine(x-w*.46f,y+i*a.dp(5),x+w*.46f,y+i*a.dp(5),p);
        }
        public boolean performClick(){super.performClick();return true;}
        @Override public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_UP){
                dragging=false;bubble.setVisibility(INVISIBLE);invalidate();performClick();return true;
            }
            if(list.getCount()==0)return true;
            dragging=true;getParent().requestDisallowInterceptTouchEvent(true);
            fraction=Math.max(0,Math.min(1,(e.getY()-h/2f)/Math.max(1,getHeight()-h)));
            int index=Math.round(fraction*(list.getCount()-1));
            list.setSelectionFromTop(index,0);
            bubble.setText(label.at(Math.max(0,index-list.getHeaderViewsCount())));
            bubble.setTranslationY(Math.max(0,Math.min(getHeight()-a.dp(54),e.getY()-a.dp(26))));
            bubble.setVisibility(VISIBLE);invalidate();return true;
        }
    }
}
