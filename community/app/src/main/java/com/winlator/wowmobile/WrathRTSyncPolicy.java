package com.winlator.wowmobile;

/** Synchronization support is a process/kernel capability, not a GPU or model preset. */
public final class WrathRTSyncPolicy {
    private static volatile Boolean available;
    private WrathRTSyncPolicy() {}

    public static boolean enabled() {
        Boolean value = available;
        if (value != null) return value;
        synchronized (WrathRTSyncPolicy.class) {
            if (available == null) {
                boolean supported = false;
                try {
                    System.loadLibrary("winlator");
                    supported = prepareEventSync();
                } catch (LinkageError | SecurityException ignored) {
                    // Preserve the existing Wine synchronization path on failure.
                }
                available = supported;
            }
            return available;
        }
    }

    private static native boolean prepareEventSync();
}
