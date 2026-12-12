package com.winlator.wowmobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Explicit, non-exported PackageInstaller result endpoint. */
public final class AppUpdateInstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent) {
        AppUpdateInstaller.receive(context,intent);
    }
}
