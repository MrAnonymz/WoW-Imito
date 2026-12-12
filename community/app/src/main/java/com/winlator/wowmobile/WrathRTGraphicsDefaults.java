package com.winlator.wowmobile;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Wrath's Low effects preset plus inexpensive display settings. No account/UI/audio keys. */
public final class WrathRTGraphicsDefaults {
    private static final Pattern SET = Pattern.compile("^\\s*SET\\s+([a-zA-Z][a-zA-Z0-9_]*)\\s+.*$", Pattern.CASE_INSENSITIVE);
    private WrathRTGraphicsDefaults() {}
    /** Match the client's last SET, including whitespace and case variants. */
    public static String value(String original, String key) {
        if (key == null || !key.matches("[a-zA-Z][a-zA-Z0-9_]*"))
            throw new IllegalArgumentException("Invalid setting");
        Matcher match = Pattern.compile("(?im)^\\s*SET\\s+" + Pattern.quote(key) +
                "\\s+\"([^\"\\r\\n]*)\"\\s*$").matcher(original);
        String result = null;
        while (match.find()) result = match.group(1);
        return result;
    }
    /** The values at the moment Defaults was requested, not at the next Play.
     * Excludes engine-managed caps/window flags and all account information. */
    public static Map<String,String> resetExpectation(Map<String,String> values) {
        Map<String,String> result=new LinkedHashMap<>();
        for(String key:new String[]{"gxResolution","farclip","groundEffectDensity","groundEffectDist",
                "extShadowQuality","shadowLevel","textureFilteringMode","particleDensity","baseMip",
                "worldBaseMip","terrainMipLevel","environmentDetail","weatherDensity","componentTextureLevel",
                "specular","ffxGlow","ffxDeath","projectedTextures"}) {
            String value=values.get(key);
            if(value!=null && value.matches("[0-9]{1,5}(?:\\.[0-9]{1,9}|x[0-9]{3,5})?"))result.put(key,value);
        }
        return result;
    }
    public static String resetExpectationLua(Map<String,String> values) {
        StringBuilder lua=new StringBuilder("{");
        for(Map.Entry<String,String> entry:resetExpectation(values).entrySet())
            lua.append(entry.getKey()).append("=\"").append(entry.getValue()).append("\",");
        return lua.append('}').toString();
    }
    public static Map<String, String> lowSpecSettings() {
        Map<String, String> values = settings("640x360");
        values.put("groundEffectDist", "0");
        values.put("SkyCloudLOD", "0");
        values.put("maxFPSBk", "15");
        return values;
    }

    /** Apply after Wrath's native Low preset, which otherwise restores grass distance to 70. */
    public static String lowSpecLuaOverrides() {
        return "{ groundEffectDist = \"0\", SkyCloudLOD = \"0\", ViolenceLevel = \"0\", " +
                "nameplateAllowOverlap = \"1\", CombatDamage = \"0\", CombatHealing = \"0\", enableCombatText = \"0\" }";
    }
    public static Map<String, String> settings(String resolution) {
        if (resolution == null || !resolution.matches("[0-9]{3,4}x[0-9]{3,4}"))
            throw new IllegalArgumentException("Invalid resolution");
        Map<String, String> values = new LinkedHashMap<>();
        String[][] pairs = {
            {"hwDetect", "0"}, {"gxApi", "d3d9"}, {"gxWindow", "1"}, {"gxMaximize", "0"},
            {"gxResolution", resolution}, {"gxRefresh", "60"}, {"gxMultisampleQuality", "0"},
            {"gxMultisample", "1"}, {"gxVSync", "0"}, {"gxTripleBuffer", "0"}, {"gxFixLag", "0"},
            {"videoOptionsVersion", "3"}, {"farclip", "177"}, {"groundEffectDensity", "16"},
            {"groundEffectDist", "70"}, {"extShadowQuality", "0"}, {"shadowLevel", "0"},
            {"textureFilteringMode", "0"}, {"particleDensity", "0.1"}, {"baseMip", "1"},
            {"worldBaseMip", "1"}, {"terrainMipLevel", "1"}, {"environmentDetail", "0.5"},
            {"weatherDensity", "0"}, {"componentTextureLevel", "8"}, {"specular", "0"},
            {"ffxGlow", "0"}, {"ffxDeath", "0"}, {"projectedTextures", "0"}
        };
        for (String[] pair : pairs) values.put(pair[0], pair[1]);
        return values;
    }

    /** Replace all spellings/duplicates of managed keys, preserving every unrelated line. */
    public static String rewrite(String original, Map<String, String> settings) {
        Map<String, String> pending = new LinkedHashMap<>();
        Map<String, Boolean> replaced = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : settings.entrySet()) {
            String key = entry.getKey(), value = entry.getValue();
            if (!key.matches("[a-zA-Z][a-zA-Z0-9_]*") || value == null ||
                    value.contains("\n") || value.contains("\r") || value.contains("\""))
                throw new IllegalArgumentException("Invalid setting");
            pending.put(key.toLowerCase(Locale.ROOT), "SET " + key + " \"" + value + "\"");
        }
        StringBuilder result = new StringBuilder();
        for (String line : original.split("\\r?\\n", -1)) {
            Matcher match = SET.matcher(line);
            String key = match.matches() ? match.group(1).toLowerCase(Locale.ROOT) : null;
            if (pending.containsKey(key)) {
                if (replaced.put(key, true) == null) result.append(pending.get(key)).append('\n');
            } else result.append(line).append('\n');
        }
        for (Map.Entry<String, String> entry : pending.entrySet())
            if (!replaced.containsKey(entry.getKey())) result.append(entry.getValue()).append('\n');
        // Do not grow an extra blank line on each preparation.
        while (result.length() > 1 && result.charAt(result.length() - 2) == '\n') result.setLength(result.length() - 1);
        return result.toString();
    }
}
