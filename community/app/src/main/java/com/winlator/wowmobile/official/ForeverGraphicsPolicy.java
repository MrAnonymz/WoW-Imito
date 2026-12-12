package com.winlator.wowmobile.official;

import java.util.regex.Pattern;

/** Narrow compatibility candidate; match measured GPU identity, never phone branding. */
public final class ForeverGraphicsPolicy {
    private static final Pattern ADRENO_829 = Pattern.compile("\\badreno\\s*(?:\\(tm\\)\\s*)?829\\b", Pattern.CASE_INSENSITIVE);
    private ForeverGraphicsPolicy() { }

    public static boolean textureOnlyLayer(String renderer) {
        return renderer != null && ADRENO_829.matcher(renderer).find();
    }

    public static boolean powerVrNeedsTextureLayer(int vendor, int flags) {
        // Use the probed system driver: graphics/compute queue, DXVK features
        // and no native BC textures. Unknown results do not enable emulation.
        return vendor == 0x1010 && (flags & 15) == 11;
    }

    // #482. On this system driver Wine's initial desktop stalls while probing
    // Vulkan. The setup process only needs X11. Keep the game ICD unchanged.
    static boolean isolateWineBoot(boolean systemDriver, int sdk, long pageBytes,
                                   int vendor, int device, int driver, int api, int flags) {
        return systemDriver && sdk == 37 && pageBytes == 4096 && vendor == 0x1010
                && device == 0x70061042 && driver == 6908880 && api == 0x404000 && flags == 27;
    }

    public static boolean textureOnlyLayer(String renderer, boolean systemDriver, int vendor, int device, int driver, int flags) {
        return textureOnlyLayer(renderer) || systemDriver &&
                (powerVrNeedsTextureLayer(vendor, flags) || nativeAdrenoTextureCopies(vendor, device, driver, flags));
    }

    public static boolean measuredXclipse(int vendor, int device, int driver) {
        return vendor == 0x144d && device == 0x04600200 && driver == 0x06402027;
    }

    public static boolean exactPanvkTextures(long vendor, long device, long systemDriver, long selectedDriver) {
        // The low-memory BC path fails raw/copy checks on these CSF revisions.
        // Exact decoding also avoids losing alpha in fixed-rate shadows.
        if (vendor != 0x13b5 || selectedDriver != 109060195) return false;
        // Poco X6 Pro: the same v11 low-memory decoder failed six BC cases.
        return (device == 0xb8a31030L && systemDriver == 0x0b001000)
                || (device == 0xc8700000L && systemDriver == 0x0b001000)
                || (device == 0xc8700010L && systemDriver == 0x0c401000)
                || (device == 0xd8300010L && systemDriver == 0x0c401000)
                || (device == 0xe8800010L && systemDriver == 0x0d801000);
    }

    /** Matching G1 + system GLES + selected PanVK pair reproduced black/stale
     * X11 frames. Synchronize the producer and retire its EGL import on release. */
    public static boolean refreshPanvkPresent(long vendor, long device, long systemDriver, long selectedDriver) {
        return vendor == 0x13b5 && device == 0xe8800010L
                && systemDriver == 0x0d801000 && selectedDriver == 109060195;
    }

    public static boolean tracePanvkPresent(long vendor, long device, long systemDriver, long selectedDriver) {
        // #266/#285 share the same reported G925 tuple. Only diagnostics are enabled on this path.
        return refreshPanvkPresent(vendor, device, systemDriver, selectedDriver)
                || (vendor == 0x13b5 && device == 0xd8300010L && systemDriver == 0x0c401000 && selectedDriver == 109060195);
    }

    static boolean traceSystemPresent(long vendor, long device, long driver) {
        // #498 had valid audio and a black frame but no Present observations.
        return vendor == 0x5143L && device == 0x43050a01L && driver == 0x802a4001L;
    }

    /** The wrapper can publish a FIFO Present before rendering
     * finishes. Wait for its producer fence before sending pixels to Android. */
    public static boolean synchronizeWrappedPresent(long vendor, long device, long systemDriver, long selectedDriver) {
        return refreshPanvkPresent(vendor, device, systemDriver, selectedDriver)
                // #317/#354: black/flickering login with audio still running on
                // this exact G720/PanVK pair. The packaged wrapper's FIFO path
                // can send Present before its rendering fence has completed
                // (reproduced with the same wrapper on G1 and Xclipse). Apply
                // producer ordering here too, without G1's EGL-import workaround.
                // On-device resolution on the reporting Xiaomi remains unverified.
                || (vendor == 0x13b5 && device == 0xc8700010L &&
                    systemDriver == 0x0c401000 && selectedDriver == 109060195)
                || (selectedDriver == 0 && measuredXclipse((int)vendor, (int)device, (int)systemDriver));
    }

    public static boolean nativeAdrenoTextureCopies(int vendor, int device, int driver, int flags) {
        // Raw Android driver on Edge 70 Max. Bit 4 is textureCompressionBC.
        return vendor == 0x5143 && device == 0x44030a00 && driver == 0x8034a02b && (flags & 4) != 0;
    }

    public static double ecoSceneScale(int fps, boolean measuredXclipse) {
        return measuredXclipse && fps == 60 ? .50 : .65;
    }

    /** Session-only limiter; disabling Eco leaves the player's game settings intact. */
    public static String ecoConfig(boolean enabled, int fps) {
        return ecoConfig(enabled, fps, false);
    }

    public static String ecoConfig(boolean enabled, int fps, boolean nativeLimitPrepared) {
        if (!enabled) return "";
        int limit = com.winlator.wowmobile.FramePacingPolicy.ecoLimit(fps);
        // The engine owns the selected limit. Keep DXVK as a nearby safety
        // ceiling instead of having both limiters contend for the same deadline.
        // With identical 40 FPS limits DXVK's busy-wait tail consumes CPU even
        // when the game can sleep. Retain the exact ceiling if native settings
        // could not be prepared (including an initial unfinished installation).
        if (nativeLimitPrepared) limit += 2;
        return "dxgi.maxFrameRate = " + limit + "; d3d9.maxFrameRate = " + limit;
    }

    /** Leave allocation policy at the renderer default until a gain is measured. */
    public static String runtimeConfig(String eco) {
        return eco;
    }

    /** Bound shader compilation peaks on memory-constrained Android devices. */
    public static String runtimeConfig(String eco, boolean memoryConstrained) {
        if (!memoryConstrained) return runtimeConfig(eco);
        // Bound compilation concurrency and release unused pipeline libraries.
        String memory = "dxvk.numCompilerThreads = 2; dxvk.trackPipelineLifetime = True";
        return eco.isEmpty() ? memory : eco + "; " + memory;
    }
}
