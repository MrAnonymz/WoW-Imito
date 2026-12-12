package com.winlator.wowmobile;

/** Compatibility evidence belongs to a runtime/driver pair, not a phone brand. */
public final class FexGraphicsPolicy {
    private FexGraphicsPolicy() {}

    public static boolean systemGeometryBroken(long vendor, long device, long driver) {
        // Proton 9 + the pinned WrapperV2 + this Qualcomm driver reproducibly
        // omits the WotLK login fortress. Turning DXVK Async off does not fix it.
        // The same system driver works through the classic Vortek renderer, so
        // this exception MUST NOT change classic Vulkan selection.
        return vendor == 0x5143 && device == 0x06060001L && driver == 2149654528L;
    }

    public static boolean automatic(int androidApi, String primaryAbi, long pageBytes,
            long vendor, long device, long driver, int alternativeApi, int alternativeFlags,
            boolean verifiedAlternative, boolean previousFailure) {
        // Only promote the combination that passed the signed-APK transfer and
        // physical visual/performance checks. Unknown GPUs retain the existing
        // capability-selected runtime; 16 KB devices never load 4 KB Proton.
        return androidApi >= 31 && "arm64-v8a".equals(primaryAbi) && pageBytes == 4096 &&
                !previousFailure && systemGeometryBroken(vendor, device, driver) &&
                verifiedAlternative && WrathRTVulkanDriver.usable(alternativeApi, alternativeFlags);
    }
}
