package com.winlator.wowmobile;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** A self-update session. Only the foreground launcher may commit a verified APK. */
final class AppUpdateInstaller {
    static final String NONE="", PREPARING="preparing", READY="prepared", COMMITTED="committed",
            CONFIRMATION="confirmation", CANCEL_REQUESTED="cancel_requested", CANCELLED="cancelled",
            SUCCESS="success", FAILED="failed";
    private static final Object lock=new Object();
    static final class Ticket {
        final int id; final String nonce;
        Ticket(int id,String nonce){this.id=id;this.nonce=nonce;}
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("app-updates",Context.MODE_PRIVATE);}
    private static PackageInstaller installer(Context c){return c.getPackageManager().getPackageInstaller();}
    static String state(Context c){return prefs(c).getString("session_state",NONE);}
    static boolean tracked(Context c){return prefs(c).contains("session_id") || !NONE.equals(state(c));}
    private static boolean submitted(String state){return COMMITTED.equals(state) || CONFIRMATION.equals(state) || CANCEL_REQUESTED.equals(state);}
    private static long installedVersion(Context c)throws Exception {
        return c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();
    }

    /** A missing callback is not a timeout failure. Reconcile only an absent session,
     * checking the installed package as well. Keep the identity on query failure. */
    static String reconcile(Context c) {
        synchronized(lock) {
            SharedPreferences p=prefs(c);String previous=state(c);
            if(!submitted(previous))return previous;
            int id=p.getInt("session_id",-1);long base=p.getLong("session_base_version",-1);
            if(id<0 || base<0)return previous;
            try {
                if(installer(c).getSessionInfo(id)!=null)return previous;
                long version=installedVersion(c);
                if(version>base) {
                    p.edit().putString("session_state",SUCCESS).commit();
                } else if(version==base) {
                    p.edit().putString("session_state",CANCEL_REQUESTED.equals(previous)?CANCELLED:FAILED)
                            .putInt("session_failure",CANCEL_REQUESTED.equals(previous)?
                                    PackageInstaller.STATUS_FAILURE_ABORTED:PackageInstaller.STATUS_FAILURE).commit();
                }
            }catch(Exception ignored) { /* Unknown state must keep PLAY and resubmission blocked. */ }
            return state(c);
        }
    }
    static boolean completedForVersion(Context c,long loadedVersion) {
        long base=prefs(c).getLong("session_base_version",-1);
        return SUCCESS.equals(state(c)) && base>=0 && loadedVersion>base;
    }
    static int failure(Context c){return prefs(c).getInt("session_failure",PackageInstaller.STATUS_FAILURE);}
    private static String action(Context c){return c.getPackageName()+".APP_UPDATE_INSTALL_STATUS";}
    private static Uri uri(Context c,String nonce){return Uri.parse("imito-update://"+c.getPackageName()+"/"+nonce);}
    private static boolean current(SharedPreferences p,Ticket t){return p.getInt("session_id",-1)==t.id && t.nonce.equals(p.getString("session_nonce",""));}

    /** Worker thread; hash the bytes actually written, including the final APK of a delta update. */
    static Ticket prepare(Context c,File apk,long expectedBytes,String expectedHash,BooleanSupplier cancelled)throws Exception {
        PackageInstaller pi=installer(c);
        long baseVersion=installedVersion(c);
        PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        params.setAppLabel("WoW Imito");
        params.setSize(expectedBytes);
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        Ticket ticket=new Ticket(pi.createSession(params),UUID.randomUUID().toString());
        SharedPreferences p=prefs(c);
        try {
            synchronized(lock) {
                if(cancelled.getAsBoolean() || tracked(c))throw new IOException("Update interrupted.");
                if(!p.edit().putInt("session_id",ticket.id).putString("session_nonce",ticket.nonce)
                        .putLong("session_base_version",baseVersion)
                        .putString("session_state",PREPARING).remove("session_failure").commit())
                    throw new IOException("Could not save install session.");
            }
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            long written=0;
            try(PackageInstaller.Session session=pi.openSession(ticket.id);
                InputStream input=new FileInputStream(apk);
                OutputStream output=session.openWrite("base.apk",0,expectedBytes)) {
                byte[] buffer=new byte[256*1024];int n;
                while((n=input.read(buffer))!=-1) {
                    if(cancelled.getAsBoolean() || !current(p,ticket))throw new IOException("Update interrupted.");
                    written+=n;if(written>expectedBytes)throw new IOException("Update size changed.");
                    output.write(buffer,0,n);hash.update(buffer,0,n);
                }
                StringBuilder digest=new StringBuilder();
                for(byte b:hash.digest())digest.append(String.format(Locale.ROOT,"%02x",b&255));
                if(written!=expectedBytes || !expectedHash.equals(digest.toString()))throw new IOException("Update checksum changed.");
                session.fsync(output);
            }
            synchronized(lock) {
                if(cancelled.getAsBoolean() || !current(p,ticket))throw new IOException("Update interrupted.");
                if(!p.edit().putString("session_state",READY).commit())throw new IOException("Could not save install session.");
            }
            return ticket;
        } catch(Exception error) {
            cancel(c,ticket);
            throw error;
        }
    }

    /** Called on the main thread after checking launcher visibility again. */
    static void commit(Context c,Ticket ticket)throws Exception {
        synchronized(lock) {
            SharedPreferences p=prefs(c);
            if(!current(p,ticket) || !READY.equals(state(c)))throw new IOException("Install session changed.");
            Intent callback=new Intent(c,AppUpdateInstallReceiver.class).setAction(action(c)).setData(uri(c,ticket.nonce));
            PendingIntent result=PendingIntent.getBroadcast(c,ticket.id,callback,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
            if(!p.edit().putString("session_state",COMMITTED).putBoolean("install_started",true)
                    .putLong("session_committed_at",System.currentTimeMillis()).commit())
                throw new IOException("Could not save install session.");
            try(PackageInstaller.Session session=installer(c).openSession(ticket.id)) {
                session.commit(result.getIntentSender());
            }
        }
    }

    static void receive(Context c,Intent intent) {
        if(intent==null || !action(c).equals(intent.getAction()))return;
        synchronized(lock) {
            SharedPreferences p=prefs(c);String nonce=p.getString("session_nonce","");
            if(nonce.isEmpty() || !uri(c,nonce).equals(intent.getData()) ||
                    intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-2)!=p.getInt("session_id",-1))return;
            String previous=p.getString("session_state",NONE);
            if(!submitted(previous))return;
            int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
            String next=status==PackageInstaller.STATUS_SUCCESS?SUCCESS:
                    status==PackageInstaller.STATUS_PENDING_USER_ACTION?
                            (CANCEL_REQUESTED.equals(previous)?CANCEL_REQUESTED:CONFIRMATION):
                    status==PackageInstaller.STATUS_FAILURE_ABORTED && CANCEL_REQUESTED.equals(previous)?CANCELLED:FAILED;
            // Do not launch an Activity from a background receiver. If Android requires
            // confirmation, the foreground controller hands the verified APK to its installer.
            p.edit().putString("session_state",next).putInt("session_failure",status).commit();
            if(SUCCESS.equals(next))AppUpdateRelaunch.reopen(c);
            else if(FAILED.equals(next) || CANCELLED.equals(next))AppUpdateRelaunch.cancel(c);
        }
    }

    static void recoverUncommitted(Context c) {
        String state=state(c);
        if(PREPARING.equals(state) || READY.equals(state))cancel(c);
    }
    /** Explicit cancellation keeps the committed identity until Android settles it. */
    static void requestCancellation(Context c) {
        AppUpdateRelaunch.cancel(c);
        synchronized(lock) {
            SharedPreferences p=prefs(c);String previous=state(c);
            if(!submitted(previous))return;
            int id=p.getInt("session_id",-1);
            if(id<0 || p.getString("session_nonce","").isEmpty())return;
            if(!p.edit().putString("session_state",CANCEL_REQUESTED).commit())return;
            try {
                PackageInstaller pi=installer(c);PackageInstaller.SessionInfo info=pi.getSessionInfo(id);
                if(info!=null && c.getPackageName().equals(info.getInstallerPackageName()))pi.abandonSession(id);
            }catch(RuntimeException ignored) { /* Keep tracking; the player can retry or close the launcher. */ }
        }
    }

    /** Clear only uncommitted work or a confirmed terminal result. */
    static boolean cancel(Context c) {
        SharedPreferences p=prefs(c);
        return cancel(c,new Ticket(p.getInt("session_id",-1),p.getString("session_nonce","")));
    }
    static boolean cancel(Context c,Ticket ticket) {
        synchronized(lock) {
            SharedPreferences p=prefs(c);
            if(p.getInt("session_id",-1)==ticket.id && !current(p,ticket))return false;
            if(current(p,ticket) && submitted(state(c)))return false;
            if(current(p,ticket))p.edit().remove("session_id").remove("session_nonce").remove("session_state")
                    .remove("session_failure").remove("session_committed_at").remove("session_base_version").commit();
            if(ticket.id<0)return true;
            try {
                PackageInstaller pi=installer(c);PackageInstaller.SessionInfo info=pi.getSessionInfo(ticket.id);
                if(info!=null && c.getPackageName().equals(info.getInstallerPackageName()) && !info.isCommitted())pi.abandonSession(ticket.id);
            }catch(RuntimeException ignored) { /* The system may already have finished this session. */ }
            return true;
        }
    }
}
