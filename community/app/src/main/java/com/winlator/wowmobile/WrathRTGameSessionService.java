package com.winlator.wowmobile;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import com.winlator.R;
import com.winlator.XServerDisplayActivity;

/** Gives Android an explicit, user-visible lifetime for the live online session. */
public final class WrathRTGameSessionService extends Service {
    private static final String CHANNEL = "wrathrt_game_session";
    private static final int NOTIFICATION = 7320;

    @Override public void onCreate() {
        super.onCreate();
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Active game",
                NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        Intent intent = new Intent(this, WowMobileActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, NOTIFICATION, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_wrathrt_session)
                .setContentTitle("WoW Imito")
                .setContentText("Game is running. Tap to return.")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .setShowWhen(false).setCategory(Notification.CATEGORY_SERVICE).build();
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(NOTIFICATION, notification);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!XServerDisplayActivity.hasActiveWrathRTSession()) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
        // A killed/closed game must not restart invisibly, log in or leave a stale service.
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if(com.winlator.wowmobile.dualdisplay.DualDisplayController.isPanelTask(this,rootIntent))return;
        XServerDisplayActivity.closeRemovedWrathRTTask();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
