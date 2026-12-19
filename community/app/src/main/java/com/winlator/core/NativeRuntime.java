package com.winlator.core;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Code is installed by PackageManager; the writable runtime contains only links. */
public final class NativeRuntime {
    static final String MARKER = "wrathrt-native:";
    private static final java.util.Map<String, String> verifiedLayouts = new java.util.HashMap<>();
    private NativeRuntime() {}

    /** Read the active kernel on each launch; never infer pages from Android version or RAM. */
    public static long pageSize() {
        long bytes = Os.sysconf(OsConstants._SC_PAGESIZE);
        if (!NativePageLayout.supported(bytes))
            throw new IllegalStateException("This Android memory page size is not supported by the packaged runtime.");
        return bytes;
    }

    public static synchronized void verifyPages(File binary) throws IOException {
        long bytes;
        try { bytes = pageSize(); }
        catch (IllegalStateException error) { throw new IOException(error.getMessage(), error); }
        File canonical = binary.getCanonicalFile();
        String key = canonical.getPath();
        String stamp = bytes + ":" + canonical.length() + ":" + canonical.lastModified();
        if (stamp.equals(verifiedLayouts.get(key))) return;
        NativePageLayout.verifyPackaged(canonical, bytes);
        verifiedLayouts.put(key, stamp); // PackageManager owns these immutable files; no full-file hashing per Play.
    }

    static void link(File nativeDirectory, String marker, File destination) throws IOException {
        String name = marker.substring(MARKER.length());
        if (!name.matches("libwrathrt_rt_[0-9a-f]{64}\\.so"))
            throw new IOException("Invalid packaged runtime reference.");
        File target = new File(nativeDirectory, name);
        if (!target.isFile()) throw new IOException("The packaged runtime is incomplete.");
        verifyPages(target); // Validate before replacing a previously working link.
        try {
            Files.deleteIfExists(destination.toPath());
            Os.symlink(target.getAbsolutePath(), destination.getAbsolutePath());
        } catch (ErrnoException error) { throw new IOException("Cannot prepare runtime link.", error); }
    }

    /** APK upgrades change nativeLibraryDir. Do not follow links or inspect player data. */
    public static boolean refresh(Context context, File root) {
        try {
            com.winlator.wowmobile.WrathRTRuntimeTools.pruneLegacyFexService(root);
            try (java.io.InputStream policy = context.getAssets().open("wrathrt/runtime-retired-tools.tsv")) {
                com.winlator.wowmobile.WrathRTRuntimeTools.prune(root, policy);
            } catch (IOException ignored) {
                // Optional cleanup must never trigger a full runtime reinstall.
                // Required runtime links are validated independently below.
            }
            File nativeDirectory = new File(context.getApplicationInfo().nativeLibraryDir);
            // An unused old Box64 may still be linked by a prefix created before
            // the first game launch. Replace only this managed executable before
            // refreshing links; do not reinstall the entire rootfs for that case.
            File box64 = new File(root, "usr/local/bin/box64");
            if (Files.isSymbolicLink(box64.toPath())) {
                String name = new File(Files.readSymbolicLink(box64.toPath()).toString()).getName();
                if (name.matches("libwrathrt_rt_[0-9a-f]{64}\\.so") && !new File(nativeDirectory, name).isFile()) {
                    if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                            "box64/box64-" + DefaultVersion.BOX64 + ".tzst", root)) return false;
                }
            }
            // Bridge upgrades also replace a content-addressed native library.
            // Refresh its small managed archive before walking the old links;
            // a stale bridge must not cause a complete rootfs reinstall.
            File vortek = new File(root, "usr/lib/libvulkan_vortek.so");
            if (Files.isSymbolicLink(vortek.toPath())) {
                String name = new File(Files.readSymbolicLink(vortek.toPath()).toString()).getName();
                if (name.matches("libwrathrt_rt_[0-9a-f]{64}\\.so") && !new File(nativeDirectory, name).isFile()) {
                    if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                            "graphics_driver/vortek-" + DefaultVersion.VORTEK + ".tzst", root)) return false;
                }
            }
            for (String area : new String[]{"usr", "opt", "share/imito"}) refreshDirectory(new File(root, area), nativeDirectory);
            if (root.getName().equals("runtime-fex9"))
                refreshDirectory(new File(root, "home/xuser/.wine"), nativeDirectory);
            return true;
        } catch (IOException error) { return false; }
    }

    private static void refreshDirectory(File directory, File nativeDirectory) throws IOException {
        File[] entries = directory.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            if (Files.isSymbolicLink(entry.toPath())) {
                String old = Files.readSymbolicLink(entry.toPath()).toString();
                String name = new File(old).getName();
                if (name.matches("libwrathrt_rt_[0-9a-f]{64}\\.so")) {
                    if (!new File(nativeDirectory, name).getAbsolutePath().equals(old))
                        link(nativeDirectory, MARKER + name, entry);
                    else verifyPages(entry);
                }
            } else if (entry.isDirectory()) refreshDirectory(entry, nativeDirectory);
        }
    }

    private static void refreshReference(File entry, File nativeDirectory) throws IOException {
        String old = Files.readSymbolicLink(entry.toPath()).toString();
        String name = new File(old).getName();
        if (name.matches("libwrathrt_rt_[0-9a-f]{64}\\.so")) {
            if (!new File(nativeDirectory, name).getAbsolutePath().equals(old))
                link(nativeDirectory, MARKER + name, entry);
            else verifyPages(entry);
        }
    }

    /** Refresh only packaged references in Forever's private tree, with no legacy migration. */
    public static void refreshForever(Context context) throws IOException {
        File root = new File(context.getFilesDir(), "forever/runtime");
        com.winlator.wowmobile.WrathRTRuntimeTools.pruneForeverGuestTools(root);
        File nativeDirectory = new File(context.getApplicationInfo().nativeLibraryDir);
        com.winlator.wowmobile.WrathRTRuntimeTools.upgradeForeverPatchLibrary(root,nativeDirectory);
        try (java.io.InputStream index = context.getAssets().open("wrathrt/forever/native-paths.txt")) {
            File base = root.getCanonicalFile();
            File runtimeLibs = new File(base, "opt/proton-10.0-34-arm64ec/lib/wine/i386-windows");
            File prefixLibs = new File(base, "home/xuser/.wine/drive_c/windows/syswow64");
            for (File entry : NativeRuntimeIndex.read(root, index)) {
                // Already refreshed by digest above. A custom link with a similar
                // basename must never be replaced by the generic name-only pass.
                if (("srvsvc.dll".equals(entry.getName()) || "atlthunk.dll".equals(entry.getName()))
                        && (runtimeLibs.equals(entry.getParentFile()) || prefixLibs.equals(entry.getParentFile()))) continue;
                if (Files.isSymbolicLink(entry.toPath())) refreshReference(entry, nativeDirectory);
            }
        }
    }
}
