package com.winlator.wowmobile;
import org.json.JSONObject;
import java.util.*;
/** Pure allowlist shared by uploads and local exports. */
public final class GameReportDiagnosticsFilter {
    private GameReportDiagnosticsFilter() {}
    public static final String[] CVARS={"gxResolution","gxWindow","gxApi","maxFPS","maxFPSBk","uiScale",
        "farclip","nearclip","shadowLevel","shadowQuality","particleDensity","groundEffectDensity",
        "groundEffectDist","environmentDetail","textureFilteringMode","terrainMipLevel","baseMip",
        "gxMultisample","gxVSync","gxMaxFrameLatency","gxTextureCacheSize","MSDFMode"};
    public static final String[] ADDONS={"WoWImito","ImitoLegacy","ImitoTouchUI","ConsolePort","ConsolePortBar",
        "NotPlater","NotPlater-3.3.5","OmniCC","Bagnon","Titan","Immersion","LoseControl","XPerl","SexyMap","DBM-Core","MBB","MoveAnything"};
    public static JSONObject filter(JSONObject raw) throws Exception {
        JSONObject clean=new JSONObject();
        for(Iterator<String> it=raw.keys();it.hasNext();) {
            String k=it.next(),v=raw.optString(k,"");
            boolean ok=false;
            if(k.matches("apkVersionCode|ramMiB|availableRamMiB|freeStorageMiB|pageBytes|cpuCount|performanceCores|vkApi|vkDriver|vkVendor|vkDevice|vkFlags|selectedVkApi|selectedVkDriver|selectedVkFlags|alternativeVkApi|alternativeVkDriver|alternativeVkFlags|compilerThreads|cacheMiB|videoMemoryMiB|controllerCount|controllerVendor|controllerProduct|controllerSources|batteryPercent|batteryTenthsC|thermalStatus|fpsLimit"))
                ok=v.matches("[0-9]{1,12}");
            else if(k.equals("graphicsFallbackLevel"))ok=v.matches("[0-4]");
            else if(k.equals("systemProbeState"))ok=v.matches("not_started|running|partial|complete|no_result|process_died|start_failed|timed_out");
            else if(k.equals("alternativeProbeState"))ok=v.matches("not_requested|pending|running|partial|complete|passed|rejected|no_result|ineligible|prerequisites_failed|library_unavailable|java_error|native_link_error|process_died|start_failed|timed_out|recovery_exhausted|system_usable");
            else if(k.matches("(system|alternative)ProbeStartFailure"))ok=v.matches("security_denied|illegal_state|illegal_argument|unsupported|runtime_exception");
            else if(k.matches("(system|alternative)ProbeBindFailure"))ok=v.matches("returned_false|security_denied|illegal_state|illegal_argument|unsupported|runtime_exception");
            else if(k.equals("alternativeCandidate"))ok=v.matches("panvk-26\\.3\\.1-795ca7ff-(1|dma-2)|turnip-gen8-v38|turnip-6xx7xx-r1");
            else if(k.matches("lowRam|eco|customDriver|charging|controllerEnabled"))ok=v.matches("true|false");
            else if(k.equals("runtime"))ok=v.matches("box64|fex");
            else if(k.equals("context"))ok=v.matches("launch|current-not-crash-time");
            else if(k.equals("captureStatus"))ok=v.matches("complete|partial");
            else if(k.equals("abi"))ok=v.matches("arm64-v8a|armeabi-v7a|x86_64|x86|unknown");
            else if(k.equals("soc"))ok=v.matches("[A-Za-z0-9 ._()+,-]{1,80}");
            else if(k.equals("executableSha256"))ok=v.matches("[a-f0-9]{64}");
            else if(k.matches("runtimeBundleSha256|selectedDriverSha256"))ok=v.matches("[a-f0-9]{64}");
            else if(k.matches("runtimeVersion|wineVersion"))ok=v.matches("[A-Za-z0-9._-]{1,64}");
            else if(k.equals("osBuild"))ok=v.matches("[A-Za-z0-9._-]{1,160}");
            else if(k.equals("securityPatch"))ok=v.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}");
            else if(k.matches("module\\.(Extensions\\.dll|rebuffed\\.dll|EpochConnection\\.dll|d3d9\\.dll|MMgr64\\.exe)"))ok=v.matches("[a-f0-9]{64}|absent|unavailable");
            else if(k.startsWith("cvar.")&&Arrays.asList(CVARS).contains(k.substring(5))) {
                if(k.equals("cvar.gxResolution"))ok=v.matches("[0-9]{3,5}x[0-9]{3,5}");
                else if(k.equals("cvar.gxApi"))ok=v.matches("d3d9|d3d11|opengl");
                else ok=v.matches("[0-9]{1,9}(?:\\.[0-9]{1,6})?");
            } else if(k.startsWith("addon.")&&!k.equals("addon.ImitoLegacy")&&(Arrays.asList(ADDONS).contains(k.substring(6))||k.equals("addon.WrathRTTouch")))ok=v.matches("enabled|disabled|mixed|default|absent");
            // Keep the deployed schemas 2-4 wire identifier stable when the
            // installed core addon is renamed. Its value describes WoWImito.
            // The service rejects unknown keys; never break report delivery
            // merely because an on-device addon folder has a new name.
            if(ok&&!(k.equals("addon.WrathRTTouch")&&raw.has("addon.WoWImito")))
                clean.put(k.equals("addon.WoWImito") ? "addon.WrathRTTouch" : k,v);
        }
        return clean;
    }
}
