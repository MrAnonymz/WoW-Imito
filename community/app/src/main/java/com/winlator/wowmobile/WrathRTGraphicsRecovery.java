package com.winlator.wowmobile;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;

/** Bounded Vulkan-modern -> Vulkan-legacy -> GLES recovery per driver fingerprint. */
public final class WrathRTGraphicsRecovery {
    private static long preparedPresentationRetry = -1;
    /** Called only after the updater confirms a complete official revision.
     * Record before retrying: a failing retry must stay downgraded on the next
     * PLAY, rather than looping through the same failed Vulkan configuration.
     * Merely discovering an imported client does not discard a known fallback. */
    public static synchronized boolean clientVersion(Context context,String clientKey,String revision,boolean managedUpdate) {
        if(BenchmarkSupport.enabled() || revision==null || revision.isEmpty())return false;
        SharedPreferences store=prefs(context);
        String key="client_revision_"+WrathRTHardware.fingerprint(context)+"_"+clientKey;
        String previous=store.getString(key,"");
        if(revision.equals(previous))return false;
        if(!store.edit().putString(key,revision).commit())return false;
        if (!managedUpdate && previous.isEmpty()) return false;
        boolean classicRetry = WrathRTHardware.retryClassicStartupVulkan(context, clientKey);
        return WrathRTHardware.retrySupportedVulkan(context) || classicRetry;
    }
    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("wrathrt_graphics_startup", Context.MODE_PRIVATE);
    }
    /** Persist the next import probe on the renderer thread. The driver can
     * take down the process before the activity handles the first lost fence. */
    public static synchronized void presentWaitLost(Context context, long generation, boolean linearPresentation) {
        if (BenchmarkSupport.enabled() || generation != GameRuntimeEvidence.generation()
                || preparedPresentationRetry == generation || !GameRuntimeEvidence.lostRgbaPresentWait()) return;
        SharedPreferences state = prefs(context);
        if (state.getLong("began", 0) == 0 || state.getBoolean("explicitDriver", false)
                || state.getBoolean("fex", false)
                || !WrathRTHardware.fingerprint(context).equals(state.getString("hardware", ""))) return;
        boolean saved = linearPresentation ? WrathRTHardware.rejectFailedLinearPanvk(context)
                : WrathRTHardware.retryPanvkPresentation(context);
        if (saved) preparedPresentationRetry = generation;
    }
    public static void inspectPreviousCrash(Context context) {
        if (BenchmarkSupport.enabled()) return;
        SharedPreferences state = prefs(context);
        long began = state.getLong("began", 0);
        if (began == 0 || !WrathRTHardware.fingerprint(context).equals(state.getString("hardware", ""))) return;
        for (ApplicationExitInfo exit : context.getSystemService(ActivityManager.class)
                .getHistoricalProcessExitReasons(context.getPackageName(), 0, 8)) {
            if (!context.getPackageName().equals(exit.getProcessName()) || exit.getTimestamp() < began) continue;
            int reason = exit.getReason();
            // After presentation, a generic APK native crash is not enough
            // evidence to blame Vulkan. Explicit device loss is handled live.
            if (reason == ApplicationExitInfo.REASON_CRASH_NATIVE && !state.getBoolean("presented",false))
                queueFallback(context);
            break;
        }
        finished(context);
    }
    public static void begin(Context context) {
        begin(context,false);
    }
    public static void begin(Context context,boolean explicitDriver) {
        begin(context, explicitDriver, "");
    }
    public static synchronized void begin(Context context,boolean explicitDriver,String client) {
        WrathRTRuntimeFailure.reset();
        if (BenchmarkSupport.enabled()) return;
        prefs(context).edit().remove("retryHardware").remove("retryClient")
                .putString("client", client == null ? "" : client).putLong("began", System.currentTimeMillis())
                .putBoolean("presented",false)
                .putBoolean("fex", false).putBoolean("explicitDriver",explicitDriver)
                .putString("hardware", WrathRTHardware.fingerprint(context)).commit();
    }
    public static void nativeRuntime(Context context) {
        if (!BenchmarkSupport.enabled()) prefs(context).edit().putBoolean("fex", true).commit();
    }
    /** The first frame closes the loader UI, not the renderer's lifetime.
     * Device loss on frame two must still consume this launch's recovery. */
    public static void presented(Context context) {
        if (!BenchmarkSupport.enabled()) prefs(context).edit().putBoolean("presented",true).commit();
    }
    public static synchronized void finished(Context context) { if (!BenchmarkSupport.enabled()) prefs(context).edit().remove("began").commit(); }
    public static synchronized boolean failed(Context context) {
        if (BenchmarkSupport.enabled()) return false;
        if (prefs(context).getLong("began", 0) == 0) return false;
        finished(context);
        return queueFallback(context);
    }

    /** A loader/prefix failure may invalidate FEX without invalidating Vulkan.
     * Unrelated authentication, network, disk or normal-exit messages never
     * request a different graphics driver. This method consumes the attempt. */
    public static synchronized boolean failedStartup(Context context) {
        if (BenchmarkSupport.enabled()) return false;
        SharedPreferences state = prefs(context);
        if (state.getLong("began", 0) == 0) return false;
        boolean retry = WrathRTRuntimeFailure.canRetry(state.getBoolean("fex", false));
        finished(context);
        return retry && queueFallback(context);
    }

    /** A player selected the compatibility retry while the original client was still open. */
    public static synchronized boolean retryStartupWithCompatibility(Context context, long sourceGeneration,
                                                                       long gameWindowId) {
        if (BenchmarkSupport.enabled() || !GameRuntimeEvidence.classicReadyWithoutPresent(sourceGeneration, gameWindowId))
            return false;
        SharedPreferences state = prefs(context);
        String hardware = state.getString("hardware", "");
        if (state.getLong("began", 0) == 0 || state.getBoolean("presented", false)
                || state.getBoolean("fex", false) || state.getBoolean("explicitDriver", false)
                || !WrathRTHardware.fingerprint(context).equals(hardware)) return false;
        String client = state.getString("client", "");
        if (!WrathRTHardware.useClassicStartupCompatibility(context, client)) return false;
        if (state.edit().remove("began").putString("retryHardware", hardware)
                .putString("retryClient", client).commit()) return true;
        WrathRTHardware.resetClassicStartupCompatibility(context, new java.io.File(client));
        return false;
    }

    private static boolean queueFallback(Context context) {
        SharedPreferences state = prefs(context);
        // An explicit per-client import is never silently replaced during a
        // failed launch, nor does its failure penalize the automatic driver.
        if(state.getBoolean("explicitDriver",false))return false;
        String client = state.getString("client", "");
        // A failing native path returns to the established runtime first. Do
        // not penalize a system driver that still works with classic Vortek.
        if (state.getBoolean("fex", false)) {
            if (!WrathRTHardware.disableFailedFex(context)) return false;
        } else if (GameRuntimeEvidence.classicReadyWithoutPresentExit()
                || WrathRTHardware.hasClassicStartupFallback(context, client)) {
            if (!WrathRTHardware.useClassicStartupFallback(context, client)) return false;
        } else if (preparedPresentationRetry != GameRuntimeEvidence.generation()
                && !WrathRTHardware.retryPanvkPresentation(context) && !WrathRTHardware.useFallback(context)) return false;
        return state.edit().putString("retryHardware", WrathRTHardware.fingerprint(context))
                .putString("retryClient", client).commit();
    }

    /** Consume once, after the launcher has focus and a fresh hardware result. */
    public static boolean retryPending(Context context) {
        return !BenchmarkSupport.enabled() && prefs(context).contains("retryHardware");
    }
    public static boolean takeRetry(Context context) {
        return takeRetry(context, "", true);
    }
    public static synchronized boolean takeRetry(Context context, String selectedClient, boolean ready) {
        if (!ready || BenchmarkSupport.enabled()) return false;
        SharedPreferences state = prefs(context);
        String hardware = state.getString("retryHardware", "");
        if (hardware.isEmpty()) return false;
        String failedClient = state.getString("retryClient", "");
        if (!state.edit().remove("retryHardware").remove("retryClient").commit()) return false;
        return failedClient.equals(selectedClient) && hardware.equals(WrathRTHardware.fingerprint(context));
    }
}
