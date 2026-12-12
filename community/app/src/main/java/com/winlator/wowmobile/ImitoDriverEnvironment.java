package com.winlator.wowmobile;

import android.system.ErrnoException;
import android.system.Os;
import java.util.LinkedHashMap;
import java.util.Map;

/** Scoped host settings: the classic ICD runs in Android, not in guest Wine.
 * Probe and renderer must observe the same values before opening that ICD.
 */
public final class ImitoDriverEnvironment implements AutoCloseable {
    private final Map<String, String> previous = new LinkedHashMap<>();

    public static ImitoDriverEnvironment open(String renderer, String manufacturer, String path) {
        ImitoDriverEnvironment scope = new ImitoDriverEnvironment();
        Map<String, String> values = ImitoHardwareCompatibility.turnipEnvironment(renderer,
                manufacturer, ImitoHardwareCompatibility.bundledTurnip(path),
                Os.getenv("TU_DEBUG"), Os.getenv("FD_DEV_FEATURES"));
        try {
            for (Map.Entry<String, String> entry : values.entrySet()) {
                scope.previous.put(entry.getKey(), Os.getenv(entry.getKey()));
                Os.setenv(entry.getKey(), entry.getValue(), true);
            }
            return scope;
        } catch (ErrnoException failure) {
            scope.close();
            throw new IllegalStateException("Cannot configure the selected graphics driver", failure);
        }
    }

    @Override public void close() {
        try {
            for (Map.Entry<String, String> entry : previous.entrySet()) {
                if (entry.getValue() == null) Os.unsetenv(entry.getKey());
                else Os.setenv(entry.getKey(), entry.getValue(), true);
            }
            previous.clear();
        } catch (ErrnoException failure) {
            throw new IllegalStateException("Cannot restore graphics driver settings", failure);
        }
    }
}
