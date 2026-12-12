package com.winlator.wowmobile.official;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;
import com.winlator.R;
import com.winlator.wowmobile.ImitoLanguage;

/** User-started official game session; belongs to the same Imito package. */
public final class ForeverSessionService extends Service {
    private static final String CHANNEL = "imito_forever_session";
    private static final int NOTIFICATION = 7322;
    @Override public void onCreate() {
        super.onCreate();
        NotificationChannel channel = new NotificationChannel(CHANNEL, "WoW Forever", NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null); channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        PendingIntent open = PendingIntent.getActivity(this, NOTIFICATION,
                new Intent(this, ForeverActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(ForeverActivity.EXTRA_LANGUAGE, ImitoLanguage.selected(this)),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_wrathrt_session)
                .setContentTitle("WoW Imito").setContentText(ImitoLanguage.text(this,
                        "Battle.net / WoW Forever is running. Tap to return."))
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(NOTIFICATION, notification);
    }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (!ForeverActivity.isActive()) stopSelf();
        return START_NOT_STICKY;
    }
    @Override public void onTaskRemoved(Intent intent) {
        if(com.winlator.wowmobile.dualdisplay.DualDisplayController.isPanelTask(this,intent))return;
        ForeverActivity.closeRemovedTask();stopSelf();
    }
    @Override public void onDestroy() { stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
