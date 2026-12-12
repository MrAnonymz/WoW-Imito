package com.winlator.wowmobile;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInfo;
import java.io.IOException;
import org.json.JSONObject;

/** One return to the launcher after a self-update requested inside the app. */
public final class AppUpdateRelaunch extends BroadcastReceiver {
    private static final String PREFS="app-update-return", CHANNEL="app_update_ready";
    private static final int NOTIFICATION=7304;
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}

    static void arm(Context c,long target)throws IOException {
        try {
            long base=c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();
            if(target>0 && target<=base)throw new IOException("Update version did not increase.");
            if(!prefs(c).edit().clear().putLong("base",base).putLong("target",target)
                    .putLong("requested",System.currentTimeMillis()).commit())
                throw new IOException("Could not save update return.");
        }catch(android.content.pm.PackageManager.NameNotFoundException missing){throw new IOException(missing);}
    }

    static void cancel(Context c){prefs(c).edit().clear().putBoolean("cancelled",true).commit();}

    /** Normal/manual launch also dismisses an OEM-blocked return notification. */
    public static void foreground(Context c) {
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(manager!=null)manager.cancel(NOTIFICATION);
        SharedPreferences p=prefs(c);
        try {
            if(c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode()>p.getLong("base",Long.MAX_VALUE))cancel(c);
        }catch(Exception ignored){}
    }

    @Override public void onReceive(Context c,Intent intent) {
        if(intent==null || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))return;
        reopen(c);
    }

    static synchronized void reopen(Context c) {
        try {
            PackageInfo installed=c.getPackageManager().getPackageInfo(c.getPackageName(),0);
            long version=installed.getLongVersionCode();
            SharedPreferences p=prefs(c);
            if(p.getBoolean("cancelled",false))return;
            if(p.getLong("handled",-1)==version)return;
            boolean requested;
            if(p.contains("base")) {
                long age=System.currentTimeMillis()-p.getLong("requested",0),target=p.getLong("target",0);
                requested=age>=0 && age<6*60*60*1000L && version>p.getLong("base",Long.MAX_VALUE)
                        && (target==0 || target==version);
            } else {
                // 1.5.11 already records the accepted release and installation.
                // Allow that first update to return too; never an unrelated APK.
                SharedPreferences old=c.getSharedPreferences("app-updates",Context.MODE_PRIVATE);
                JSONObject release=new JSONObject(old.getString("pending","{}"));
                long target=release.optLong("versionCode",0);
                requested=old.getBoolean("install_started",false)
                        && c.getPackageName().equals(release.optString("package"))
                        && installed.versionName.equals(release.optString("version"))
                        && (target==0 || target==version);
            }
            if(!requested)return;
            // Claim before launching: duplicate package/status broadcasts must
            // not reopen the launcher repeatedly or interrupt a game session.
            if(!p.edit().clear().putLong("handled",version).commit())return;
            Intent launch=c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
            if(launch==null)return;
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            NotificationManager manager=c.getSystemService(NotificationManager.class);
            if(manager!=null) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                        ImitoLanguage.label(c,"App update"),NotificationManager.IMPORTANCE_LOW));
                PendingIntent open=PendingIntent.getActivity(c,NOTIFICATION,launch,
                        PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                Notification note=new Notification.Builder(c,CHANNEL)
                        .setSmallIcon(android.R.drawable.stat_sys_download_done)
                        .setContentTitle("WoW Imito "+installed.versionName)
                        .setContentText(ImitoLanguage.label(c,"Update installed. Tap to open WoW Imito."))
                        .setContentIntent(open).setAutoCancel(true).build();
                try{manager.notify(NOTIFICATION,note);}catch(SecurityException notificationsDisabled){}
            }
            // Recent user-started installs can return to their launcher task.
            // Android/OEM background-start restrictions may decline this; the
            // notification remains as a normal one-tap fallback, no new grants.
            try{c.startActivity(launch);}catch(RuntimeException backgroundStartDenied){}
        }catch(Exception unavailable){ /* Preserve the installed app; no retry loop. */ }
    }
}
