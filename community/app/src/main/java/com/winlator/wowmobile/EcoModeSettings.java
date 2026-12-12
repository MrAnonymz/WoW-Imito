package com.winlator.wowmobile;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.preference.PreferenceManager;

/** The Eco choice is independent of both the enable switch and each client's normal FPS. */
public final class EcoModeSettings {
    public static final String PREF_FPS = "imito_eco_fps";
    public static final String PREF_ENABLED = "wrathrt_eco_mode";
    private static final String FOREVER_ENABLED = "imito_forever_eco_enabled";
    private static final String FOREVER_FPS = "imito_forever_eco_fps";
    private EcoModeSettings() {}

    public static int selected(Context context) {
        return context==null ? FramePacingPolicy.ECO_FPS :
                selected(PreferenceManager.getDefaultSharedPreferences(context));
    }

    public static int selected(SharedPreferences preferences) {
        return selected(preferences,false);
    }

    /** Forever starts at Eco40. A saved OFF remains OFF across selection and
     * app restarts; neither choice changes the legacy clients' preferences. */
    public static boolean enabled(SharedPreferences preferences,boolean forever) {
        try { return preferences.getBoolean(forever?FOREVER_ENABLED:PREF_ENABLED,forever); }
        catch(ClassCastException invalid) { return forever; }
    }

    public static void setEnabled(SharedPreferences preferences,boolean forever,boolean enabled) {
        preferences.edit().putBoolean(forever?FOREVER_ENABLED:PREF_ENABLED,enabled).apply();
    }

    public static int selected(SharedPreferences preferences,boolean forever) {
        try {
            return FramePacingPolicy.ecoLimit(preferences.getInt(forever?FOREVER_FPS:PREF_FPS,FramePacingPolicy.ECO_FPS));
        } catch(ClassCastException invalid) {
            return FramePacingPolicy.ECO_FPS;
        }
    }

    public static void select(SharedPreferences preferences,int fps) {
        select(preferences,fps,false);
    }

    public static void select(SharedPreferences preferences,int fps,boolean forever) {
        preferences.edit().putInt(forever?FOREVER_FPS:PREF_FPS,FramePacingPolicy.ecoLimit(fps)).apply();
    }
}
