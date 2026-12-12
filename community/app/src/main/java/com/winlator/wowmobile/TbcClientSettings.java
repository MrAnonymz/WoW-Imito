package com.winlator.wowmobile;

import java.util.LinkedHashMap;
import java.util.Map;

/** 2.4.3 settings from its own OptionsFrame; never applies Wrath-only CVars. */
public final class TbcClientSettings {
    private TbcClientSettings() {}
    public static Map<String,String> defaults(String resolution) {
        Map<String,String> result=new LinkedHashMap<>();
        String[][] values={{"gxApi","d3d"},{"gxWindow","1"},{"gxMaximize","0"},
                {"gxResolution",resolution},{"gxVSync","0"},{"gxMultisample","1"},
                {"gxTripleBuffer","0"},{"gxFixLag","0"},{"maxFPS","0"},{"maxFPSBk","15"},
                {"farclip","177"},{"shadowLevel","1"},{"shadowLOD","0"},{"baseMip","1"},
                {"specular","0"},{"ffxGlow","0"},{"ffxDeath","0"},{"lod","1"},{"smallCull","0.07"},
                {"groundEffectDensity","16"},{"groundEffectDist","70"},{"spellEffectLevel","0"},
                {"weatherDensity","0"},{"textureFilteringMode","0"},
                {"useUiScale","1"},{"uiScale","1"},{"cameraSmoothStyle","0"}};
        for(String[] value:values)result.put(value[0],value[1]);
        allowSystemScheduling(result,Runtime.getRuntime().availableProcessors());
        return result;
    }
    public static String reconcile(String original,String locale,WrathRTDisplayPolicy display) {
        return reconcile(original,locale,display,Runtime.getRuntime().availableProcessors());
    }
    static String reconcile(String original,String locale,WrathRTDisplayPolicy display,int processors) {
        // Reuse the shared resolution bounds, but TBC's renderer name is d3d.
        String common=PublicClientSettings.reconcile(original,locale,display);
        Map<String,String> version=new LinkedHashMap<>();version.put("gxApi","d3d");
        allowSystemScheduling(version,processors);
        return WrathRTGraphicsDefaults.rewrite(common,version);
    }
    private static void allowSystemScheduling(Map<String,String> values,int processors) {
        // 2.4.3 normally pins the process (including DXVK workers) to CPUs 0/1.
        // On big.LITTLE phones these can be the slowest cores. Native startup
        // skips SetProcessAffinityMask for 0, but restores 3 if coresDetected
        // differs from GetSystemInfo. Both values must describe this runtime;
        // never carry a desktop's core count/mask or choose phone-specific IDs.
        values.put("processAffinityMask","0");
        values.put("coresDetected",Integer.toString(Math.max(1,processors)));
    }
}
