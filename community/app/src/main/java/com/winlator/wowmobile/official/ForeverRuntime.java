package com.winlator.wowmobile.official;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.system.Os;
import com.winlator.core.EnvVars;
import com.winlator.core.NativeRuntime;
import com.winlator.core.TarCompressorUtils;
import com.winlator.xenvironment.RootFS;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Official launcher session in an independent private prefix. Authentication remains with Battle.net. */
public final class ForeverRuntime {
    static final String SETUP_TIMEOUT = "Battle.net environment initialization timed out. Please try again.";
    private static final String ASSET = "wrathrt/forever/";
    private final Context context;
    public final File root, prefix;
    private final File wineRoot;
    private final EnvVars env = new EnvVars();
    private final String ecoConfig;
    private final JSONObject measuredGraphics;
    private final String driverPath;
    private final boolean separateLauncherGraphics;
    private String gameDriverManifest;
    private volatile boolean gameDriverPending;
    private ForeverProgress.Reader launcherReader;
    private final long[] panvkR10;
    private final String panvkR10Identity;
    private File panvkGuardResult;
    private boolean panvkGuardResultSeen;
    private final boolean ecoEnabled;
    private final int ecoFps;
    private final boolean reduceWorkingSet;
    private final double ecoSceneScale;
    private final ForeverAccountAction accountAction;
    private final java.util.concurrent.atomic.AtomicReference<String> accountConfirmation =
            new java.util.concurrent.atomic.AtomicReference<>("");
    private final java.util.concurrent.atomic.AtomicBoolean manualAccountChoice =
            new java.util.concurrent.atomic.AtomicBoolean();
    private final boolean externalInstallation;
    private ForeverEcoSettings ecoSettings;
    private boolean nativeEcoLimitPrepared;
    private final List<Process> children = new ArrayList<>();
    private volatile boolean stopped;
    private volatile String startupError;
    private final java.util.Set<String> nativeEvents = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile boolean reloadingLauncher;
    private boolean launcherExitClaimed;
    private volatile Process activeLauncher;
    private volatile long launcherStarted;
    private volatile boolean gameVisible;
    private volatile boolean activityResumed;
    private volatile boolean launcherPlayable;
    private volatile boolean appPlayInFlight;
    private final Object playInputLock = new Object();
    private volatile String launcherSurface = "no-viewport";
    private volatile boolean gameWasVisible;
    private final ForeverGameExitWatch gameExitWatch = new ForeverGameExitWatch();
    private final ForeverLauncherCodecs launcherCodecs;
    private volatile boolean launcherCodecsSuspended;
    private long reportGeneration;
    private volatile String timedOutStage;
    private String previousSetupTimeout;
    String setupTimeoutStage() { return timedOutStage; }
    void noteSetupRetry(String stage) { previousSetupTimeout = stage; }
    private com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Plan dualHudPlan;

    void bindPresentTrace(com.winlator.xserver.extensions.NativePresentTrace trace) {
        com.winlator.wowmobile.GameSessionRecord.bindForeverPresent(reportGeneration, trace);
    }

    /** Immutable geometry selected before the X server is created. */
    public void setDualHudPlan(com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Plan plan) {
        dualHudPlan = plan;
    }

    void setLauncherSurface(String surface) { launcherSurface = surface; }
    void setActivityResumed(boolean resumed) { activityResumed = resumed; }
    void requireManualPlay() { manualAccountChoice.set(true); }
    boolean appPlayInFlight() { return appPlayInFlight; }
    boolean launcherInteraction() {
        synchronized (playInputLock) {
            if (appPlayInFlight) return false;
            if (launcherPlayable) requireManualPlay();
            return true;
        }
    }

    private boolean claimAppPlayInput() {
        synchronized (playInputLock) {
            if (manualAccountChoice.get()) return false;
            appPlayInFlight = true;
            return true;
        }
    }

    public void setGameVisible(boolean visible) {
        setGameVisible(visible, visible);
    }

    void setGameVisible(boolean visible, boolean presented) {
        if (visible) {
            // Mapping a wrapper allows input but cannot turn a failed Play
            // into a successful launch followed by an ordinary game exit.
            if (presented) gameWasVisible = true;
            gameExitWatch.windowMapped();
        }
        gameVisible = visible;
    }

    public void gameWindowUnmapped() {
        if (gameWasVisible && !stopped)
            gameExitWatch.windowUnmapped(android.os.SystemClock.elapsedRealtime());
    }

    public static final class ProgressUpdate {
        public final String text;
        public final boolean formReady, stalled;
        public final boolean gameStarting, showLauncherWindow, loginPageStalled, gameWithoutWindow;
        public final boolean showLoginHelp;
        public final String accountHash, accountLabel;
        ProgressUpdate(String text, boolean formReady, boolean stalled) {
            this(text, formReady, stalled, false, false);
        }
        ProgressUpdate(String text, boolean formReady, boolean stalled, boolean gameStarting, boolean allowLauncherWindow) {
            this(text, formReady, stalled, gameStarting, allowLauncherWindow, false, false, "", "");
        }
        ProgressUpdate(String text, boolean formReady, boolean stalled, boolean gameStarting, boolean allowLauncherWindow,
                boolean showLoginHelp, boolean loginPageStalled, String accountHash, String accountLabel) {
            this(text, formReady, stalled, gameStarting, allowLauncherWindow, showLoginHelp, loginPageStalled,
                    accountHash, accountLabel, false);
        }
        ProgressUpdate(String text, boolean formReady, boolean stalled, boolean gameStarting, boolean allowLauncherWindow,
                boolean showLoginHelp, boolean loginPageStalled, String accountHash, String accountLabel,
                boolean gameWithoutWindow) {
            this.text = text; this.formReady = formReady; this.stalled = stalled;
            this.gameStarting = gameStarting;
            this.showLauncherWindow = !loginPageStalled && (formReady || stalled || allowLauncherWindow);
            this.loginPageStalled = loginPageStalled;
            this.gameWithoutWindow = gameWithoutWindow;
            this.showLoginHelp = showLoginHelp;
            this.accountHash = accountHash; this.accountLabel = accountLabel;
        }
    }

    /** A confirmation is checked against fresh launcher state on the health thread. */
    public void confirmAccount(String hash) {
        if (accountAction == ForeverAccountAction.PLAY && hash != null && hash.matches("[0-9a-f]{64}"))
            accountConfirmation.set(hash);
    }

    public void chooseAnotherAccount() {
        manualAccountChoice.set(true);
        accountConfirmation.set("");
    }

    static String launcherDnsAddress(List<java.net.InetAddress> servers) {
        // The bundled Wine dnsapi advertises one server using inet_pton(AF_INET).
        // Actual queries go through Android's resolver, including on IPv6-only networks.
        String first = null;
        for (java.net.InetAddress address : servers) {
            if (address.isAnyLocalAddress() || address.isMulticastAddress()) continue;
            if (address instanceof java.net.Inet4Address) return address.getHostAddress();
            if (first == null) first = address.getHostAddress();
        }
        return first;
    }

    ForeverRuntime(Context context, boolean ecoEnabled, int ecoFps, ForeverAccountAction accountAction,
                   JSONObject measuredGraphics, String driverPath, long[] panvkR10, String panvkR10Identity) throws IOException {
        String unsupported = ForeverClient.unavailableReason(context);
        if (unsupported != null) throw new IOException(unsupported);
        this.context = context.getApplicationContext();
        reduceWorkingSet = ForeverMemoryPolicy.reduceWorkingSet(this.context);
        this.accountAction = accountAction == null ? ForeverAccountAction.PLAY : accountAction;
        this.ecoEnabled = ecoEnabled;
        this.ecoFps = com.winlator.wowmobile.FramePacingPolicy.ecoLimit(ecoFps);
        this.measuredGraphics = measuredGraphics;
        this.driverPath = driverPath;
        separateLauncherGraphics = ForeverGraphicsPolicy.isolateWineBoot(driverPath == null,
                android.os.Build.VERSION.SDK_INT, com.winlator.core.NativeRuntime.pageSize(),
                measuredGraphics.optInt("vkVendor"), measuredGraphics.optInt("vkDevice"),
                measuredGraphics.optInt("vkDriver"), measuredGraphics.optInt("vkApi"), measuredGraphics.optInt("vkFlags"));
        this.panvkR10 = panvkR10;
        this.panvkR10Identity = panvkR10Identity;
        ecoSceneScale = ForeverGraphicsPolicy.ecoSceneScale(ecoFps,
                ForeverGraphicsPolicy.measuredXclipse(measuredGraphics.optInt("vkVendor"),
                        measuredGraphics.optInt("vkDevice"), measuredGraphics.optInt("vkDriver")));
        this.ecoConfig = ForeverGraphicsPolicy.ecoConfig(ecoEnabled, ecoFps);
        // Detach only our recorded external link before any archive extraction.
        // The activity holds ForeverStorage for this entire runtime session.
        ForeverExternalStorage.beforeBootstrap(this.context.getFilesDir());
        externalInstallation=ForeverExternalStorage.configured(this.context.getFilesDir());
        reportGeneration = com.winlator.wowmobile.GameReportController.recordForeverLaunch(
                this.context, ecoEnabled, ecoFps, panvkR10);
        root = RootFS.forever(context).getRootDir();
        prefix = new File(root, "home/xuser/.wine");
        launcherCodecs = new ForeverLauncherCodecs(prefix);
        JSONObject manifest;
        try (InputStream input = context.getAssets().open(ASSET + "manifest.json")) {
            manifest = new JSONObject(new String(readBounded(input, 65536), StandardCharsets.UTF_8));
            if (!ForeverRequirements.supportsPageSize(manifest.getLong("requiredPageBytes")))
                throw new IOException("Invalid Forever runtime manifest.");
            String path = manifest.getString("wine");
            if (!path.equals("opt/proton-10.0-34-arm64ec")) throw new IOException("Unknown Forever runtime.");
            wineRoot = new File(root, path);
        } catch (org.json.JSONException error) { throw new IOException("Invalid Forever runtime manifest.", error); }
        mkdir(root);
        String id = manifest.optString("id");
        if (id.isEmpty()) throw new IOException("Missing Forever runtime ID.");
        File ready = new File(root, ".runtime-id");
        String previousId = ready.isFile() ? new String(Files.readAllBytes(ready.toPath()), StandardCharsets.UTF_8) : "";
        // Only the srvsvc and atlthunk references changed in v7. Refresh them by digest
        // without extracting the runtime over an existing custom Wine library.
        boolean serviceUpgrade = "forever-p10-ge34-imito-6-winehq-patch".equals(previousId)
                && "forever-p10-ge34-imito-7-winehq-services".equals(id);
        if (!id.equals(previousId) && !serviceUpgrade) {
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, ASSET + "runtime.tzst", root))
                throw new IOException("Cannot prepare the Forever runtime.");
        }
        // The prefix archive is applied once. Later APK/runtime upgrades retain Battle.net's
        // own login, installed games, registry and user settings.
        File prefixReady = new File(prefix, ".imito-prefix-1");
        if (!prefixReady.isFile()) {
            if (new File(prefix, "drive_c/Program Files (x86)/Battle.net/Battle.net.exe").isFile())
                throw new IOException("Existing Battle.net data requires recovery; it will not be overwritten.");
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, ASSET + "prefix.tzst", root))
                throw new IOException("Cannot prepare the Forever Windows environment.");
            atomicText(prefixReady, "1");
        }
        // FEX is content-addressed in the APK. Updating nativeLibraryDir alone
        // cannot repair links to hashes removed by a new FEX version. This small
        // archive contains exactly the matching pair, never registry/account data.
        String fexVersion = manifest.optString("fexVersion");
        if (fexVersion.isEmpty()) throw new IOException("Missing Forever emulator version.");
        File fexReady = new File(prefix, ".imito-fex-version");
        if (!fexReady.isFile() || !fexVersion.equals(new String(Files.readAllBytes(fexReady.toPath()), StandardCharsets.UTF_8))) {
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, ASSET + "fex.tzst", root))
                throw new IOException("Cannot update the Forever emulator.");
            atomicText(fexReady, fexVersion);
        }
        NativeRuntime.refreshForever(context);
        if (!id.equals(previousId)) atomicText(ready, id);
        {
            // The Android ARM64EC runtime requires its matching patched pair.
            // Refresh links after an APK update without replacing launcher/user data.
            File unix = new File(context.getApplicationInfo().nativeLibraryDir, "libwrathrt_rt_9f3e55a032b2a22fb025676b9c010ec97a454c84b8d955036d452699b3b0cd16.so");
            File pe = new File(context.getApplicationInfo().nativeLibraryDir, "libwrathrt_rt_09adc21f8400fe3d2c46e227d1c423e0e06a91b338b5343beddc0da014df9cd8.so");
            NativeRuntime.verifyPages(unix); NativeRuntime.verifyPages(pe);
            link(unix.getCanonicalPath(), new File(wineRoot, "lib/wine/aarch64-unix/ntdll.so"));
            link(pe.getCanonicalPath(), new File(wineRoot, "lib/wine/aarch64-windows/ntdll.dll"));
            link(pe.getCanonicalPath(), new File(prefix, "drive_c/windows/system32/ntdll.dll"));
        }
        NativeRuntime.verifyPages(new File(wineRoot, "bin/wine"));
        NativeRuntime.verifyPages(new File(wineRoot, "bin/wineserver"));
        ForeverExternalStorage.attach(this.context.getFilesDir());
        // Recover the exact stock codec lines after an interrupted launcher boot.
        launcherCodecs.restore();
        ecoSettings = new ForeverEcoSettings(new File(prefix,
                "drive_c/Program Files (x86)/World of Warcraft/" + ForeverInstallation.FLAVOR));
        ecoSettings.restore();
        // Wine dlopens unversioned names; DT_NEEDED alone does not reveal these.
        for (String[] alias : new String[][]{{"libfreetype.so", "libfreetype.so.6"},
                {"libfontconfig.so", "libfontconfig.so.1"}, {"libXrender.so", "libXrender.so.1"},
                {"libXrandr.so", "libXrandr.so.2"}, {"libXcursor.so", "libXcursor.so.1"}, {"libXi.so", "libXi.so.6"}}) {
            File target = new File(root, "usr/lib/" + alias[1]);
            if (!target.isFile()) throw new IOException("Missing native display dependency.");
            link(alias[1], new File(root, "usr/lib/" + alias[0]));
        }
        File fonts = new File(prefix, "drive_c/windows/Fonts"); mkdir(fonts);
        File[] bundledFonts = new File(wineRoot, "share/wine/fonts").listFiles();
        if (bundledFonts != null) for (File font : bundledFonts)
            if (font.isFile() && font.getName().endsWith(".ttf") && !new File(fonts, font.getName()).exists())
                link(font.getPath(), new File(fonts, font.getName()));
        prepareLauncherFonts(fonts);
        for (String directory : new String[]{"tmp", "tmp/shm", "usr/var/cache", "home/xuser/.cache",
                "home/xuser/.config", "home/xuser/.wine/dosdevices", "home/xuser/.wine/drive_c"}) mkdir(new File(root, directory));
        link(new File(prefix, "drive_c").getPath(), new File(prefix, "dosdevices/c:"));
        link("/", new File(prefix, "dosdevices/z:"));
        configureEnvironment();
        // Remove the exact program-module copy made by the earlier integration build.
        File external = context.getExternalFilesDir(null);
        if (external != null) Files.deleteIfExists(new File(external, "forever-libcef.dll").toPath());
    }

    /** Preserve registry timestamps and avoid rewriting the whole hive per unchanged value. */
    private static void setRegistryString(com.winlator.core.WineRegistryEditor registry,
                                          String key, String name, String value) {
        if (!value.equals(registry.getStringValue(key, name))) registry.setStringValue(key, name, value);
    }

    private void prepareLauncherFonts(File directory) throws IOException {
        // DirectWrite does not use fontconfig's generic family aliases. Chromium
        // aborts if none of its named last-resort families can be resolved.
        // Register our bundled open fonts and add Wine's supported family aliases.
        String[][] fonts = {{"DejaVu Sans", "DejaVuSans.ttf"}, {"DejaVu Sans Bold", "DejaVuSans-Bold.ttf"},
                {"DejaVu Serif", "DejaVuSerif.ttf"}, {"DejaVu Serif Bold", "DejaVuSerif-Bold.ttf"},
                {"DejaVu Sans Mono", "DejaVuSansMono.ttf"}, {"DejaVu Sans Mono Bold", "DejaVuSansMono-Bold.ttf"}};
        try (com.winlator.core.WineRegistryEditor registry = new com.winlator.core.WineRegistryEditor(new File(prefix, "system.reg"))) {
            for (String[] font : fonts) {
                File source = new File(root, "usr/share/fonts/truetype/dejavu/" + font[1]);
                if (!source.isFile()) throw new IOException("A bundled launcher font is missing.");
                File target = new File(directory, font[1]);
                if (!target.exists()) link(source.getPath(), target);
                setRegistryString(registry, "Software\\Microsoft\\Windows NT\\CurrentVersion\\Fonts", font[0] + " (TrueType)", font[1]);
            }
        }
        try (com.winlator.core.WineRegistryEditor registry = new com.winlator.core.WineRegistryEditor(new File(prefix, "user.reg"))) {
            for (String name : new String[]{"Sans", "Arial", "Microsoft Sans Serif", "Segoe UI", "Calibri"})
                setRegistryString(registry, "Software\\Wine\\Fonts\\Replacements", name, "DejaVu Sans");
            setRegistryString(registry, "Software\\Wine\\Fonts\\Replacements", "Times New Roman", "DejaVu Serif");
            setRegistryString(registry, "Software\\Wine\\Fonts\\Replacements", "Courier New", "DejaVu Sans Mono");
        }
    }

    private void configureEnvironment() throws IOException {
        File usr = new File(root, "usr"), library = new File(usr, "lib"), tmp = new File(root, "tmp");
        String wine = new File(wineRoot, "bin/wine").getPath();
        File ntdll = new File(wineRoot, "lib/wine/aarch64-unix/ntdll.so");
        File server = new File(wineRoot, "bin/wineserver");
        File shim = new File(context.getApplicationInfo().nativeLibraryDir, "libimito_winepaths.so");
        if (!shim.isFile()) throw new IOException("Missing Imito Wine path bridge.");
        env.put("HOME", new File(root, "home/xuser")).put("USER", "xuser")
            .put("WINEPREFIX", prefix).put("WINEARCH", "win64").put("DISPLAY", ":0")
            .put("TMPDIR", tmp).put("PREFIX", usr).put("WINELOADER", wine).put("WINESERVER", server)
            .put("WINEDLLPATH", new File(wineRoot, "lib/wine"))
            .put("PATH", new File(wineRoot, "bin") + ":/system/bin")
            .put("LD_LIBRARY_PATH", library + ":" + new File(wineRoot, "lib/wine/aarch64-unix") + ":/system/lib64")
            .put("LD_PRELOAD", shim + ":" + new File(library, "libandroid-sysvshm.so") + ":" + new File(library, "libwehavephones_fdsan.so"))
            .put("IMITO_WINE_LOADER_PHYSICAL", new File(wine).getCanonicalPath()).put("IMITO_WINE_LOADER_LOGICAL", wine)
            .put("IMITO_WINE_NTDLL_PHYSICAL", ntdll.getCanonicalPath()).put("IMITO_WINE_NTDLL_LOGICAL", ntdll)
            .put("IMITO_WINE_SERVER_PHYSICAL", server.getCanonicalPath()).put("IMITO_WINE_SERVER_LOGICAL", server)
            .put("ANDROID_SYSVSHM_SERVER", new File(tmp, ".sysvshm/SM0"))
            .put("ANDROID_ALSA_SERVER", new File(tmp, ".sound/AS0"))
            // This ALSA server supplies an fd with PREPARE. The Bionic plugin
            // must consume it and write PCM through the matching shared buffer.
            .put("ANDROID_ASERVER_USE_SHM", "true")
            .put("ALSA_CONFIG_PATH", new File(usr, "share/alsa/alsa.conf") + ":" + new File(usr, "etc/alsa/conf.d/android_aserver.conf"))
            .put("ALSA_PLUGIN_DIR", new File(library, "alsa-lib"))
            .put("OPENSSL_CONF", new File(usr, "etc/tls/openssl.cnf"))
            .put("SSL_CERT_FILE", new File(usr, "etc/tls/cert.pem"))
            .put("XDG_DATA_DIRS", new File(usr, "share")).put("XDG_CONFIG_DIRS", new File(usr, "etc/xdg"))
            // Drain runtime output without per-event tracing or account details.
            // ESYNC increases CPU use and reduces Forever throughput with this
            // ARM64EC runtime; retain server synchronization (S26 build47 test).
            .put("WINEDEBUG", "-all,err+all").put("WINEESYNC", "0").put("WINE_FDSAN_LEVEL", "off")
            // CEF checks the previous protection of its written image pages.
            // Set this explicitly for child processes; argv-based Wine detection
            // is not reliable with the Android loader's physical library names.
            .put("WINE_SIMULATE_WRITECOPY", "1")
            .put("HODLL", "libwow64fex.dll").put("FEX_MULTIBLOCK", "0")
            .put("FEX_TSOENABLED", "1").put("FEX_VECTORTSOENABLED", "1")
            .put("FEX_MEMCPYSETTSOENABLED", "1").put("FEX_HALFBARRIERTSOENABLED", "1")
            .put("FEX_X87REDUCEDPRECISION", "0")
            // FEX 2601 supports bypassing its per-thread L2 lookup tables.
            // Under Android memory pressure, keep L1 and translated code but
            // avoid the larger per-thread allocation during world loading.
            // This runtime belongs exclusively to Forever, never legacy clients.
            .put("FEX_DISABLEL2CACHE", reduceWorkingSet ? "1" : "0")
            .put("WINE_DISABLE_FULLSCREEN_HACK", "1").put("WINE_NEW_NDIS", "1")
            // Keep winedmo's PE exports loadable: Chromium imports them even when
            // no media decoder is available. Its optional Unix backend is separate.
            .put("WINEDLLOVERRIDES", "d3d9,d3d11,dxgi,d3d10core=n;winemenubuilder.exe=;mscoree,mshtml=;winepulse.drv,winegstreamer=")
            .put("PROTON_AUDIO_CONVERT", "0").put("PROTON_VIDEO_CONVERT", "0").put("PROTON_DEMUX", "0")
            .put("WINE_GST_NO_GL", "1").put("SteamGameId", "0")
            .put("MESA_SHADER_CACHE_DISABLE", "false").put("MESA_SHADER_CACHE_DIR", new File(usr, "var/cache"))
            .put("DXVK_LOG_LEVEL", "error").put("DXVK_LOG_PATH", "none").put("DXVK_HUD", "0")
            .put("WRAPPER_LAYER_PATH", library).put("WRAPPER_CACHE_PATH", new File(usr, "var/cache"))
            .put("WRAPPER_RESOURCE_TYPE", "auto").put("WRAPPER_EMULATE_BCN", "3")
            .put("WRAPPER_USE_BCN_CACHE", "0").put("WRAPPER_DISABLE_PRESENT_WAIT", "0")
            .put("ENABLE_BCN_COMPUTE", "1").put("BCN_COMPUTE_AUTO", "1");
        env.put("DXVK_CONFIG", ForeverGraphicsPolicy.runtimeConfig(ecoConfig, reduceWorkingSet));
        boolean exactPanvkTextures = false;
        boolean textureOnly;
        try {
            JSONObject hardware = measuredGraphics;
            for (java.util.Map.Entry<String, String> setting : com.winlator.wowmobile.ImitoHardwareCompatibility.turnipEnvironment(
                    hardware.optString("renderer"), android.os.Build.MANUFACTURER,
                    com.winlator.wowmobile.ImitoHardwareCompatibility.bundledTurnip(driverPath),
                    env.has("TU_DEBUG") ? env.get("TU_DEBUG") : null,
                    env.has("FD_DEV_FEATURES") ? env.get("FD_DEV_FEATURES") : null).entrySet())
                env.put(setting.getKey(), setting.getValue());
            if (com.winlator.wowmobile.ImitoHardwareCompatibility.disableWrapperBcnCompute(hardware.optInt("vkVendor")))
                env.put("ENABLE_BCN_COMPUTE", "0");
            textureOnly = ForeverGraphicsPolicy.textureOnlyLayer(hardware.optString("renderer"), driverPath == null,
                    hardware.optInt("vkVendor"), hardware.optInt("vkDevice"), hardware.optInt("vkDriver"), hardware.optInt("vkFlags"));
            boolean nativeCopies = driverPath == null && ForeverGraphicsPolicy.nativeAdrenoTextureCopies(
                    hardware.optInt("vkVendor"), hardware.optInt("vkDevice"),
                    hardware.optInt("vkDriver"), hardware.optInt("vkFlags"));
            env.put("IMITO_FOREVER_NATIVE_BC_COPY", nativeCopies ? "1" : "0");
            // r10 was validated with synchronized Present and exact PanVK block textures.
            if (panvkR10 != null || ForeverGraphicsPolicy.synchronizeWrappedPresent(hardware.optLong("vkVendor"),
                    hardware.optLong("vkDevice"), hardware.optLong("vkDriver"),
                    driverPath == null ? 0 : hardware.optLong("alternativeDriver"))) {
                env.put("MESA_VK_WSI_DEBUG", "forcesync");
                android.util.Log.i("ImitoForever", "present-profile=completed-vulkan-frame");
            }
            if (driverPath != null) {
                exactPanvkTextures = panvkR10 != null || ForeverGraphicsPolicy.exactPanvkTextures(hardware.optLong("vkVendor"),
                        hardware.optLong("vkDevice"), hardware.optLong("vkDriver"), hardware.optLong("alternativeDriver"));
                if (exactPanvkTextures) {
                    // PanVK decodes the original blocks. The wrapper's RGBA substitute
                    // cannot round-trip them when DXVK copies a texture back to a buffer.
                    env.put("WRAPPER_EMULATE_BCN", "0").put("ENABLE_BCN_COMPUTE", "0")
                            .put("PANVK_BC_MODE", "exact").put("PANVK_BC_AFRC", "0");
                }
                File driver = new File(driverPath);
                env.put("ADRENOTOOLS_DRIVER_PATH", driver.getParent() + "/")
                        .put("ADRENOTOOLS_DRIVER_NAME", driver.getName())
                        .put("ADRENOTOOLS_HOOKS_PATH", library.getPath());
            }
        } catch (IllegalStateException error) { throw new IOException(error.getMessage(), error); }
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        LinkProperties network = cm == null ? null : cm.getLinkProperties(cm.getActiveNetwork());
        if (network != null) {
            String resolver = launcherDnsAddress(network.getDnsServers());
            if (resolver != null) env.put("ANDROID_RESOLV_DNS", resolver);
        }
        File font = new File(usr, "etc/fonts/imito.conf");
        atomicText(font, "<?xml version=\"1.0\"?><!DOCTYPE fontconfig SYSTEM \"fonts.dtd\"><fontconfig><dir>" +
                new File(usr, "share/fonts") + "</dir><dir>" + new File(prefix, "drive_c/windows/Fonts") +
                "</dir><dir>/system/fonts</dir><cachedir>" + new File(root, "home/xuser/.cache/fontconfig") + "</cachedir></fontconfig>");
        env.put("FONTCONFIG_PATH", font.getParent()).put("FONTCONFIG_FILE", font);
        try {
            File icd = new File(usr, "share/vulkan/icd.d/imito-wrapper.json");
            gameDriverManifest = new JSONObject().put("file_format_version", "1.0.0").put("ICD", new JSONObject()
                    .put("library_path", new File(library, "libvulkan_wrapper.so").getPath()).put("api_version", "1.3.0")).toString();
            atomicText(icd, gameDriverManifest);
            env.put("VK_ICD_FILENAMES", icd).put("VK_LAYER_PATH", new File(usr, "share/vulkan/implicit_layer.d"));
            File compatibility = textureOnly ? new File(context.getApplicationInfo().nativeLibraryDir,
                    "libimito_forever_bcn.so") : new File(library, "libwehavephones_vulkan_compat.so");
            if (!compatibility.isFile()) throw new IOException("Missing Forever texture compatibility library.");
            android.util.Log.i("ImitoForever", "graphics-profile=" + (textureOnly ? "texture-only" : "default"));
            JSONObject layer = new JSONObject().put("name", "VK_LAYER_WEHAVEPHONES_vulkan_compat").put("type", "GLOBAL")
                    .put("library_path", compatibility.getPath())
                    .put("api_version", "1.3.0").put("implementation_version", "1").put("description", "Vulkan texture compatibility")
                    .put("functions", new JSONObject().put("vkGetInstanceProcAddr", "WeHavePhonesVulkanCompat_GetInstanceProcAddr")
                            .put("vkGetDeviceProcAddr", "WeHavePhonesVulkanCompat_GetDeviceProcAddr"))
                    .put("enable_environment", new JSONObject().put("ENABLE_WEHAVEPHONES_VULKAN_COMPAT", "1"))
                    .put("disable_environment", new JSONObject().put("DISABLE_WEHAVEPHONES_VULKAN_COMPAT", "1"));
            atomicText(new File(usr, "share/vulkan/implicit_layer.d/imito-compat.json"),
                    new JSONObject().put("file_format_version", "1.0.0").put("layer", layer).toString());
            if (exactPanvkTextures || textureOnly) env.put("ENABLE_WEHAVEPHONES_VULKAN_COMPAT", "1");
            if (panvkR10 != null) configurePanvkGuard(usr);
            env.put("WRAPPER_NO_PATCH_OPCONSTCOMP", "1");
        } catch (org.json.JSONException error) { throw new IOException("Cannot configure Forever graphics.", error); }
    }

    private void configurePanvkGuard(File usr) throws IOException, org.json.JSONException {
        String name = "VK_LAYER_IMITO_forever_panvk_guard";
        File guard = new File(context.getApplicationInfo().nativeLibraryDir, "libimito_forever_panvk_guard.so");
        JSONObject layer = new JSONObject().put("name", name).put("type", "GLOBAL").put("library_path", guard.getPath())
                .put("api_version", "1.3.0").put("implementation_version", "1").put("description", "Forever PanVK device guard")
                .put("functions", new JSONObject().put("vkGetInstanceProcAddr", "ImitoPanvkGuard_GetInstanceProcAddr")
                        .put("vkGetDeviceProcAddr", "ImitoPanvkGuard_GetDeviceProcAddr"))
                .put("enable_environment", new JSONObject().put("ENABLE_IMITO_FOREVER_PANVK_GUARD", "1"))
                .put("disable_environment", new JSONObject().put("DISABLE_IMITO_FOREVER_PANVK_GUARD", "1"));
        atomicText(new File(usr, "share/vulkan/implicit_layer.d/imito-00-panvk-guard.json"),
                new JSONObject().put("file_format_version", "1.0.0").put("layer", layer).toString());
        panvkGuardResult = File.createTempFile(".panvk-guard-", ".state", new File(root, "tmp"));
        // Discover the guard and compatibility layer through the same implicit layer chain.
        env.put("ENABLE_IMITO_FOREVER_PANVK_GUARD", "1")
                .put("IMITO_FOREVER_PANVK_R10_PATH", driverPath).put("IMITO_FOREVER_PANVK_R10_INODE", panvkR10Identity)
                .put("IMITO_FOREVER_PANVK_R10_RESULT", panvkGuardResult);
    }

    private synchronized void recordPanvkGuardResult() {
        if (panvkGuardResult == null || panvkGuardResultSeen) return;
        try (FileInputStream input = new FileInputStream(panvkGuardResult)) {
            boolean accepted = input.read() == '1';
            boolean rejected = input.read() == '1';
            panvkGuardResultSeen = accepted || rejected;
            if (accepted && !rejected)
                com.winlator.wowmobile.GameReportController.confirmForeverPanvkR10(context, reportGeneration, panvkR10);
        } catch (IOException unavailable) { /* Diagnostic marker is optional. */ }
    }

    public void start(BooleanSupplier cancelled, java.util.function.Consumer<ProgressUpdate> progress,
                      java.util.function.Consumer<String> exited) throws IOException {
        if (stopped || cancelled.getAsBoolean()) return;
        File installed = ForeverInstallation.installedLauncher(prefix);
        boolean fresh = installed == null;
        File executable = fresh ? prepareBundledLauncher(cancelled) : installed;
        boolean launcherInitialized = initializePreparedLauncher(cancelled);
        if (stopped || cancelled.getAsBoolean()) return;
        nativeEcoLimitPrepared = prepareGameSettings(true);
        // Battle.net launches the game with the environment it receives here.
        // If it starts before a download completes, keep its exact DXVK limit
        // and avoid adding a competing foreground cap during later refreshes.
        env.put("DXVK_CONFIG", ForeverGraphicsPolicy.runtimeConfig(
                ForeverGraphicsPolicy.ecoConfig(ecoEnabled, ecoFps, nativeEcoLimitPrepared), reduceWorkingSet));
        if (!launcherInitialized) prepareLauncherSettings(fresh);
        // No console or Windows desktop: open the official GUI directly. Only our
        // private, stopped prefix is edited; Battle.net owns all account data.
        try (com.winlator.core.WineRegistryEditor registry = new com.winlator.core.WineRegistryEditor(new File(prefix, "user.reg"))) {
            // The launcher uses absolute touch input and does not need cursor
            // confinement. Wine's fullscreen clipping fallback repeatedly queries
            // focus when XInput2 is unavailable. Scope this to the launcher only.
            // Imito owns placement/focus directly, without an external ICCCM
            // window manager that acknowledges WM_STATE / WM_TAKE_FOCUS.
            if (separateLauncherGraphics) {
                // #482. DXVK in the launcher's browser calls Wine Vulkan before login.
                // Keep DXVK for the game and use Wine's built-ins for the launcher.
                for (String app : new String[]{"Battle.net.exe", "Agent.exe", "BlizzardBrowser.exe",
                        "Battle.net Helper.exe", "Wow.exe", "WowClassic.exe", "Wow-arm64.exe"}) {
                    String section = "Software\\Wine\\AppDefaults\\" + app + "\\DllOverrides";
                    for (String library : new String[]{"d3d9", "d3d11", "dxgi", "d3d10core"})
                        setRegistryString(registry, section, library, app.startsWith("Wow") ? "native" : "builtin");
                }
            }
            for (String program : new String[]{"Battle.net.exe"}) {
                String section = "Software\\Wine\\AppDefaults\\" + program + "\\X11 Driver";
                setRegistryString(registry, section, "ClientSideGraphics", "N");
                setRegistryString(registry, section, "GrabPointer", "N");
                setRegistryString(registry, section, "Managed", "N");
                setRegistryString(registry, section, "UseTakeFocus", "N");
            }
            setRegistryString(registry, "Software\\Wine\\Drivers", "Audio", "alsa");
        }
        launcherStarted = android.os.SystemClock.elapsedRealtime();
        {
            // Battle.net repeatedly enumerates obsolete compressed ACM formats.
            // PCM conversion stays available. Restore before the launcher is ready
            // for Play; never change the codec list for a running game.
            launcherCodecs.prepare();
            launcherCodecsSuspended = true;
        }
        Process launch = startLauncherProcess(executable);
        activeLauncher = launch;
        // Keep observing the launcher, not just the first two minutes.
        // Only fixed state values, byte counts and rates leave the private reader.
        final long diagnosticStart = System.currentTimeMillis() - 2000;
        final ForeverAccountChoice accountChoice = new ForeverAccountChoice(prefix, accountAction);
        final ForeverLaunchRequest play = new ForeverLaunchRequest(accountAction.automaticPlay());
        Thread health = new Thread(() -> {
            String previous = "";
            ForeverDownloadProgress.Reader downloadReader = new ForeverDownloadProgress.Reader(prefix);
            long lastBytes = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid());
            long lastTime = android.os.SystemClock.elapsedRealtime(), lastData = -1, lastLog = 0;
            boolean installationWasReady = false;
            boolean loginRecoveryOffered = false;
            String previousLaunchState = "", previousLauncherSurface = "";
            String launcherStage = "loading";
            boolean externalReadyForPlay = !externalInstallation;
            boolean selectionRecorded = false;
            String confirmedForLaunch = "";
            while (!stopped && !cancelled.getAsBoolean()) {
                try {
                    Thread.sleep(3000);
                    if (stopped || cancelled.getAsBoolean()) return;
                    recordPanvkGuardResult();
                    com.winlator.wowmobile.GameSessionRecord.sampleStartup();
                    long now = android.os.SystemClock.elapsedRealtime();
                    long currentLauncherStart;
                    ForeverProgress.Reader reader;
                    synchronized (this) {
                        if (reloadingLauncher) continue;
                        currentLauncherStart = launcherStarted;
                        reader = launcherReader;
                    }
                    boolean checkingExit = gameExitWatch.needsCheck(now);
                    Boolean running = checkingExit || !gameVisible ? readGameProcess() : null;
                    ForeverLaunchRequest.GameStart gameStart =
                            play.observeGame(running, gameVisible, gameWasVisible, activityResumed, now);
                    if (gameVisible || gameStart == ForeverLaunchRequest.GameStart.EXITED || play.unanswered(now))
                        appPlayInFlight = false;
                    boolean gameEnded = checkingExit && gameExitWatch.sample(now, running);
                    if (gameEnded) {
                        // Agent.exe can outlive WoW and keep wineserver -w blocked.
                        android.util.Log.i("ImitoForever", "game-exit-confirmed");
                        exited.accept(null);
                        return;
                    }
                    boolean launcherAlive = activeLauncher.isAlive();
                    // Battle.net can close its UI after Play while Agent remains
                    // in the same Wine prefix. Keep Reload available if no game starts.
                    if (!launcherAlive && !gameWasVisible && !Boolean.TRUE.equals(running)
                            && gameStart != ForeverLaunchRequest.GameStart.WAITING && !play.awaitingGame(now)) {
                        if (reloadingLauncher || currentLauncherStart != launcherStarted) continue;
                        launcherPlayable = false;
                        play.requireManualPlay();
                        if (running == null)
                            progress.accept(new ProgressUpdate("WoW Forever has no visible game window. You can retry.",
                                    false, false, false, false, false, false, "", "", true));
                        else
                            progress.accept(new ProgressUpdate("Battle.net stopped before the game opened. Tap Reload.",
                                    false, true, false, false));
                        continue;
                    }
                    boolean inGame = gameVisible || Boolean.TRUE.equals(running);
                    ForeverProgress startup = null;
                    if (gameDriverPending) {
                        if (!inGame) {
                            try { startup = reader.poll(now, currentLauncherStart); }
                            catch (IOException unavailable) { /* A missing log must not trap the UI. */ }
                        }
                        String waiting = prepareLauncherGraphics(currentLauncherStart, now, inGame,
                                startup != null && reader.launcherGraphicsReady(currentLauncherStart));
                        if (!waiting.isEmpty()) {
                            if (reloadingLauncher || currentLauncherStart != launcherStarted || stopped) continue;
                            boolean failed = waiting.equals("driver-write-failed");
                            boolean stalled = startup != null && startup.loginPageStalled(now, currentLauncherStart);
                            boolean retry = failed || stalled || ForeverLauncherWait.offerRetry(false, false,
                                    now - currentLauncherStart);
                            progress.accept(new ProgressUpdate(stalled ? "Battle.net could not open the sign-in page. Tap Reload."
                                    : retry ? "Battle.net is taking longer than expected" : "Loading Battle.net...",
                                    false, retry, false, false, retry, stalled, "", ""));
                            if (now - lastLog >= 15000 || !waiting.equals(previousLaunchState)) {
                                String healthState = ForeverLauncherDiagnostics.withSetupRetry(
                                        ForeverLauncherDiagnostics.snapshot(prefix, diagnosticStart), previousSetupTimeout);
                                ForeverReports.launcher(context,reportGeneration,"loading",activeLauncher.isAlive(),true,
                                        retry ? ForeverLauncherDiagnostics.withLoginRecovery(healthState) : healthState,
                                        waiting,launcherSurface);
                                previousLaunchState = waiting;
                                lastLog = now;
                            }
                            continue;
                        }
                    }
                    // A manual native Play is the confirmation. Read its final
                    // selection once (it may have changed since the last poll),
                    // then stop polling launcher files throughout the game.
                    if (!selectionRecorded && (gameVisible || Boolean.TRUE.equals(running))) {
                        selectionRecorded = true;
                        String finalSelection = reader.poll(now, currentLauncherStart).selectedAccountHash();
                        if (!play.dispatched() || confirmedForLaunch.equals(finalSelection))
                            accountChoice.rememberManualPlay(finalSelection);
                    }
                    // Launcher log and directory polling has no value during play.
                    if (gameVisible) { restoreLauncherCodecs(); continue; }
                    if (gameStart == ForeverLaunchRequest.GameStart.WAITING || gameStart == ForeverLaunchRequest.GameStart.LATE
                            || gameStart == ForeverLaunchRequest.GameStart.UNKNOWN) {
                        boolean gameWithoutWindow = gameStart != ForeverLaunchRequest.GameStart.WAITING;
                        if (reloadingLauncher || currentLauncherStart != launcherStarted) continue;
                        String message = gameStart == ForeverLaunchRequest.GameStart.LATE
                                ? "WoW Forever is running, but no game window has appeared."
                                : gameWithoutWindow ? "WoW Forever has no visible game window. You can retry."
                                : "Starting WoW Forever...";
                        progress.accept(new ProgressUpdate(message, false, false, !gameWithoutWindow, false,
                                false, false, "", "", gameWithoutWindow));
                        try { restoreLauncherCodecs(); }
                        catch (IOException error) { android.util.Log.w("ImitoForever", "launcher-audio-restore-unavailable"); }
                        String state = gameWithoutWindow ? "play-unanswered" : play.dispatched() ? "play-dispatched" : "playable";
                        String surface = launcherSurface;
                        if (!state.equals(previousLaunchState) || !surface.equals(previousLauncherSurface) || now - lastLog >= 15000) {
                            ForeverReports.launcher(context, reportGeneration, launcherStage, activeLauncher.isAlive(), true,
                                    ForeverLauncherDiagnostics.snapshot(prefix, diagnosticStart), state, surface);
                            if (gameWithoutWindow && !"play-unanswered".equals(previousLaunchState))
                                android.util.Log.w("ImitoForever", "game-process-without-viewport");
                            previousLaunchState = state;
                            previousLauncherSurface = surface;
                            lastLog = now;
                        }
                        continue;
                    }
                    long bytes = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid());
                    long received = bytes >= 0 && lastBytes >= 0 ? Math.max(0, bytes - lastBytes) : 0;
                    double rate = received * 1000.0 / Math.max(1, now - lastTime);
                    long data = ForeverProgress.dataBytes(prefix);
                    ForeverProgress state = startup != null ? startup : reader.poll(now, currentLauncherStart);
                    launcherStage = state.loginForm ? "login" : state.signedIn ? "signed_in" : "loading";
                    if (reloadingLauncher || currentLauncherStart != launcherStarted) continue;
                    launcherPlayable = launcherAlive && ForeverLaunchRequest.canRequest(state);
                    accountChoice.observe(state, now);
                    // Choosing another account is a manual launcher visit. Do not
                    // intercept its dropdown change with auto-Play, even if it
                    // returns to our remembered licence. Native Play persists the
                    // launcher's selection before the next ordinary startup.
                    if (manualAccountChoice.get()) play.requireManualPlay();
                    if (!confirmedForLaunch.equals(state.selectedAccountHash())) confirmedForLaunch = "";
                    String requestedAccount = accountConfirmation.getAndSet("");
                    if (accountChoice.accepts(requestedAccount, now)) confirmedForLaunch = requestedAccount;
                    play.setAccountReady(accountChoice.matches(state.selectedAccountHash()) ||
                            !confirmedForLaunch.isEmpty() && confirmedForLaunch.equals(state.selectedAccountHash()));
                    // Use the launcher's own fresh signed-in / playable state.
                    // It retains authentication, licence checks, updates and account choice.
                    // Never launch a game executable directly or extract its login token.
                    ForeverDownloadProgress download = downloadReader.poll(now);
                    if (download != null) play.setDownloadPaused(download.paused && !download.complete);
                    File officialLauncher = null;
                    if (launcherAlive && activityResumed && Boolean.FALSE.equals(running) && play.readyForDispatch(state, now)) {
                        if (!externalReadyForPlay) externalReadyForPlay = externalArm64Ready();
                        if (externalReadyForPlay) officialLauncher = ForeverInstallation.installedLauncher(prefix);
                    }
                    if (officialLauncher != null) {
                        File target = officialLauncher;
                        try { play.dispatch(state, false, now, () -> dispatchPlay(target, cancelled, currentLauncherStart)); }
                        catch (IOException error) { android.util.Log.w("ImitoForever", "automatic-play-dispatch-failed"); }
                    } else if (!reloadingLauncher && (state.loginForm || state.signedIn)) {
                        try { restoreLauncherCodecs(); }
                        catch (IOException error) { android.util.Log.w("ImitoForever", "launcher-audio-restore-unavailable"); }
                    }
                    ForeverAgentProgress agent = ForeverAgentProgress.read(prefix);
                    // Both product.db and InstallState are checkpoints. Only a fresh
                    // official /update/wowf response can supply the live percentage.
                    double fraction = download == null || (download.remaining == 0 && !download.complete) ? -1 : download.fraction;
                    String percent = fraction < 0 ? "" : String.format(java.util.Locale.ROOT, " \u00b7 %d%%", (int)(fraction * 100));
                    if (download != null) rate = download.rate;
                    // Battle.net also downloads news/images under this Android UID.
                    // Those bytes alone are not evidence of a game download.
                    boolean transfer = download != null ? download.rate > 0 && !download.complete && !download.paused
                            : lastData >= 0 && data > lastData;
                    // Reload only the prepared launcher UI; do not interrupt downloads.
                    boolean loginPageStalled = !reloadingLauncher && currentLauncherStart == launcherStarted && !transfer &&
                            state.loginPageStalled(now, currentLauncherStart);
                    boolean slow = !reloadingLauncher && (loginPageStalled || ForeverLauncherWait.offerRetry(false,
                            state.signedIn || state.loginForm, now - currentLauncherStart));
                    String message;
                    boolean launching = play.awaitingGame(now) && ForeverLaunchRequest.canRequest(state);
                    if (launching) message = "Starting WoW Forever...";
                    else if (loginPageStalled) message = "Battle.net could not open the sign-in page. Tap Reload.";
                    else if (state.failed) message = "WoW Forever update needs attention" + (state.errorCode.isEmpty() ? "" : " (" + state.errorCode + ")");
                    else if (state.operation.equals("Repair")) message = "WoW Forever \u00b7 " + state.operationLabel();
                    else if ((state.operation.equals("Install") || state.operation.equals("Update")) &&
                            state.stage.equals("Complete"))
                        message = "WoW Forever \u00b7 Finishing installation...";
                    else if (download != null && download.paused) message = "WoW Forever \u00b7 Download paused" + percent;
                    else if (transfer) message = String.format(java.util.Locale.ROOT,
                            "%s%s \u00b7 %.1f MB/s", state.signedIn ? "Downloading WoW Forever" :
                                    state.loginForm ? "Sign in \u00b7 Game download active" : "Battle.net loading \u00b7 Download active", percent, rate / 1000000);
                    else if (state.ready() && ((download != null && download.complete) || (agent != null && agent.complete))) message = "WoW Forever \u00b7 Installed";
                    else if (state.loginForm) message = "Sign in to Battle.net";
                    else if (state.awaitingInstall(data, download != null ||
                            (agent != null && agent.hasInstallProgressSince(diagnosticStart))))
                        message = "In Battle.net, choose Install or check your WoW Forever access.";
                    // The launcher initializes an Install operation before the
                    // first sign-in. It is not evidence of a game download.
                    else if (state.signedIn && (state.operation.equals("Install") || state.operation.equals("Update") || state.operation.equals("Repair")))
                        message = "WoW Forever \u00b7 " + state.operationLabel() +
                                percent;
                    else if (state.signedIn) message = "Battle.net \u00b7 Checking WoW Forever";
                    else message = slow ? "Battle.net is taking longer than expected" : "Loading Battle.net...";
                    if ((accountAction == ForeverAccountAction.SWITCH_WOW_ACCOUNT || accountAction == ForeverAccountAction.SIGN_OUT ||
                            accountAction == ForeverAccountAction.PLAY && !accountChoice.matches(state.selectedAccountHash()))
                            && state.ready() && !launching)
                        message = accountAction.readyHint();
                    boolean dispatchFailed = play.dispatchFailed();
                    boolean unanswered = play.unanswered(now);
                    if (gameStart == ForeverLaunchRequest.GameStart.EXITED)
                        message = "WoW Forever closed before its window opened. Try Play in Battle.net.";
                    else if ((dispatchFailed || unanswered) && ForeverLaunchRequest.canRequest(state))
                        message = "Could not start WoW Forever automatically. Try Play in Battle.net.";
                    String offeredAccount = accountAction == ForeverAccountAction.PLAY && !manualAccountChoice.get() &&
                            gameStart != ForeverLaunchRequest.GameStart.EXITED &&
                            !launching && !play.dispatched() && !dispatchFailed
                            ? accountChoice.offer(now) : "";
                    progress.accept(new ProgressUpdate(message, state.loginForm || state.signedIn, slow, launching,
                            fresh || state.loadingPage || (unanswered && !reloadingLauncher),
                            !state.signedIn && (state.loginForm || state.loadingPage || fresh || slow), loginPageStalled,
                            offeredAccount, offeredAccount.isEmpty() ? "" : accountChoice.label()));
                    if (state.ready() && !installationWasReady) inspectCompletedInstallation(officialLauncher == null);
                    installationWasReady = state.ready();
                    String launchState;
                    if (reloadingLauncher) launchState = "reloading";
                    else if (unanswered || gameStart == ForeverLaunchRequest.GameStart.EXITED) launchState = "play-unanswered";
                    else if (dispatchFailed) launchState = "play-dispatch-failed";
                    else if (play.dispatched()) launchState = "play-dispatched";
                    else if (slow) launchState = "login-retry-available";
                    else if (ForeverLaunchRequest.canRequest(state))
                        launchState = state.mainWindowReady ? "playable" : "waiting-for-main-window";
                    else launchState = "waiting";
                    String surface = launcherSurface;
                    if (now - lastLog >= 15000 || !launchState.equals(previousLaunchState)
                            || !surface.equals(previousLauncherSurface)) {
                        loginRecoveryOffered |= slow;
                        String current = state.summary() + ",game-data-bytes=" + data + ",rx-bytes-per-second=" + (long)rate +
                                ",agent-progress=" + (agent == null ? -1 : agent.fraction) + (agent == null ? "" : ",agent-total=" + agent.totalBytes +
                                ",agent-remaining=" + agent.remainingBytes + ",agent-complete=" + agent.complete +
                                ",agent-age-seconds=" + Math.max(0, (System.currentTimeMillis() - agent.modified) / 1000));
                        android.util.Log.w("ImitoForever", "progress=" + current);
                        String healthState = ForeverLauncherDiagnostics.snapshot(prefix, diagnosticStart);
                        if (!state.loginForm && !state.signedIn)
                            healthState = ForeverLauncherDiagnostics.withSetupRetry(healthState, previousSetupTimeout);
                        if (loginRecoveryOffered) healthState = ForeverLauncherDiagnostics.withLoginRecovery(healthState);
                        ForeverReports.launcher(context,reportGeneration,
                                launcherStage,
                                activeLauncher.isAlive(),true,healthState,launchState,surface);
                        if (!healthState.equals(previous)) android.util.Log.w("ImitoForever", healthState);
                        android.util.Log.w("ImitoForever", download == null ? "live-progress=unavailable" : download.summary());
                        previous = healthState; previousLaunchState = launchState;
                        previousLauncherSurface = surface; lastLog = now;
                    }
                    lastBytes = bytes; lastTime = now; lastData = data;
                } catch (InterruptedException error) { Thread.currentThread().interrupt(); return; }
                catch (IOException error) { android.util.Log.w("ImitoForever", "launcher-health-unavailable"); }
            }
        }, "ForeverHealth");
        health.setDaemon(true); health.start();
        Thread watcher = new Thread(() -> {
            int status = -1;
            try {
                status = ForeverLauncherWait.await(() -> activeLauncher, () -> reloadingLauncher,
                        () -> stopped || cancelled.getAsBoolean(),
                        () -> exec(new File(wineRoot, "bin/wineserver"), "-w"), this::claimLauncherExit);
                android.util.Log.i("ImitoForever", "launcher_exit=" + status);
            } catch (IOException error) { android.util.Log.w("ImitoForever", "session_wait_failed"); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); return; }
            if (!stopped && !cancelled.getAsBoolean()) {
                com.winlator.wowmobile.GameStartupRecord.ended(context, status, gameWasVisible);
                if (status != 0) android.util.Log.w("ImitoForever", "launcher-exit=" + status);
                exited.accept(startupError != null ? startupError :
                        status == 0 || gameWasVisible ? null : "The Forever runtime stopped (code " + status + ").");
            }
        }, "ForeverSession");
        watcher.setDaemon(true);
        watcher.start();
    }

    private synchronized boolean dispatchPlay(File launcher, BooleanSupplier cancelled, long started) throws IOException {
        if (stopped || reloadingLauncher || started != launcherStarted || gameDriverPending || !activityResumed ||
                cancelled.getAsBoolean() || gameVisible || manualAccountChoice.get() || !activeLauncher.isAlive())
            return false;
        Boolean running = readGameProcess();
        if (!Boolean.FALSE.equals(running)) return false;
        restoreLauncherCodecs();
        prepareGameSettings(nativeEcoLimitPrepared);
        if (!Boolean.FALSE.equals(readGameProcess())) return false;
        // Claim the launcher before the final cancellation check. A native tap
        // that won the race has already set manualAccountChoice.
        if (!claimAppPlayInput()) return false;
        boolean sent = false;
        try {
            if (cancelled.getAsBoolean() || gameVisible || manualAccountChoice.get() || !activityResumed
                    || !activeLauncher.isAlive()) return false;
            exec(new File(wineRoot, "bin/wine"), windowsPath(launcher), ForeverLaunchRequest.COMMAND);
            sent = true;
            return true;
        } finally {
            if (!sent) appPlayInFlight = false;
        }
    }

    /** Read metadata and PE headers only; Blizzard's own repair verifies game content. */
    private boolean externalArm64Ready() {
        try {
            return ForeverInstallation.inspectExisting(new File(prefix,
                    "drive_c/Program Files (x86)/World of Warcraft")).executable!=null;
        }catch(IOException|SecurityException incomplete){return false;}
    }

    /** Read metadata and PE headers only; Blizzard's own repair verifies game content. */
    private void inspectCompletedInstallation(boolean refreshSettings) {
        File installed = new File(prefix, "drive_c/Program Files (x86)/World of Warcraft");
        for (String region : new String[]{"eu", "us", "kr", "tw", "cn"}) {
            ForeverInstallation game;
            try {
                game = ForeverInstallation.inspect(installed, region);
            } catch (IOException ignored) { continue; }
            if (refreshSettings && !gameIsRunning()) {
                try { prepareGameSettings(nativeEcoLimitPrepared); }
                catch (IOException error) { android.util.Log.w("ImitoForever", "game-settings-refresh-unavailable"); }
            }
            android.util.Log.i("ImitoForever", "installation-recognized=ARM64,version=" + game.build.version);
            return;
        }
        android.util.Log.w("ImitoForever", "installation-recognition-failed");
    }

    private boolean prepareGameSettings(boolean allowNativeEcoLimit) throws IOException {
        File game = new File(prefix, "drive_c/Program Files (x86)/World of Warcraft/" + ForeverInstallation.FLAVOR);
        File executable = ForeverInstallation.findExecutable(game);
        if (executable == null || !executable.isFile()) return false;
        if(externalInstallation){
            try{ForeverInstallation.validateArm64Executable(executable);}catch(IOException incomplete){return false;}
        }
        new com.winlator.wowmobile.dualdisplay.DualHudCanvasStore(game).restore();
        ForeverTouchInstaller.install(context.getAssets(), game);
        com.winlator.wowmobile.WrathRTDisplayPolicy display = com.winlator.wowmobile.WrathRTHardware.display(context);
        File displayFile = new File(game, "Interface/AddOns/WoWImito/Display.lua").getCanonicalFile();
        if (!displayFile.toPath().startsWith(game.getCanonicalFile().toPath()))
            throw new IOException("Forever display settings point outside the game folder.");
        ForeverGeneratedText.write(displayFile, display.lua("WoWImito.Display", 480) +
                com.winlator.wowmobile.dualdisplay.DualDisplayController.addonConfig(context,"WoWImito.Display") +
                com.winlator.wowmobile.ImitoLanguage.addonConfig(context,"WoWImito.Display"));
        com.winlator.wowmobile.ImitoLanguageAssets.configure(context,game,"WoWImito");
        File ecoFile = new File(displayFile.getParentFile(), "EcoSession.lua").getCanonicalFile();
        if (!ecoFile.toPath().startsWith(game.getCanonicalFile().toPath()))
            throw new IOException("Unsafe Forever Eco addon path.");
        android.util.Log.i("ImitoForever", "touch-package-ready");
        File settings = new File(game, "WTF/Config.wtf").getCanonicalFile();
        if (!settings.toPath().startsWith(game.getCanonicalFile().toPath()))
            throw new IOException("Forever settings point outside the game folder.");
        String before = "";
        if (settings.isFile()) try (InputStream input = new FileInputStream(settings)) {
            before = new String(readBounded(input, 1024 * 1024), StandardCharsets.UTF_8);
        }
        android.content.SharedPreferences graphicsDefaults = context.getSharedPreferences("forever_graphics_defaults", 0);
        boolean constrained = isMemoryConstrained();
        String after = ForeverGameSettings.configure(before, display, constrained);
        boolean seedLowest = before.isEmpty() || !graphicsDefaults.getBoolean("lowest_defaults_v1", false);
        after = ForeverGameSettings.lowestDefaults(after, seedLowest);
        if (!after.equals(before)) { mkdir(settings.getParentFile()); atomicText(settings, after); }
        if (seedLowest) graphicsDefaults.edit().putBoolean("lowest_defaults_v1", true).commit();
        // Do not reapply addon defaults after login: renderer-affecting defaults
        // are already in the file, and later player settings must be preserved.
        ForeverGeneratedText.write(ecoFile, "WoWImitoForever.EcoEnabled = " + ecoEnabled +
                "\nWoWImitoForever.EcoSceneScale = " + ecoSceneScale +
                "\nWoWImitoForever.LowestDefaultsPrepared = true\n");
        boolean nativeLimitPrepared = ecoEnabled && ecoSettings.apply(ecoSceneScale, ecoFps, allowNativeEcoLimit);
        com.winlator.wowmobile.dualdisplay.DualHudLaunch.apply(game, dualHudPlan);
        return nativeLimitPrepared;
    }

    private boolean prepareLauncherSettings(boolean fresh) {
        boolean foundProfile = false, retry = false;
        try {
            File users = new File(prefix, "drive_c/users").getCanonicalFile();
            File[] profiles = users.listFiles(File::isDirectory);
            if (profiles == null) return false;
            for (int i = 0; i < Math.min(profiles.length, 16); i++) {
                try {
                    File file = new File(profiles[i], "AppData/Roaming/Battle.net/Battle.net.config").getCanonicalFile();
                    if (!file.toPath().startsWith(users.toPath())) continue;
                    String before;
                    if (file.isFile()) {
                        try (InputStream input = new FileInputStream(file)) {
                            before = new String(readBounded(input, 1024 * 1024), StandardCharsets.UTF_8);
                        }
                    } else if (profiles[i].getName().equals("xuser") && !file.exists()) {
                        // The new private Wine account has no launcher preferences yet.
                        before = "{}";
                    } else continue;
                    foundProfile = true;
                    String after = ForeverBattleNetSettings.configure(before, fresh);
                    if (!after.equals(before)) { mkdir(file.getParentFile()); atomicText(file, after); }
                } catch (org.json.JSONException unsupported) {
                    // Config.wtf still selects D3D11 if the launcher format changes.
                    android.util.Log.w("ImitoForever", "launcher-settings-left-unchanged");
                } catch (IOException unavailable) {
                    retry = true;
                    android.util.Log.w("ImitoForever", "launcher-settings-left-unchanged");
                }
            }
        } catch (IOException unavailable) {
            android.util.Log.w("ImitoForever", "launcher-settings-unavailable");
            return false;
        }
        return foundProfile && !retry;
    }

    private synchronized boolean claimLauncherExit(Process observed) {
        if (stopped || reloadingLauncher || observed != activeLauncher || !gameWasVisible || gameVisible) return false;
        launcherExitClaimed = true;
        return true;
    }

    /** Restart only the launcher's UI. Agent.exe and its download remain alive. */
    public void reloadLauncher() throws IOException {
        synchronized (this) {
            if (stopped || reloadingLauncher || launcherExitClaimed) return;
            reloadingLauncher = true;
            launcherPlayable = false;
        }
        try {
            if (gameIsRunning()) throw new IOException("Close WoW Forever before reloading Battle.net.");
            File installed = ForeverInstallation.installedLauncher(prefix);
            boolean fresh = installed == null;
            Process previous = activeLauncher;
            if (previous != null && (previous.isAlive() || "visible".equals(launcherSurface)
                    || "viewable-covered".equals(launcherSurface))) {
                Process close = exec(new File(wineRoot, "bin/wine"), "C:\\windows\\system32\\taskkill.exe", "/F", "/IM",
                        fresh ? "Battle.net-Setup.exe" : "Battle.net.exe");
                if (!ForeverLauncherWait.stopForReload(close, null, 15000, 3000) ||
                        (close.exitValue() != 0 && previous.isAlive()) ||
                        !previous.waitFor(3, TimeUnit.SECONDS))
                    throw new IOException("Battle.net did not close in time. The download has been left running.");
            }
            if (stopped) return;
            if (gameIsRunning()) throw new IOException("Close WoW Forever before reloading Battle.net.");
            if (fresh) {
                installed = ForeverInstallation.installedLauncher(prefix);
                if (installed == null) installed = prepareBundledLauncher(() -> stopped);
            }
            boolean launcherInitialized = initializePreparedLauncher(() -> stopped);
            launcherStarted = android.os.SystemClock.elapsedRealtime();
            if (!launcherInitialized) prepareLauncherSettings(fresh);
            launcherCodecs.prepare();
            launcherCodecsSuspended = true;
            startupError = null;
            activeLauncher = startLauncherProcess(installed);
            appPlayInFlight = false;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt(); throw new IOException("Battle.net reload interrupted.");
        } finally { reloadingLauncher = false; }
    }

    private File prepareBundledLauncher(BooleanSupplier cancelled) throws IOException {
        File installed = ForeverInstallation.installedLauncher(prefix);
        if (installed != null) return installed;
        // Detect an unfinished installer left by older app versions only for recovery.
        boolean interruptedSetup = new File(prefix, "drive_c/Battle.net-Setup.exe").exists() ||
                new File(prefix, "drive_c/Program Files (x86)/Battle.net").exists() ||
                new File(prefix, "drive_c/Program Files/Battle.net").exists() ||
                new File(prefix, "drive_c/ProgramData/Battle.net/Agent").exists();
        if (interruptedSetup) {
            // An installer/Agent can otherwise keep writing while the replacement
            // is staged. This is limited to an incomplete launcher in this private
            // prefix; a healthy installed launcher never enters this branch.
            if (gameIsRunning()) throw new IOException("Close WoW Forever before reloading Battle.net.");
            try {
                stopPreparedServer(cancelled);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt(); throw new IOException("Battle.net reload interrupted.");
            }
        }
        // Installed launchers are checked again inside prepare, before any asset is
        // opened. Recovery never imports registry, cookies, account or game data.
        // Keep a retry marker until Wine's first-boot work has finished. A crash
        // after publishing the files must not skip initialization on the next run.
        atomicText(new File(prefix, ".imito-bnet-initializing-1"), "1");
        return ForeverLauncherBundle.prepare(prefix,
                name -> name.equals("launcher.zip")
                        ? new com.github.luben.zstd.ZstdInputStream(context.getAssets().open(ASSET + "battlenet/launcher.zip.zst"))
                        : context.getAssets().open(ASSET + "battlenet/" + name),
                () -> stopped || cancelled.getAsBoolean());
    }

    private boolean initializePreparedLauncher(BooleanSupplier cancelled) throws IOException {
        File pending = new File(prefix, ".imito-bnet-initializing-1");
        if (!pending.isFile()) return false;
        if (stopped || cancelled.getAsBoolean()) throw new IOException("Battle.net preparation cancelled.");
        String preferencesStage = "preferences";
        boolean preferencesPending;
        try (InputStream input = new FileInputStream(pending)) {
            preferencesPending = preferencesStage.equals(new String(readBounded(input, 16), StandardCharsets.UTF_8));
        }
        try {
            if (!preferencesPending) {
                // Finish Wine's first boot before the launcher changes codecs or starts CEF.
                Process boot = exec(new File(wineRoot, "bin/wine"), "wineboot.exe", "--init");
                waitPreparedProcess(boot, 90, cancelled, true, "wineboot");
                stopPreparedServer(cancelled);
                // Repair the font mapping after Wine has flushed the registry changes from its INF.
                prepareLauncherFonts(new File(prefix, "drive_c/windows/Fonts"));
                atomicText(pending, preferencesStage);
            }
            if (stopped || cancelled.getAsBoolean()) throw new IOException("Battle.net preparation cancelled.");
            // A later launch can retry transient settings errors without running wineboot again.
            if (prepareLauncherSettings(true)) java.nio.file.Files.delete(pending.toPath());
            return true;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt(); throw new IOException("Battle.net preparation interrupted.");
        }
    }

    private void stopPreparedServer(BooleanSupplier cancelled) throws IOException, InterruptedException {
        // Wine returns 1 for -k when there is no server to kill. The authoritative
        // stopped/registry-flushed condition is a successful bounded -w, which
        // also handles a server that has already exited after an interrupted setup.
        Process close = exec(new File(wineRoot, "bin/wineserver"), "-k");
        waitPreparedProcess(close, 10, cancelled, false, "wineserver-stop");
        Process flush = exec(new File(wineRoot, "bin/wineserver"), "-w");
        waitPreparedProcess(flush, 15, cancelled, true, "wineserver-wait");
    }

    private void waitPreparedProcess(Process process, int seconds, BooleanSupplier cancelled, boolean requireSuccess,
                                     String stage)
            throws IOException, InterruptedException {
        try {
            for (int i = 0; i < seconds; i++) {
                if (stopped || cancelled.getAsBoolean()) throw new IOException("Battle.net preparation cancelled.");
                if (process.waitFor(1, TimeUnit.SECONDS)) {
                    if (requireSuccess && process.exitValue() != 0) throw new IOException("Battle.net environment initialization failed.");
                    return;
                }
            }
        } finally { if (process.isAlive()) process.destroyForcibly(); }
        String event = "initialization-timeout=" + stage;
        timedOutStage = stage;
        android.util.Log.w("ImitoForever", event);
        Process launcher = activeLauncher;
        ForeverReports.launcher(context, reportGeneration, "setup", launcher != null && launcher.isAlive(),
                ForeverInstallation.installedLauncher(prefix) != null, "launcher-logs=none,events=" + event);
        throw new IOException(SETUP_TIMEOUT);
    }

    private void addLauncherMemoryOptions(List<String> args) {
        if (reduceWorkingSet) args.add("--renderer-process-limit=2");
    }

    private File launcherDriverFile() {
        return new File(root, ".imito-forever-launcher-icd.json");
    }

    boolean launcherGraphicsBlocked() {
        return separateLauncherGraphics && (gameDriverPending || reloadingLauncher);
    }

    // Both the native Play button and automatic Play inherit this manifest.
    // On a changed log format, a visible launcher can still be used manually
    // at the usual retry threshold. This does not grant automatic Play.
    private synchronized String prepareLauncherGraphics(long started, long now, boolean inGame, boolean ready) {
        if (stopped || reloadingLauncher || started != launcherStarted) return "driver-waiting";
        if (!gameDriverPending) return "";
        boolean window = "viewable-covered".equals(launcherSurface) || "visible".equals(launcherSurface);
        if (!ready && !inGame && !(window && ForeverLauncherWait.offerRetry(false, false, now - started)))
            return "driver-waiting";
        try {
            publishGameDriver(started);
            return "";
        } catch (IOException failed) {
            return "driver-write-failed";
        }
    }

    private synchronized void publishGameDriver(long started) throws IOException {
        if (!gameDriverPending || stopped || reloadingLauncher || started != launcherStarted) return;
        atomicText(launcherDriverFile(), gameDriverManifest);
        gameDriverPending = false;
    }

    private synchronized Process startLauncherProcess(File executable) throws IOException {
        if (stopped) throw new IOException("Battle.net reload interrupted.");
        try { launcherReader = ForeverProgress.Reader.beforeLaunch(prefix, launcherStarted); }
        catch (IOException unavailable) { launcherReader = new ForeverProgress.Reader(prefix, System.currentTimeMillis()); }
        if (separateLauncherGraphics) {
            // Battle.net passes its environment to newly started game processes.
            // Leave this private path absent until the current login page is ready.
            Files.deleteIfExists(launcherDriverFile().toPath());
            gameDriverPending = true;
        }
        List<String> args = new ArrayList<>(java.util.Arrays.asList(windowsPath(executable),
                "--disable-gpu", "--enable-features=NetworkServiceInProcess2", "--runonstartup=false"));
        addLauncherMemoryOptions(args);
        args.add("--game=wowf");
        return exec(new File(wineRoot, "bin/wine"), args.toArray(new String[0]));
    }

    private boolean isMemoryConstrained() {
        android.app.ActivityManager manager = (android.app.ActivityManager)
                context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return false;
        android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        return ForeverRequirements.preferLowerResolution(memory.totalMem);
    }

    private boolean gameIsRunning() {
        // File edits, launcher reloads and shutdown require positive evidence
        // that the game has exited. The launcher UI can continue while unknown.
        return !Boolean.FALSE.equals(readGameProcess());
    }

    private Boolean readGameProcess() {
        File[] processes;
        try {
            processes = new File("/proc").listFiles(file -> file.getName().matches("[0-9]+"));
        } catch (SecurityException unavailable) { return null; }
        if (processes == null) return null;
        boolean unreadable = false;
        for (File process : processes) {
            try {
                if (Os.stat(process.getPath()).st_uid != android.os.Process.myUid()) continue;
                // Read argv[0] only. Arguments can contain an official authentication token.
                try (InputStream input = new FileInputStream(new File(process, "cmdline"))) {
                    StringBuilder executable = new StringBuilder();
                    for (int i = 0; i < 1024; i++) { int value = input.read(); if (value <= 0) break; executable.append((char)value); }
                    String name = executable.toString().replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
                    name = name.substring(name.lastIndexOf('/') + 1);
                    if (name.equals("wow.exe") || name.equals("wow-arm64.exe") || name.equals("wowclassic.exe")) return true;
                }
            } catch (IOException ignored) {
                // A process can exit between stat and opening cmdline.
                if (process.exists()) unreadable = true;
            } catch (SecurityException denied) {
                unreadable = true;
            } catch (android.system.ErrnoException ignored) { }
        }
        return unreadable ? null : Boolean.FALSE;
    }

    private synchronized Process exec(File executable, String... args) throws IOException {
        if (stopped) throw new IOException("Session stopped.");
        List<String> command = new ArrayList<>(); command.add(executable.getPath());
        java.util.Collections.addAll(command, args);
        ProcessBuilder builder = new ProcessBuilder(command).directory(root).redirectErrorStream(true);
        builder.environment().clear();
        for (String key : env) builder.environment().put(key, env.get(key));
        if (separateLauncherGraphics && executable.equals(new File(wineRoot, "bin/wine"))) {
            if (args.length == 2 && "wineboot.exe".equals(args[0]) && "--init".equals(args[1])) {
                builder.environment().put("VK_ICD_FILENAMES", "/dev/null");
            } else if (args.length > 1 && ("--game=wowf".equals(args[args.length - 1])
                    || ForeverLaunchRequest.COMMAND.equals(args[args.length - 1]))) {
                builder.environment().put("VK_ICD_FILENAMES", launcherDriverFile().getAbsolutePath());
                // An environment override has higher priority than Wine AppDefaults.
                builder.environment().put("WINEDLLOVERRIDES", env.get("WINEDLLOVERRIDES")
                        .replace("d3d9,d3d11,dxgi,d3d10core=n;", ""));
            }
        }
        Process process = builder.start(); children.add(process);
        drain(process);
        return process;
    }

    private void drain(Process process) {
        Thread reader = new Thread(() -> {
            // Always drain pipes, but never log arbitrary launcher output, URLs or account tokens.
            try (InputStream input = process.getInputStream()) {
                ForeverOutputLines.read(input, line -> {
                    if (!stopped) ForeverReports.accept(context, reportGeneration, line);
                    String nativeEvent = ForeverLauncherDiagnostics.nativeCategory(line);
                    if (nativeEvent != null) {
                        if (nativeEvents.size() < 32 && nativeEvents.add(nativeEvent))
                            android.util.Log.w("ImitoForever", nativeEvent);
                    }
                    String category = ForeverStartupError.classify(line);
                    if (category != null && !category.equals(startupError)) {
                        startupError = category;
                        android.util.Log.w("ImitoForever", category);
                    }
                });
            } catch (IOException ignored) { }
        }, "ForeverOutput");
        reader.setDaemon(true); reader.start();
    }

    boolean stop(boolean verifyForRetry) {
        List<Process> owned;
        boolean closed = false;
        synchronized (this) {
            if (stopped) return false;
            try { restoreLauncherCodecs(); }
            catch (IOException error) { android.util.Log.w("ImitoForever", "launcher-audio-restore-unavailable"); }
            String closeOutcome="no-running-game";
            try {
                // Closing through Android must give WoW the same opportunity
                // to flush Config.wtf and addon settings as its native Quit.
                // Wine taskkill without /F posts WM_CLOSE; it does not kill it.
                if (gameIsRunning()) {
                    Process close = exec(new File(wineRoot, "bin/wine"),
                            "C:\\windows\\system32\\taskkill.exe", "/IM", "Wow.exe",
                            "/IM", "WowClassic.exe", "/IM", "Wow-arm64.exe");
                    if (!close.waitFor(5, TimeUnit.SECONDS)) close.destroyForcibly();
                    long deadline = android.os.SystemClock.elapsedRealtime() + 30000;
                    while (gameIsRunning() && android.os.SystemClock.elapsedRealtime() < deadline)
                        Thread.sleep(250);
                    Boolean running=readGameProcess();
                    if(running==null) {
                        closeOutcome="close-unavailable";
                        android.util.Log.w("ImitoForever", "game-close-unavailable");
                    } else {
                        closeOutcome=running?"close-timeout":"process-exited";
                        android.util.Log.i("ImitoForever", running?"game-close-timeout":"game-close-complete");
                    }
                }
            } catch (IOException error) {
                closeOutcome="close-unavailable";
                android.util.Log.w("ImitoForever", "game-close-unavailable");
            } catch (InterruptedException error) {
                closeOutcome="close-interrupted";
                Thread.currentThread().interrupt();
            }
            ForeverReports.finish(context,reportGeneration,closeOutcome);
            // Always tear down the private server, even if WM_CLOSE failed.
            try {
                Process shutdown = exec(new File(wineRoot, "bin/wineserver"), "-k");
                if (!shutdown.waitFor(8, TimeUnit.SECONDS)) shutdown.destroyForcibly();
                if (verifyForRetry) {
                    Process wait = exec(new File(wineRoot, "bin/wineserver"), "-w");
                    try { closed = wait.waitFor(5, TimeUnit.SECONDS) && wait.exitValue() == 0; }
                    finally { if (wait.isAlive()) wait.destroyForcibly(); }
                }
            } catch (IOException ignored) { }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
            stopped = true; owned = new ArrayList<>(children); children.clear();
        }
        for (Process process : owned) if (process.isAlive()) process.destroyForcibly();
        recordPanvkGuardResult();
        if (panvkGuardResult != null) try { Files.deleteIfExists(panvkGuardResult.toPath()); }
        catch (IOException ignored) { }
        try { if (ecoSettings != null) ecoSettings.restore(); }
        catch (IOException error) { android.util.Log.w("ImitoForever", "eco-settings-restore-pending"); }
        return closed;
    }

    private synchronized void restoreLauncherCodecs() throws IOException {
        if (!launcherCodecsSuspended) return;
        launcherCodecs.restore();
        launcherCodecsSuspended = false;
    }

    private String windowsPath(File file) {
        java.nio.file.Path drive = new File(prefix, "drive_c").toPath().toAbsolutePath().normalize();
        java.nio.file.Path path = file.toPath().toAbsolutePath().normalize();
        if (!path.startsWith(drive)) throw new IllegalArgumentException("Launcher must be in the private Windows drive.");
        return "C:\\" + drive.relativize(path).toString().replace('/', '\\');
    }
    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int read;
        while ((read = input.read(buffer)) != -1) {
            if (output.size() + read > limit) throw new IOException("Runtime metadata too large.");
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }
    private static void mkdir(File directory) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create Forever directory.");
    }
    private static void atomicText(File target, String value) throws IOException {
        mkdir(target.getParentFile()); File staged = File.createTempFile(".imito-", ".tmp", target.getParentFile());
        try {
            Files.write(staged.toPath(), value.getBytes(StandardCharsets.UTF_8));
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(staged.toPath()); }
    }
    private static void link(String source, File destination) throws IOException {
        if (Files.isSymbolicLink(destination.toPath()) && source.equals(Files.readSymbolicLink(destination.toPath()).toString())) return;
        if (destination.exists() && !Files.isSymbolicLink(destination.toPath())) throw new IOException("Existing Forever drive mapping requires review.");
        try { Files.deleteIfExists(destination.toPath()); Os.symlink(source, destination.getPath()); }
        catch (android.system.ErrnoException error) { throw new IOException("Cannot prepare Forever drive.", error); }
    }
}
