package com.winlator.wowmobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class DownloadPauseReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) { GameDownloadService.pause(context); }
}
