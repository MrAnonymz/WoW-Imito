package com.winlator.wowmobile;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only compatibility invariants are repaired on later launches, not player preferences. */
public final class PublicClientSettings {
    private static final Pattern SET = Pattern.compile(
            "(?im)^\\s*SET\\s+gxResolution\\s+\"([^\"\\r\\n]*)\"\\s*$");
    private PublicClientSettings() {}

    /** Config.wtf follows the last SET, including case variants. */
    public static String selectedResolution(String original) {
        String selected = null;
        Matcher matches = SET.matcher(original);
        while (matches.find()) selected = matches.group(1);
        return selected;
    }

    public static String reconcile(String original, String locale, WrathRTDisplayPolicy display) {
        return reconcile(original, locale, display, false);
    }

    public static String reconcile(String original, String locale, WrathRTDisplayPolicy display, boolean rebuffed) {
        String selected = selectedResolution(original);
        return reconcile(original, locale, rebuffed, display.accepts(selected) ? selected : display.defaultsResolution());
    }

    static boolean isPortraitResolution(String selected) {
        if (selected == null || !selected.matches("[0-9]{3,4}x[0-9]{3,4}")) return false;
        int separator = selected.indexOf('x');
        return Integer.parseInt(selected.substring(0, separator)) < Integer.parseInt(selected.substring(separator + 1));
    }

    static String supportedWrathResolution(String selected, WrathRTDisplayPolicy display, String dualMainResolution) {
        if (!display.accepts(selected)) return null;
        int separator = selected.indexOf('x');
        int width = Integer.parseInt(selected.substring(0, separator));
        int height = Integer.parseInt(selected.substring(separator + 1));
        // Wine can start from the landscape companion canvas while the game keeps its portrait viewport.
        return width >= height || (width + "x" + height).equals(dualMainResolution) ? selected : null;
    }

    public static String reconcileWrath(String original, String locale, WrathRTDisplayPolicy display, boolean rebuffed,
                                        String dualMainResolution) {
        String supported = supportedWrathResolution(selectedResolution(original), display, dualMainResolution);
        return reconcile(original, locale, rebuffed, supported != null ? supported : display.defaultsResolution());
    }

    private static String reconcile(String original, String locale, boolean rebuffed, String resolution) {
        if (locale == null || !locale.matches("[a-z]{2}[A-Z]{2}"))
            throw new IllegalArgumentException("Missing client locale");
        Map<String, String> required = new LinkedHashMap<>();
        // Both DXVK and the OpenGL fallback consume the client's D3D9 renderer.
        required.put("gxApi", "d3d9");
        // Rebuffed has its own desktop DXVK loader/config writer. Keep the
        // game's D3D9 path so Android selects DXVK or WineD3D for this device.
        // This does not disable the Vulkan renderer supplied by our runtime.
        if (rebuffed) required.put("gxVulkan", "0");
        required.put("hwDetect", "0");
        required.put("gxWindow", "1");
        required.put("gxMaximize", "0");
        required.put("locale", locale);
        required.put("gxResolution", resolution);
        return WrathRTGraphicsDefaults.rewrite(original, required);
    }
}
