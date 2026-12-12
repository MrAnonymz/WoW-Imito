package com.winlator.wowmobile;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hardware settings cross-checked against GameNative 7b5faaab9ff6.
 * Only settings supported by our pinned runtimes belong here. This does not
 * select a driver, bypass a capability probe, change CPU ordering, or apply a
 * community profile for a different game. See compat-research/gamenative-review.txt.
 */
public final class ImitoHardwareCompatibility {
    private static final Pattern ADRENO = Pattern.compile(
            "\\badreno\\s*(?:\\(tm\\)\\s*)?(\\d{3}|a12)\\b", Pattern.CASE_INSENSITIVE);
    private ImitoHardwareCompatibility() { }

    public static String adrenoModel(String renderer) {
        Matcher match = ADRENO.matcher(renderer == null ? "" : renderer);
        return match.find() ? match.group(1).toLowerCase(Locale.ROOT) : "";
    }

    public static boolean bundledTurnip(String path) {
        if (path == null) return false;
        String name = new java.io.File(path).getName();
        return name.equals("libimito_turnip_6xx7xx.so") || name.equals("libimito_turnip_gen8.so");
    }

    /** Turnip-specific options must not reach Qualcomm's system ICD or PanVK.
     * Existing unrelated flags survive. The 7c3 family needs GMEM even if a
     * previous configuration requested sysmem. Samsung 740 only gains the UBWC
     * hint when no explicit FD_DEV_FEATURES setting exists (upstream behavior).
     */
    public static Map<String, String> turnipEnvironment(String renderer, String manufacturer,
            boolean turnip, String currentTuDebug, String currentDeviceFeatures) {
        Map<String, String> values = new LinkedHashMap<>();
        if (!turnip) return values;
        String model = adrenoModel(renderer);
        if (model.equals("710") || model.equals("720") || model.equals("732")) {
            java.util.LinkedHashSet<String> flags = new java.util.LinkedHashSet<>();
            for (String flag : (currentTuDebug == null ? "" : currentTuDebug).split(",")) {
                flag = flag.trim();
                if (!flag.isEmpty() && !flag.equals("sysmem")) flags.add(flag);
            }
            flags.add("gmem");
            values.put("TU_DEBUG", String.join(",", flags));
        }
        if (model.equals("740") && "samsung".equalsIgnoreCase(manufacturer)
                && currentDeviceFeatures == null)
            values.put("FD_DEV_FEATURES", "enable_tp_ubwc_flag_hint=1");
        return values;
    }

    /** GameNative excludes Qualcomm from wrapper compute BC emulation.
     * Samsung's exclusion there is wrapper-gamenative-specific; our different
     * wrapper retains its measured Xclipse path. PanVK's exact decoder wins.
     */
    public static boolean disableWrapperBcnCompute(int measuredVendor) {
        return measuredVendor == 0x5143;
    }

    /** Keep the native Mali-driver workaround out of VirGL's guest Mesa.
     * virpipe maps shared buffers in Box64; the hardware driver runs in the
     * separate Android renderer. Forcing those guest buffers above 4 GiB makes
     * Wine's 32-bit OpenGL thunks allocate and copy a second buffer on each map.
     * No ARM features or CPU-core indices are inferred from the GPU name.
     */
    public static boolean disableBox64LowMappings(String renderer, String galliumDriver) {
        if ("virpipe".equals(galliumDriver)) return false;
        String name = renderer == null ? "" : renderer.toLowerCase(Locale.ROOT);
        return Pattern.compile("\\b(?:mali|immortalis)[- ]g\\d").matcher(name).find();
    }
}

