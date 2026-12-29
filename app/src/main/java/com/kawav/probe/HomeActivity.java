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
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Vehicle and companion share an editor. Local files stay on this device, paired files are processed by the vehicle. */
public final class HomeActivity extends Activity {
    int BG=0xff0b1320,PANEL=0xff152338,ACCENT=0xff63e2bf,INK=0xffeff5ff,
            MUTED=0xffaabed6,SOFT=0xff243951,DANGER=0xffff998a;
    static final int IMAGE=1,VIDEO=2,TREE=3,CAMERA=4,SETTINGS=5,DIAG=6,SAVE=7,MOBILE_TREE=8,QUICK_TREE=9;
    private final AccessGuide accessGuide=new AccessGuide(this);
    private static final String[] TABS={"录像","任务","连接","设置"};
    private static SplitJob jobs;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ArrayList<StorageIndex.Item> items=new ArrayList<>();
    private final android.util.LruCache<Integer,JSONArray> pages=new android.util.LruCache<>(8);
    private final Set<Integer> loading=new HashSet<>(),failed=new HashSet<>();
    private final ExecutorService paging=Executors.newSingleThreadExecutor();
    private volatile int query;
    private String day="";
    private Timeline remoteAxis;
    private LinearLayout lists;
    TimeList timeList;
    SelectionPanel selection;
    private List<Movies.Entry> registered=Collections.emptyList();
    private final int[] positions=new int[2],tops=new int[2];
    private int listTab;
    private volatile WebShare installer;
    private Bitmap downloadQr;
    private final SmartLink smart=new SmartLink(this);
    private boolean rebind;
    private Bitmap pairImage;
    long started;
    private volatile boolean downloading;
    private int priorCount=-1;
    private long shownChanges;
    private SharedPreferences prefs;
    boolean car,wide,waiting,foreground,busy,polling;
    int tab;
    UpdateCheck releaseSource;
    AppInfoPanel infoPanel;
    private LinearLayout body;
    private TextView note,progressLabel;
    private ProgressBar bar;
    volatile LocalServer server;
    volatile LocalServer starting;
    Pairing phone;
    Bitmap qr;
    private JSONObject lastTask;

    private String lastStatus="";
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable fill(int color,int radius) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    void add(LinearLayout p,View v,int top) {
        boolean row=p.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(row?0:-1,-2,row?1:0);
        lp.topMargin=dp(top);if(row && p.getChildCount()>0) lp.leftMargin=dp(9);
        p.addView(v,lp);
    }
    LinearLayout group(LinearLayout p,boolean row,boolean panel) {
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(panel) {box.setPadding(dp(16),dp(12),dp(16),dp(16));box.setBackground(fill(PANEL,18));}
        if(p!=null) add(p,box,panel?12:0);
        return box;
    }
    TextView text(LinearLayout p,String msg,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(t(msg));t.setTextColor(color);t.setTextSize(wide&&car?Math.max(16,size+2)+font*2:size);t.setLineSpacing(dp(3),1);
        if(bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        add(p,t,5);return t;
    }
    Button button(LinearLayout p,String msg,boolean primary,Runnable action) {
        Button b=new Button(this);b.setAllCaps(false);b.setText(t(msg));b.setTextSize(wide&&car?18+font*2:15);b.setTextColor(primary?BG:INK);
        b.setTypeface(Typeface.DEFAULT_BOLD);b.setStateListAnimator(null);b.setMinHeight(dp(wide?60:48));b.setMinimumWidth(0);b.setMinWidth(0);
        b.setBackground(fill(primary?ACCENT:SOFT,28));b.setPadding(dp(6),dp(6),dp(6),dp(6));
        b.setOnLongClickListener(v->{toast(b.getText().toString());return true;});
        b.setOnClickListener(v->{Events.record(this,"点击 "+(msg.isEmpty()?b.getText():msg));action.run();});add(p,b,9);return b;
    }
    // Measure the tallest label, then give its siblings the same touch target.
    void equalButtons(LinearLayout row){
        row.setBaselineAligned(false);
        for(int i=0;i<row.getChildCount();i++)row.getChildAt(i).getLayoutParams().height=-1;
    }
    void toast(String s){Toast.makeText(this,t(s),Toast.LENGTH_LONG).show();}
    private void message(String s){lastStatus=t(s);if(note!=null){note.setText(lastStatus);note.setVisibility(s.isEmpty()?View.GONE:View.VISIBLE);}}
    String size(long n){return n<=0?t("大小未知"):String.format(Locale.US,"%.1f MiB",n/1048576.0);}
    private static String date(long ms){return ms<=0?"":new SimpleDateFormat("yyyy-MM-dd  HH:mm:ss",Locale.US).format(new Date(ms));}
    private static String seconds(long ms){return String.format(Locale.US,"%.3f",ms/1000.0).replaceFirst("\\.?0{1,3}$","");}
    interface Work {Runnable execute() throws Exception;}
    void async(String title,Work task) {
        if(busy){toast("请等待当前操作完成");return;}
        busy=true;message(title);
        worker.execute(()->{
            try {
                Runnable result=task.execute();
                main.post(()->{
                    busy=false;
                    if(!isDestroyed() && !isFinishing()) {message(""); result.run();}
                });
            } catch(Exception | LinkageError e) {
                Events.failure(this,title,e);
                main.post(()->{
                    busy=false;
                    if(isDestroyed())return;
                    if(waiting) {waiting=false;phone=null;render();}
                    if(car&&lastIndex==null&&"扫描录像".equals(title)){accessGuide.scanFailed();render();}
                    String reason=e.getMessage();
                    String msg=reason!=null && reason.matches("[\\p{IsHan}， 、]+") ? reason : "请检查网络、授权或文件，详情见诊断";
                    message(title+"失败 · "+msg);toast(msg);
                });
            }
        });
    }
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        IntentFilter changes=new IntentFilter();
        changes.addAction(Intent.ACTION_MEDIA_MOUNTED);
        changes.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        changes.addAction(Intent.ACTION_MEDIA_REMOVED);
        changes.addAction(Intent.ACTION_MEDIA_BAD_REMOVAL);
        changes.addDataScheme("file");
        registerReceiver(storageChanges,changes);
        prefs=getSharedPreferences("role",0);
        if(releaseSource==null)releaseSource=new UpdateCheck(this,getSharedPreferences("updateMetadata",0),null);
        infoPanel=new AppInfoPanel(this,prefs,releaseSource);
        String model=(Build.MODEL+" "+Build.DEVICE).toLowerCase(Locale.ROOT);
        String brand=(Build.MANUFACTURER+" "+Build.BRAND).toLowerCase(Locale.ROOT);
        autoVehicle=brand.contains("byd")&&model.contains("dilink");
        car=prefs.getBoolean("vehicle",autoVehicle);
        language=prefs.getInt("language",0);theme=prefs.getInt("theme",0);font=prefs.getInt("font",0);
        if(jobs==null) jobs=new SplitJob(this);
        worker.execute(()->{ExportStore.get(this).reconcile();main.post(()->{if(!isDestroyed()&&tab==1)render();});});
        tab=jobs.busy()?1:0;
        Events.record(this,"启动 "+BuildConfig.VERSION_NAME+" role="+(car?"vehicle":"mobile"));
        render();
        refresh();
        infoPanel.check(false);
    }
    @Override public void onConfigurationChanged(Configuration c) {super.onConfigurationChanged(c);render();}
    boolean updateBlocked(){
        return busy||jobs.busy()||downloading||selection!=null||current!=null||sourcePanel!=null
                ||starting!=null||server!=null||waiting;
    }
    @Override protected void onResume(){super.onResume();foreground=true;boolean installing=infoPanel.resume();main.post(tick);if(pausedOnce&&!installing&&selection==null&&car&&tab==0&&!busy&&current==null&&sourcePanel==null)refresh();pausedOnce=false;}
    @Override protected void onPause(){if(current!=null)current.pause();pausedOnce=true;foreground=false;smart.pause();main.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){
        if(selection!=null)selection.end();
        infoPanel.close();
        unregisterReceiver(storageChanges);
        shutdown();worker.shutdownNow();main.removeCallbacksAndMessages(null);
        if(current!=null)current.close();if(sourcePanel!=null)sourcePanel.cancel();thumbnails.shutdownNow();paging.shutdownNow();
        super.onDestroy();
    }
    @Override public void onBackPressed(){
        if(busy){toast("正在处理，请稍候");return;}
        if(selection!=null){selection.back();return;}
        if(tab!=0) {go(0);return;}
        if(jobs.busy() || server!=null || phone!=null) {
            alert().setTitle(t("退出应用？")).setMessage(t("退出将断开连接。剪裁期间请留在前台。"))
                .setPositiveButton(t("退出"),(d,i)->finish()).setNegativeButton(t("返回"),null).show();
        } else finish();
    }
    void shutdown(){
        smart.clear();pairImage=null;rebind=false;
        if(starting!=null)starting.close();
        starting=null;
        if(server!=null) server.close();
        if(installer!=null)installer.close();
        installer=null;downloadQr=null;
        server=null;phone=null;waiting=false;qr=null;lastTask=null;
        if(remoteMode){remoteMode=false;resetLibrary();filter=7;day="";}
    }
    void go(int index){
        if(index==2&&tab!=2&&server==null&&phone==null)smart.enter();
        if(tab==2&&index!=2&&server instanceof RemoteServer r&&!r.paired()&&!r.pending()&&LinkTrust.enabled(HomeActivity.this,"discovery"))shutdown();
        tab=index;message("");render();
        if(index==0 && remoteMode && remoteAxis==null && phone!=null && !waiting && !busy)refresh();
    }
    private int filter=7;
    private boolean streaming,speedControl,autoVehicle,remoteMode,framing;
    int language,theme,font;
    private RecordingSources sources=new RecordingSources();
    private StorageIndex lastIndex;
    SourcePanel sourcePanel;
    ClipEditor current;
    private final ExecutorService thumbnails=Executors.newSingleThreadExecutor();
    private final android.util.LruCache<String,Bitmap> images=new android.util.LruCache<>(28);
    private volatile int revision;
    String t(String s){return UiText.get(language,s);}
    AlertDialog.Builder alert(){
        return new AlertDialog.Builder(this,BG==0xff101d22?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert);
    }
    private void colors(){
        boolean dark=theme==2||theme==0&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        BG=dark?0xff101d22:0xfff3f8f8;PANEL=dark?0xff1e3037:Color.WHITE;
        INK=dark?0xffeef7fa:0xff142c36;MUTED=dark?0xffb5cad2:0xff506771;
        ACCENT=dark?0xff78e2cf:0xff006c62; SOFT=dark?0xff30464e:0xffe3eff0;
        DANGER=dark?0xffffb789:0xffa04314;
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
    }
    private LinearLayout navigation(){
        LinearLayout nav=group(null,!wide,false);
        nav.setGravity(Gravity.CENTER);nav.setBackgroundColor(PANEL);nav.setPadding(dp(8),dp(5),dp(8),dp(8));
        if(selection!=null){selection.navigation(nav);return nav;}
        int[] icons={R.drawable.tab_library,R.drawable.tab_jobs,R.drawable.tab_link,R.drawable.tab_settings};
        for(int i=0;i<4;i++){
            int n=i;Button b=button(nav,TABS[i],tab==i,()->go(n));
            b.setTextSize(wide?16+font:13);b.setPadding(0,dp(4),0,dp(5));b.setMinHeight(dp(wide?79:64));
            android.graphics.drawable.Drawable icon=getDrawable(icons[i]).mutate();icon.setTint(i==tab?BG:INK);
            icon.setBounds(0,0,dp(wide?27:22),dp(wide?27:22));b.setCompoundDrawables(null,icon,null,null);b.setCompoundDrawablePadding(dp(3));
        }
        return nav;
    }
    void render(){
        if(timeList!=null&&timeList.list.getChildCount()>0){
            positions[listTab]=timeList.list.getFirstVisiblePosition();tops[listTab]=timeList.list.getChildAt(0).getTop();
        }
        timeList=null;smart.resetViews();revision++;
        colors();
        wide=getResources().getConfiguration().screenWidthDp>=720;
        LinearLayout page=group(null,wide,false);page.setBackgroundColor(BG);
        page.setOnApplyWindowInsetsListener((v,s)->{
            v.setPadding(s.getSystemWindowInsetLeft(),s.getSystemWindowInsetTop(),s.getSystemWindowInsetRight(),s.getSystemWindowInsetBottom());return s;
        });
        int pad=dp(wide?24:16);
        if(wide)page.addView(navigation(),new LinearLayout.LayoutParams(dp(116),-1));
        LinearLayout center=group(page,false,false);
        if(!wide)center.setLayoutParams(new LinearLayout.LayoutParams(-1,0,1));
        else center.setLayoutParams(new LinearLayout.LayoutParams(0,-1,1));
        infoPanel.attach(center,tab==3);
        if(tab<2)smart.badge(center);
        body=group(null,false,false);
        if(tab<2){
            lists=group(null,false,false);center.addView(lists,new LinearLayout.LayoutParams(-1,0,1));
            body.setPadding(tab==0?pad:0,dp(4),tab==0?pad:0,dp(8));
            if(tab==0){
                if(car&&selection==null&&items.isEmpty()){
                    ScrollView scroll=new ScrollView(this);
                    scroll.addView(body);
                    lists.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
                }else lists.addView(body);
            }
        }else{
            ScrollView scroll=new ScrollView(this);
            center.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            body.setPadding(pad,dp(10),pad,dp(26));scroll.addView(body);
        }
        note=text(center,lastStatus,14,ACCENT,false);note.setVisibility(lastStatus.isEmpty()?View.GONE:View.VISIBLE);note.setPadding(pad,0,pad,dp(6));
        if(!wide)page.addView(navigation(),new LinearLayout.LayoutParams(-1,-2));
        progressLabel=null;bar=null;
        if(tab==0)library();else if(tab==1)tasks();else if(tab==2)connect();else settings();
        setContentView(page);smart.update();
    }
    interface Choice {void accept(int n);}
    private void options(LinearLayout p,String title,String[] names,int chosen,Choice select){
        text(p,title,17,MUTED,true);
        LinearLayout row=group(p,true,false);
        for(int i=0;i<names.length;i++){
            int n=i;Button b=button(row,names[i],i==chosen,()->select.accept(n));
            if(title.equals("应用语言"))b.setText(names[i]);
            b.setSelected(i==chosen);
        }
        equalButtons(row);
    }
    void confirm(String title,String detail,Runnable accept){
        alert().setTitle(t(title)).setMessage(t(detail)).setNegativeButton(t("取消"),null)
            .setPositiveButton(t("确认"),(d,i)->accept.run()).show();
    }
    private void settings(){
        text(body,"设置",26,INK,true);
        LinearLayout row=group(body,wide,false);
        LinearLayout first=group(row,false,true);
        options(first,"设备类型",new String[]{"自动","车机","手机"},!prefs.contains("vehicle")?0:car?1:2,n->{
            if(busy||jobs.busy()){toast("请先结束当前操作");return;}
            confirm("设备类型","将断开现有连接并记住选择。",()->{
                shutdown();car=n==0?autoVehicle:n==1;
                if(n==0)prefs.edit().remove("vehicle").apply();else prefs.edit().putBoolean("vehicle",car).apply();
                items.clear();accessGuide.clear();lastIndex=null;filter=7;day="";resetLibrary();images.evictAll();revision++;render();refresh();
            });
        });
        text(first,car?"当前为车机端":"当前为手机端",15,ACCENT,true);
        options(first,"应用语言",new String[]{"简体中文","繁體中文","English"},language,n->{
            language=n;prefs.edit().putInt("language",n).apply();render();
        });
        LinearLayout next=group(row,false,true);
        options(next,"外观",new String[]{"自动","明亮","黑夜"},theme,n->{theme=n;prefs.edit().putInt("theme",n).apply();render();});
        if(!car&&!RecordingSources.mobileFolder(this).isEmpty())button(first,"移除手机目录授权",false,()->mobileFolder(null));
        if(car)options(next,"车机文字大小",new String[]{"大","加大","特大"},font,n->{font=n;prefs.edit().putInt("font",n).apply();render();});
        text(next,"仅在驻车时使用",15,MUTED,false);
        LinearLayout tools=group(body,wide,false);
        if(car){
            LinearLayout src=group(tools,false,true);
            text(src,"录像来源",20,INK,true);
            for(int i:RecordingSources.ORDER){
                String path=sources.value[i];
                text(src,t(RecordingSources.LABELS[i])+"  ·  "+(lastIndex!=null&&(lastIndex.enabled&(1<<i))==0?t("已禁用")+"  ·  ":"")+(path.isEmpty()?StorageIndex.PATHS[i]:path.equals("-")?t("待授权"):RecordingSources.display(path)),15,MUTED,false);
            }
            if(AccessGuide.needsAccess(lastIndex))button(src,"选择授权方式",true,()->go(0));
            else button(src,"管理录像目录",true,this::directory);
        }
        LinearLayout log=group(tools,false,true);
        text(log,"诊断与日志",20,INK,true);
        text(log,"环境检测、试切和导出诊断包",15,MUTED,false);
        button(log,"打开诊断",false,()->{
            if(server!=null){toast("请先在连接页停止共享");return;}
            startActivityForResult(new Intent(this,MainActivity.class),DIAG);
        });
        if(wide&&car){
            alignSettingsCards(tools);
            alignSettingsCards(row);
        }
        smart.settings(body);
        infoPanel.settings(body);
    }
    private void alignSettingsCards(LinearLayout panels){
        panels.setBaselineAligned(false);
        for(int i=0;i<panels.getChildCount();i++){
            LinearLayout panel=(LinearLayout)panels.getChildAt(i);
            panel.getLayoutParams().height=-1;
            panel.addView(new View(this),panel.getChildCount()-1,new LinearLayout.LayoutParams(-1,0,1));
        }
    }
    private void changeAccess(Runnable action){
        if(busy||jobs.busy()){toast("请先结束当前操作");return;}
        if(starting!=null){toast("请先结束当前操作");return;}
        if(server!=null){
            confirm("管理录像目录","更改来源前将停止共享。",()->{shutdown();changeAccess(action);});return;
        }
        action.run();
    }
    private void directory(){
        changeAccess(()->{
            sourcePanel=new SourcePanel(this,sources,lastIndex);
            sourcePanel.show();
        });
    }
    void quickFolder(){changeAccess(()->pick(QUICK_TREE,null));}
    void quickGrant(){changeAccess(this::grant);}
    void grant(){
        if(StorageIndex.granted(this)&&sourcePanel==null){storageResult();return;}
        if(Build.VERSION.SDK_INT>=30){
            try{
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName())),SETTINGS);
            }catch(ActivityNotFoundException|SecurityException unavailable){
                try{startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),SETTINGS);}
                catch(ActivityNotFoundException|SecurityException missing){
                    if(sourcePanel!=null)toast(AccessGuide.NO_SETTINGS);
                    else accessGuide.failure(AccessGuide.NO_SETTINGS);
                }
            }
        }else requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},SETTINGS);
    }
    private void storageResult(){
        if(!car)return;
        boolean granted=StorageIndex.granted(this);
        Events.record(this,"授权引导 存储权限 granted="+granted);
        if(sourcePanel!=null){
            sourcePanel.storageResult(granted);
        }else if(granted)accessGuide.granted();
        else accessGuide.failure(AccessGuide.REFUSED);
    }
    int sentryColor(){return android.graphics.Color.red(BG)>128?0xff135fa9:0xff90caff;}
    private int storageAttempts;
    void sourceRefresh(){
        if(busy)return;
        storageAttempts=0;images.evictAll();resetLibrary();filter=7;day="";refresh();
    }
    void sourceChanged(){
        priorCount=items.size();Events.record(this,"切换来源 count="+priorCount);
        revision++;images.evictAll();items.clear();lastIndex=null;resetLibrary();day="";filter=7;tab=0;render();refresh();
    }
    private void refresh(){
        if(busy||selection!=null)return;
        if(!remoteMode) {
            String folder=car?null:RecordingSources.mobileFolder(this);
            if(!car&&folder.isEmpty())return;
            if(!car)main.removeCallbacks(rescan);
            async("扫描录像",()->{
                RecordingSources config=RecordingSources.load(this);
                StorageIndex index=new StorageIndex(this,folder);index.scan();
                List<Movies.Entry> exports=ExportStore.get(this).list();
                return ()->{registered=exports;sources=config;lastIndex=index;items.clear();items.addAll(index.items);if(car){
                        accessGuide.scanned(index);
                        if(sourcePanel!=null)sourcePanel.update(config,index);
                        main.removeCallbacks(rescan);
                        if((filter&index.enabled)==0)filter=7;
                        boolean waitingCard=index.enabled!=0&&index.opened==0&&(index.denied>0||index.access);
                        if(waitingCard&&storageAttempts<4){
                            main.postDelayed(rescan,new int[]{1500,4000,10000,20000}[storageAttempts++]);
                        }else if(!waitingCard)storageAttempts=0;
                    }
                    render();
                    if(car&&index.opened==0&&storageAttempts>0&&storageAttempts<4)message("正在等待记录仪存储卡…");
                    if((!car||!items.isEmpty())&&(index.partial || index.denied>0))message("部分目录未读取，请检查诊断记录");};
            });
        } else {
            Pairing link=phone;
            if(link==null||waiting)return;
            resetLibrary();
            int ticket=query,mask=filter;
            String selected=day;
            paging.execute(()->{
                try{
                    JSONObject answer=link.call("list",new JSONObject().put("axis",true).put("three",true).put("filter",mask).put("day",selected));
                    if(!answer.has("axis"))throw new IOException("version");
                    Timeline axis=Timeline.remote(answer,selected);
                    main.post(()->{
                        if(ticket!=query||isDestroyed()||link!=phone)return;
                        if(!axis.three)filter&=3;
                        pages.put(0,answer.optJSONArray("items"));remoteAxis=axis;
                        speedControl=answer.optBoolean("speed");framing=answer.optBoolean("framing");streaming=answer.optBoolean("stream");
                        if(tab==0)render();
                    });
                }catch(Exception e){
                    Events.failure(this,"读取车机时间轴",e);
                    main.post(()->{if(ticket==query&&!isDestroyed()){failed.add(0);if(tab==0)render();}});
                }
            });
            if(tab==0)render();
        }
    }
    private void resetLibrary(){
        query++;remoteAxis=null;pages.evictAll();loading.clear();failed.clear();
        positions[0]=tops[0]=0;if(listTab==0)timeList=null;
    }
    private void fetch(int start){
        if(pages.get(start)!=null||failed.contains(start)||!loading.add(start))return;
        int ticket=query,mask=filter;String selected=day;Pairing link=phone;
        paging.execute(()->{
            if(ticket!=query||isDestroyed())return;
            JSONArray result=null;
            try{
                result=link.call("list",new JSONObject().put("three",true).put("filter",mask).put("day",selected).put("offset",start)).getJSONArray("items");
            }catch(Exception e){Events.failure(this,"追加录像 offset="+start,e);}
            JSONArray page=result;
            main.post(()->{
                if(ticket!=query||isDestroyed()||link!=phone)return;
                loading.remove(start);
                if(page==null||page.length()==0)failed.add(start);else pages.put(start,page);
                if(timeList!=null&&tab==0)((BaseAdapter)timeList.list.getAdapter()).notifyDataSetChanged();
            });
        });
    }
    private void applyFilter(int mask,String selected){
        if(mask==0||car&&lastIndex!=null&&(mask&lastIndex.enabled)==0||remoteMode&&remoteAxis!=null&&(mask&remoteAxis.enabled)==0){toast("至少保留一种录像");return;}
        if(busy)return;
        resetLibrary();filter=mask;day=selected;
        Events.record(this,"筛选 mask="+filter+" day="+day);
        if(remoteMode)refresh();else render();
    }
    private final android.util.LruCache<String,VideoLayout> layouts=new android.util.LruCache<>(300);
    private String capability(VideoLayout layout){
        return t(layout.label)+(layout==VideoLayout.SINGLE?" · "+t("仅支持普通剪裁"):
            layout.views>0?" · "+t("支持分视角导出"):"");
    }
    private void thumb(ImageView picture,StorageIndex.Item local,int id,TextView badge){
        int gen=revision;Pairing remote=phone;
        String key=local==null?remote.client+"-"+id:local.uri.toString()+"-"+local.time+"-"+local.bytes;
        picture.setTag(key);picture.setImageBitmap(images.get(key));
        VideoLayout cached=layouts.get(key);
        if(badge!=null)badge.setText(cached==null?t("待识别"):capability(cached));
        if(images.get(key)!=null&&cached!=null)return;
        picture.postDelayed(()->{
            if(gen!=revision||isDestroyed()||!picture.isShown()||!key.equals(picture.getTag())||thumbnails.isShutdown())return;
            thumbnails.execute(()->{
                if(gen!=revision||!key.equals(picture.getTag()))return;
                try{
                    JSONObject meta=local!=null?ClipInfo.inspect(this,local):remote.call("preview",new JSONObject().put("item",id));
                    byte[] raw=local!=null?SplitJob.preview(this,local.uri,0):android.util.Base64.decode(meta.getString("jpeg"),0);
                    Bitmap b=BitmapFactory.decodeByteArray(raw,0,raw.length);
                    VideoLayout layout=VideoLayout.read(meta);
                    int w=b.getWidth(),h=b.getHeight();
                    Bitmap image=layout==VideoLayout.FIVE?Bitmap.createBitmap(b,0,0,w*1920/3520,h):
                        layout==VideoLayout.QUAD?Bitmap.createBitmap(b,0,0,w/2,h/2):b;
                    Bitmap small=Bitmap.createScaledBitmap(image,240,135,true);
                    main.post(()->{
                        if(revision!=gen)return;
                        images.put(key,small);layouts.put(key,layout);
                        if(key.equals(picture.getTag())){
                            picture.setImageBitmap(small);
                            if(badge!=null)badge.setText(capability(layout));
                        }
                    });
                }catch(Exception ignored){}
            });
        },120);
    }
    private void modeSwitch(){
        if(car)return;
        LinearLayout modes=group(body,true,false);
        button(modes,"手机本地",!remoteMode,()->switchMode(false));
        button(modes,"车机遥控",remoteMode,()->switchMode(true));
    }
    private void switchMode(boolean remote){
        if(busy){toast("请等待当前操作完成");return;}
        if(remote&&(phone==null||waiting)){go(2);return;}
        if(remote!=remoteMode){remoteMode=remote;resetLibrary();day="";filter=7;revision++;}
        go(tab==1?1:0);
    }
    private void mount(BaseAdapter adapter,TimeList.Label label){
        listTab=tab;
        timeList=new TimeList(this,tab==1?body:null,adapter,label,positions[tab],tops[tab]);
        lists.addView(timeList,new LinearLayout.LayoutParams(-1,0,1));
    }
    private String dayName(String key){
        return key.isEmpty()?t("全部日期"):key.equals(Timeline.UNKNOWN)?t("日期未知"):key;
    }
    private void neighbor(LinearLayout row,String key,boolean prev){
        Button b=button(row,prev?"‹":"›",false,()->applyFilter(filter,key));
        b.setContentDescription(t(prev?"上一录像日":"下一录像日"));b.setTextSize(24);
        b.setEnabled(key!=null);b.setAlpha(key==null?.35f:1f);
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)b.getLayoutParams();
        lp.width=dp(wide?64:48);lp.height=dp(wide?60:48);lp.weight=0;
    }
    boolean canManage(){
        if(remoteMode||waiting||current!=null||jobs.busy()||downloading||busy){toast("请先结束当前操作");return false;}
        if(server!=null||starting!=null){toast("请先在连接页停止共享");return false;}
        return true;
    }
    private void startSelection(StorageIndex.Item first){
        if(selection!=null||!canManage())return;
        RecordingBatch batch=new RecordingBatch(items,Timeline.local(items,filter,day),registered,System.currentTimeMillis());
        if(first!=null&&!batch.eligible.contains(first)){
            toast(batch.blocked.containsKey(first)?batch.blocked.get(first):"无法核实");return;
        }
        if(first!=null)batch.picked.add(first);
        Events.record(this,"进入录像多选 available="+batch.eligible.size());
        selection=new SelectionPanel(this,batch,dayName(day),filter);
        message("");render();
    }
    void setLibraryPosition(int row,int top){
        timeList=null;positions[0]=row;tops[0]=top;
    }
    void libraryPosition(int row,int top){setLibraryPosition(row,top);render();}
    void leaveSelection(boolean scan){
        selection.restore();selection.end();selection=null;render();
        if(scan)refresh();
    }
    void removeDeleted(Set<StorageIndex.Item> deleted){
        items.removeAll(deleted);images.evictAll();
    }
    private void library(){
        if(selection!=null){
            selection.header(body);
            RecordingBatch batch=selection.batch;
            List<StorageIndex.Item> shown=batch.review?batch.selected():batch.scope;
            mountLibrary(true,shown,Timeline.local(shown,7,""));
            return;
        }
        if(car&&items.isEmpty()){
            accessGuide.draw(body,lastIndex,sources,()->pick(VIDEO,"video/*"),this::directory,this::refresh);
            return;
        }
        modeSwitch();
        boolean local=!remoteMode;
        if(!local&&remoteAxis==null){
            text(body,failed.contains(0)?"连接中断，请确认两端版本":"读取车机录像",18,MUTED,true);
            if(failed.contains(0))button(body,"重试",true,this::refresh);
            return;
        }
        Timeline axis=local?Timeline.local(items,filter,day):remoteAxis;
        int count=axis.times.size();
        LinearLayout header=group(body,true,false);
        if(car)header.setGravity(Gravity.CENTER_VERTICAL);
        if(!car&&local){
            String folder=RecordingSources.mobileFolder(this);
            if(folder.isEmpty()){
                button(header,"选择目录",true,()->pick(MOBILE_TREE,null));
                button(header,"从相册选择",false,this::gallery);
            }else button(header,t("选片")+" ▾",false,()->alert().setTitle(t("选片"))
                    .setItems(new String[]{t("更换目录"),t("从相册选择")},(d,i)->{
                        if(i==0)pick(MOBILE_TREE,null);else gallery();
                    }).show());
            if(folder.isEmpty()){
                equalButtons(header);
                text(body,"选择录像文件夹，或直接从相册打开一段视频。",15,MUTED,false);
                if(wide&&!prefs.contains("vehicle"))text(body,"在车机上使用？请在「设置 → 设备类型」选择「车机」，再回到录像页授权。",16,ACCENT,true);
                return;
            }
        }else {
            LinearLayout lead=group(header,false,false);
            text(lead,t(car?"迪车录像":"车机录像")+"   "+count,wide?23:16,INK,true);
            if(car){
                Map<String,Integer> volumes=new LinkedHashMap<>();
                for(StorageIndex.Item i:items)volumes.put(i.volume,volumes.containsKey(i.volume)?volumes.get(i.volume)+1:1);
                List<String> parts=new ArrayList<>();
                for(String key:volumes.keySet())parts.add(t(key)+" "+volumes.get(key));
                if(priorCount>=0&&priorCount!=items.size())parts.add(priorCount+" → "+items.size());
                text(lead,android.text.TextUtils.join("   ·   ",parts),14,MUTED,false);
                LinearLayout tools=group(header,true,false);
                button(tools,"录像来源",false,this::directory);
                button(tools,"单独选片",false,()->pick(VIDEO,"video/*"));
                button(tools,"刷新",false,this::refresh);
                if(count>0)button(tools,"多选",true,()->startSelection(null));
                equalButtons(tools);
            }
        }
        if(!car)button(header,"刷新",false,this::refresh);
        if(!car&&local&&count>0)button(header,"多选",true,()->startSelection(null));
        header.setBaselineAligned(false);
        if(!car&&local)equalButtons(header);
        LinearLayout controls=group(body,wide,false);
        LinearLayout dates=group(controls,true,false);
        String newest=axis.days.isEmpty()?null:axis.days.lastKey();
        dates.setBaselineAligned(false);
        neighbor(dates,day.isEmpty()?newest:axis.days.lowerKey(day),true);
        Button dateButton=button(dates,dayName(day)+"  ▾",!day.isEmpty(),()->new DayPicker(this,axis,(d,reset)->applyFilter(reset?(axis.three?7:3):filter,d)));
        dateButton.setContentDescription(t("日历")+" "+dayName(day));
        neighbor(dates,day.isEmpty()?null:axis.days.higherKey(day),false);
        LinearLayout types=group(controls,true,false);
        if(wide)((LinearLayout.LayoutParams)types.getLayoutParams()).weight=1.4f;
        for(int k:RecordingSources.ORDER){
            int enabled=car&&lastIndex!=null?lastIndex.enabled:axis.enabled;
            if((enabled&(1<<k))==0)continue;
            int bit=1<<k;
            boolean checked=(filter&bit)!=0;
            String name=wide?RecordingSources.LABELS[k]:new String[]{"锁定","普通","哨兵"}[k];
            button(types,(checked?"✓ ":"")+t(name)+" "+axis.count(k),checked,()->applyFilter(filter^bit,day));
        }
        equalButtons(types);
        if(!car&&local)text(body,count+"  ·  "+RecordingSources.display(RecordingSources.mobileFolder(this)),13,MUTED,false).setSingleLine();
        if(count==0){
            LinearLayout card=group(body,false,true);
            if(filter!=(axis.three?7:3)||!day.isEmpty()){
                text(card,"没有符合条件的录像",20,INK,true);
                button(card,"重置筛选",true,()->applyFilter(axis.three?7:3,""));
            }else if(!car&&local)text(card,"没有找到 MP4，请检查目录或重新授权。",16,MUTED,false);
            else{
                text(card,"当前没有获得授权的录像",20,ACCENT,true);
                text(card,"请在车机上重新选择目录并发起配对。",16,MUTED,false);
            }
            return;
        }
        mountLibrary(local,items,axis);
    }
    private void mountLibrary(boolean local,List<StorageIndex.Item> rows,Timeline axis){
        int count=axis.times.size();
        int cols=wide?2:1;
        mount(new BaseAdapter(){
            public int getCount(){return (count+cols-1)/cols;}
            public Object getItem(int p){return axis.times.get(p*cols);}
            public long getItemId(int p){return p;}
            public View getView(int p,View old,ViewGroup parent){
                LinearLayout row=(LinearLayout)old;
                if(row==null){
                    row=group(null,true,false);row.setBaselineAligned(false);
                    for(int col=0;col<cols;col++)new Card(row);
                }
                for(int col=0;col<cols;col++){
                    int i=p*cols+col;Card card=(Card)row.getChildAt(col).getTag();
                    card.box.setVisibility(i>=count?View.INVISIBLE:View.VISIBLE);
                    if(i>=count)continue;
                    String stamp=axis.times.get(i);
                    if(stamp.startsWith(Timeline.UNKNOWN))stamp=t("日期未知");
                    if(local)card.bind(rows.get(axis.ids.get(i)),axis.ids.get(i),stamp);
                    else{
                        int start=i/50*50;
                        JSONArray page=pages.get(start);
                        JSONObject obj=page==null?null:page.optJSONObject(i-start);
                        if(obj==null){card.pending(start,stamp);fetch(start);}
                        else card.bind(new StorageIndex.Item(null,obj.optString("name"),obj.optString("kind"),obj.optLong("time"),obj.optLong("bytes"),obj.optString("volume")),obj.optInt("item"),stamp);
                        if(i-start>=44&&start+50<count)fetch(start+50);
                    }
                }
                return row;
            }
        },row->{String s=axis.times.get(row*cols);return s.startsWith(Timeline.UNKNOWN)?t("日期未知"):s;});
    }
    private final class Card {
        final LinearLayout box;
        final ImageView image;
        final TextView stamp,kind,file;
        final Button info;
        Card(LinearLayout row){
            box=group(row,true,true);box.setTag(this);box.setGravity(Gravity.CENTER_VERTICAL);
            int pad=dp(wide?14:9);box.setPadding(pad,pad,pad,pad);
            image=new ImageView(HomeActivity.this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackgroundColor(SOFT);
            box.addView(image,new LinearLayout.LayoutParams(dp(wide?136:74),dp(wide?84:64)));
            LinearLayout labels=group(box,false,false);
            stamp=text(labels,"",wide?18:15,INK,true);kind=text(labels,"",wide?14:12,ACCENT,true);
            file=text(labels,"",13,MUTED,false);
            for(TextView v:new TextView[]{stamp,kind,file}){v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);}
            info=button(box,"ⓘ",false,()->{});info.setTextSize(22);info.setContentDescription(t("文件详情"));
            int d=dp(wide?56:42);info.setLayoutParams(new LinearLayout.LayoutParams(d,d));
        }
        void pending(int page,String time){
            image.setTag(null);image.setImageDrawable(null);file.setText("");info.setVisibility(View.INVISIBLE);
            stamp.setText(time);kind.setText(t(failed.contains(page)?"重试":"读取车机录像"));
            box.setOnLongClickListener(null);box.setOnClickListener(v->{failed.remove(page);fetch(page);});
        }
        void bind(StorageIndex.Item item,int id,String time){
            boolean event="Event".equals(item.group);
            stamp.setText(time);
            kind.setText(t(RecordingSources.label(item.group))+" · "+size(item.bytes)+" · "+t(!car&&item.uri!=null?"手机本地":item.volume));
            kind.setTextColor(event?DANGER:"EVT".equals(item.group)?sentryColor():ACCENT);
            file.setText((item.recorded<=0&&item.time>0?t("修改时间")+" · ":"")+item.name);
            info.setVisibility(View.VISIBLE);
            if(selection!=null){
                SelectionPanel panel=selection;
                RecordingBatch b=panel.batch;
                boolean checked=b.picked.contains(item),locked=!b.eligible.contains(item);
                String reason=b.blocked.get(item);
                GradientDrawable bg=fill(checked?SOFT:PANEL,18);
                if(checked||b.anchor==item)bg.setStroke(dp(2),ACCENT);
                box.setBackground(bg);
                box.setAlpha(locked?.64f:1);
                box.setSelected(checked);
                if(locked)file.setText(t(reason));
                info.setText(locked?"–":checked?"✓":"○");
                info.setContentDescription(time+" · "+t(RecordingSources.label(item.group))+" · "+
                        t(locked?reason:checked?"已选中":"未选中"));
                info.setBackground(fill(checked?ACCENT:locked?SOFT:BG,30));
                info.setTextColor(checked?BG:INK);info.setEnabled(!locked);info.setSelected(checked);
                info.setOnClickListener(v->panel.tap(item));
                box.setOnClickListener(v->panel.tap(item));box.setOnLongClickListener(null);
                thumb(image,item,id,null);
                return;
            }
            info.setOnClickListener(v->{Events.record(HomeActivity.this,"文件详情 item="+id);details(item,id);});
            box.setOnClickListener(v->{Events.record(HomeActivity.this,"打开录像 item="+id+" remote="+(item.uri==null));openClip(item,id);});box.setOnLongClickListener(v->{if(item.uri==null)details(item,id);else startSelection(item);return true;});
            thumb(image,item.uri==null?null:item,id,file);
        }
    }
    void details(StorageIndex.Item item,int index){
        Pairing link=phone;
        async("文件详情",()->{
            JSONObject info;
            if(item.uri!=null)ClipInfo.verify(this,item);
            try{
                if(item.uri!=null)info=ClipInfo.inspect(this,item);
                else info=link.call(streaming?"details":"preview",new JSONObject().put("item",index));
            }catch(Exception e){info=new JSONObject();}
            JSONObject data=info;
            return ()->showDetails(item,data);
        });
    }
    void showDetails(StorageIndex.Item item,JSONObject info){
        String unknown=t("未知");
        String desc=item.name+"\n\n"+t("录制时间")+"   "+(item.recorded>0?date(item.recorded):unknown)+
          "\n"+t("修改时间")+"   "+(item.time>0?date(item.time):unknown)+
          "\n"+t("来源")+"   "+t(item.group.isEmpty()?"单独选片":RecordingSources.label(item.group))+"  "+t(item.volume)+
          "\n"+t("录像布局")+"   "+capability(VideoLayout.read(info))+
          "\n"+t("文件大小")+"   "+size(item.bytes)+
          "\n"+t("格式")+"   "+info.optString("mime",unknown)+"  "+info.optString("codec","")+
          "\n"+t("分辨率")+"   "+(info.has("width")?info.optInt("width")+" × "+info.optInt("height",1080):unknown)+
          "\n"+t("时长")+"   "+(info.has("ms")?seconds(info.optLong("ms"))+" s":unknown)+
          "\n"+t("音轨")+"   "+(info.has("audio")?t(info.optBoolean("audio")?"有":"无音轨"):unknown);
        if(item.uri!=null&&"file".equals(item.uri.getScheme()))desc+="\n"+t("目录")+"   "+new File(item.uri.getPath()).getParent();
        else if(Build.VERSION.SDK_INT>=24&&item.uri!=null&&android.provider.DocumentsContract.isTreeUri(item.uri)&&android.provider.DocumentsContract.isDocumentUri(this,item.uri)){
            String doc=android.provider.DocumentsContract.getDocumentId(item.uri);
            if(doc.contains("/"))desc+="\n"+t("目录")+"   "+doc.substring(0,doc.lastIndexOf('/'));
        }
        AlertDialog.Builder dialog=alert().setTitle(t("文件详情")).setMessage(desc).setPositiveButton(t("完成"),null);
        if(item.uri!=null&&info.optInt("width")==1920&&info.optInt("height")==1080){
            dialog.setNeutralButton(t("修正录像布局"),(d,i)->alert().setTitle(t("录像布局"))
                .setItems(new String[]{t("重新识别"),t("单视角"),t("四向")},(which,n)->{
                    VideoLayout.correct(this,item,n==0?null:n==1?VideoLayout.SINGLE:VideoLayout.QUAD);
                    images.evictAll();layouts.evictAll();
                    if(current!=null)current.close();
                    render();details(item,-1);
                }).show());
        }
        dialog.show();
    }
    private StorageIndex.Item pickItem(Uri uri){
        long size=-1;
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.SIZE},null,null,null)){
            if(c!=null&&c.moveToFirst()&&!c.isNull(0))size=c.getLong(0);
        }catch(Exception ignored){}
        String name=moviesName(uri);
        return new StorageIndex.Item(uri,name,"",0,size,"");
    }
    private String moviesName(Uri uri){
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst())return c.getString(0);
        }catch(Exception ignored){}
        return t("单独选片");
    }
    private void gallery(){
        if(Build.VERSION.SDK_INT>=33){
            try{
                startActivityForResult(new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("video/*"),VIDEO);
                return;
            }catch(ActivityNotFoundException ignored){}
        }
        pick(VIDEO,"video/*");
    }
    private void mobileFolder(Uri uri){
        async("录像目录",()->{
            RecordingSources.setMobileFolder(this,uri);
            return ()->{revision++;images.evictAll();items.clear();resetLibrary();day="";filter=7;render();refresh();};
        });
    }
    void pick(int code,String mime){
        Intent i=new Intent(code==TREE||code==MOBILE_TREE||code==QUICK_TREE?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        if(mime!=null) i.setType(mime).addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {startActivityForResult(i,code);}catch(Exception e){
            if(code==QUICK_TREE)accessGuide.failure(AccessGuide.NO_PICKER);
            else toast("系统选择器不可用，请用诊断页浏览存储");
        }
    }
    private void finishAccess(int code,Uri choice){
        if(!car||isDestroyed()||isFinishing())return;
        // The activity may have been recreated while the system picker was open.
        if(busy){main.postDelayed(()->finishAccess(code,choice),150);return;}
        if(code==SETTINGS)storageResult();
        else if(choice==null||!"content".equals(choice.getScheme()))accessGuide.failure(AccessGuide.CANCELLED);
        else accessGuide.selected(choice);
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if(code==AppInfoPanel.SAVE_APK){infoPanel.save(result==RESULT_OK?data:null);return;}
        if(code==SelectionPanel.WRITE_TREE){if(selection!=null)selection.result(result==RESULT_OK?data:null);return;}
        if(code==SETTINGS||code==QUICK_TREE){
            if(!car)return;
            pausedOnce=false;
            Uri choice=result==RESULT_OK&&data!=null?data.getData():null;
            finishAccess(code,choice);
            return;
        }
        if(code==DIAG) {
            if(car) {
                if(sourcePanel!=null)sourcePanel.cancel();
                items.clear();refresh();
            }
            return;
        }
        if(result!=RESULT_OK || data==null || data.getData()==null || !"content".equals(data.getData().getScheme()))return;
        Uri uri=data.getData();
        if(code==MOBILE_TREE&&!car){mobileFolder(uri);}
        else if(code==TREE){
            if(sourcePanel!=null)sourcePanel.selected(uri);
        } else if(code==VIDEO) openClip(pickItem(uri),-1);
        else if(code==IMAGE) async("识别配对码",()->{String payload=Codes.read(this,uri);return ()->pair(payload);});
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] grants){
        super.onRequestPermissionsResult(request,names,grants);
        if(request==SelectionPanel.WRITE_FILES){if(selection!=null)selection.granted(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED);return;}
        if(request==SETTINGS){pausedOnce=false;finishAccess(SETTINGS,null);return;}
        if(grants.length==0 || grants[0]!=PackageManager.PERMISSION_GRANTED){toast("未授权，可使用系统文件选择器");return;}
        if(request==CAMERA) Codes.scan(this,this::pair);
        if(request==SAVE) saveCode();
    }
    private void openClip(StorageIndex.Item item,int index){
        Pairing link=phone;
        async("读取预览",()->{
            if(item.uri!=null)ClipInfo.verify(this,item);
            JSONObject meta=item.uri!=null?ClipInfo.inspect(this,item):link.call("preview",new JSONObject().put("item",index));
            if(!meta.has("height"))meta.put("height",1080);
            if(meta.getInt("height")!=1080||(meta.getInt("width")!=3520&&meta.getInt("width")!=1920)||meta.getLong("ms")<=0)
                throw new IOException("不支持此画面布局");
            byte[] image=item.uri!=null?SplitJob.preview(this,item.uri,0):android.util.Base64.decode(meta.getString("jpeg"),0);
            if(!meta.has("videoLayout")&&meta.optInt("width")==1920)
                VideoLayout.describe(meta,item.name.startsWith("EVT_")?VideoLayout.QUAD:VideoLayout.UNKNOWN);
            return ()->{if((item.uri!=null&&!remoteMode)||(item.uri==null&&link==phone&&remoteMode)){
                current=new ClipEditor(this,item,index,meta,image,streaming,speedControl,item.uri==null?link:null);
                current.show();
            }};
        });
    }
    void submit(ClipEditor clip,StorageIndex.Item item,int index,String id,int width,int mask,long from,long to,boolean stretch,boolean status,boolean sound){
        if(item.uri==null&&!framing&&(mask==0||stretch||status)){toast("请先更新车机应用");return;}
        Pairing link=phone;
        async("提交剪裁",()->{
            if(item.uri!=null){
                ClipInfo.verify(this,item);jobs.submit(id,item,width,mask,from,to,stretch,status,sound);
                return ()->{positions[1]=tops[1]=0;clip.close();go(1);};
            }
            JSONObject r=new JSONObject().put("job",id).put("item",index).put("mask",mask).put("width",width).put("from",from).put("to",to)
                .put("wide",stretch).put("status",status).put("sound",sound);
            JSONObject answer=link.call("submit",r);
            return ()->{lastTask=answer;positions[1]=tops[1]=0;clip.close();go(1);};
        });
    }
    private void tasks(){
        modeSwitch();
        text(body,car?"车机任务":remoteMode?"远程任务":"本地任务",24,INK,true);
        JSONObject task=lastTask;
        if(!remoteMode)try {task=jobs.status();} catch(Exception ignored){}
        LinearLayout state=group(body,false,true);
        progressLabel=text(state,task==null?"暂无任务":task.optString("message"),18,ACCENT,true);
        bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);add(state,bar,12);
        if(task!=null)bar.setProgress(task.optInt("percent"));
        wasRunning=jobs.busy();
        if(task!=null && task.optBoolean("running")){
            String id=task.optString("job");
            button(state,"取消剪裁",false,()->{
                if(!remoteMode)jobs.cancel(id);
                else async("取消远程剪裁",()->{
                    JSONObject reply=phone.call("cancel",new JSONObject().put("job",id));
                    return ()->{lastTask=reply;render();};
                });
            });
        }
        if(remoteMode && phone!=null && task!=null){
            JSONArray files=task.optJSONArray("outputs");
            if(files!=null&&files.length()>0)text(body,"下载时请保持手机与车机连接。",15,MUTED,false);
            for(int i=0;files!=null && i<files.length();i++){
                JSONObject entry=files.optJSONObject(i);
                LinearLayout box=group(body,false,true);
                text(box,entry.optString("name"),15,INK,true);
                button(box,"下载到手机  ·  "+size(entry.optLong("bytes")),true,()->async("下载成品",()->{
                    downloading=true;
                    try{phone.call("download",new JSONObject().put("id",entry.getString("id")),bytes->main.post(()->message("已接收 "+size(bytes))));}finally{downloading=false;}
                    return ()->{render();toast("文件校验通过，已保存");};
                }));
            }
        }
        shownChanges=Movies.changes.get();
        List<Movies.Entry> entries=Movies.recent(this);
        text(body,car?"车机成品":"本机成品",20,INK,true);
        long bytes=0;for(Movies.Entry e:entries)bytes+=e.bytes;
        text(body,(Build.VERSION.SDK_INT>=29?Movies.DIR:"Movies")+"   ·   "+entries.size()+"   ·   "+(bytes==0?"0 MiB":size(bytes)),14,MUTED,false);
        if(!entries.isEmpty()){
            if(car&&wide&&getResources().getConfiguration().screenHeightDp>=600)
                smart.hint(text(body,"手机下载前，任选一种连接方式：手车互联、手机连车机热点，或两端连同一 Wi-Fi。",15,ACCENT,true));
            LinearLayout tools=group(body,true,false);
            if(car)button(tools,"选择成品并生成下载码",true,()->share(entries));
            button(tools,"管理成品",false,()->async("管理成品",()->{
                ExportStore.get(this).reconcile();
                List<Movies.Entry> checked=Movies.recent(this);
                return ()->new Cleanup(this,checked);
            }));
        }
        mount(new BaseAdapter(){
            public int getCount(){return entries.size();}
            public Movies.Entry getItem(int at){return entries.get(at);}
            public long getItemId(int at){return at;}
            public View getView(int at,View old,ViewGroup parent){
                LinearLayout row=(LinearLayout)old;
                if(row==null){
                    row=group(null,false,false);
                    LinearLayout card=group(row,true,true);card.setGravity(Gravity.CENTER_VERTICAL);
                    LinearLayout labels=group(card,false,false);
                    text(labels,"",15,INK,true);text(labels,"",14,ACCENT,false);
                    if(car)button(card,"分享",false,()->{}).setLayoutParams(new LinearLayout.LayoutParams(dp(110),dp(56)));
                }
                Movies.Entry e=getItem(at);
                LinearLayout card=(LinearLayout)row.getChildAt(0),labels=(LinearLayout)card.getChildAt(0);
                ((TextView)labels.getChildAt(0)).setText(e.name);
                ((TextView)labels.getChildAt(1)).setText(size(e.bytes)+"  ·  "+stateName(e)+"  ·  "+t("查看视频")+"  →");
                if(car)card.getChildAt(1).setOnClickListener(v->{Events.record(HomeActivity.this,"分享成品 id="+e.id);chooseAddress(Collections.singletonList(e));});
                card.setOnClickListener(v->{
                    try{
                        if("file".equals(e.uri.getScheme())){toast("文件保存在应用专属目录");return;}
                        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(e.uri,"video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    }catch(Exception ex){toast("请前往相册查看成品");}
                });
                return row;
            }
        },at->entries.isEmpty()?t("任务"):date(entries.get(at).created));
    }
    String stateName(Movies.Entry e){
        return (e.keep?"★  ":"")+t(!car?"已保存到本机":e.phone?"手机已保存":e.web?"网页已发送":"未确认保存");
    }
    boolean protectedNow(Movies.Entry e){
        if(jobs.busy()||starting!=null)return true;
        LocalServer active=server;
        if(active instanceof WebShare)for(Movies.Entry f:((WebShare)active).files)if(e.id.equals(f.id))return true;
        return active instanceof RemoteServer&&((RemoteServer)active).protects(e.id);
    }
    void reloadTasks(){positions[1]=tops[1]=0;if(listTab==1)timeList=null;render();}
    private void share(List<Movies.Entry> entries){
        String[] labels=new String[entries.size()];boolean[] selected=new boolean[labels.length];
        for(int i=0;i<labels.length;i++)labels[i]=entries.get(i).name;
        selected[0]=true;
        alert().setTitle(t("选择允许下载的成品"))
                .setMultiChoiceItems(labels,selected,(d,i,v)->selected[i]=v)
                .setNegativeButton(t("取消"),null).setPositiveButton(t("生成下载码"),(d,i)->{
                    List<Movies.Entry> files=new ArrayList<>();
                    for(int j=0;j<labels.length;j++)if(selected[j])files.add(entries.get(j));
                    if(files.isEmpty()){toast("请选择成品");return;}
                    chooseAddress(files);
                }).show();
    }
    private void chooseAddress(List<Movies.Entry> files){
        smart.selectedAddress(false);listen(null,files);
    }
    private void changeAddress(){
        if(server==null || busy)return;
        LocalServer current=server;
        List<Movies.Entry> files=current instanceof WebShare?((WebShare)current).files:null;
        try{
            List<InetAddress> addresses=LocalServer.candidates(this);
            String[] labels=new String[addresses.size()];
            for(int i=0;i<labels.length;i++){
                InetAddress a=addresses.get(i);
                labels[i]=(current.address.equals(a)?"✓  ":"")+LocalServer.nic(a)+"    "+a.getHostAddress();
            }
            alert().setTitle(t("选择热点或 Wi-Fi 地址")).setItems(labels,(d,i)->{
                if(server!=current)return;
                Events.record(this,"手动切换接口");smart.selectedAddress(true);listen(addresses.get(i),files);
            }).show();
        }catch(Exception e){Events.failure(this,"获取地址",e);toast("请先按上方提示连接手机和车机");}
    }
    void listen(InetAddress forced,List<Movies.Entry> files){
        if(busy)return;
        shutdown();go(2);
        List<StorageIndex.Item> library=new ArrayList<>(items);
        async("创建共享",()->{
            List<InetAddress> addresses=forced==null?LocalServer.candidates(this):Collections.singletonList(forced);
            for(InetAddress address:addresses){
                LocalServer next=null;WebShare apk=null;
                try{
                    RemoteServer[] owner=new RemoteServer[1];
                    next=files==null?(owner[0]=new RemoteServer(this,address,library,jobs,code->main.post(()->{
                        if(!isDestroyed()&&server==owner[0]&&owner[0].pending())smart.approve(owner[0],code);
                    }))):new WebShare(this,address,files);
                    starting=next;
                    if(files==null){apk=new WebShare(this,address,Collections.emptyList());next.attach(apk);}
                    Bitmap image=Codes.render(files==null?((RemoteServer)next).qr:((WebShare)next).url);
                    Bitmap download=apk==null?null:Codes.render(apk.apkUrl());
                    if(isDestroyed()||isFinishing()||Thread.currentThread().isInterrupted())throw new InterruptedException();
                    LocalServer ready=next;WebShare app=apk;
                    return ()->{
                        if(starting!=ready){ready.close();if(app!=null)app.close();return;}
                        server=ready;starting=null;installer=app;downloadQr=download;qr=image;
                        pairImage=image;started=SystemClock.elapsedRealtime();render();
                    };
                }catch(Exception e){
                    if(next!=null)next.close();if(apk!=null)apk.close();starting=null;
                    if(e instanceof InterruptedException)throw e;
                    Events.failure(this,"绑定失败 "+LocalServer.nic(address),e);
                }
            }
            return ()->{smart.issue=ConnectionMonitor.NO_LAN;smart.update();};
        });
    }
    void showPairImage(){qr=pairImage;render();}
    private void saveCode(){
        if(qr==null)return;
        if(Build.VERSION.SDK_INT<=28 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},SAVE);return;
        }
        Bitmap image=qr;
        async("保存二维码",()->{Codes.save(this,image);return ()->toast("已保存到相册，请在配对后删除二维码");});
    }
    // Keep the alternatives visible when a user opens a QR directly from Tasks.
    private void connectionGuide(LinearLayout parent){
        LinearLayout guide=group(parent,false,true);
        smart.guide(guide);guide.setBackground(fill(SOFT,18));
        text(guide,"先连接手机和车机，任选一种方式",18,ACCENT,true);
        LinearLayout choices=group(guide,wide,false);
        String[] methods={"使用手车互联连接手机","车机开热点，手机连此热点","手机和车机连同一 Wi-Fi"};
        for(int i=0;i<methods.length;i++){
            TextView line=text(choices,(i+1)+"   "+t(methods[i]),16,INK,false);
            if(wide)line.setGravity(Gravity.CENTER_VERTICAL);
        }
    }
    private void connect(){
        text(body,car?"手机互联":"连接车机",24,INK,true);
        smart.panel(body);
        if(car)connectionGuide(body);
        if(car && server!=null) {
            boolean web=server instanceof WebShare;
            LinearLayout row=group(body,wide,false);
            if(qr!=null){
                LinearLayout panel=group(row,false,true);
                text(panel,web?"扫码下载":"Android 配对码",21,ACCENT,true).setGravity(Gravity.CENTER);
                ImageView code=new ImageView(this);code.setImageBitmap(qr);code.setAdjustViewBounds(true);
                code.setMaxHeight(dp(wide?310:252));add(panel,code,12);
                button(panel,"保存二维码",false,this::saveCode);
            }
            LinearLayout info=group(row,false,true);
            text(info,web?t("已选成品")+"  "+((WebShare)server).files.size():qr==null?t("Android 已配对"):t("手机遥控"),21,ACCENT,true);
            text(info,server.iface+"  ·  "+server.host,16,INK,true);
            text(info,web?"连好后，用手机相机扫码，在浏览器中播放或下载。":qr==null?"已授权该手机，任务页可查看剪裁进度。":LinkTrust.enabled(HomeActivity.this,"discovery")?"打开手机应用点选车机，或扫描左侧配对码，核对两端验证码。":"请用手机应用扫描配对码，核对两端验证码。",16,MUTED,false);
            if(!web&&qr!=null){
                button(info,"网页下载",true,()->go(1));
                button(info,"用内置短片测试下载",false,this::demoShare);
            }
            button(info,"连不上？切换地址",false,this::changeAddress);
            LinearLayout tools=group(info,wide,false);
            button(tools,"停止共享",false,smart::stop);
            button(tools,"网络诊断",false,smart::diagnose);equalButtons(tools);
            if(!web&&downloadQr!=null){
                LinearLayout app=group(row,false,true);
                text(app,"下载 Android 应用",19,ACCENT,true).setGravity(Gravity.CENTER);
                ImageView code=new ImageView(this);code.setImageBitmap(downloadQr);code.setAdjustViewBounds(true);
                code.setMaxHeight(dp(190));add(app,code,10);
                text(app,t("迪车录像")+"  v"+BuildConfig.VERSION_NAME,17,INK,true);
                text(app,"行车录像多视角剪裁，支持手机遥控与扫码保存。",14,MUTED,false);
                TextView repo=text(app,t(WebShare.repoLabel())+"  ↗\n"+WebShare.repo(),14,ACCENT,true);
                infoPanel.link(repo,WebShare.repo());
            }
            return;
        }
        if(!car && phone!=null){
            if(smart.lost)connectionGuide(body);
            LinearLayout state=group(body,false,true);
            if(waiting){
                if(!smart.connecting){
                    text(state,"请在车机确认相同验证码",17,MUTED,false);
                    text(state,phone.code,34,ACCENT,true);
                }
            }else if(!smart.lost){
                text(state,t("通过加密连接遥控车机")+" · "+LinkTrust.label(phone.pin),16,INK,true);
                button(state,"查看录像",true,()->switchMode(true));
            }
            button(state,"断开连接",false,smart::stop);
            smart.tools(body);return;
        }
        LinearLayout row=group(body,wide,false);
        if(car){
            LinearLayout first=group(row,false,true);
            text(first,"Android 手机遥控",19,ACCENT,true);
            text(first,"允许手机浏览已授权的录像并提交剪裁，原文件保留在车机上。",16,INK,false);
            button(first,"生成配对码",true,()->chooseAddress(null));
        }else connectionGuide(row);
        LinearLayout second=group(row,false,true);
        text(second,car?"网页下载":"扫码连接",19,ACCENT,true);
        text(second,car?"无需安装应用。车机剪裁完成后，选择允许手机扫码下载的成品。":"在车机「连接」页找到 Android 配对码，扫码或从相册识别。",16,INK,false);
        if(car) {
            button(second,"选择成品",false,()->go(1));
            button(second,"用内置短片测试下载",false,this::demoShare);
        }
        else {
            button(second,"扫一扫",true,()->{
                if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA);
                else Codes.scan(this,this::pair);
            });
            button(second,"从相册识别",false,()->pick(IMAGE,"image/*"));
        }
        smart.tools(body);
        text(body,"仅在驻车时使用",14,MUTED,false);
    }
    private void demoShare(){
        async("准备内置短片",()->{
            Movies.Entry sample=Movies.testClip(this);
            return ()->chooseAddress(Collections.singletonList(sample));
        });
    }
    private void pair(String code){
        try{
            smart.begin(new Pairing(this,code),false);
        }catch(Exception e){Events.failure(this,"识别配对码",e);toast("请使用车机生成的 Android 配对码");}
    }
    void poll(){
        if(polling || busy || phone==null)return;
        Pairing link=phone;
        boolean auth=waiting;
        polling=true;
        worker.execute(()->{
            try {
                long before=SystemClock.elapsedRealtime();
                JSONObject result=link.call(auth?"pair":"status",new JSONObject());
                link.latency=SystemClock.elapsedRealtime()-before;
                main.post(()->{
                    polling=false;
                    if(phone!=link || isDestroyed())return;
                    if(auth){
                        String state=result.optString("state");
                        if("ready".equals(state)){
                            waiting=false;smart.success(link);lastTask=null;
                            if(tab==2||remoteMode){remoteMode=true;filter=7;day="";resetLibrary();go(0);}
                            else render();
                        }else if(!"waiting".equals(state)){
                            smart.fail("manual".equals(state)?ConnectionMonitor.MANUAL:"配对已被拒绝");
                        }else if(smart.connecting){smart.connecting=false;render();}
                    } else {
                        if(smart.lost){smart.lost=false;smart.issue="";Events.record(this,"心跳已恢复");render();
                            if(remoteMode&&tab==0&&remoteAxis==null)refresh();}
                        smart.update();
                        boolean changed=lastTask==null || lastTask.optBoolean("running")!=result.optBoolean("running") ||
                                !lastTask.optString("job").equals(result.optString("job"));
                        lastTask=result;
                        if(remoteMode && tab==1 && changed)render();
                        if(remoteMode && tab==1)showProgress(result);
                    }
                });
            }catch(Exception e){
                Events.failure(this,"车机连接 "+link.run,e);
                main.post(()->{
                    polling=false;if(phone!=link || isDestroyed())return;
                    if(auth)smart.fail(ConnectionMonitor.reason(this,e));
                    else{
                        boolean first=!smart.lost;
                        smart.lost=true;
                        smart.issue=!LinkTrust.enabled(HomeActivity.this,"retryLink")?ConnectionMonitor.PAUSED:
                                !ConnectionMonitor.wifi(this)?ConnectionMonitor.OFFLINE:ConnectionMonitor.LOST;
                        if(first)render();else smart.update();
                    }
                });
            }
        });
    }
    private void showProgress(JSONObject task){
        if(progressLabel==null || bar==null)return;
        int percent=task.optInt("percent");
        bar.setProgress(percent);
        progressLabel.setText(t(task.optString("message"))+(task.optBoolean("running")?"  ·  "+percent+"%"+(task.optLong("eta")>0?"  ·  "+t("预计剩余")+" "+task.optLong("eta")+" s":""):""));
    }
    private boolean wasRunning;
    private boolean pausedOnce;
    private final BroadcastReceiver storageChanges=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){
            if(!car&&selection==null)return;
            if(selection!=null){selection.end();selection=null;}
            if(server instanceof RemoteServer)shutdown();
            if(current!=null)current.close();
            storageAttempts=0;images.evictAll();items.clear();render();
            Events.record(HomeActivity.this,"存储状态 "+i.getAction());main.removeCallbacks(rescan);main.postDelayed(rescan,700);
        }
    };
    private final Runnable rescan=new Runnable(){
        public void run(){
            if(isDestroyed()||current!=null||selection!=null||!car)return;
            if(busy){main.postDelayed(this,500);return;}
            refresh();
        }
    };
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!foreground || isDestroyed())return;
            if(server!=null && (!server.live()||installer!=null&&!installer.live())) {
                boolean remote=server instanceof RemoteServer;
                shutdown();smart.issue=ConnectionMonitor.NO_LAN;render();
                if(remote&&LinkTrust.enabled(HomeActivity.this,"retryLink")&&LinkTrust.enabled(HomeActivity.this,"discovery"))rebind=true;
                else {smart.hold();message("共享已结束");}
            }
            if(rebind&&!busy){rebind=false;if(tab!=2)go(2);}
            smart.tick();
            infoPanel.tick();
            boolean active=jobs.busy();
            boolean transfer=server!=null&&(server.transferring()||installer!=null&&installer.transferring());
            if(active || transfer || downloading) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if(!remoteMode && tab==1) {
                if(wasRunning!=active||!busy&&shownChanges!=Movies.changes.get())render();
                try{showProgress(jobs.status());}catch(Exception ignored){}
            }
            wasRunning=active;
            if(!car&&phone!=null&&(!smart.lost||LinkTrust.enabled(HomeActivity.this,"retryLink")))poll();
            main.postDelayed(this,car?700:1500);
        }
    };
}
