package com.kawav.probe;

import android.content.Context;
import android.net.*;
import java.net.*;
import java.io.IOException;
import java.util.*;
import javax.net.ssl.SSLException;

/** Local Wi-Fi does not have to be the default or have internet access. */
final class ConnectionMonitor {
    static final String OFFLINE="未连接 Wi-Fi，请加入车机热点或使用手车互联";
    static final String NO_LAN="未找到可用地址，请打开车机热点或连接 Wi-Fi";
    static final String TIMEOUT="车机未响应，请检查两端能否互访，或改用车机热点";
    static final String LOST="连接中断，正在重试。请保持车机应用开启并检查 Wi-Fi";
    static final String CHECK="未发现车机，请打开车机「连接」页，或改用扫码";
    static final String STALE="地址或配对码已变化，请重新搜索或扫码";
    static final String VERSION="互联协议不兼容，请更新两端应用";
    static final String PERMISSION="请在系统设置中允许局域网访问";
    static final String WAIT="未收到手机响应，请打开手机应用并检查 Wi-Fi";
    static final String PAUSED="自动重试已关闭，请重新连接";
    static final String MANUAL="车机需要重新确认，请点选车机配对";
    static final String WAIT_WEB="尚未收到网页请求，请用手机浏览器扫码或切换地址";
    static final String FOUND="网络已连通，等待手机发起配对";
    static boolean wifi(Context c) {
        try {
            ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
            for(Network n:cm.getAllNetworks()){
                NetworkCapabilities caps=cm.getNetworkCapabilities(n);
                if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return true;
            }
        }catch(RuntimeException ignored){}
        return false;
    }
    static void route(Context c,InetAddress dest,Socket socket) throws IOException {
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities caps=cm.getNetworkCapabilities(n);
            if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))continue;
            LinkProperties props=cm.getLinkProperties(n);
            if(props==null)continue;
            for(RouteInfo r:props.getRoutes()){
                if(!r.isDefaultRoute()&&r.matches(dest)&&(r.getGateway()==null||r.getGateway().isAnyLocalAddress())){n.bindSocket(socket);return;}
            }
        }
    }
    static String reason(Context c,Exception e){
        if(e instanceof SecurityException)return PERMISSION;
        if(!wifi(c))return OFFLINE;
        if(e instanceof SSLException||e instanceof ConnectException||"未授权".equals(e.getMessage()))return STALE;
        return TIMEOUT;
    }
    static boolean recent(long timestamp,long limit){
        return timestamp>0&&android.os.SystemClock.elapsedRealtime()-timestamp<limit;
    }
}
