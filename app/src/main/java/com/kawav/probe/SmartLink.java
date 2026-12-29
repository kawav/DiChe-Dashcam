package com.kawav.probe;

import android.app.*;
import android.content.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.util.*;
import org.json.JSONObject;
import static com.kawav.probe.ConnectionMonitor.*;

/** Foreground lifecycle, device list and independent liveness of web and remote sessions. */
final class SmartLink {
    private final HomeActivity h;
    private DeviceDiscovery discovery;
    private int generation;
    private final Map<String,Pairing> peers=new LinkedHashMap<>();
    private final Map<String,Long> timestamps=new HashMap<>();
    private long scanAt,openAt;
    private boolean stopped,manual,lockedAddress;
    boolean lost,connecting;
    String issue="";
    private TextView state,badge;
    private LinearLayout guide,buttons;
    private View taskGuide;
    private Button retry;
    private AlertDialog approval;
    final SavedLinks saved;
    SmartLink(HomeActivity h){this.h=h;saved=new SavedLinks(h,this);}
    private boolean enabled(String key){return LinkTrust.enabled(h,key);}
    private String t(String s){return h.t(s);}
    void resetViews(){state=badge=null;guide=buttons=null;retry=null;taskGuide=null;saved.reset();}
    void hint(View v){taskGuide=v;}
    void guide(LinearLayout v){guide=v;}
    void badge(LinearLayout page){
        badge=h.text(page,"",14,h.ACCENT,true);
        badge.setPadding(h.dp(16),0,h.dp(16),0);badge.setVisibility(View.GONE);
        badge.setOnClickListener(v->h.go(2));
    }
    void pause(){
        generation++;
        if(discovery!=null)discovery.close();
        discovery=null;peers.clear();timestamps.clear();populate();
    }
    void clear(){
        pause();lost=false;connecting=false;issue="";
        if(approval!=null)approval.dismiss();approval=null;
    }
    void hold(){stopped=true;manual=true;}
    void stop(){
        stopped=true;manual=true;
        Pairing old=h.phone;
        if(old!=null)new Thread(()->{
            try{old.call("bye",new JSONObject());}catch(Exception ignored){}
        },"DiChe-disconnect").start();
        h.shutdown();h.render();
    }
    void enter(){
        stopped=false;manual=false;lockedAddress=false;openAt=scanAt=0;issue="";
    }
    void selectedAddress(boolean locked){lockedAddress=locked;stopped=false;}
    void begin(Pairing link,boolean auto){
        if(h.busy||h.waiting||h.polling&&!lost||h.current!=null||h.selection!=null||h.editingSources())return;
        pause();link.automatic=auto;h.phone=link;h.waiting=true;
        connecting=true;issue="";lost=false;h.render();h.poll();
    }
    void success(Pairing link){
        connecting=false;lost=false;issue="";
        Events.record(h,link.automatic?"可信设备自动恢复":"手机配对完成");
    }
    void fail(String message){
        manual=true;h.shutdown();issue=message;h.render();
    }
    private void scan(RemoteServer car){
        if(discovery!=null)return;
        scanAt=SystemClock.elapsedRealtime();
        int id=++generation;
        discovery=new DeviceDiscovery(h,car,new DeviceDiscovery.Listener(){
            private boolean valid(){return generation==id&&h.foreground&&!h.isDestroyed();}
            public void reachable(Pairing link){h.runOnUiThread(()->{
                if(!valid())return;
                if(h.phone!=null&&!link.pin.equals(h.phone.pin))return;
                boolean trusted=!LinkTrust.known(h,link.pin).isEmpty();
                if(h.phone!=null&&h.phone.run.equals(link.run)&&h.phone.address.equals(link.address)&&!manual)return;
                if(!manual&&trusted&&enabled("autoLink")&&!h.busy&&(!h.polling||lost)&&
                        (h.tab==2||lost||h.tab==0)&&!h.waiting&&h.current==null&&h.selection==null&&!h.editingSources()){
                    begin(link,true);return;
                }
                if(peers.size()>=8&&!peers.containsKey(link.pin))return;
                Pairing prev=peers.put(link.pin,link);
                timestamps.put(link.pin,SystemClock.elapsedRealtime());
                if(prev==null||!prev.run.equals(link.run)||!prev.address.equals(link.address))populate();
                if(!manual)issue="";
                update();
            });}
            public void issue(String msg){h.runOnUiThread(()->{if(valid()&&!manual&&!lost){issue=msg;update();}});}
            public void betterAddress(InetAddress addr){h.runOnUiThread(()->{
                if(valid()&&car!=null&&car==h.server&&!lockedAddress&&!h.busy&&!car.paired()&&!car.pending()
                    &&!recent(car.probed,10000)&&!car.transferring())h.listen(addr,null);
            });}
        });
    }

    void tick(){
        if(!h.foreground)return;
        long now=SystemClock.elapsedRealtime();
        RemoteServer car=h.server instanceof RemoteServer?(RemoteServer)h.server:null;
        if(car!=null){
            if(approval!=null&&approval.isShowing()&&!car.pending())approval.dismiss();
            if(car.expired()){stop();issue="配对超时，请重新搜索";h.render();return;}
            if(car.paired()&&h.qr!=null){h.qr=null;h.render();}
            if(!car.paired()&&h.qr==null){h.showPairImage();}
        }
        boolean enabled=enabled("discovery")&&!stopped;
        if(enabled&&h.car&&h.tab==2&&h.server==null&&h.starting==null&&!h.busy&&now>=openAt){
            openAt=now+4500;h.listen(null,null);return;
        }
        boolean idle=h.phone==null&&h.tab==0&&enabled("autoLink")&&!manual&&!LinkTrust.store(h,false).getAll().isEmpty();
        boolean search=enabled&&(h.car?car!=null&&(h.tab==2||car.paired()):
                !h.waiting&&(h.phone==null&&(h.tab==2||idle)||lost&&enabled("retryLink")));
        if(search)scan(car);else if(discovery!=null)pause();
        boolean changed=false;
        Iterator<String> it=peers.keySet().iterator();
        while(it.hasNext()){
            String pin=it.next();
            if(!recent(timestamps.get(pin),9500)){it.remove();timestamps.remove(pin);changed=true;}
        }
        if(changed)populate();
        update();
    }
    private void populate(){
        if(buttons==null)return;
        buttons.removeAllViews();
        for(Pairing p:peers.values()){
            String tag=saved.label(false,p.pin);
            if(tag.isEmpty())tag=t("迪车录像")+" · "+LinkTrust.label(p.pin);
            Button choose=h.button(buttons,"连接车机",true,()->{
                Pairing next=peers.get(p.pin);
                if(next!=null)begin(next,false);
            });
            choose.setText(t("连接车机")+"   "+tag+"   ›");
        }
    }
    private boolean online(){
        if(h.car){
            if(h.server instanceof WebShare web)return web.visible();
            if(h.server instanceof RemoteServer car)return car.transferring()||recent(car.seen,10000)||car.pending()||!car.paired()&&recent(car.probed,9000);
            return false;
        }
        return h.phone!=null?!lost&&!connecting:!peers.isEmpty();
    }
    private String status(){
        long now=SystemClock.elapsedRealtime();
        if(h.server instanceof WebShare web){
            String amount=web.activity();
            if(!amount.isEmpty())return t("正在传输")+amount;
            if(recent(web.playing,8000))return t("正在播放");
            if(web.visible())return t("网页已连接");
            if(web.reached)return t("等待网页恢复，分享仍有效");
            return t(now-h.started>8000?WAIT_WEB:"等待手机扫码");
        }
        if(h.server instanceof RemoteServer car){
            if(car.transferring())return t("传输中，切换会中断");
            if(car.paired()){
                String peer=car.peer(),title=saved.label(true,peer);
                if(title.isEmpty())title=t("手机")+" "+LinkTrust.label(peer.isEmpty()?car.run:peer);
                return online()?t("已连接")+"  ·  "+title:t(WAIT);
            }
            if(car.pending())return t("等待车机确认");
            if(online())return t(FOUND);
            if(!issue.isEmpty())return t(issue);
            return t(now-h.started>8000?WAIT:enabled("discovery")?"等待手机发现或扫码":"等待手机扫码");
        }
        if(!issue.isEmpty())return t(issue);
        if(h.car)return t(stopped?"共享已结束":enabled("discovery")?"正在准备互联":"等待接入");
        if(connecting)return t("正在验证连接");
        if(h.waiting)return t("等待车机确认");
        if(h.phone!=null)return t("已连接车机")+"  ·  "+h.phone.latency+" ms";
        if(!peers.isEmpty())return t("已发现车机，点选即可配对");
        if(stopped||!enabled("discovery"))return t("可使用配对码连接");
        return t(scanAt>0&&now-scanAt>8000?CHECK:"正在搜索附近的车机…");
    }
    void update(){
        saved.refresh();
        boolean ok=online();
        if(guide!=null)guide.setVisibility(ok?View.GONE:View.VISIBLE);
        if(taskGuide!=null)taskGuide.setVisibility(ok?View.GONE:View.VISIBLE);
        if(state!=null){
            String label=status();
            if(!label.contentEquals(state.getText()))state.setText(label);
            int color=ok?h.ACCENT:!issue.isEmpty()||lost?h.DANGER:h.MUTED;
            if(color!=state.getCurrentTextColor())state.setTextColor(color);
        }
        if(retry!=null)retry.setVisibility(lost||!ok&&!h.waiting&&(h.car||enabled("discovery"))?View.VISIBLE:View.GONE);
        if(badge!=null){
            boolean visible=h.phone!=null&&!h.waiting||h.server instanceof RemoteServer c&&c.paired()||h.server instanceof WebShare w&&w.visible();
            badge.setVisibility(visible?View.VISIBLE:View.GONE);
            if(visible){
                String label="●  "+status();
                if(!label.contentEquals(badge.getText()))badge.setText(label);
                int color=ok?h.ACCENT:h.DANGER;
                if(color!=badge.getCurrentTextColor())badge.setTextColor(color);
            }
        }
    }
    void panel(LinearLayout body){
        state=h.text(body,"",17,h.ACCENT,true);
        if(!h.car&&!h.waiting){
            buttons=h.group(body,false,false);populate();
        }
        update();
    }
    void tools(LinearLayout body){
        LinearLayout row=h.group(body,true,false);
        retry=h.button(row,enabled("discovery")?"重新搜索":"重试",false,()->{
            if(h.busy)return;
            if(h.phone!=null&&lost){h.shutdown();}
            pause();enter();h.render();tick();
            if(h.car&&!enabled("discovery")&&h.server==null)h.listen(null,null);
        });
        h.button(row,"网络诊断",false,this::diagnose);
        h.equalButtons(row);update();
    }
    void diagnose(){
        StringBuilder detail=new StringBuilder(status());
        try{
            List<InetAddress> addresses=LocalServer.addresses();
            if(addresses.isEmpty()||!h.car&&!wifi(h))detail.append("\n\n").append(t(h.car?NO_LAN:OFFLINE));
            for(InetAddress a:addresses)detail.append("\n").append(LocalServer.nic(a)).append("  ").append(a.getHostAddress());
        }catch(Exception e){detail.append("\n").append(t(PERMISSION));}
        if(!online())detail.append("\n\n").append(t("请确认两端已打开应用。访客网络可能隔离设备，可改用车机热点后扫码。"));
        h.alert().setTitle(t("网络诊断")).setMessage(detail).setPositiveButton(t("返回"),null).show();
    }
    void approve(RemoteServer current,String code){
        CheckBox save=new CheckBox(h);save.setText(t("记住此设备，下次自动连接"));save.setChecked(enabled("autoLink"));save.setTextColor(h.INK);
        AlertDialog.Builder dialog=h.alert().setTitle(t("允许此手机遥控？"))
            .setCancelable(false).setPositiveButton(t("允许"),(d,i)->{
                if(h.server==current&&current.pending()){current.approve(true,save.isChecked());h.qr=null;h.render();}
            }).setNegativeButton(t("拒绝"),(d,i)->{if(h.server==current){current.approve(false);
                hold();pause();
                h.getWindow().getDecorView().postDelayed(()->{if(!h.isDestroyed()&&h.server==current)stop();},3200);}});
        LinearLayout box=h.group(null,false,false);box.setPadding(h.dp(24),h.dp(10),h.dp(24),0);
        h.text(box,"请核对手机上的验证码",17,h.MUTED,true);
        h.text(box,code,32,h.ACCENT,true);
        h.text(box,"授权浏览本次录像列表、剪裁和下载成品。",16,h.INK,false);
        save.setTextSize(h.wide?18:16);save.setMinHeight(h.dp(54));
        if(!current.peer().isEmpty()){
            h.add(box,save,6);
            h.text(box,"记住后，两端会交换设备名称，方便识别和管理连接。",14,h.MUTED,false);
        }
        dialog.setView(box);
        approval=dialog.show();
        for(int id:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE}){
            Button b=approval.getButton(id);b.setTextColor(h.ACCENT);b.setTextSize(18);b.setMinWidth(h.dp(116));b.setMinHeight(h.dp(53));
        }
    }
    void settings(LinearLayout body){
        LinearLayout box=h.group(body,false,true);
        h.text(box,"智能互联",20,h.INK,true);
        LinearLayout toggles=h.group(box,h.wide,false);
        String[] names={"自动发现附近设备","自动连接可信设备","断线自动重试"};
        String[] keys={"discovery","autoLink","retryLink"};
        for(int i=0;i<keys.length;i++){
            String key=keys[i];
            CheckBox check=new CheckBox(h);check.setText(t(names[i]));check.setTextSize(h.wide?18:16);
            check.setMinHeight(h.dp(50));check.setTextColor(h.INK);check.setChecked(enabled(key));
            check.setOnCheckedChangeListener((v,on)->{
                h.getSharedPreferences("role",0).edit().putBoolean(key,on).apply();
                if(key.equals("discovery")){pause();if(on)enter();}
                if(key.equals("autoLink"))manual=!on;
            });
            h.add(toggles,check,0);
        }
        LinearLayout tools=h.group(box,true,false);
        h.button(tools,"已保存的连接",false,saved::manage);h.button(tools,"网络诊断",false,this::diagnose);h.equalButtons(tools);
    }
    void forget(String id){
        boolean disconnect;
        if(h.car&&h.server instanceof RemoteServer server){
            // Serialize revocation with automatic approval of incoming clients.
            synchronized(server){
                LinkTrust.forget(h,true,id);
                disconnect=id.equals(server.peer());
                if(disconnect)server.close();
            }
        }else{
            LinkTrust.forget(h,h.car,id);
            disconnect=!h.car&&h.phone!=null&&id.equals(h.phone.pin);
        }
        if(disconnect)stop();
        else{
            // Rebuild discovery clients so no cached Pairing can reuse the old credential.
            if(!h.car)pause();
            saved.refresh();
        }
        h.toast("已移除");
    }
}
