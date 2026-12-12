package com.winlator.wowmobile;

/** A user-requested retry for the measured WotLK startup case in issue #461. */
public final class ClassicStartupCompatibility {
    private static final long STARTUP_WAIT_MS = 35_000;
    private static final long WINDOW_WAIT_MS = 20_000;

    private ClassicStartupCompatibility() {}

    public static boolean matches(String manufacturer, String model, String soc, int androidApi,
                                  long vendor, long device, long driver, int api, int flags) {
        return "motorola".equalsIgnoreCase(manufacturer) && "moto g 5G - 2024".equalsIgnoreCase(model)
                && "SM4375".equalsIgnoreCase(soc) && androidApi == 34 && vendor == 20803
                && device == 100731137 && driver == 2149654528L && api == 4198528 && flags == 19;
    }

    public static boolean canOffer(long now, long startupAt, long mappedAt, boolean readyWithoutPresent) {
        return readyWithoutPresent && mappedAt >= startupAt && startupAt > 0
                && now - startupAt >= STARTUP_WAIT_MS && now - mappedAt >= WINDOW_WAIT_MS;
    }

    public static final class MappedWindow {
        public final long id, mappedAt;

        public MappedWindow(long id, long mappedAt) {
            this.id = id;
            this.mappedAt = mappedAt;
        }
    }
}
