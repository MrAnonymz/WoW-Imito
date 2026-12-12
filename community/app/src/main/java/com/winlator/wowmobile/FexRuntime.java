package com.winlator.wowmobile;

import android.content.Context;
import android.system.Os;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.NativeRuntime;
import com.winlator.core.TarCompressorUtils;
import com.winlator.xenvironment.RootFS;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** Isolated Bionic/ARM64EC runtime; shares game data, never a Wine prefix. */
public final class FexRuntime {
    /** Report the bundled DLL version, not the classic runtime's selected DXVK. */
    public static String dxvkVersion(Context context) {
        try (InputStream in = context.getAssets().open("wrathrt/fex/manifest.json")) {
            String version = new JSONObject(new String(readAll(in), StandardCharsets.UTF_8)).getString("dxvk");
            return version.matches("[0-9]+\\.[0-9]+\\.[0-9]+") ? version : "unknown";
        } catch (Exception unavailable) { return "unknown"; }
    }

    private final Context context;
    public final File root, prefix;
    private final File classic;
    public final String wine;
    public final EnvVars env = new EnvVars();
    private final java.util.concurrent.atomic.AtomicBoolean started = new java.util.concurrent.atomic.AtomicBoolean();

    public FexRuntime(Context context, File classic, EnvVars session, boolean testTurnip) throws IOException {
        this(context, classic, session, testTurnip, false);
    }

    public FexRuntime(Context context, File classic, EnvVars session, boolean testTurnip, boolean testVortek) throws IOException {
        this.context = context; this.classic = classic;
        root = new File(context.getFilesDir(), "runtime-fex9");
        prefix = new File(root, "home/xuser/.wine");
        String id;
        String loader;
        try (InputStream in = context.getAssets().open("wrathrt/fex/manifest.json")) {
            JSONObject manifest = new JSONObject(new String(readAll(in), StandardCharsets.UTF_8));
            id = manifest.getString("id") + ":signed-pe-v3";
            loader = manifest.optString("loader", "opt/proton/lib/wine/aarch64-unix/wine");
            if (!loader.equals("opt/proton/bin/wine") &&
                    !loader.equals("opt/proton/lib/wine/aarch64-unix/wine"))
                throw new IOException("Unsupported native loader layout.");
            long requiredPageBytes = manifest.optLong("requiredPageBytes", 0);
            if (requiredPageBytes != 0 && requiredPageBytes != NativeRuntime.pageSize())
                throw new IOException("This comparison runtime does not support the device memory page size.");
        } catch (Exception error) { throw new IOException("Missing native runtime manifest.", error); }
        wine = new File(root, loader).getPath();
        File marker = new File(root, ".runtime-id");
        if (!marker.isFile() || !id.equals(new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8))) {
            root.mkdirs();
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "wrathrt/fex/runtime.tzst", root))
                throw new IOException("Cannot prepare native runtime.");
            Files.write(marker.toPath(), id.getBytes(StandardCharsets.UTF_8));
        }
        if (!NativeRuntime.refresh(context, root)) throw new IOException("Native runtime links are incomplete.");
        NativeRuntime.verifyPages(new File(wine));
        NativeRuntime.verifyPages(new File(root, "opt/proton/bin/wineserver"));
        prefix.mkdirs();
        new File(root, "home/xuser/.cache").mkdirs();
        new File(root, "usr/var/cache").mkdirs();
        new File(classic, "tmp/shm").mkdirs();
        env.putAll(session);
        // Never inherit glibc/Box64 paths, wrapper settings or diagnostics.
        java.util.ArrayList<String> remove = new java.util.ArrayList<>();
        for (String key : env) if (key.startsWith("BOX64_") || key.startsWith("VORTEK_") ||
                key.startsWith("GALLIUM_") || key.startsWith("MESA_") || key.startsWith("VK_") ||
                key.startsWith("ADRENOTOOLS_")) remove.add(key);
        for (String key : remove) env.remove(key);
        String usr = new File(root, "usr").getPath();
        String proton = new File(root, "opt/proton").getPath();
        env.put("HOME", new File(root, "home/xuser")).put("USER", "xuser")
            .put("WINEPREFIX", prefix).put("WINEARCH", "win64")
            .put("WINELOADER", wine).put("WINESERVER", proton + "/bin/wineserver")
            .put("WINEDLLPATH", proton + "/lib/wine")
            .put("PATH", proton + "/bin:/system/bin")
            .put("TMPDIR", new File(classic, "tmp")).put("DISPLAY", ":0")
            .put("LD_LIBRARY_PATH", usr + "/lib:" + proton + "/lib/wine/aarch64-unix:/system/lib64")
            .put("LD_PRELOAD", new File(context.getApplicationInfo().nativeLibraryDir, "libimito_winepaths.so") + ":" + usr + "/lib/libandroid-sysvshm.so")
            .put("IMITO_WINE_LOADER_PHYSICAL", new File(wine).getCanonicalPath())
            .put("IMITO_WINE_LOADER_LOGICAL", wine)
            .put("IMITO_WINE_NTDLL_PHYSICAL", new File(proton, "lib/wine/aarch64-unix/ntdll.so").getCanonicalPath())
            .put("IMITO_WINE_NTDLL_LOGICAL", proton + "/lib/wine/aarch64-unix/ntdll.so")
            .put("IMITO_WINE_SERVER_PHYSICAL", new File(proton, "bin/wineserver").getCanonicalPath())
            .put("IMITO_WINE_SERVER_LOGICAL", proton + "/bin/wineserver")
            .put("PREFIX", usr).put("XDG_DATA_DIRS", usr + "/share")
            .put("XDG_CONFIG_DIRS", usr + "/etc/xdg").put("FONTCONFIG_PATH", usr + "/etc/fonts")
            .put("FONTCONFIG_FILE", configureFonts())
            .put("ALSA_CONFIG_PATH", usr + "/share/alsa/alsa.conf:" + usr + "/etc/alsa/conf.d/android_aserver.conf")
            .put("ALSA_PLUGIN_DIR", usr + "/lib/alsa-lib")
            .put("ANDROID_SYSVSHM_SERVER", new File(classic, "tmp/.sysvshm/SM0"))
            .put("HODLL", "libwow64fex.dll").put("WINEDEBUG", GameRuntimeEvidence.WINE_STARTUP_CHANNELS)
            .put("WINEESYNC", WrathRTSyncPolicy.enabled() ? "1" : "0").put("WINE_DISABLE_FULLSCREEN_HACK", "1")
            .put("WINE_NO_DUPLICATE_EXPLORER", "1")
            .put("WINEDLLOVERRIDES", "d3d9=n;winemenubuilder.exe=;mscoree,mshtml=")
            // Match FEX-2603's defaults: full vector/REP-memory ordering has
            // a large cost on ARM, and upstream disabled these two in 2406.
            // Keep scalar TSO and half-barriers; never force CPU features.
            // This review-only runtime reproduces the measured INTERMEDIATE
            // preset, including x87's 64-bit mode. Visual validation is required
            // before it can become an automatic production choice.
            .put("FEX_TSOENABLED", "1").put("FEX_VECTORTSOENABLED", "0")
            .put("FEX_MEMCPYSETTSOENABLED", "0").put("FEX_HALFBARRIERTSOENABLED", "1")
            .put("FEX_X87REDUCEDPRECISION", "1").put("FEX_MULTIBLOCK", "1")
            .put("VK_ICD_FILENAMES", usr + "/share/vulkan/icd.d/wrapper_icd.aarch64.json")
            .put("VK_LAYER_PATH", usr + "/share/vulkan/implicit_layer.d:" + usr + "/share/vulkan/explicit_layer.d")
            .put("WRAPPER_LAYER_PATH", usr + "/lib").put("WRAPPER_CACHE_PATH", usr + "/var/cache")
            // This pinned WrapperV2 has a fixed BGRA swapchain contract and
            // does not implement WRAPPER_SURFACE_FORMAT. GPUImage accounts
            // for its RGBA-labelled BGRA export on drivers without BGRA AHBs.
            .put("WRAPPER_RESOURCE_TYPE", "auto")
            .put("WRAPPER_EMULATE_BCN", "3").put("WRAPPER_USE_BCN_CACHE", "0")
            .put("WRAPPER_DISABLE_PRESENT_WAIT", "0")
            .put("MESA_VK_WSI_PRESENT_MODE", "fifo")
            // Match classic startup classification: "No adapters found" is
            // WARN in DXVK. No on-disk log, HUD, info/debug trace or raw text
            // retention; only fixed failure categories leave the reader.
            .put("DXVK_ASYNC", "0").put("DXVK_LOG_LEVEL", "warn").put("DXVK_LOG_PATH", "none")
            .put("DXVK_HUD", "0");
        if (com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS &&
                new File(context.getFilesDir(), "wrathrt-exception-metadata").isFile()) {
            // Same numeric-only callback as the classic runtime. Compiled out
            // of production; no raw trace text or credentials are retained.
            env.put("WINEDEBUG", "-all,err+heap,trace+seh,err+d3d,err+opengl,err+module,err+process,err+wineboot,err+win32u,err+winediag");
        }
        // A launch profile may request stricter emulation. Keep the measured
        // defaults otherwise; reject values outside FEX's boolean contract.
        for (String key : new String[]{"FEX_X87REDUCEDPRECISION", "FEX_VECTORTSOENABLED", "FEX_MEMCPYSETTSOENABLED"}) {
            if (!session.has(key)) continue;
            String value = session.get(key);
            if (!value.equals("0") && !value.equals("1")) throw new IOException("Invalid CPU translation option.");
            env.put(key, value);
        }
        if (session.has("WRAPPER_EMULATE_BCN")) {
            String value = session.get("WRAPPER_EMULATE_BCN");
            if (!value.matches("[0-3]")) throw new IOException("Invalid texture compatibility option.");
            env.put("WRAPPER_EMULATE_BCN", value);
        }
        File cache = new File(root, "usr/var/cache");
        // Mesa is a native Unix library, but DXVK is a Windows DLL. FEX's
        // Z: maps Android /, not the classic PRoot rootfs. Reusing the classic
        // Z:\home path silently discarded the managed DXVK configuration;
        // a Unix cache path also resolved against the wrong Windows drive.
        String configPath = session.get("DXVK_CONFIG_FILE");
        if (configPath.equalsIgnoreCase(RootFS.getDosUserConfigPath() + "\\dxvk.conf")) {
            File config = new File(classic, RootFS.USER_CONFIG_PATH + "/dxvk.conf");
            if (!config.isFile() || !config.canRead()) throw new IOException("Missing graphics configuration.");
            env.put("DXVK_CONFIG_FILE", windowsPath(config));
        }
        env.put("MESA_SHADER_CACHE_DIR", cache).put("DXVK_STATE_CACHE_PATH", windowsPath(cache))
            .put("MESA_SHADER_CACHE_MAX_SIZE", WrathRTHardware.performance(context).cacheMb + "M");
        // The explicit override is for reference comparisons. Normal Play uses
        // the runtime-specific policy, including the proven geometry exception.
        File selectedDriver = null;
        if (com.winlator.BuildConfig.WRATHRT_LOCAL_TEST && testVortek) {
            File library = new File(context.getApplicationInfo().nativeLibraryDir, "libimito_vortek_bionic_review.so");
            if (!library.isFile()) throw new IOException("Missing review graphics bridge.");
            NativeRuntime.verifyPages(library);
            File icd = new File(root, "usr/share/vulkan/icd.d/imito-vortek-review.json");
            try {
                JSONObject descriptor = new JSONObject().put("file_format_version", "1.0.0")
                        .put("ICD", new JSONObject().put("library_path", library.getAbsolutePath()).put("api_version", "1.3.0"));
                Files.write(icd.toPath(), descriptor.toString().getBytes(StandardCharsets.UTF_8));
            } catch (org.json.JSONException error) { throw new IOException(error); }
            env.put("VK_ICD_FILENAMES", icd.getAbsolutePath())
                    .put("IMITO_VORTEK_SOCKET", new File(classic, "tmp/.vortek/V0").getPath());
        } else if (com.winlator.BuildConfig.WRATHRT_LOCAL_TEST && testTurnip) {
            WrathRTVulkanDriver driver = WrathRTVulkanDriver.eligible(WrathRTHardware.facts(context).optString("renderer"),
                    android.os.Build.VERSION.SDK_INT, NativeRuntime.pageSize(), android.os.Build.SUPPORTED_ABIS[0]);
            File library = driver == null ? null : driver.verifiedFile(context.getApplicationInfo().nativeLibraryDir);
            if (library == null) throw new IOException("No verified compatible comparison driver.");
            selectedDriver = library;
        } else {
            try {
                String path = WrathRTHardware.fexVulkanPath(context);
                if (path != null) selectedDriver = new File(path);
            } catch (IllegalStateException error) { throw new IOException(error.getMessage(), error); }
        }
        if (selectedDriver != null) {
            for (java.util.Map.Entry<String, String> setting : ImitoHardwareCompatibility.turnipEnvironment(
                    WrathRTHardware.facts(context).optString("renderer"), android.os.Build.MANUFACTURER,
                    ImitoHardwareCompatibility.bundledTurnip(selectedDriver.getPath()),
                    env.has("TU_DEBUG") ? env.get("TU_DEBUG") : null,
                    env.has("FD_DEV_FEATURES") ? env.get("FD_DEV_FEATURES") : null).entrySet())
                env.put(setting.getKey(), setting.getValue());
            env.put("ADRENOTOOLS_DRIVER_PATH", selectedDriver.getParent() + "/")
                .put("ADRENOTOOLS_DRIVER_NAME", selectedDriver.getName())
                .put("ADRENOTOOLS_HOOKS_PATH", usr + "/lib");
        }
        prepareLinks();
    }

    private File configureFonts() throws IOException {
        File config = new File(root, "usr/etc/fonts/imito.conf");
        File cache = new File(root, "home/xuser/.cache/fontconfig"); cache.mkdirs();
        // The upstream image's fonts.conf contains another application's absolute
        // paths. Use Fontconfig's documented override, rooted only in this runtime.
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE fontconfig SYSTEM \"fonts.dtd\"><fontconfig>" +
                "<dir>" + xml(new File(root, "usr/share/fonts").getPath()) + "</dir>" +
                "<dir>" + xml(new File(prefix, "drive_c/windows/Fonts").getPath()) + "</dir>" +
                "<cachedir>" + xml(cache.getPath()) + "</cachedir>" +
                "<include ignore_missing=\"yes\">" + xml(new File(root, "usr/etc/fonts/conf.d").getPath()) + "</include>" +
                "</fontconfig>";
        byte[] data = xml.getBytes(StandardCharsets.UTF_8);
        if (!config.isFile() || !java.util.Arrays.equals(Files.readAllBytes(config.toPath()), data))
            Files.write(config.toPath(), data);
        return config;
    }

    private static String xml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String windowsPath(File file) {
        return "Z:" + file.getAbsolutePath().replace('/', '\\');
    }

    private void prepareLinks() throws IOException {
        File drives = new File(prefix, "dosdevices"); drives.mkdirs();
        new File(prefix, "drive_c").mkdirs();
        link(new File(prefix, "drive_c").getPath(), new File(drives, "c:"));
        link("/", new File(drives, "z:"));
        File[] existing = new File(classic, "home/xuser/.wine/dosdevices").listFiles();
        if (existing != null) for (File file : existing) {
            if (file.getName().matches("[defghijklmnopqrstuvwxy]:") && Files.isSymbolicLink(file.toPath()))
                link(file.getCanonicalPath(), new File(drives, file.getName()));
        }
    }

    public void initialize() throws IOException {
        started.set(true);
        File ready = new File(prefix, ".imito-prefix-2");
        if (!ready.isFile()) {
            // Use the measured Proton 9 template and common-DLL layout.
            // Native ARM64EC DLLs stay mapped from immutable signed APK files.
            File template = new File(root, "share/imito/prefix.tzst");
            if (!template.isFile() || !TarCompressorUtils.extractProtonTemplate(context,
                    template, prefix.getParentFile())) throw new IOException("Cannot prepare the Proton prefix.");
            for (String[] mapping : new String[][]{{"aarch64-windows", "system32"}, {"i386-windows", "syswow64"}}) {
                File source = new File(root, "opt/proton/lib/wine/" + mapping[0]);
                File destination = new File(prefix, "drive_c/windows/" + mapping[1]);
                destination.mkdirs();
                File[] modules = source.listFiles();
                if (modules == null) throw new IOException("Missing Proton modules.");
                for (File module : modules) if (module.isFile())
                    link(module.getAbsolutePath(), new File(destination, module.getName()));
            }
            if (!new File(prefix, "system.reg").isFile()) throw new IOException("Native prefix initialization failed.");
        }
        File windows = new File(prefix, "drive_c/windows");
        File d3d = new File(windows, "syswow64/d3d9.dll"); d3d.getParentFile().mkdirs();
        // Native DXVK is runtime-owned, outside the player's selected client.
        link(new File(root, "share/imito/d3d9.dll").getAbsolutePath(), d3d);
        File handler = new File(classic, "home/xuser/.wine/drive_c/windows/winhandler.exe");
        if (!handler.isFile()) throw new IOException("Missing input bridge.");
        installOwnedFile(handler, new File(windows, "winhandler.exe"));
        prepareLinks();
        if (!ready.isFile()) Files.write(ready.toPath(), new byte[]{1});
        android.util.Log.i("WrathRTStartup", "stage=fex_hardware_history_prepare result="
                + GameHardwareHistory.prepare(prefix));
        com.winlator.wowmobile.dualdisplay.DualHudLaunch.Layout dualLayout = context instanceof android.app.Activity ?
                com.winlator.wowmobile.dualdisplay.DualHudLaunch.get(((android.app.Activity) context).getIntent()) : null;
        String displayMode = dualLayout != null ? dualLayout.canvasResolution()
                : context instanceof android.app.Activity
                    ? ((android.app.Activity) context).getIntent().getStringExtra(WowContainerHelper.DISPLAY_MODE_EXTRA) : null;
        new com.winlator.wowmobile.dualdisplay.DualHudDesktopMode(prefix)
                .injectResolution(displayMode);
        android.util.Log.i("WrathRTStartup", "stage=fex_display_mode_prepare mode=" + displayMode);
    }

    /** Both files are in private runtime storage. Keep identical installed files
     * untouched; a runtime update changes the source timestamp. */
    private static void installOwnedFile(File source, File target) throws IOException {
        if (!Files.isSymbolicLink(target.toPath()) && target.isFile() && source.length() == target.length() &&
                Files.getLastModifiedTime(source.toPath()).equals(Files.getLastModifiedTime(target.toPath()))) return;
        File staged = File.createTempFile(".imito-copy-", ".tmp", target.getParentFile());
        try {
            Files.copy(source.toPath(), staged.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(staged.toPath()); }
    }

    private void runAndWait(String[] command, int seconds) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command).directory(root).redirectErrorStream(true)
                .redirectOutput(new File("/dev/null"));
        for (String key : env) builder.environment().put(key, env.get(key));
        java.lang.Process process = builder.start();
        try {
            if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
                process.destroyForcibly(); throw new IOException("Native prefix initialization timed out.");
            }
            if (process.exitValue() != 0) throw new IOException("Native prefix initialization failed (status " + process.exitValue() + ").");
        } catch (InterruptedException interrupted) {
            process.destroyForcibly(); Thread.currentThread().interrupt(); throw new IOException(interrupted);
        }
    }

    /** Only this isolated WINEPREFIX; never kill another runtime or application. */
    public void stop() {
        if (!started.getAndSet(false)) return;
        try { runAndWait(new String[]{new File(root, "opt/proton/bin/wineserver").getPath(), "-k"}, 3); }
        catch (IOException ignored) { /* Bounded cleanup; Android still owns the process group. */ }
    }

    public String command(String command) {
        if (command == null) return null;
        if (!command.startsWith("wine ")) throw new IllegalArgumentException("Unsupported native launch command.");
        // ProcessHelper preserves Windows argument quotes for the guest. The
        // executable itself is passed directly to ProcessBuilder, without a shell.
        if (wine.indexOf(' ') >= 0 || wine.indexOf('"') >= 0) throw new IllegalStateException("Invalid runtime path.");
        return wine + " " + command.substring(5);
    }
    private static byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
        while ((n = input.read(buf)) != -1) out.write(buf, 0, n); return out.toByteArray();
    }
    private static void link(String target, File dest) throws IOException {
        if (Files.isSymbolicLink(dest.toPath()) && target.equals(Files.readSymbolicLink(dest.toPath()).toString())) return;
        try { Files.deleteIfExists(dest.toPath()); Os.symlink(target, dest.getPath()); }
        catch (android.system.ErrnoException error) { throw new IOException(error); }
    }
}
