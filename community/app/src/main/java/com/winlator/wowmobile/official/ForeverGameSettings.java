package com.winlator.wowmobile.official;

import com.winlator.wowmobile.WrathRTDisplayPolicy;
import java.util.regex.Pattern;

/** Ordinary game settings only; never edits executables or Battle.net account data. */
public final class ForeverGameSettings {
    private static final Pattern API = Pattern.compile("(?i)^[ \\t]*SET[ \\t]+gxApi[ \\t]+.*$");
    private ForeverGameSettings() {}

    /** Native Graphics.lua dropdown/slider indices, before allocating the renderer.
     * Called once for the requested lowest defaults; later player edits win. */
    public static String lowestDefaults(String existing, boolean apply) {
        if (!apply) return existing;
        String result = existing;
        for (String prefix : new String[]{"graphics", "raidGraphics"}) {
            for (String suffix : new String[]{"Quality", "ShadowQuality", "LiquidDetail",
                    "PBRLiquidDetail", "ParticleDensity", "SSAO", "DepthEffects", "ComputeEffects",
                    "OutlineMode", "TextureResolution", "SpellDensity", "ProjectedTextures",
                    "LightMode", "ViewDistance", "EnvironmentDetail", "GroundClutter"})
                result = set(result, prefix + suffix, "0");
        }
        for (String name : new String[]{"textureFilteringMode", "ffxAntiAliasingMode", "MSAAQuality",
                "shadowrt", "ResampleQuality", "vsync", "useHighResTextures", "vrsValar", "bloomUserMult",
                "physicsLevel", "shadowMode"})
            result = set(result, name, "0");
        // Blizzard's Triple Buffering checkbox maps off=2, on=3.
        return set(result, "gxMaxFrameLatency", "2");
    }

    public static String configure(String existing, WrathRTDisplayPolicy display) {
        return configure(existing, display, false);
    }

    public static String configure(String existing, WrathRTDisplayPolicy display,
                                   boolean memoryConstrained) {
        String result = configure(existing);
        // The renderer fits the client surface. An ordinary window allows HD
        // and native-sized rendering independently of the Wine desktop size.
        String selected = setting(result, "gxWindowedResolution");
        if (!display.accepts(selected))
            selected = memoryConstrained ? display.fittedResolution(600) : display.defaultsResolution();
        // Seed a new configuration before the first game load. Subsequent
        // launches keep the player's scene scale, independently of HD output.
        if (setting(result, "RenderScale") == null) result = set(result, "RenderScale", "0.85");
        result = set(result, "gxWindow", "1");
        result = set(result, "gxMaximize", "0");
        return set(result, "gxWindowedResolution", selected);
    }

    static String setting(String text, String name) {
        java.util.regex.Matcher match = Pattern.compile("(?im)^[ \\t]*SET[ \\t]+" + name +
                "[ \\t]+\"([^\"\\r\\n]*)\"[ \\t]*$").matcher(
                        text.startsWith("\ufeff") ? text.substring(1) : text);
        String value = null;
        while (match.find()) value = match.group(1);
        return value;
    }

    static String set(String text, String name, String value) {
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        String bom = text.startsWith("\ufeff") ? "\ufeff" : "";
        String body = text.substring(bom.length()).replaceAll("(?im)^[ \\t]*SET[ \\t]+" + name +
                "[ \\t]+[^\\r\\n]*(?:\\r?\\n|$)", "");
        if (value == null) return bom + body;
        return bom + body + (body.isEmpty() || body.endsWith("\n") ? "" : newline) +
                "SET " + name + " \"" + value + "\"" + newline;
    }

    public static String configure(String existing) {
        String newline = existing.contains("\r\n") ? "\r\n" : "\n";
        String bom = existing.startsWith("\ufeff") ? "\ufeff" : "";
        String body = existing.substring(bom.length());
        StringBuilder result = new StringBuilder(bom);
        boolean found = false;
        String[] lines = body.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (API.matcher(line).matches()) {
                if (!found) { result.append("SET gxApi \"D3D11\"").append(newline); found = true; }
            } else if (i < lines.length - 1) result.append(line).append(newline);
            else result.append(line);
        }
        if (!found) {
            if (result.length() > bom.length() && result.charAt(result.length() - 1) != '\n') result.append(newline);
            result.append("SET gxApi \"D3D11\"").append(newline);
        }
        return result.toString();
    }
}
