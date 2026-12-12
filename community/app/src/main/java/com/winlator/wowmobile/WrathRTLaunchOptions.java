package com.winlator.wowmobile;

import java.util.Locale;

/** Per-launch options; never rewrites the player's container or registry. */
public final class WrathRTLaunchOptions {
    private static final String MENU_BUILDER = "winemenubuilder";
    private WrathRTLaunchOptions() {}

    /**
     * Desktop shortcut/file-association integration is unused by this Android
     * game. Keep every existing override, including an explicit user choice
     * for this module, and add the default only when no such choice exists.
     */
    public static String disableUnusedMenuBuilder(String existing) {
        if (existing == null || existing.trim().isEmpty()) return MENU_BUILDER + ".exe=d";
        if (hasExplicitMenuBuilderOverride(existing)) return existing;
        return existing + (existing.trim().endsWith(";") ? "" : ";") + MENU_BUILDER + ".exe=d";
    }

    public static boolean hasExplicitMenuBuilderOverride(String existing) {
        if (existing == null || existing.trim().isEmpty()) return false;
        for (String clause : existing.split(";")) {
            int equals = clause.indexOf('=');
            if (equals < 0) continue;
            for (String value : clause.substring(0, equals).split(",")) {
                String module = value.trim().toLowerCase(Locale.ROOT).replace('\\', '/');
                module = module.substring(module.lastIndexOf('/') + 1);
                if (module.startsWith("*")) module = module.substring(1);
                if (module.endsWith(".exe")) module = module.substring(0, module.length() - 4);
                if (MENU_BUILDER.equals(module)) return true;
            }
        }
        return false;
    }
}
