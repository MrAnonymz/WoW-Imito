package com.winlator.wowmobile;

import android.content.Context;
import com.winlator.container.Container;
import com.winlator.core.DefaultVersion;
import com.winlator.core.FileUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.WineRegistryEditor;
import com.winlator.xenvironment.RootFS;
import java.io.File;

/** Signed D3D9-only provisioning, including migration from desktop wrapper bundles. */
public final class WrathRTD3D9Runtime {
    private WrathRTD3D9Runtime() {}

    private static final String[] RETIRED = {
        "d3d8", "d3d10", "d3d10_1", "d3d10core", "d3d11", "d3d12", "d3d12core", "dxgi", "ddraw"
    };

    /** null selects the bundled Wine/OpenGL path. Commit the marker only after success. */
    public static boolean prepare(Context context, RootFS rootFS, Container container, String dxvkVersion) {
        if (dxvkVersion != null && !DefaultVersion.MINOR_DXVK.equals(dxvkVersion)
                && !DefaultVersion.MAJOR_DXVK.equals(dxvkVersion))
            throw new IllegalArgumentException("Unsupported bundled D3D9 version");
        String marker = "imito-d3d9-v1:" + (dxvkVersion == null ? "wine-" + DefaultVersion.WINED3D : dxvkVersion);
        if (marker.equals(container.getExtra("dxwrapper"))) return false;
        // A failed switch has already changed files. Invalidate the previous
        // selection on disk so a later fallback cannot mistake it for intact.
        container.putExtra("dxwrapper", null);
        container.saveData();

        File root = rootFS.getRootDir();
        File wine = new File(root, rootFS.getWinePath());
        File windows = new File(root, RootFS.WINEPREFIX + "/drive_c/windows");
        // Restore Wine's own modules on upgrade instead of leaving old native D3D8/12
        // wrappers or broken overrides behind. The 64-bit Wine core is retained.
        for (String module : RETIRED) restore(wine, windows, module + ".dll", false);
        restore(wine, windows, "wined3d.dll", true);
        restore(wine, windows, "d3d9.dll", true);
        FileUtils.delete(new File(windows, "syswow64/ddraw_.dll"));

        if (dxvkVersion != null && !TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD,
                context, "dxwrapper/dxvk-" + dxvkVersion + ".tzst", windows))
            throw new IllegalStateException("Unable to prepare bundled D3D9");
        if (!new File(windows, "syswow64/d3d9.dll").isFile())
            throw new IllegalStateException("D3D9 module is missing");

        try (WineRegistryEditor registry = new WineRegistryEditor(new File(root, RootFS.WINEPREFIX + "/user.reg"))) {
            String key = "Software\\Wine\\DllOverrides";
            for (String module : RETIRED) registry.removeValue(key, module);
            registry.setStringValue(key, "d3d9", dxvkVersion == null ? "builtin" : "native,builtin");
            registry.setStringValue(key, "wined3d", "builtin");
        }
        container.putExtra("dxwrapper", marker);
        return true;
    }

    private static void restore(File wine, File windows, String name, boolean required) {
        String[] sourceDirs = {"i386-windows", "x86_64-windows"};
        String[] targetDirs = {"syswow64", "system32"};
        for (int i = 0; i < sourceDirs.length; i++) {
            File source = new File(wine, "lib/wine/" + sourceDirs[i] + "/" + name);
            File target = new File(windows, targetDirs[i] + "/" + name);
            if (source.isFile()) {
                if (!FileUtils.copy(source, target))
                    throw new IllegalStateException("Unable to restore builtin graphics module");
            } else {
                if (required) throw new IllegalStateException("Builtin graphics module is missing");
                if (target.exists() && !target.delete())
                    throw new IllegalStateException("Unable to remove retired graphics module");
            }
        }
    }
}
