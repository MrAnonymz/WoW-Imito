package com.winlator.wowmobile;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Original 1.12.1: flat language archives and its own supported graphics CVars. */
public final class VanillaClientSettings {
    private VanillaClientSettings() {}
    /** The launch prepares this exact mode in Wine's enumeration before 1.12
     * starts. Without that step an arbitrary fitted size becomes 800x600. */
    public static String defaultResolution(WrathRTDisplayPolicy display) {
        return compatibleResolution(display.defaultsResolution());
    }
    /** Original 1.12 rejects modes below 480 lines while reading Config.wtf.
     * The generic mobile defaults (800x450 / 640x360) therefore silently became
     * 800x600 on every boot. Keep this limit out of TBC/Wrath settings and retain
     * player-selected native modes, rather than patching a server's executable.
     */
    public static String compatibleResolution(String resolution) {
        if (resolution != null && resolution.matches("[0-9]{3,4}x[0-9]{3,4}")) {
            int height=Integer.parseInt(resolution.substring(resolution.indexOf('x')+1));
            if (height>=480) return resolution;
        }
        return "800x600";
    }
    public static Map<String,String> defaults(String resolution) {
        return defaults(resolution, false);
    }
    public static Map<String,String> defaults(String resolution, boolean lowGroundClutter) {
        Map<String,String> result=new LinkedHashMap<>();
        String[][] values={{"gxApi","d3d"},{"gxWindow","1"},{"gxMaximize","0"},
                {"gxResolution",compatibleResolution(resolution)},{"gxVSync","0"},{"gxMultisample","1"},
                {"gxTripleBuffer","0"},{"gxFixLag","0"},{"farclip","177"},
                {"shadowLevel","1"},{"shadowLOD","1"},{"baseMip","1"},
                {"specular","0"},{"ffxGlow","0"},{"ffxDeath","0"},{"lod","1"},{"smallCull","0.07"},
                // These are actual 1.12 OptionsFrame checkboxes. Do not inherit
                // vendor/client defaults for optional visual effects. Vertex
                // animation remains on the client's hardware path; disabling
                // it is not a lower-detail setting and can increase CPU work.
                {"trilinear","0"},{"pixelShaders","0"},{"ffx","0"},
                {"M2UsePixelShaders","0"},{"useWeatherShaders","0"},
                // Original 1.12 OptionsFrame's Spell Detail slider is 0..2.
                // Only first-use/Defaults sets this; reconcile retains player choices.
                {"spellEffectLevel","0"},{"weatherDensity","0"},{"anisotropic","1"},
                {"useUiScale","1"},{"uiScale","1"},{"cameraSmoothStyle","0"}};
        for(String[] value:values)result.put(value[0],value[1]);
        if (lowGroundClutter) result.put("frillDensity", "0");
        return result;
    }
    public static String reconcile(String original,WrathRTDisplayPolicy display) {
        Map<String,String> required=new LinkedHashMap<>();
        required.put("gxApi","d3d");required.put("gxWindow","1");
        required.put("gxMaximize","0");required.put("hwDetect","0");
        Matcher matcher=Pattern.compile("(?im)^\\s*SET\\s+gxResolution\\s+\"([^\"\\r\\n]*)\"\\s*$").matcher(original);
        String selected=null;while(matcher.find())selected=matcher.group(1);
        // A launch is not a request to change render load or aspect ratio.
        // Register this exact valid mode in Wine, including fixed-width modes.
        String resolution=defaultResolution(display);
        if(display.accepts(selected)) {
            int height=Integer.parseInt(selected.substring(selected.indexOf('x')+1));
            resolution=height>=480 ? selected : display.fittedResolution(480);
        }
        required.put("gxResolution",compatibleResolution(resolution));
        // Retain the client's language and every player-selected quality option.
        return WrathRTGraphicsDefaults.rewrite(original,required);
    }
}
