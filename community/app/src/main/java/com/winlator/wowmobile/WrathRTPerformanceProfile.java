package com.winlator.wowmobile;

/** Coordinated first-run settings and bounded cache sizes; never overwrites player graphics settings. */
public final class WrathRTPerformanceProfile {
    public static boolean hasSevereStartupMemoryPressure(boolean lowMemory, long availableBytes, long thresholdBytes) {
        return lowMemory || (availableBytes > 0 && availableBytes <= Math.max(thresholdBytes, 256L << 20));
    }

    public static long memoryBudgetBytes(long physicalRam, boolean lowRamDevice) {
        if (physicalRam <= 0) return 3L << 30;
        return lowRamDevice ? Math.min(physicalRam, 3L << 30) : physicalRam;
    }
    public final int cacheMb, videoMemoryMb, terrainDistance, particles, groundDistance;
    public final String resolution;
    public final boolean compact;
    public int compilerThreads(int requested) {
        return Math.max(1, Math.min(requested, compact ? 2 : 4));
    }
    /** First-use and explicit Defaults only. Bound the pixel budget on compact
     * devices, including wide phones; Vanilla needs at least 480 lines. */
    public String defaultResolution(WrathRTDisplayPolicy display, int minimumHeight) {
        if (compact && minimumHeight <= 450 && display.accepts("800x450")) return "800x450";
        if (compact && minimumHeight == 480 && display.accepts("800x480")) return "800x480";
        int height = Integer.parseInt(resolution.substring(resolution.indexOf('x') + 1));
        return display.fittedResolution(Math.max(minimumHeight, height));
    }
    public String initialResolution(String selected, WrathRTDisplayPolicy display, int minimumHeight) {
        if (display.accepts(selected) &&
                Integer.parseInt(selected.substring(selected.indexOf('x') + 1)) >= minimumHeight)
            return selected;
        return defaultResolution(display, minimumHeight);
    }
    /** Shared by the confirmation UI and the actual Low-spec config writer. */
    public static String lowSpecResolution(WrathRTDisplayPolicy display, int minimumHeight) {
        if (minimumHeight == 480 && display.accepts("800x480")) return "800x480";
        return display.fittedResolution(minimumHeight);
    }
    public WrathRTPerformanceProfile(long ramBytes, WrathRTGraphicsProfile graphics) {
        compact = graphics.screenSize.equals("800x450") || graphics.screenSize.equals("960x540") ||
                (ramBytes > 0 && ramBytes < 5500L*1024*1024);
        boolean veryLow = ramBytes > 0 && ramBytes < 3500L*1024*1024;
        resolution = veryLow ? "800x450" : compact ? "960x540" : graphics.screenSize;
        cacheMb = veryLow ? 64 : compact ? 128 : 256;
        videoMemoryMb = veryLow ? 256 : compact ? 512 : 1024;
        terrainDistance = 177;
        particles = veryLow ? 4 : compact ? 6 : 10;
        groundDistance = compact ? 20 : 40;
    }
}
