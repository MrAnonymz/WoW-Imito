package com.winlator.core;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;

import com.winlator.container.GraphicsDrivers;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/** Selects the GL dispatch ABI required by the bundled OpenGL driver. */
public final class GraphicsDriverGlapi {
    private static final String VIRGL_VERSION = "23.1.9";
    private static final String VIRGL_ASSET =
        "graphics_driver/glapi/libglapi-debian-23.1.7-arm64.so";
    private static final String VIRGL_FILENAME = "libglapi-wrathrt-virgl-23.1.7.so";
    private static final String VIRGL_SHA256 =
        "50b5949f870f63c85bd3fae4d7bd88ba1c3df4c58b797d6480041809bcf07143";
    private static final String DEFAULT_FILENAME = "libglapi.so.0.0.0";

    private GraphicsDriverGlapi() {}

    /**
     * Run on every launch, including cache hits. The rootfs's original library
     * is never overwritten, and reinstalling the rootfs needs no migration.
     */
    public static void select(Context context, File libDir, String driver,
                              String version) throws IOException {
        if (!libDir.isDirectory()) throw new IOException("Graphics library directory is missing");

        String selected = DEFAULT_FILENAME;
        if (GraphicsDrivers.VIRGL.equals(driver) && VIRGL_VERSION.equals(version)) {
            installVirglLibrary(context, libDir);
            selected = VIRGL_FILENAME;
        }
        else if (!new File(libDir, DEFAULT_FILENAME).isFile()) {
            throw new IOException("Original GL dispatch library is missing");
        }

        // Both the library and link are created by the app in its own directory.
        // In particular, do not move shell-created files from /data/local/tmp:
        // their SELinux label can prevent loading even when Unix modes look right.
        replaceLink(libDir, selected);
    }

    private static void installVirglLibrary(Context context, File libDir) throws IOException {
        String marker;
        try (InputStream input = context.getAssets().open(VIRGL_ASSET)) {
            byte[] bytes = new byte[160];
            int length = input.read(bytes);
            if (length <= 0 || input.read() != -1) throw new IOException("Invalid GL dispatch reference");
            marker = new String(bytes, 0, length, java.nio.charset.StandardCharsets.US_ASCII).trim();
        }
        if (!marker.equals(NativeRuntime.MARKER + "libwrathrt_rt_" + VIRGL_SHA256 + ".so"))
            throw new IOException("Invalid GL dispatch reference");
        File nativeDirectory = new File(context.getApplicationInfo().nativeLibraryDir);
        File temporary = File.createTempFile(".wrathrt-glapi-", ".tmp", libDir);
        try {
            NativeRuntime.link(nativeDirectory, marker, temporary);
            Os.rename(temporary.getAbsolutePath(), new File(libDir, VIRGL_FILENAME).getAbsolutePath());
        } catch (ErrnoException error) {
            throw new IOException("Unable to select packaged GL dispatch library", error);
        } finally { temporary.delete(); }
    }

    private static void replaceLink(File libDir, String target) throws IOException {
        File temporary = File.createTempFile(".wrathrt-glapi-link-", ".tmp", libDir);
        try {
            if (!temporary.delete()) throw new IOException("Unable to prepare GL dispatch link");
            Os.symlink(target, temporary.getAbsolutePath());
            Os.rename(temporary.getAbsolutePath(), new File(libDir, "libglapi.so.0").getAbsolutePath());
        }
        catch (ErrnoException error) {
            throw new IOException("Unable to select GL dispatch library", error);
        }
        finally {
            temporary.delete();
        }
    }

}
