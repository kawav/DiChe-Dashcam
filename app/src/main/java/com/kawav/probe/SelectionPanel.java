package com.kawav.probe;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.view.*;
import android.widget.*;
import com.kawav.probe.StorageIndex.Item;
import java.util.*;

/** The batch owns the selection. This panel only manages its views and explicit user decisions. */
final class SelectionPanel {
    static final int WRITE_TREE=21,WRITE_FILES=22;
    private final HomeActivity a;
    final RecordingBatch batch;
    private final String scope;
    private Uri expected;
    private AlertDialog dialog;
    private Button all,range,delete,review,clear;
    private TextView count,bytes,hint,kinds;
    private int savedRow,savedTop;
    private String t(String label){return a.t(label);}
    private String fmt(String label,Object...args){return String.format(Locale.getDefault(),t(label),args);}
    private String amount(long n){return n>=1073741824L?String.format(Locale.US,"%.2f GiB",n/1073741824.0):n==0?"0 MiB":a.size(n);}
    private boolean live(){return a.selection==this&&!a.isDestroyed()&&!a.isFinishing();}
    SelectionPanel(HomeActivity activity,RecordingBatch selection,String date,int filter){
        a=activity;batch=selection;
        List<String> labels=new ArrayList<>();
        for(int i:RecordingSources.ORDER)if((filter&(1<<i))!=0)labels.add(t(RecordingSources.LABELS[i]));
        scope=date+" · "+android.text.TextUtils.join(" / ",labels);
    }
    void end(){
        batch.stop=true;
        if(dialog!=null)dialog.dismiss();
    }
    void back(){
        if(batch.range){batch.cancelRange();refresh();}
        else if(batch.review)review();
        else a.leaveSelection(false);
    }
    private Button nav(LinearLayout p,String text,int icon,Runnable click){
        Button b=a.button(p,text,false,click);
        b.setMinHeight(a.dp(a.wide?79:64));b.setTextSize(a.wide?16+a.font:13);
        b.setPadding(0,a.dp(4),0,a.dp(5));
        Drawable d=a.getDrawable(icon).mutate();int side=a.dp(a.wide?27:22);d.setBounds(0,0,side,side);
        b.setCompoundDrawables(null,d,null,null);b.setCompoundDrawablePadding(a.dp(3));
        style(b,false,false);
        return b;
    }
    private void style(Button b,boolean on,boolean danger){
        int ink=on?a.BG:a.INK;
        b.setTextColor(ink);b.setBackground(a.fill(!on?a.SOFT:danger?dangerColor():a.ACCENT,25));
        Drawable d=b.getCompoundDrawables()[1];if(d!=null)d.setTint(ink);
    }
    private int dangerColor(){return a.BG==0xff101d22?0xffffb4ab:0xffb3261e;}
    private void enable(Button b,boolean value){b.setEnabled(value);b.setAlpha(value?1:.43f);}
    void navigation(LinearLayout p){
        nav(p,"取消",R.drawable.select_cancel,()->a.leaveSelection(false));
        all=nav(p,"全选",R.drawable.select_all,()->{
            batch.cancelRange();batch.picked.addAll(batch.eligible);refresh();
        });
        range=nav(p,"选区间",R.drawable.select_range,()->{
            batch.beginOrCancelRange();
            refresh();
        });
        delete=nav(p,"删除",R.drawable.select_delete,this::request);
        style(delete,true,true);
    }
    void header(LinearLayout body){
        LinearLayout row=a.group(body,true,false);row.setBaselineAligned(false);row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout totals=a.group(row,false,false);
        count=a.text(totals,"",a.wide?22:17,a.INK,true);
        bytes=a.text(totals,"",13,a.MUTED,false);
        LinearLayout tools=a.group(row,true,false);
        if(!a.wide)((LinearLayout.LayoutParams)tools.getLayoutParams()).weight=1.25f;
        review=a.button(tools,"仅看已选",false,this::review);
        clear=a.button(tools,"清空",false,()->{
            batch.cancelRange();batch.picked.clear();
            if(batch.review)review();else refresh();
        });
        a.equalButtons(tools);
        LinearLayout labels=a.group(body,a.wide,false);
        labels.setBackground(a.fill(a.SOFT,16));
        ((LinearLayout.LayoutParams)labels.getLayoutParams()).topMargin=a.dp(8);
        labels.setPadding(a.dp(12),0,a.dp(12),a.dp(6));
        hint=a.text(labels,"",14,a.ACCENT,true);
        kinds=a.text(labels,"",14,a.INK,false);
        if(a.wide)kinds.setGravity(Gravity.END);
        update();
    }
    private void update(){
        int n=batch.picked.size(),events=0,sentry=0;long total=0;
        for(Item f:batch.picked){if("Event".equals(f.group))events++;else if("EVT".equals(f.group))sentry++;total+=f.bytes;}
        count.setText(fmt("已选 %d 条",n));
        bytes.setText(t(a.car?"车机本地":"手机本地")+" · "+amount(total));
        hint.setText(!batch.range?scope+" · "+fmt("可选 %d 条",batch.eligible.size()):
                batch.anchor==null?t("点选区间的第一条录像"):batch.anchor.stamp+" · "+t("再点最后一条"));
        kinds.setText(fmt("普通 %d 条 · 锁定 %d 条 · 哨兵 %d 条",n-events-sentry,events,sentry));
        kinds.setTextColor(events+sentry>0?a.DANGER:a.INK);
        enable(all,!batch.review&&n<batch.eligible.size());enable(range,!batch.review&&!batch.eligible.isEmpty());
        style(range,batch.range,false);
        enable(delete,n>0&&!batch.range);enable(clear,n>0||batch.range);
        review.setText(t(batch.review?"返回列表":"仅看已选"));
        style(review,batch.review,false);enable(review,n>0&&!batch.range);
    }
    private void review(){
        if(!batch.review){
            ListView view=a.timeList.list;savedRow=view.getFirstVisiblePosition();
            savedTop=view.getChildCount()==0?0:view.getChildAt(0).getTop();
        }
        batch.review=!batch.review;
        a.libraryPosition(batch.review?0:savedRow,batch.review?0:savedTop);
    }
    void restore(){if(batch.review)a.setLibraryPosition(savedRow,savedTop);}
    private void refresh(){
        if(batch.review){
            if(batch.picked.isEmpty())review();else a.render();
        }else{
            update();
            if(a.timeList!=null)((BaseAdapter)a.timeList.list.getAdapter()).notifyDataSetChanged();
        }
    }
    void tap(Item f){
        if(!live()||a.busy)return;
        if(batch.blocked.containsKey(f)){a.toast(batch.blocked.get(f));return;}
        batch.tap(f);refresh();
    }
    private void show(AlertDialog.Builder builder){
        if(dialog!=null)dialog.dismiss();
        dialog=builder.show();
    }
    void granted(boolean ok){
        expected=null;
        if(!live())return;
        if(ok)request();else a.toast("未获得原目录的写入权限，可继续浏览");
    }
    void result(Intent data){granted(RecordingBatch.acceptGrant(a,expected,data));}
    private void request(){
        if(!live()||a.busy||batch.picked.isEmpty()||batch.range||!a.canManage())return;
        List<Item> targets=batch.selected();
        expected=RecordingBatch.missingGrant(a,targets);
        if(expected!=null){
            Uri root=expected;
            show(a.alert().setTitle(t("授权此目录")).setMessage(t("请选择原录像目录并允许写入，授权后仍需确认删除。")+"\n\n"+DocumentsContract.getTreeDocumentId(root))
                .setNegativeButton(t("取消"),null).setPositiveButton(t("授权此目录"),(d,i)->{
                    Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    intent.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
                    if(Build.VERSION.SDK_INT>=26)intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                            DocumentsContract.buildDocumentUriUsingTree(root,DocumentsContract.getTreeDocumentId(root)));
                    try{a.startActivityForResult(intent,WRITE_TREE);}
                    catch(RuntimeException e){a.toast("系统选择器不可用，请用诊断页浏览存储");}
                }));
            return;
        }
        if(Build.VERSION.SDK_INT<=28&&a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){
            for(Item f:targets)if("file".equals(f.uri.getScheme())){
                a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},WRITE_FILES);return;
            }
        }
        work(targets,null);
    }
    private void work(List<Item> targets,RecordingBatch.Plan plan){
        if(!live()||a.busy||!a.canManage())return;
        boolean checking=plan==null;
        batch.stop=false;
        String title=t(checking?"核对录像":"正在删除原片");
        long start=SystemClock.elapsedRealtime();
        show(a.alert().setTitle(title).setMessage("0 / "+targets.size()).setCancelable(false).setNegativeButton(t("停止"),null));
        AlertDialog progress=dialog;
        Button stop=progress.getButton(AlertDialog.BUTTON_NEGATIVE);
        stop.setOnClickListener(v->{batch.stop=true;stop.setEnabled(false);stop.setText(t("正在停止"));});
        RecordingBatch.Progress listener=(n,total)->{
            if(n==total||n%10==0)a.runOnUiThread(()->{if(progress.isShowing())progress.setMessage(n+" / "+total);});
        };
        a.async(title,()->{
            RecordingBatch.Plan result=checking?batch.prepare(a,targets,listener):plan;
            if(!checking)batch.execute(a,result,listener);
            Events.record(a,(checking?"核对录像":"批量删除")+" requested="+targets.size()+" checked="+result.checked.size()+
                " deleted="+result.deleted.size()+" changed="+result.skipped+" denied="+result.denied+
                " failed="+result.failed+" stopped="+batch.stop+" ms="+(SystemClock.elapsedRealtime()-start));
            return ()->{
                progress.dismiss();
                if(!live())return;
                if(checking){if(!batch.stop)confirm(result);}
                else complete(result);
            };
        });
    }
    private String exceptions(RecordingBatch.Plan p){
        String msg="";
        if(p.skipped>0)msg+="\n"+fmt("文件已变化或无法核实，跳过 %d 条",p.skipped);
        if(p.denied>0)msg+="\n"+fmt("只读或无删除权限 %d 条",p.denied);
        if(p.failed>0)msg+="\n"+fmt("删除失败 %d 条",p.failed);
        return msg;
    }
    private void confirm(RecordingBatch.Plan p){
        List<Item> list=new ArrayList<>(p.checked.keySet());
        int n=list.size();
        if(n==0){
            show(a.alert().setTitle(t("没有可删除的录像")).setMessage(exceptions(p).trim()+"\n"+t("请检查目录权限或退出多选后刷新。"))
                    .setPositiveButton(t("完成"),null));return;
        }
        int events=0,sentry=0;long total=0;Set<String> locations=new LinkedHashSet<>();
        for(Item f:list){
            total+=f.bytes;if("Event".equals(f.group))events++;else if("EVT".equals(f.group))sentry++;
            locations.add(RecordingSources.display(f.source));
        }
        LinearLayout content=a.group(null,false,false);
        int pad=a.dp(22);content.setPadding(pad,0,pad,a.dp(8));
        a.text(content,t(a.car?"车机本地":"手机本地")+" · "+fmt("预计释放 %s",amount(total)),16,a.INK,true);
        a.text(content,list.get(n-1).stamp+(n==1?"":"  –  "+list.get(0).stamp),14,a.MUTED,false);
        a.text(content,android.text.TextUtils.join("\n",locations),13,a.MUTED,false);
        a.text(content,fmt("普通 %d 条 · 锁定 %d 条 · 哨兵 %d 条",n-events-sentry,events,sentry)+exceptions(p),15,a.INK,true);
        a.text(content,"原片删除后无法在应用内恢复。已导出的独立成品会保留。",15,a.INK,false);

        LinearLayout panel=a.group(null,false,false);
        panel.setBackgroundColor(a.PANEL);
        TextView title=a.text(panel,fmt("删除 %d 条录像原片？",n),20,a.INK,true);
        title.setPadding(pad,a.dp(12),pad,a.dp(6));
        // Always visible, even if the list of source folders needs to scroll.
        if(events+sentry>0){
            TextView warning=a.text(panel,fmt("锁定视频 %d 条、哨兵录像 %d 条将一并删除",events,sentry),17,a.DANGER,true);
            warning.setBackground(a.fill((a.DANGER&0xffffff)|0x20000000,12));
            warning.setPadding(a.dp(12),a.dp(9),a.dp(12),a.dp(9));
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)warning.getLayoutParams();
            lp.setMargins(pad,0,pad,a.dp(4));
        }
        ScrollView scroll=new ScrollView(a);scroll.addView(content);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
        LinearLayout actions=a.group(panel,true,false);
        actions.setPadding(pad,0,pad,a.dp(16));
        a.button(actions,"取消",false,()->dialog.dismiss());
        Button yes=a.button(actions,fmt("删除 %d 条",n),true,()->{
            dialog.dismiss();work(list,p);
        });
        style(yes,true,true);a.equalButtons(actions);
        show(a.alert().setView(panel));
    }
    private void complete(RecordingBatch.Plan p){
        String msg=fmt("已删除 %d 条",p.deleted.size())+" · "+amount(p.bytes)+exceptions(p);
        batch.picked.removeAll(p.deleted);batch.eligible.removeAll(p.deleted);batch.scope.removeAll(p.deleted);
        a.removeDeleted(p.deleted);
        if(batch.picked.isEmpty()){a.leaveSelection(true);a.toast(msg);return;}
        a.render();
        if(batch.stop)msg=t("已停止")+ " · "+msg;
        show(a.alert().setTitle(t("删除结果")).setMessage(msg+"\n"+fmt("仍选中 %d 条，可核对后重试",batch.picked.size()))
                .setPositiveButton(t("完成"),null));
    }
}
