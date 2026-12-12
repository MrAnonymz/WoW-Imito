package com.winlator.xenvironment.components;

import android.system.ErrnoException;
import android.system.Os;

/** Process environment for the single active classic renderer; probes and Forever have separate processes. */
final class PanvkTextureSettings {
    private static final String MODE = "PANVK_BC_MODE", AFRC = "PANVK_BC_AFRC";
    private final String previousMode = Os.getenv(MODE), previousAfrc = Os.getenv(AFRC);

    static PanvkTextureSettings enable() {
        PanvkTextureSettings settings = new PanvkTextureSettings();
        try {
            Os.setenv(MODE, "exact", true);
            Os.setenv(AFRC, "0", true);
            return settings;
        } catch (ErrnoException e) {
            settings.restore();
            throw new IllegalStateException("Cannot select the PanVK texture decoder", e);
        }
    }

    void restore() {
        try {
            restore(MODE, previousMode);
        } finally {
            restore(AFRC, previousAfrc);
        }
    }

    private static void restore(String name, String value) {
        try {
            if (value == null) Os.unsetenv(name);
            else Os.setenv(name, value, true);
        } catch (ErrnoException e) {
            throw new IllegalStateException("Cannot restore " + name, e);
        }
    }
}
