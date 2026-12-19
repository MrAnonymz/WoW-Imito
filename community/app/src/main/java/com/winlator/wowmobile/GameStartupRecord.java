package com.winlator.wowmobile;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** One launch/exit record, no raw output or continuous diagnostics. */
public final class GameStartupRecord {
    private static final String PREFS="imito_startup_result";
    private static final String LOW_AVAILABLE_MEMORY_RETURN = "lowAvailableMemoryReturn";
    private static final String CLASSIC_MEMORY_DEATH = "classicMemoryDeath";
    private static final String CLASSIC_MEMORY_RETRY = "classicMemoryRetry";
    private static final String CLASSIC_HOST_PID = "classicHostPid";
    private static final long HOST_EXIT_WINDOW_MS = 10000;
    private static final long MEMORY_RETRY_WINDOW_MS = 2L * 60 * 60 * 1000;
    private GameStartupRecord() {}
    public static void begin(Context context,String scope) {
        begin(context,scope,System.currentTimeMillis());
    }
    public static synchronized void begin(Context context,String scope,long started) {
        SharedPreferences record = context.getSharedPreferences(PREFS, 0);
        boolean memoryRetry = previousClassicMemoryDeath(context, record, scope, started);
        SharedPreferences.Editor next = record.edit().clear().putString("scope",scope)
                .putInt("versionCode",com.winlator.BuildConfig.VERSION_CODE).putLong("started",started);
        if (memoryRetry) next.putBoolean(CLASSIC_MEMORY_RETRY, true);
        next.commit();
    }

    /** One retry for the same client after recent exit evidence, independent of the UI notice. */
    private static boolean previousClassicMemoryDeath(Context context, SharedPreferences record, String scope, long started) {
        try {
            long previousStart = record.getLong("started", 0);
            if (previousStart <= 0 || previousStart > started || !scope.equals(record.getString("scope", ""))
                    || record.getInt("versionCode", -1) != com.winlator.BuildConfig.VERSION_CODE) return false;
            long ended = record.getLong("gameEnded", 0);
            if (record.getBoolean(CLASSIC_MEMORY_DEATH, false) && record.getInt("gameWaitStatus", -1) == 9
                    && record.getBoolean("gamePresented", false) && ended >= previousStart && ended <= started
                    && started - ended <= MEMORY_RETRY_WINDOW_MS) return true;

            int pid = record.getInt(CLASSIC_HOST_PID, 0);
            if (pid <= 0) return false;
            ActivityManager manager = context.getSystemService(ActivityManager.class);
            if (manager == null) return false;
            for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(context.getPackageName(), pid, 1)) {
                long at = exit.getTimestamp();
                if (exit.getReason() == ApplicationExitInfo.REASON_LOW_MEMORY && exit.getPid() == pid
                        && context.getPackageName().equals(exit.getProcessName()) && at >= previousStart
                        && at < started && started - at <= MEMORY_RETRY_WINDOW_MS) return true;
            }
        } catch (RuntimeException unavailable) { /* Launch remains possible without historical records. */ }
        return false;
    }

    public static void recordClassicHost(Context context, int pid) {
        if (pid <= 0) return;
        try { context.getSharedPreferences(PREFS, 0).edit().putInt(CLASSIC_HOST_PID, pid).commit(); }
        catch (RuntimeException ignored) { /* Optional evidence. */ }
    }

    public static boolean classicMemoryRetry(Context context) {
        try { return context.getSharedPreferences(PREFS, 0).getBoolean(CLASSIC_MEMORY_RETRY, false); }
        catch (RuntimeException unavailable) { return false; }
    }
    public static void ended(Context context,int status,boolean presented) {
        // Store before the activity tears down Wine and exits its process.
        try { context.getSharedPreferences(PREFS,0).edit().putInt("exitStatus",status)
                .putString("evidence",GameRuntimeEvidence.snapshot().toString())
                .putBoolean("presented",presented).putString("category",WrathRTRuntimeFailure.category())
                .putString("preparation",WrathRTRuntimeFailure.preparation())
                .putLong("ended",System.currentTimeMillis()).commit();
        } catch (RuntimeException ignored) { /* Reporting never prevents shutdown. */ }
    }
    public static JSONObject read(Context context,String scope) throws Exception {
        return read(context,scope,0);
    }
    public static JSONObject read(Context context,String scope,long generation) throws Exception {
        android.content.SharedPreferences p=context.getSharedPreferences(PREFS,0);
        long start=p.getLong("started",0),now=System.currentTimeMillis();
        JSONObject out=new JSONObject();
        if(!scope.equals(p.getString("scope","")) || start<=0 || now<start || now-start>86400000L ||
                p.getInt("versionCode",-1)!=com.winlator.BuildConfig.VERSION_CODE || (generation>0 && start!=generation))return out;
        if(p.contains("exitStatus"))out.put("exitStatus",p.getInt("exitStatus",0))
                .put("presented",p.getBoolean("presented",false))
                .put("lifetimeMs",Math.max(0,p.getLong("ended",start)-start));
        if(p.contains("gameWaitStatus")) {
            out.put("gameWaitStatus",p.getInt("gameWaitStatus",-1))
                .put("gameEndAgeMs",Math.max(0,now-p.getLong("gameEnded",now)));
            if(!p.contains("exitStatus"))out.put("presented",p.getBoolean("gamePresented",true))
                .put("lifetimeMs",Math.max(0,p.getLong("gameEnded",start)-start));
        }
        String category=p.getString("category","");
        if(category.matches("graphics_initialisation|native_loader|native_preparation|runtime_permission|guest_module_load"))out.put("category",category);
        String preparation=RuntimePreparationFailure.safe(p.getString("preparation",""));
        if(category.equals("native_preparation") && !preparation.isEmpty())out.put("preparation",preparation);
        return out;
    }

    public static void gameEnded(Context context,int status) {
        gameEnded(context,status,true);
    }
    public static void gameEnded(Context context,int status,boolean presented) {
        gameEnded(context,status,presented,false);
    }
    public static void gameEnded(Context context,int status,boolean presented,boolean beforeWorld) {
        try { context.getSharedPreferences(PREFS,0).edit().putInt("gameWaitStatus",status)
                .putBoolean("gamePresented",presented)
                .putBoolean("classicExitBeforeWorld",beforeWorld)
                .putString("evidence",GameRuntimeEvidence.snapshot().toString())
                // This path can precede Wine's persistent desktop termination.
                // Preserve the classifier before the host exits; never turn an
                // already-reaped game's unknown wait status into exit code 0.
                .putString("category",WrathRTRuntimeFailure.category())
                .putLong("gameEnded",System.currentTimeMillis()).commit();
        } catch(RuntimeException ignored) {}
    }

    /** Mark the classic activity's intentional process exit at the point of return. */
    public static synchronized void markExpectedHostExit(Context context, int pid, boolean offerLowMemoryRecovery) {
        try {
            SharedPreferences.Editor edit = context.getSharedPreferences(PREFS, 0).edit()
                    .putInt("expectedHostExitPid", pid).putLong("expectedHostExitAt", System.currentTimeMillis());
            if (offerLowMemoryRecovery) edit.putBoolean(LOW_AVAILABLE_MEMORY_RETURN, true)
                    .putBoolean(CLASSIC_MEMORY_DEATH, true);
            else edit.remove(LOW_AVAILABLE_MEMORY_RETURN).remove(CLASSIC_MEMORY_DEATH);
            edit.commit();
        } catch (RuntimeException ignored) { /* Evidence must not prevent exit. */ }
    }

    public static synchronized boolean consumeLowAvailableMemoryReturn(Context context) {
        try {
            SharedPreferences record = context.getSharedPreferences(PREFS, 0);
            if (!record.getBoolean(LOW_AVAILABLE_MEMORY_RETURN, false)
                    || !record.edit().remove(LOW_AVAILABLE_MEMORY_RETURN).commit()) return false;
            long start = record.getLong("started", 0);
            long endedAt = record.getLong("gameEnded", 0);
            long markedAt = record.getLong("expectedHostExitAt", 0);
            long now = System.currentTimeMillis();
            return record.getInt("versionCode", -1) == com.winlator.BuildConfig.VERSION_CODE
                    && record.getInt("expectedHostExitPid", 0) > 0
                    && record.getInt("gameWaitStatus", -1) == 9 && record.getBoolean("gamePresented", false)
                    && start > 0 && endedAt >= start && markedAt >= endedAt
                    && now >= markedAt && now - markedAt <= HOST_EXIT_WINDOW_MS;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public static boolean isExpectedHostExit(Context context, String scope, long started,
                                             int pid, long timestamp, int reason, int status) {
        if (reason != ApplicationExitInfo.REASON_EXIT_SELF || status != 0 || pid <= 0 || started <= 0) return false;
        try {
            SharedPreferences record = context.getSharedPreferences(PREFS, 0);
            if (record.getLong("started", 0) != started || !scope.equals(record.getString("scope", ""))
                    || record.getInt("versionCode", -1) != com.winlator.BuildConfig.VERSION_CODE
                    || record.getInt("expectedHostExitPid", -1) != pid) return false;
            long markedAt = record.getLong("expectedHostExitAt", 0);
            return markedAt >= started && timestamp >= markedAt && timestamp - markedAt <= HOST_EXIT_WINDOW_MS;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
    public static JSONObject evidence(Context context,String scope) {
        return evidence(context,scope,0);
    }
    public static JSONObject evidence(Context context,String scope,long generation) {
        try {
            android.content.SharedPreferences p=context.getSharedPreferences(PREFS,0);
            long age=System.currentTimeMillis()-p.getLong("started",0);
            if(!scope.equals(p.getString("scope",""))||age<0||age>86400000L ||
                    p.getInt("versionCode",-1)!=com.winlator.BuildConfig.VERSION_CODE ||
                    (generation>0 && p.getLong("started",0)!=generation))return null;
            if (!p.contains("evidence")) return null;
            JSONObject detail = new JSONObject(p.getString("evidence","{}"));
            if (p.getBoolean("classicExitBeforeWorld",false)) detail.put("classicExitBeforeWorld",true);
            return GameRuntimeEvidence.filter(detail);
        } catch(Exception ignored) {return null;}
    }
}
