package com.winlator.wowmobile;

import java.io.File;
import org.json.JSONObject;

/** Pinned optional driver for the measured MT6993 Forever profile. */
public final class ForeverPanvkR10 {
    public static final String PREFERENCE = "forever_panvk_r10";
    public static final String BASELINE_LABEL = "Default graphics driver";
    public static final String LABEL = "PanVK r10";
    public static final String EXPERIMENTAL_LABEL = "PanVK r10 (experimental)";
    public static final String FALLBACK_MESSAGE = "PanVK r10 was unavailable. Starting with the default graphics driver.";
    public static final String REVISION = "panvk-27.0.0-devel-r10";
    public static final String FILE = "libimito_panvk_r10.so";
    public static final String SHA256 = "80acd461bdf07f5fb99af5c7f516e272103340b6775c22dcd347a6d418c7ac0d";
    public static final int API = 4211051;
    public static final long VERSION = 109457507;
    private static final long VENDOR = 5045;
    private static final long DEVICE = 3900702736L;
    private static final long SYSTEM_DRIVER = 226496512;
    private static final int SYSTEM_API = 4206897;
    static final WrathRTVulkanDriver DRIVER = new WrathRTVulkanDriver(REVISION, FILE, SHA256);

    private ForeverPanvkR10() { }

    public static boolean experimental(String manufacturer, String model) {
        return !("Samsung".equalsIgnoreCase(manufacturer) && "SM-X846B".equalsIgnoreCase(model));
    }

    public static boolean hardware(JSONObject measured, String soc) {
        return "MT6993".equalsIgnoreCase(soc)
                && soc.equalsIgnoreCase(measured.optString("socModel"))
                && measured.optLong("vkVendor") == VENDOR && measured.optLong("vkDevice") == DEVICE
                && measured.optLong("vkDriver") == SYSTEM_DRIVER && measured.optInt("vkApi") == SYSTEM_API;
    }

    static boolean canProbe(boolean optedIn, boolean systemComplete, JSONObject measured, String soc) {
        return optedIn && systemComplete && hardware(measured, soc);
    }

    static boolean suggestForOppo(JSONObject measured, String soc, String manufacturer, String model, boolean chosen) {
        return !chosen && "OPPO".equalsIgnoreCase(manufacturer) && "CPH2791".equalsIgnoreCase(model)
                && "complete".equals(measured.optString("systemProbeState")) && hardware(measured, soc);
    }

    public static boolean probePassed(long[] measured) {
        return measured != null && measured.length == 5 && measured[0] == API && measured[1] == VERSION
                && measured[2] == VENDOR && measured[3] == DEVICE
                && WrathRTVulkanDriver.usableModern(API, (int) measured[4]);
    }

    public static long[] probeResult(JSONObject measured) {
        org.json.JSONArray result = measured.optJSONArray("foreverPanvkR10");
        if (result == null || result.length() != 5) return null;
        long[] vk = new long[5];
        for (int i = 0; i < vk.length; i++) vk[i] = result.optLong(i, -1);
        return probePassed(vk) ? vk : null;
    }

    public static File verifiedLibrary(String nativeDirectory) {
        return DRIVER.verifiedFile(nativeDirectory);
    }
}
