package com.kawav.probe;

import android.content.*;
import android.content.pm.PackageInstaller;
import java.lang.ref.WeakReference;

/** Explicit, non-exported target of the PackageInstaller callback. */
public final class InstallResult extends BroadcastReceiver {
    static WeakReference<UpdateFlow> owner=new WeakReference<>(null);
    @Override public void onReceive(Context context,Intent intent){
        int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        int id=intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1);
        Events.record(context,"系统安装结果 "+status);
        UpdateFlow flow=owner.get();
        if(flow!=null)flow.result(id,status,intent.getParcelableExtra(Intent.EXTRA_INTENT));
    }
}
