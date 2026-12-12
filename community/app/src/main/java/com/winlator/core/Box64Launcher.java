package com.winlator.core;

import java.io.File;
import java.io.IOException;

/** Resolve executable paths from this installation, including non-owner Android profiles. */
public final class Box64Launcher {
    public static final String LIBRARY = "libimito_box64_launcher.so";
    private Box64Launcher() { }

    public static String prepare(File nativeDirectory, File root, EnvVars environment) throws IOException {
        File launcher = new File(nativeDirectory, LIBRARY);
        File binary = new File(root, "usr/local/bin/box64");
        File loader = new File(root, "lib/ld-linux-aarch64.so.1");
        File libraries = new File(root, "usr/lib");
        if (!launcher.isFile() || !binary.isFile() || !loader.isFile() || !libraries.isDirectory())
            throw new IOException("The packaged game launcher is incomplete.");
        // The loader opens the same managed binary that runtime validation
        // checked. The native launcher supplies its own path as Box64's argv[0]
        // so later Wine children use this entry point as well.
        environment.put("IMITO_BOX64_BINARY", binary.getAbsolutePath());
        environment.put("IMITO_BOX64_LOADER", loader.getAbsolutePath());
        environment.put("IMITO_BOX64_LIBRARY_PATH", libraries.getAbsolutePath());
        // ProcessHelper's legacy command grammar uses backslash-space for
        // individual executable paths. Guest command quoting remains unchanged.
        return launcher.getAbsolutePath().replace(" ", "\\ ") + " ";
    }
}
