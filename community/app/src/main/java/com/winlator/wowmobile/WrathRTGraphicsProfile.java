package com.winlator.wowmobile;

/** Capability-derived defaults. Phone names never authorize a graphics backend. */
public final class WrathRTGraphicsProfile {
    public static final WrathRTGraphicsProfile COMPATIBILITY = new WrathRTGraphicsProfile(
            "1", "none,virgl", "|glVersion=auto,disableVertexArrayBGRA=1,disableBaseVertex=1",
            "wined3d", "version=10.10,renderer=gl,csmt=3", true, "1280x720");
    public final String id, driver, driverConfig, wrapper, wrapperConfig;
    public final boolean legacyGlsl;
    public final String screenSize;

    private WrathRTGraphicsProfile(String id, String driver, String driverConfig,
                                   String wrapper, String wrapperConfig, boolean legacyGlsl, String screenSize) {
        this.id=id; this.driver=driver; this.driverConfig=driverConfig;
        this.wrapper=wrapper; this.wrapperConfig=wrapperConfig; this.legacyGlsl=legacyGlsl;
        this.screenSize=screenSize;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public static WrathRTGraphicsProfile selectCapabilities(String[] abis, String renderer, long ramBytes, int api, int flags, boolean fallback) {
        return selectCapabilities(abis, renderer, ramBytes, api, flags, fallback ? 2 : 0);
    }

    public static WrathRTGraphicsProfile selectCapabilities(String[] abis, String renderer, long ramBytes, int api, int flags, int fallbackLevel) {
        if (abis == null || abis.length == 0 || !"arm64-v8a".equals(abis[0])) return COMPATIBILITY;
        String gpu = normalize(renderer);
        // GPU names set the performance budget, never Vulkan eligibility.
        boolean compact = (ramBytes > 0 && ramBytes < 5500L * 1024 * 1024) ||
                gpu.matches(".*mali[- ]g(31|51|52|57|68)([^0-9].*|$)") ||
                gpu.matches(".*powervr.*\\bge8[0-9]{3}([^0-9].*|$)");
        boolean veryLow = ramBytes > 0 && ramBytes < 3500L * 1024 * 1024;
        WrathRTGraphicsProfile gl = new WrathRTGraphicsProfile("auto-gles-" +
                (veryLow ? "small" : compact ? "compact" : "standard") + "-5",
                COMPATIBILITY.driver, COMPATIBILITY.driverConfig, "wined3d",
                "version=10.10,renderer=gl,csmt=3,MultisampleTextures=0,SampleCount=0,VideoMemorySize=" + (veryLow ? 256 : compact ? 512 : 1024),
                true, veryLow ? "800x450" : compact ? "960x540" : "1280x720");
        if (fallbackLevel >= 2) return gl;
        // No vendor allowlist: unknown GPUs and PowerVR qualify by the same
        // device/queue/features probe. A failed attempt advances the fallback.
        // Includes older Mali: native BC is optional because the renderer decodes
        // missing BC formats, including mip chains. API version alone is not enough.
        boolean vulkan = WrathRTVulkanDriver.usableVortek(api, flags);
        if (!vulkan) return gl;
        String version = fallbackLevel == 0 && api >= ((1 << 22) | (3 << 12)) && (flags & 8) != 0 ? "2.4.1" : "1.10.3";
        return new WrathRTGraphicsProfile("auto-vulkan-" + version + (veryLow ? "-small" : compact ? "-compact" : "") + "-4",
                "vortek,gladio", "", "dxvk", "version=" + version + ",framerate=0",
                false, veryLow ? "800x450" : compact ? "960x540" : "1280x720");
    }

    /** Never advertise newer Vulkan commands than the measured loader/device. */
    public WrathRTGraphicsProfile withDriverIdentity(String identity) {
        return new WrathRTGraphicsProfile(id+"-"+identity,driver,driverConfig,wrapper,wrapperConfig,legacyGlsl,screenSize);
    }

    public static int boundedVulkanVersion(int requested, int measured) {
        return measured > 0 ? Math.min(requested, measured) : (1 << 22);
    }

    public boolean matches(String driver, String driverConfig, String wrapper, String wrapperConfig) {
        return this.driver.equals(driver) && this.driverConfig.equals(driverConfig) &&
                this.wrapper.equals(wrapper) && this.wrapperConfig.equals(wrapperConfig);
    }
}
