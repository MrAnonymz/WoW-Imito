package com.winlator.wowmobile.official;

/** Eligibility for the packaged Forever runtime. */
public final class ForeverRequirements {
    public enum Memory { SUPPORTED, INSUFFICIENT, UNKNOWN }
    static final long REQUIRED_PAGE_BYTES = 4096;
    static final String PAGE_SUMMARY = "Requires 4 KB memory pages";
    static final String PAGE_MESSAGE =
            "WoW Forever requires Android with 4 KB memory pages. Other WoW clients remain available.";
    public static final String MINIMUM_MESSAGE =
            "WoW Forever requires at least 8 GB of physical RAM. RAM expansion does not count. Other WoW clients remain available.";
    private static final long GIB = 1024L * 1024 * 1024;
    private ForeverRequirements() { }

    public static boolean supportsPageSize(long pageBytes) {
        return pageBytes == REQUIRED_PAGE_BYTES;
    }

    /** Use physical RAM eligibility, never free RAM, swap or RAM expansion. */
    public static Memory memory(long totalBytes, long advertisedBytes) {
        if (totalBytes <= 0) return Memory.UNKNOWN;
        // Android 14+ can report installed capacity before firmware reservations.
        // Also reject a 6 GB physical device with inflated OEM/expansion metadata.
        if (totalBytes <= 6 * GIB) return Memory.INSUFFICIENT;
        if (advertisedBytes > 0)
            return advertisedBytes >= 8_000_000_000L ? Memory.SUPPORTED : Memory.INSUFFICIENT;
        // Android 12/13 expose kernel-accessible memory only. Allow the reserved
        // portion of the 8 GB class instead of demanding 8 GiB of usable memory.
        return totalBytes >= 7 * GIB ? Memory.SUPPORTED : Memory.INSUFFICIENT;
    }

    /** Base the initial render target on the memory available to Android after firmware reservations. */
    public static boolean preferLowerResolution(long totalBytes) {
        return totalBytes > 0 && totalBytes <= 8 * GIB;
    }

    public static String message(Memory result) {
        if (result == Memory.SUPPORTED) return null;
        return result == Memory.UNKNOWN
                ? "Could not verify this device's RAM. WoW Forever requires at least 8 GB of physical RAM. Other WoW clients remain available."
                : MINIMUM_MESSAGE;
    }
}
