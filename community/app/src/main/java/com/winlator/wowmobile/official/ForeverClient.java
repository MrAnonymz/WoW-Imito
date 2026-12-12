package com.winlator.wowmobile.official;

import android.content.Context;
import androidx.preference.PreferenceManager;
import com.winlator.BuildConfig;
import com.winlator.core.NativeRuntime;

/** An official product selection, deliberately separate from a legacy client directory. */
public final class ForeverClient {
    public static final String ID = "official:wowf";
    public static final String PREFERENCE = "imito_official_forever_selected";
    private ForeverClient() {}
    public static boolean available() { return BuildConfig.IMITO_FOREVER; }
    public static boolean selected(Context context) {
        return available() && PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREFERENCE, false);
    }

    /** null means supported. Never starts preparation or creates runtime files. */
    public static String unavailableReason(Context context) {
        if (!supportedPageSize()) return ForeverRequirements.PAGE_MESSAGE;
        return ForeverRequirements.message(memory(context));
    }

    public static String unavailableSummary(Context context) {
        if (!supportedPageSize()) return ForeverRequirements.PAGE_SUMMARY;
        return memory(context) == ForeverRequirements.Memory.SUPPORTED ? null : "Requires at least 8 GB of physical RAM";
    }

    private static boolean supportedPageSize() {
        try { return ForeverRequirements.supportsPageSize(NativeRuntime.pageSize()); }
        catch (IllegalStateException unavailable) { return false; }
    }

    private static ForeverRequirements.Memory memory(Context context) {
        android.app.ActivityManager manager = context.getSystemService(android.app.ActivityManager.class);
        if (manager == null) return ForeverRequirements.Memory.UNKNOWN;
        android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
        try { manager.getMemoryInfo(memory); }
        catch (RuntimeException unavailable) { return ForeverRequirements.Memory.UNKNOWN; }
        long advertised = android.os.Build.VERSION.SDK_INT >= 34 ? memory.advertisedMem : 0;
        return ForeverRequirements.memory(memory.totalMem, advertised);
    }
}
