package com.winlator.wowmobile;

import com.winlator.core.EnvVars;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

/** The classic Wine Z: drive maps rootfs; native Mesa uses Android paths. */
public final class WrathRTShaderCachePaths {
    private WrathRTShaderCachePaths() {}

    public static boolean applyClassic(EnvVars environment, File root, File cache, int limitMb) {
        if (cache == null) return useDefaults(environment, limitMb);
        final String windows;
        try {
            Path rootPath = root.toPath().toRealPath();
            Path cachePath = cache.toPath().toRealPath();
            if (cachePath.equals(rootPath) || !cachePath.startsWith(rootPath))
                throw new IOException("Graphics cache is outside the managed runtime.");
            // WineUtils.createDosdevicesSymlinks makes classic Z: point at
            // rootfs, not Android /. Canonicalization also resolves the active
            // xuser -> xuser-N link without changing the cache generation.
            windows = "Z:\\" + rootPath.relativize(cachePath).toString().replace(File.separatorChar, '\\');
        } catch (IOException failure) {
            return useDefaults(environment, limitMb);
        }
        // DXVK 2.x opens its state cache with Windows file APIs. A bare Unix
        // path is relative to the current DOS drive, so it cannot name this
        // same directory. Keep Mesa's existing native path and cache limit.
        environment.put("MESA_SHADER_CACHE_DIR", cache.getPath());
        environment.put("MESA_SHADER_CACHE_MAX_SIZE", limitMb + "M");
        environment.put("DXVK_STATE_CACHE_PATH", windows);
        return true;
    }

    private static boolean useDefaults(EnvVars environment, int limitMb) {
        // An optional cache must not turn a full/unavailable filesystem into
        // a game-start failure or retain an earlier invalid path override.
        environment.remove("DXVK_STATE_CACHE_PATH");
        environment.remove("MESA_SHADER_CACHE_DIR");
        environment.put("MESA_SHADER_CACHE_MAX_SIZE", limitMb + "M");
        return false;
    }
}
