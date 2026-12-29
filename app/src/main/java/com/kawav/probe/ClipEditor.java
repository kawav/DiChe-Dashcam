package com.kawav.probe;

import android.app.*;
import android.graphics.*;
import android.media.MediaPlayer;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** View selection and the preview camera are separate. All time values are milliseconds. */
final class ClipEditor {
    private final HomeActivity a;
    private final StorageIndex.Item item;
    private final int index,width;
    private final JSONObject meta;
    private final Pairing link;
    private final boolean stream;
    private final String id=UUID.randomUUID().toString();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final int[][] boxes;
    private final int length;
    private final Dialog dialog;
    private int from,to,position,mask=1,angle,volume;
    private FrameLayout film;
    private TextureView texture;
    private Framing.Still image;
    private PreviewRenderer renderer;
    private Framing plan;
    private Button slower,faster,speed;
    private LinearLayout phoneOptions;
    private boolean editingViews;
    private int rate=PlaybackRate.NORMAL;
    private final boolean adjustable;
    private Bitmap bitmap;
    private MediaPlayer player;
    private boolean ready,playing,selection,full,closed;
    private volatile int generation;
    private volatile Pairing.Stream active;
    private Button play,angleName,prev,next,choose;
    private TextView time,sound,summary;
    private CheckBox stretchBox,stripBox,audioBox;
    private boolean exportAudio;
    private boolean stretch=true,strip=true;
    private int loggedAngle=-2;
    private LinearLayout trim;
    private ScrollView scroll;
    private LinearLayout root;
    private int priorOrientation;
    private boolean rotate;
    private LinearLayout tools,top;
    private final List<Button> views=new ArrayList<>();
    private Range range;
    private int normalHeight;
    ClipEditor(HomeActivity a,StorageIndex.Item item,int index,JSONObject meta,byte[] raw,boolean stream,boolean adjustable,Pairing link){
        this.adjustable=link==null||stream&&adjustable;
        this.a=a;this.item=item;this.index=index;this.meta=meta;this.link=link;this.stream=stream;
        width=meta.optInt("width");
        VideoLayout layout=VideoLayout.read(meta);
        boxes=layout==VideoLayout.FIVE?SplitJob.FIVE:layout==VideoLayout.QUAD?SplitJob.FOUR:new int[0][];
        if(boxes.length==0){mask=0;angle=-1;}
        exportAudio=meta.optBoolean("audioExport");
        length=Math.max(1,meta.optInt("ms"));to=length;
        bitmap=BitmapFactory.decodeByteArray(raw,0,raw.length);
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
    }
    private int dp(int n){return a.dp(n);}
    private String t(String s){return a.t(s);}
    private String name(int i){return i<0?t("原视频"):t(SplitJob.LABELS[width==3520?i:i+1]);}
    private String clock(int ms){return String.format(Locale.US,"%02d:%02d.%d",ms/60000,ms/1000%60,ms/100%10);}
    private void hint(Button b,String msg){b.setContentDescription(t(msg));b.setOnLongClickListener(v->{a.toast(msg);return true;});}
    void show(){
        root=a.group(null,false,false);
        root.setBackgroundColor(a.BG);
        root.setOnApplyWindowInsetsListener((v,i)->{
            if(full)v.setPadding(0,0,0,0);
            else v.setPadding(dp(14)+i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),dp(14)+i.getSystemWindowInsetRight(),dp(8)+i.getSystemWindowInsetBottom());
            return i;
        });
        top=a.group(root,true,false);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Button back=a.button(top,"‹  "+t("录像"),false,this::close);
        TextView title=a.text(top,t(link==null?"剪裁录像":"远程剪裁")+" · "+t(VideoLayout.read(meta).label),19,a.INK,true);
        title.setGravity(Gravity.CENTER);
        Button details=a.button(top,"文件详情",false,()->{pause();a.showDetails(item,meta);});
        Button help=a.button(top,"?",false,()->{
            pause();
            a.alert().setTitle(t("操作说明")).setMessage(t(boxes.length==0?"点画面播放或暂停，设置起点和终点后剪裁完整画面。":"点画面播放或暂停。左上角调倍速，点倍率恢复 1×。右上角或滑动切换原视频和已选视角。取消全部视角即可导出完整画面。五向副视角可实时预览拉伸与状态栏。倍速和音量只影响预览。"))
                .setPositiveButton(t("完成"),null).show();
        });
        top.setBaselineAligned(false);
        LinearLayout.LayoutParams helpSize=new LinearLayout.LayoutParams(dp(a.wide?54:48),dp(a.wide?54:48));
        helpSize.leftMargin=dp(9);
        help.setLayoutParams(helpSize);hint(help,"操作说明");
        for(int i=0;i<top.getChildCount();i++)
            ((LinearLayout.LayoutParams)top.getChildAt(i).getLayoutParams()).topMargin=0;
        top.setPadding(0,dp(6),0,0);
        if(a.wide){
            back.setLayoutParams(new LinearLayout.LayoutParams(dp(150),dp(54)));
            details.setLayoutParams(new LinearLayout.LayoutParams(dp(170),dp(54)));
            title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            title.setPadding(dp(24),0,0,0);
        }
        scroll=new ScrollView(a);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout row=a.group(null,a.wide,false);scroll.addView(row);
        LinearLayout left=a.group(row,false,false);
        if(a.wide)((LinearLayout.LayoutParams)left.getLayoutParams()).weight=1.58f;
        film=new FrameLayout(a);film.setBackgroundColor(0xff0b1823);
        normalHeight=dp(a.wide?Math.max(206,Math.min(430,a.getResources().getConfiguration().screenHeightDp-285)):264);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,normalHeight);fp.topMargin=dp(10);left.addView(film,fp);
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(full&&b>t&&fp.height!=b-t){
                fp.height=b-t;film.post(film::requestLayout);
            }
        });
        int chrome=dp(a.wide?64:54);
        FrameLayout.LayoutParams content=new FrameLayout.LayoutParams(-1,-1);
        content.topMargin=chrome;
        image=new Framing.Still(a);film.addView(image,content);
        if(item.uri!=null){
            texture=new TextureView(a);
            film.addView(texture,0,new FrameLayout.LayoutParams(content));
            texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
                public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){
                    renderer=new PreviewRenderer(s,w,h,plan,new PreviewRenderer.Listener(){
                        public void prepared(Surface input){if(!closed)prepare(input);}
                        public void failed(RuntimeException e){Events.failure(a,"实时预览",e);fallback();}
                    });
                }
                public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){
                    if(renderer!=null)renderer.change(plan,w,h);
                }
                public boolean onSurfaceTextureDestroyed(SurfaceTexture s){
                    release();
                    if(renderer==null)return true;
                    renderer.close(s);renderer=null;return false;
                }
                public void onSurfaceTextureUpdated(SurfaceTexture s){if(ready)image.setVisibility(View.GONE);}
            });
        }
        LinearLayout header=a.group(null,true,false);
        header.setPadding(dp(6),0,dp(6),0);header.setGravity(Gravity.CENTER_VERTICAL);
        film.addView(header,new FrameLayout.LayoutParams(-1,chrome,Gravity.TOP));
        LinearLayout rates=a.group(null,true,false);
        rates.setBackground(a.fill(0xff193240,28));rates.setGravity(Gravity.CENTER);
        header.addView(rates,new LinearLayout.LayoutParams(-2,-2));
        slower=switchButton(rates,"−",()->setSpeed(-1),false);hint(slower,"减慢播放");
        speed=switchButton(rates,"1.0×",()->setSpeed(0),true);hint(speed,"恢复正常速度");
        faster=switchButton(rates,"+",()->setSpeed(1),false);hint(faster,"加快播放");
        if(!adjustable)rates.setVisibility(View.GONE);
        header.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));
        LinearLayout overlay=a.group(null,true,false);
        overlay.setBackground(a.fill(0xff193240,28));overlay.setGravity(Gravity.CENTER);
        header.addView(overlay,new LinearLayout.LayoutParams(-2,-2));
        if(boxes.length==0)overlay.setVisibility(View.GONE);
        prev=switchButton(overlay,"‹",()->cycle(-1),false);hint(prev,"上一视角");
        angleName=switchButton(overlay,"",this::jump,true);hint(angleName,"切换预览视角");
        next=switchButton(overlay,"›",()->cycle(1),false);hint(next,"下一视角");
        header.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateArrows(r-l));
        film.setOnClickListener(v->toggle());
        film.setOnTouchListener(new View.OnTouchListener(){
            float x,y;
            public boolean onTouch(View v,MotionEvent e){
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){x=e.getX();y=e.getY();return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_UP){
                    float dx=e.getX()-x;
                    if(Math.abs(dx)>dp(35))cycle(dx<0?1:-1);
                    else if(Math.abs(e.getY()-y)<dp(15))v.performClick();
                }
                return true;
            }
        });
        LinearLayout controls=a.group(null,true,false);
        controls.setGravity(Gravity.CENTER);
        controls.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00000000,0xd9000000}));
        controls.setPadding(0,dp(9),0,0);
        film.addView(controls,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        controls.addView(new View(a),new LinearLayout.LayoutParams(0,1,1));
        play=control(controls,"▶","播放",this::toggle);
        play.setTextSize(a.wide?25:21);
        Button expand=control(controls,t("全屏"),"全屏",this::expand);
        expand.setOnClickListener(v->{expand();String label=full?"退出":"全屏";expand.setText(t(label));hint(expand,label);});
        boolean side=boxes.length==0&&a.wide;
        if(side){
            tools=a.group(row,false,true);
            ((LinearLayout.LayoutParams)tools.getLayoutParams()).leftMargin=dp(18);
            a.text(tools,"剪裁区间",20,a.INK,true);
            normalHeight=Math.max(dp(260),Math.min(dp(560),a.getResources().getDisplayMetrics().widthPixels*34/100+chrome));
            fp.height=normalHeight;
        }
        trim=a.group(side?tools:left,false,false);
        LinearLayout status=a.group(trim,true,false);status.setGravity(Gravity.CENTER_VERTICAL);
        time=a.text(status,"",14,a.INK,true);
        sound=a.text(status,link!=null?(stream?"远程静音预览":"静帧预览"):meta.optBoolean("audio")?"预览音量":"无音轨",14,a.MUTED,false);
        sound.setGravity(Gravity.END);
        if(link==null&&meta.optBoolean("audio")){
            SeekBar slider=new SeekBar(a);slider.setMax(100);slider.setContentDescription(t("预览音量"));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar v,int p,boolean user){
                    volume=p;if(ready)player.setVolume(p/100f,p/100f);
                    sound.setText(t("音量")+" "+p);
                }
                public void onStartTrackingTouch(SeekBar v){}
                public void onStopTrackingTouch(SeekBar v){}
            });
            slider.setProgressTintList(android.content.res.ColorStateList.valueOf(a.ACCENT));
            slider.setThumbTintList(android.content.res.ColorStateList.valueOf(a.ACCENT));
            slider.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(a.MUTED));
            status.addView(slider,new LinearLayout.LayoutParams(0,dp(46),1));
        }
        range=new Range();trim.addView(range,new LinearLayout.LayoutParams(-1,dp(78)));
        LinearLayout points=a.group(trim,true,false);
        a.button(points,"设为起点",false,()->{if(position<to)from=position;else a.toast("起点须早于终点");pause();update();});
        a.button(points,"设为终点",false,()->{if(position>from)to=position;else a.toast("起点须早于终点");pause();update();});
        a.button(points,"整段",false,()->{from=0;to=length;seek(0);});
        a.equalButtons(points);
        if(!side)tools=a.group(row,false,true);
        if(boxes.length!=0&&a.wide){
            ((LinearLayout.LayoutParams)tools.getLayoutParams()).leftMargin=dp(18);
            a.text(tools,"导出视角",19,a.INK,true);
            choices(tools);
        }else if(boxes.length!=0){
            choose=a.button(tools,"选择画面",false,this::pickViews);
            phoneOptions=a.group(tools,false,false);choices(phoneOptions);
            phoneOptions.setVisibility(View.GONE);
        }
        if(boxes.length==0)audioOption(tools);
        summary=a.text(tools,"",14,a.MUTED,false);
        a.button(tools,link==null?"开始剪裁":"提交到车机",true,this::submit);
        root.setPadding(dp(14),0,dp(14),dp(8));
        dialog.getWindow().setStatusBarColor(a.BG);
        dialog.getWindow().setNavigationBarColor(a.BG);
        dialog.getWindow().getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
        dialog.setContentView(root);dialog.setOnDismissListener(d->dispose());
        dialog.setOnKeyListener((d,key,e)->{
            if(key!=KeyEvent.KEYCODE_BACK||(!full&&!editingViews))return false;
            if(e.getAction()==KeyEvent.ACTION_UP){if(full)expand.performClick();else pickViews();}
            return true;
        });
        dialog.show();dialog.getWindow().setLayout(-1,-1);
        showSpeed();draw();update();
    }
    private Button switchButton(LinearLayout p,String label,Runnable fn,boolean center){
        Button b=a.button(p,label,false,fn);
        b.setLayoutParams(new LinearLayout.LayoutParams(center?-2:dp(a.wide?58:48),dp(a.wide?56:48)));
        b.setTextSize(center?(a.wide?17:14):26);b.setTextColor(Color.WHITE);b.setBackgroundColor(0);return b;
    }
    private Button control(LinearLayout p,String label,String desc,Runnable fn){
        Button b=a.button(p,label,false,fn);
        b.setLayoutParams(new LinearLayout.LayoutParams(0,dp(a.wide?60:48),1));
        b.setTextColor(Color.WHITE);b.setBackgroundColor(0);hint(b,desc);
        return b;
    }
    private boolean applySpeed(){
        try{
            player.setPlaybackParams(new android.media.PlaybackParams().allowDefaults()
                .setAudioFallbackMode(android.media.PlaybackParams.AUDIO_FALLBACK_MODE_MUTE)
                .setSpeed(rate/10f).setPitch(1f));
            return true;
        }catch(IllegalArgumentException|IllegalStateException e){
            Events.failure(a,"倍速不可用",e);
            a.toast("设备不支持该倍速");
            return false;
        }
    }
    private void setSpeed(int direction){
        int old=rate;
        rate=PlaybackRate.step(rate,direction);
        if(rate==old)return;
        if(playing){
            if(link==null){
                if(!applySpeed())rate=old;
            }else{
                pause();toggle();
            }
        }
        showSpeed();
        Events.record(a,"预览倍速 "+speed.getText());
    }
    private void showSpeed(){
        speed.setText(String.format(Locale.US,"%.1f×",rate/10f));
        speed.setContentDescription(speed.getText()+" · "+t("恢复正常速度"));
        slower.setEnabled(rate>PlaybackRate.MIN);faster.setEnabled(rate<PlaybackRate.MAX);
        slower.setAlpha(slower.isEnabled()?1f:.35f);faster.setAlpha(faster.isEnabled()?1f:.35f);
    }
    private void expand(){
        full=!full;top.setVisibility(full?View.GONE:View.VISIBLE);tools.setVisibility(full?View.GONE:View.VISIBLE);
        trim.setVisibility(full||editingViews?View.GONE:View.VISIBLE);
        LinearLayout.LayoutParams params=(LinearLayout.LayoutParams)film.getLayoutParams();
        params.height=full?scroll.getHeight():normalHeight;
        params.topMargin=full?0:dp(10);
        root.setBackgroundColor(full?Color.BLACK:a.BG);
        int immersive=View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
        dialog.getWindow().getDecorView().setSystemUiVisibility(full?immersive:a.getWindow().getDecorView().getSystemUiVisibility());
        root.requestApplyInsets();
        if(full){
            priorOrientation=a.getRequestedOrientation();
            rotate=!a.car&&a.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT;
            if(rotate)a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }else if(rotate)a.setRequestedOrientation(priorOrientation);
        scroll.scrollTo(0,0);
        film.requestLayout();
    }
    private void choices(LinearLayout p){
        views.clear();LinearLayout row=null;
        for(int i=0;i<boxes.length;i++){
            int n=i;
            if(i==0||(i+boxes.length)%2==0){
                if(row!=null)a.equalButtons(row);
                row=a.group(p,true,false);
            }
            views.add(a.button(row,name(i),false,()->{
                mask^=1<<n;
                if(mask==0)angle=-1;
                else if((mask&(1<<n))!=0)angle=n;
                else if(angle==n)angle=Integer.numberOfTrailingZeros(mask);
                draw();
            }));
        }
        if(row!=null)a.equalButtons(row);
        a.text(p,"不选视角时导出原视频",14,a.MUTED,false);
        audioOption(p);
        if(width==3520){
            stretchBox=option(p,"导出为 16:9",stretch);
            stripBox=option(p,"携带主画面的时间和车辆状态栏",strip);
        }
    }
    private void audioOption(LinearLayout p){
        audioBox=option(p,"导出声音",exportAudio);
        if(!exportAudio){
            String reason=!meta.optBoolean("audio")?"无音轨":!meta.has("audioExport")?"请先更新车机应用":"音轨不可用";
            audioBox.setText(t("导出声音")+" · "+t(reason));
            audioBox.setEnabled(false);audioBox.setTextColor(a.MUTED);
            audioBox.setButtonTintList(android.content.res.ColorStateList.valueOf(a.MUTED));
        }
    }
    private CheckBox option(LinearLayout p,String label,boolean checked){
        CheckBox b=new CheckBox(a);b.setText(t(label));b.setChecked(checked);
        b.setTextSize(a.wide?17+a.font*2:15);b.setMinHeight(dp(a.wide?48:46));b.setTextColor(a.INK);
        b.setButtonTintList(android.content.res.ColorStateList.valueOf(a.ACCENT));
        b.setOnCheckedChangeListener((v,on)->{
            if(v==audioBox){
                exportAudio=on;Events.record(a,"导出声音 enabled="+on);draw();return;
            }
            if(v==stretchBox)stretch=on;else strip=on;
            if(angle<=0&&aux())angle=Integer.numberOfTrailingZeros(mask&~1);
            Events.record(a,"副视角 16:9="+stretch+" status="+strip);
            draw();
        });
        a.add(p,b,2);return b;
    }
    private void pickViews(){
        editingViews=!editingViews;
        phoneOptions.setVisibility(editingViews?View.VISIBLE:View.GONE);
        trim.setVisibility(editingViews?View.GONE:View.VISIBLE);
        scroll.scrollTo(0,0);draw();
    }
    private void updateArrows(int width){
        boolean arrows=mask!=0&&width>=dp(a.wide?430:352);
        prev.setVisibility(arrows?View.VISIBLE:View.GONE);next.setVisibility(prev.getVisibility());
    }
    private void jump(){
        int[] ids=Framing.views(mask);
        String[] names=new String[ids.length];
        for(int i=0;i<ids.length;i++)names[i]=(ids[i]==angle?"✓  ":"")+name(ids[i]);
        a.alert().setTitle(t("切换预览视角")).setItems(names,(d,k)->{angle=ids[k];draw();}).show();
    }
    private void cycle(int step){
        int[] ids=Framing.views(mask);
        int current=Arrays.binarySearch(ids,angle);
        angle=ids[(current+step+ids.length)%ids.length];
        draw();
    }
    private boolean aux(){return width==3520&&(mask&~1)!=0;}
    private String output(){
        if(mask==0)return name(-1)+"  ·  "+width+"×1080  ·  "+t(exportAudio?"有声 MP4":"无声 MP4");
        if(!aux())return t(exportAudio?"逐路导出有声 MP4":"逐路导出无声 MP4");
        Framing output=new Framing(width,1,stretch,strip);
        return t("副视角")+"  "+output.width+"×"+output.height
                +(strip?"  +  "+t("状态栏"):"")+"  ·  "+t(exportAudio?"有声 MP4":"无声 MP4");
    }
    private void draw(){
        if(angle!=loggedAngle){loggedAngle=angle;Events.record(a,"预览视角="+angle+" mask="+mask);}
        if(choose!=null)choose.setText(editingViews?t("完成")+"  ▴":t("导出视角")+"   ·   "+(mask==0?name(-1):Integer.bitCount(mask))+"  ▾");
        summary.setText(boxes.length==0?t("仅支持普通剪裁")+" · "+output():output());
        angleName.setText(name(angle)+"  ▾");
        angleName.setContentDescription(t("切换预览视角")+" · "+name(angle));
        updateArrows(film.getWidth());
        if(stretchBox!=null)for(CheckBox b:new CheckBox[]{stretchBox,stripBox}){
            b.setEnabled(aux());b.setAlpha(aux()?1f:0.55f);
        }
        for(int i=0;i<views.size();i++){
            Button b=views.get(i);boolean on=(mask&(1<<i))!=0;
            b.setText((on?"✓  ":"")+name(i));b.setSelected(on);
            b.setBackground(a.fill(on?a.ACCENT:a.SOFT,18));b.setTextColor(on?a.BG:a.INK);
        }
        plan=new Framing(width,angle,stretch,strip);
        if(renderer!=null)renderer.change(plan,texture.getWidth(),texture.getHeight());
        still();
    }
    private void still(){image.show(bitmap,plan);}
    private void prepare(Surface surface){
        release();
        try{
            player=new MediaPlayer();player.setDataSource(a,item.uri);
            player.setSurface(surface);
            player.setOnPreparedListener(p->{
                if(p!=player||closed)return;
                if(meta.optBoolean("audio")&&p.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO)<0)
                    sound.setText(t("音频无法解码"));
                ready=true;p.setVolume(volume/100f,volume/100f);seek(position);
            });
            player.setOnCompletionListener(p->{if(p==player&&playing){pause();position=selection?to:length;update();}});
            player.setOnErrorListener((p,what,extra)->{if(player==p)fallback();return true;});
            player.setOnInfoListener((p,what,extra)->{
                if(what==MediaPlayer.MEDIA_INFO_NOT_SEEKABLE)sound.setText(t("静帧预览"));
                return false;
            });
            player.prepareAsync();
        }catch(Exception e){fallback();}
    }
    private void fallback(){
        release();image.setVisibility(View.VISIBLE);sound.setText(t("静帧预览"));a.toast("播放器不可用，仍可拖动定位");
    }
    private void release(){
        ready=false;
        if(player!=null){player.release();player=null;}
        pause();
    }
    private void seek(int value){
        if(closed)return;
        pause();position=Math.max(0,Math.min(length,value));update();
        if(ready){
            if(Build.VERSION.SDK_INT>=26)player.seekTo(Math.min(position,length-1),MediaPlayer.SEEK_CLOSEST);
            else player.seekTo(Math.min(position,length-1));
        }else frame();
    }
    private void frame(){
        int tick=++generation;int ms=Math.min(position,length-1);
        io.execute(()->{
            if(tick!=generation)return;
            try{
                byte[] raw=link==null?SplitJob.preview(a,item.uri,ms):android.util.Base64.decode(link.call("preview",
                    new JSONObject().put("item",index).put("position",ms)).getString("jpeg"),0);
                accept(tick,ms,raw);
            }catch(Exception e){main.post(()->{if(tick==generation)a.toast("无法读取预览");});}
        });
    }
    private boolean accept(int tick,long ms,byte[] raw){
        if(tick!=generation)return false;
        Bitmap decoded=BitmapFactory.decodeByteArray(raw,0,raw.length);
        if(decoded==null)return false;
        main.post(()->{
            if(tick!=generation||closed)return;
            position=(int)ms;bitmap=decoded;still();update();
        });
        return true;
    }
    private void remote(){
        int tick=++generation,start=position,end=selection?to:length,playRate=rate;
        io.execute(()->{
            if(tick!=generation)return;
            long clock=SystemClock.elapsedRealtime();
            int[] count={0};
            try(Pairing.Stream pipe=link.new Stream()){
                active=pipe;
                if(tick!=generation)return;
                pipe.play(index,start,end,playRate,(ms,jpeg)->{
                    count[0]++;
                    if(count[0]==1)Events.record(a,"远程预览首帧 ms="+(SystemClock.elapsedRealtime()-clock));
                    return accept(tick,ms,jpeg);
                });
                main.post(()->{if(tick==generation){pause();position=end;update();}});
            }catch(Exception e){
                main.post(()->{if(tick==generation){pause();sound.setText(t("静帧预览"));a.toast("连接中断，请拖动定位或重试");}});
            }finally{active=null;Events.record(a,"远程预览 frames="+count[0]+" ms="+(SystemClock.elapsedRealtime()-clock));}
        });
    }
    private void toggle(){
        if(closed)return;
        if(playing){pause();return;}
        if(!ready&&(link==null||!stream)){a.toast("播放器未就绪，请拖动定位");return;}
        if(position>=length-30||position==to)seek(from);
        selection=position>=from&&position<to;
        playing=true;
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(link==null){
            if(!applySpeed()){
                rate=PlaybackRate.NORMAL;showSpeed();player.start();
            }
            main.postDelayed(pulse,35);
        }
        else remote();
        update();
    }
    private final Runnable pulse=new Runnable(){
        public void run(){
            if(!playing||!ready)return;
            position=player.getCurrentPosition();
            if(selection&&position>=to){seek(to);return;}
            update();main.postDelayed(this,50);
        }
    };
    void pause(){
        generation++;
        Pairing.Stream pipe=active;
        if(pipe!=null)new Thread(pipe::close,"Close-preview").start();
        main.removeCallbacks(pulse);
        if(ready&&playing)player.pause();
        playing=false;
        dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(play!=null)update();
    }
    private int lastFrom=-1,lastTo=-1;
    private boolean draggingRange;
    private void update(){
        if(!draggingRange&&(from!=lastFrom||to!=lastTo)){lastFrom=from;lastTo=to;Events.record(a,"剪裁区间 from="+from+" to="+to);}
        time.setText(clock(position)+" / "+clock(length));
        if(!android.text.TextUtils.equals(play.getText(),playing?"Ⅱ":"▶")){
            play.setText(playing?"Ⅱ":"▶");hint(play,playing?"暂停":"播放");
        }
        range.invalidate();
    }
    private void submit(){
        pause();
        List<String> list=new ArrayList<>();
        for(int i=0;i<boxes.length;i++)if((mask&(1<<i))!=0)list.add(name(i));
        long estimate=0;
        for(int i=0;i<boxes.length;i++)if((mask&(1<<i))!=0)
            estimate+=(long)(to-from)*(new Framing(width,i,stretch,strip).width>1000?800:320);
        if(mask==0)estimate=(long)(to-from)*(width>1920?1600:800);
        long free=link==null?a.getCacheDir().getUsableSpace():meta.optLong("free");
        String space="\n"+t("预计占用")+" "+a.size(estimate)+"  ·  "+t("可用")+" "+a.size(free);
        Events.record(a,"选区 job="+id+" from="+from+" to="+to+" mask="+mask);
        a.confirm("确认剪裁",(mask==0?"":android.text.TextUtils.join(" · ",list)+"\n")+clock(from)+" — "+clock(to)+"\n"+output()+space
                +(mask==0&&width==3520?"\n"+t("原尺寸优先，设备无法编码时等比缩至 1760×540。"):""),
            ()->a.submit(this,item,index,id,width,mask,from,to,aux()&&stretch,aux()&&strip,exportAudio));
    }
    void close(){dialog.dismiss();dispose();}
    private void dispose(){
        if(closed)return;
        if(full&&rotate&&!a.isDestroyed())a.setRequestedOrientation(priorOrientation);
        closed=true;release();io.shutdownNow();main.removeCallbacksAndMessages(null);
        if(a.current==this)a.current=null;
    }
    private final class Range extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        int handle;
        Range(){super(a);setContentDescription(t("剪裁区间"));setFocusable(true);}
        float x(int ms){return dp(17)+(getWidth()-dp(34))*((float)ms/length);}
        protected void onDraw(Canvas canvas){
            float start=x(from),end=x(to);
            p.setColor(a.MUTED);p.setTextSize(dp(a.wide?17:14));p.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(t("剪裁区间"),0,dp(19),p);
            p.setTextAlign(Paint.Align.RIGHT);p.setColor(a.ACCENT);
            canvas.drawText(clock(from)+"  —  "+clock(to),getWidth(),dp(19),p);
            p.setColor(a.SOFT);canvas.drawRoundRect(x(0),dp(37),x(length),dp(65),dp(10),dp(10),p);
            p.setColor(a.ACCENT);canvas.drawRoundRect(start,dp(37),end,dp(65),dp(6),dp(6),p);
            for(float h:new float[]{start,end}){
                p.setColor(a.ACCENT);canvas.drawRoundRect(h-dp(13),dp(29),h+dp(13),dp(73),dp(8),dp(8),p);
                p.setColor(a.BG);canvas.drawRect(h-dp(2),dp(43),h+dp(2),dp(59),p);
            }
            p.setColor(0xfffeac4e);canvas.drawRect(x(position)-dp(2),dp(26),x(position)+dp(2),dp(76),p);
        }
        public boolean onTouchEvent(MotionEvent e){
            float px=e.getX();
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
                getParent().requestDisallowInterceptTouchEvent(true);
                float l=Math.abs(px-x(from)),r=Math.abs(px-x(to));
                handle=Math.min(l,r)>dp(20)?0:l<=r?1:2;
                pause();
            }
            draggingRange=e.getActionMasked()==MotionEvent.ACTION_MOVE;
            if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){update();return true;}
            int ms=Math.max(0,Math.min(length,Math.round((px-dp(17))/(getWidth()-dp(34))*length)));
            if(handle==1)ms=from=Math.min(ms,to-1);
            if(handle==2)ms=to=Math.max(ms,from+1);
            position=ms;update();
            if(e.getActionMasked()==MotionEvent.ACTION_UP){performClick();seek(position);}
            return true;
        }
        public boolean performClick(){super.performClick();return true;}
    }
}
