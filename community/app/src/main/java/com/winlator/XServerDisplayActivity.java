package com.winlator;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.winlator.alsaserver.ALSAClient;
import com.winlator.container.AudioDrivers;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.AudioDriverConfigDialog;
import com.winlator.contentdialog.DXVKConfigDialog;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.contentdialog.TurnipConfigDialog;
import com.winlator.contentdialog.VirGLConfigDialog;
import com.winlator.contentdialog.WineD3DConfigDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.core.GraphicsDriverGlapi;
import com.winlator.core.KeyValueSet;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.core.ProcessHelper;
import com.winlator.core.StringUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.Win32AppWorkarounds;
import com.winlator.core.WineInfo;
import com.winlator.core.WineInstaller;
import com.winlator.core.WineRegistryEditor;
import com.winlator.core.WineStartMenuCreator;
import com.winlator.core.WineThemeManager;
import com.winlator.core.WineUtils;
import com.winlator.inputcontrols.ExternalController;
import com.winlator.math.Mathf;
import com.winlator.renderer.GLRenderer;
import com.winlator.widget.FrameRating;
import com.winlator.widget.TouchpadView;
import com.winlator.widget.XServerView;
import com.winlator.winhandler.GamepadHandler;
import com.winlator.winhandler.WinHandler;
import com.winlator.wowmobile.GameFolder;
import com.winlator.wowmobile.touch.WrathRTInputRouter;
import com.winlator.wowmobile.touch.WrathRTTouchView;
import com.winlator.wowmobile.touch.WrathRTFrameStateSampler;
import com.winlator.wowmobile.touch.WrathRTImeController;
import com.winlator.wowmobile.touch.WrathRTKeyboardButton;
import com.winlator.wowmobile.touch.WrathRTGameState;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.XEnvironment;
import com.winlator.xenvironment.components.ALSAServerComponent;
import com.winlator.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.xenvironment.components.NetworkInfoUpdateComponent;
import com.winlator.xenvironment.components.PulseAudioComponent;
import com.winlator.xenvironment.components.SysVSharedMemoryComponent;
import com.winlator.xenvironment.components.VirGLRendererComponent;
import com.winlator.xenvironment.components.VortekRendererComponent;
import com.winlator.xenvironment.components.XServerComponent;
import com.winlator.xserver.Atom;
import com.winlator.xserver.Property;
import com.winlator.xserver.ScreenInfo;
import com.winlator.xserver.Window;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XResource;
import com.winlator.xserver.XResourceManager;
import com.winlator.xserver.XServer;
import com.winlator.xserver.XKeycode;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;

public class XServerDisplayActivity extends AppCompatActivity {
    private com.winlator.wowmobile.ClientUpdateLease gameClientLease;
    private android.window.OnBackInvokedCallback gameBackCallback;
    private static WeakReference<XServerDisplayActivity> activeWrathRT = new WeakReference<>(null);

    public static boolean hasActiveWrathRTSession() {
        XServerDisplayActivity game = activeWrathRT.get();
        return game != null && !game.isFinishing() && !game.isDestroyed();
    }

    public static void closeRemovedWrathRTTask() {
        XServerDisplayActivity game = activeWrathRT.get();
        if (game == null) return;
        game.runOnUiThread(() -> {
            game.removedWrathRTTask = true;
            game.exit();
        });
    }

    /** Restore only an activity that is still alive in this process, never a stale saved flag. */
    public static boolean resumeWrathRTSession(Activity caller) {
        XServerDisplayActivity game = activeWrathRT.get();
        if (game == null || game.isFinishing() || game.isDestroyed()) return false;
        caller.startActivity(new Intent(caller, XServerDisplayActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        return true;
    }

    private void clearActiveWrathRT() {
        if (activeWrathRT.get() == this) {
            activeWrathRT.clear();
            stopService(new Intent(this, com.winlator.wowmobile.WrathRTGameSessionService.class));
        }
    }
    private XServerView xServerView;
    private TouchpadView touchpadView;
    private WrathRTTouchView wrathrtTouchView;
    private com.winlator.wowmobile.dualdisplay.DualDisplayController secondScreen;
    private WrathRTImeController wrathrtIme;
    private WrathRTKeyboardButton wrathrtKeyboard;
    private boolean wrathrtImeBack;
    private boolean wrathrtSession;
    private final VortekRendererComponent.BackgroundPresentation vortekBackground =
            new VortekRendererComponent.BackgroundPresentation();
    private boolean removedWrathRTTask;
    private XEnvironment environment;
    private View gameRoot;
    private Container container;
    private XServer xServer;
    private RootFS rootFS;
    private FrameRating frameRating;
    private Shortcut shortcut;
    private String[] graphicsDriver = {GraphicsDrivers.DEFAULT_VULKAN_DRIVER, GraphicsDrivers.DEFAULT_OPENGL_DRIVER};
    private String audioDriver = Container.DEFAULT_AUDIO_DRIVER;
    private String dxwrapper = Container.DEFAULT_DXWRAPPER;
    private ScreenInfo screenInfo = new ScreenInfo(Container.DEFAULT_SCREEN_SIZE);
    private KeyValueSet[] dxwrapperConfig;

    private boolean sharesLegacyCompilerBudget() {
        return graphicsDriver[0].equals(GraphicsDrivers.VORTEK) && dxwrapper.equals(DXWrappers.DXVK)
                && "1.10.3".equals(dxwrapperConfig[0].get("version", DefaultVersion.DXVK(graphicsDriver[0])));
    }
    private KeyValueSet[] graphicsDriverConfig = {new KeyValueSet(), new KeyValueSet()};
    private boolean restoreVirglCoreCapabilities;
    private KeyValueSet audioDriverConfig;
    private String wincomponents;
    private WineInfo wineInfo;
    private final EnvVars envVars = new EnvVars();
    private EnvVars overrideEnvVars;
    private ClipboardManager clipboardManager;
    private SharedPreferences preferences;
    private final WinHandler winHandler = new WinHandler(this);
    private float globalCursorSpeed = 1.0f;
    private boolean capturePointerOnExternalMouse = true;
    private DebugDialog debugDialog;
    private int frameRatingWindowId = -1;
    private Win32AppWorkarounds win32AppWorkarounds;
    private String screenEffectProfile;
    private PreloaderDialog preloaderDialog;
    private final AtomicBoolean startupPreloaderDismissed = new AtomicBoolean();
    private final AtomicBoolean startupOutcomeResolved = new AtomicBoolean();
    private final AtomicBoolean startupPromptShown = new AtomicBoolean();
    private final AtomicBoolean runtimeFailureHandled = new AtomicBoolean();
    private final AtomicBoolean wrathrtGameWindowMapped = new AtomicBoolean();
    private final AtomicBoolean sessionExiting = new AtomicBoolean();
    private final AtomicBoolean environmentStopped = new AtomicBoolean();
    private final com.winlator.wowmobile.RuntimeSession runtimeSession =
            new com.winlator.wowmobile.RuntimeSession(this::stopRuntime);
    private final com.winlator.wowmobile.WrathRTGameLifetime gameLifetime = new com.winlator.wowmobile.WrathRTGameLifetime();
    private final com.winlator.wowmobile.touch.WrathRTForegroundRecovery foregroundRecovery =
            new com.winlator.wowmobile.touch.WrathRTForegroundRecovery();
    private String gameExecutable;
    private com.winlator.wowmobile.ClassicGraphicsStartupLog classicGraphicsLog;
    private boolean classicPanvkStartupRecovery;
    private volatile long classicMappedGameWindowId;
    private volatile boolean classicCompatibilityStartupRecovery;
    private com.winlator.wowmobile.ClassicStartupCompatibility.MappedWindow classicCompatibilityWindow;
    private Window classicCompatibilitySurface;
    private long startupEvidenceGeneration;
    private volatile boolean classicGameEndedBeforeWorld;
    private volatile boolean classicGameEndedWithLowAvailableMemory;
    private long wrathrtStartupStartedAtMs;
    private com.winlator.wowmobile.StartupProgress startupProgress;
    private boolean startupActivityResumed;
    private final android.os.Handler startupHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable startupSlowNotice = this::showSlowStartupNotice;
    private boolean startupNativeRuntime;
    private com.winlator.wowmobile.ClassicVulkanDrivers.Selection customVulkanDriver;
    private final Runnable startupFailureCheck = new Runnable() {
        @Override public void run() {
            if (runtimeSession.isStopping() ||
                    sessionExiting.get() || isFinishing() || isDestroyed()) return;
            boolean presented = startupPreloaderDismissed.get();
            if (!presented) com.winlator.wowmobile.GameSessionRecord.sampleStartup();
            // A Wine error dialog/desktop can outlive the failed renderer. Do
            // not wait for the entire Wine process tree to exit before recovery.
            // Slow loading, network/authentication errors and elapsed time alone
            // are never evidence that a different graphics driver is needed.
            boolean outputDialog = !presented && classicGraphicsLog != null && startupPromptShown.get()
                    && com.winlator.wowmobile.WrathRTRuntimeFailure.classicGraphicsDialog();
            boolean terminalLoaderFailure = !presented && !outputDialog && com.winlator.wowmobile.WrathRTRuntimeFailure.terminalGameLoadFailure();
            if (outputDialog || com.winlator.wowmobile.WrathRTRuntimeFailure.graphics() || !presented &&
                    (terminalLoaderFailure || com.winlator.wowmobile.WrathRTRuntimeFailure.canRetry(startupNativeRuntime))) {
                // First frame and fatal-error callbacks can arrive on different
                // threads. Exactly one may resolve this startup attempt.
                if (!presented && !startupOutcomeResolved.compareAndSet(false, true)) {
                    startupHandler.postDelayed(this, 500);
                    return;
                }
                if (!runtimeFailureHandled.compareAndSet(false, true)) return;
                if (outputDialog) com.winlator.wowmobile.WrathRTRuntimeFailure.graphicsContextFailed();
                final boolean retry;
                if (terminalLoaderFailure) {
                    // The game can fail between discovery polls while Wine's
                    // desktop remains alive. Its exact loader failure ends this
                    // attempt; a missing client module is not a GPU fallback.
                    com.winlator.wowmobile.GameStartupRecord.gameEnded(XServerDisplayActivity.this, -1, false);
                    com.winlator.wowmobile.WrathRTGraphicsRecovery.finished(XServerDisplayActivity.this);
                    retry=false;
                } else {
                    com.winlator.wowmobile.GameStartupRecord.ended(XServerDisplayActivity.this, -1, presented);
                    retry=com.winlator.wowmobile.WrathRTGraphicsRecovery.failedStartup(XServerDisplayActivity.this);
                }
                if (!retry) android.widget.Toast.makeText(XServerDisplayActivity.this,
                        "The game runtime could not start. Please use Report problem.", android.widget.Toast.LENGTH_LONG).show();
                exit();
                return;
            }
            if (!presented && compatibilityStartupWindow() != null) showSlowStartupNotice();
            startupHandler.postDelayed(this, 500);
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        com.winlator.wowmobile.GameJavaReport.install(this);
        AppUtils.hideSystemUI(this);
        AppUtils.keepScreenOn(this);
        setContentView(R.layout.xserver_display_activity);

        preloaderDialog = new PreloaderDialog(this);
        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        String leasedClient = getIntent().getStringExtra("imito_client_lease");
        if (leasedClient != null && !leasedClient.isEmpty()) {
            try {
                gameClientLease = com.winlator.wowmobile.ClientUpdateLease.claimGame(new File(leasedClient),
                        getIntent().getStringExtra("imito_client_lease_token"));
            } catch (IOException error) {
                android.widget.Toast.makeText(this, com.winlator.wowmobile.ImitoLanguage.text(this,error.getMessage()),
                        android.widget.Toast.LENGTH_LONG).show();
                finish();
                return;
            }
        }
        try {
            customVulkanDriver=com.winlator.wowmobile.ClassicVulkanDrivers.fromIntent(this,getIntent(),
                    leasedClient==null?null:new File(leasedClient));
        } catch(com.winlator.wowmobile.ClassicVulkanDrivers.SelectionException invalid) {
            android.widget.Toast.makeText(this,com.winlator.wowmobile.ImitoLanguage.text(this,invalid.getMessage()),android.widget.Toast.LENGTH_LONG).show();
            finish();return;
        }
        boolean useAndroidClipboardOnWine = preferences.getBoolean("use_android_clipboard_on_wine", false);
        clipboardManager = useAndroidClipboardOnWine ? (ClipboardManager)getSystemService(CLIPBOARD_SERVICE) : null;

        gameRoot = findViewById(R.id.GameRoot);
        gameRoot.setOnApplyWindowInsetsListener((view, insets) -> insets.replaceSystemWindowInsets(0, 0, 0, 0));
        ProcessHelper.removeAllDebugCallbacks();
        boolean enableLogs = BuildConfig.WRATHRT_DIAGNOSTICS &&
                (preferences.getBoolean("enable_wine_debug", false) || preferences.getInt("box64_logs", 0) >= 1);
        // Local USB tests always filter runtime output. Enabling the optional
        // numeric exception trace is separate; raw guest output can contain
        // the transient automatic-login handoff and must not reach logcat.
        boolean exceptionMetadata = BuildConfig.WRATHRT_DIAGNOSTICS;
        if (exceptionMetadata) {
            com.winlator.wowmobile.WrathRTExceptionMetadata metadata =
                new com.winlator.wowmobile.WrathRTExceptionMetadata();
            ProcessHelper.addDebugCallback(line -> {
                String safe = metadata.accept(line);
                if (safe != null) android.util.Log.i("WrathRTException", safe);
            });
        }
        else if (enableLogs) ProcessHelper.addDebugCallback(debugDialog = new DebugDialog(this));
        rootFS = RootFS.find(this);

        if (!isGenerateWineprefix()) {
            ContainerManager containerManager = new ContainerManager(this);
            container = containerManager.getContainerById(getIntent().getIntExtra("container_id", 0));
            containerManager.activateContainer(container);

            boolean wineprefixNeedsUpdate = container.getExtra("wineprefixNeedsUpdate").equals("t");
            if (wineprefixNeedsUpdate) {
                preloaderDialog.show(R.string.updating_system_files);
                WineUtils.updateWineprefix(this, (status) -> {
                    if (status == 0) {
                        container.putExtra("wineprefixNeedsUpdate", null);
                        container.putExtra("wincomponents", null);
                        container.saveData();
                        AppUtils.restartActivity(this);
                    }
                    else finish();
                });
                return;
            }

            win32AppWorkarounds = new Win32AppWorkarounds(this);

            String wineVersion = container.getWineVersion();
            wineInfo = WineInfo.fromIdentifier(this, wineVersion);

            if (wineInfo != WineInfo.MAIN_WINE_INFO) rootFS.setWinePath(wineInfo.path);

            String shortcutPath = getIntent().getStringExtra("shortcut_path");
            if (shortcutPath != null && !shortcutPath.isEmpty()) shortcut = new Shortcut(container, new File(shortcutPath));

            String graphicsDriver = container.getGraphicsDriver();
            audioDriver = container.getAudioDriver();
            String dxwrapper = container.getDXWrapper();
            wincomponents = container.getWinComponents();
            String dxwrapperConfig = container.getDXWrapperConfig();
            String graphicsDriverConfig = container.getGraphicsDriverConfig();
            audioDriverConfig = new KeyValueSet(container.getAudioDriverConfig());
            screenInfo = new ScreenInfo(container.getScreenSize());

            if (shortcut != null) {
                graphicsDriver = shortcut.getExtra("graphicsDriver", container.getGraphicsDriver());
                audioDriver = shortcut.getExtra("audioDriver", container.getAudioDriver());
                dxwrapper = shortcut.getExtra("dxwrapper", container.getDXWrapper());
                wincomponents = shortcut.getExtra("wincomponents", container.getWinComponents());
                dxwrapperConfig = shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig());
                graphicsDriverConfig = shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig());
                audioDriverConfig = new KeyValueSet(shortcut.getExtra("audioDriverConfig", container.getAudioDriverConfig()));
                screenInfo = new ScreenInfo(shortcut.getExtra("screenSize", container.getScreenSize()));

                String dinputMapperType = shortcut.getExtra("dinputMapperType");
                if (!dinputMapperType.isEmpty()) winHandler.gamepadHandler.setDInputMapperType(Byte.parseByte(dinputMapperType));

                win32AppWorkarounds.applyStartupWorkarounds(!shortcut.wmClass.isEmpty() ? shortcut.wmClass : shortcut.path);
            }
            else {
                Intent intent = getIntent();
                if (intent.hasExtra("exec_path")) win32AppWorkarounds.applyStartupWorkarounds(FileUtils.getName(intent.getStringExtra("exec_path")));
            }

            this.graphicsDriver = GraphicsDrivers.parseIdentifiers(graphicsDriver);
            this.graphicsDriverConfig = GraphicsDrivers.parseConfigs(graphicsDriver, graphicsDriverConfig);
            this.dxwrapper = DXWrappers.parseIdentifier(dxwrapper);
            this.dxwrapperConfig = DXWrappers.parseConfigs(dxwrapper, dxwrapperConfig);
        }

        preloaderDialog.show(R.string.starting_up);

        com.winlator.wowmobile.dualdisplay.DualHudLaunch.Layout dualHudLayout =
                com.winlator.wowmobile.dualdisplay.DualHudLaunch.get(getIntent());
        if (dualHudLayout != null) screenInfo = new ScreenInfo(dualHudLayout.desktopResolution());
        xServer = new XServer(this, screenInfo);
        xServer.setWinHandler(winHandler);
        final boolean hideDesktopWindow = shortcut != null || getIntent().hasExtra("exec_path");
        final String startupClass = shortcut != null
            ? (!shortcut.wmClass.isEmpty() ? shortcut.wmClass : FileUtils.getName(shortcut.path))
            : FileUtils.getName(getIntent().getStringExtra("exec_path"));
        final boolean waitForGameContent = GameFolder.isGameExecutable(startupClass);
        wrathrtSession = waitForGameContent;
        gameExecutable = startupClass;
        if (wrathrtSession && android.os.Build.VERSION.SDK_INT >= 33) {
            gameBackCallback = this::onBackPressed;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, gameBackCallback);
        }
        if (wrathrtSession) {
            activeWrathRT = new WeakReference<>(this);
            androidx.core.content.ContextCompat.startForegroundService(this,
                    new Intent(this, com.winlator.wowmobile.WrathRTGameSessionService.class));
        }
        if (wrathrtSession) {
            audioDriver = AudioDrivers.ALSA;
            audioDriverConfig = new KeyValueSet();
            if (leasedClient != null && customVulkanDriver == null && "dxvk".equals(dxwrapper))
                classicGraphicsLog = new com.winlator.wowmobile.ClassicGraphicsStartupLog(new File(leasedClient));
            com.winlator.wowmobile.WrathRTGraphicsRecovery.begin(this,customVulkanDriver!=null,leasedClient);
            startupEvidenceGeneration = com.winlator.wowmobile.GameRuntimeEvidence.generation();
            com.winlator.wowmobile.GameRuntimeEvidence.enableClassicWineFaults(startupEvidenceGeneration);
            com.winlator.wowmobile.WrathRTRuntimeFailure.watchGameExecutable(gameExecutable);
            int fpsLimit = com.winlator.wowmobile.FramePacingPolicy.checkedLimit(getIntent().getIntExtra("wrathrt_fps_limit", com.winlator.wowmobile.FramePacingPolicy.DEFAULT_FPS));
            if ("dxvk".equals(dxwrapper) && dxwrapperConfig != null) {
                for (KeyValueSet config : dxwrapperConfig)
                    if (config != null) config.put("framerate", Integer.toString(com.winlator.wowmobile.FramePacingPolicy.dxvkLimit(fpsLimit)));
            }
            wrathrtStartupStartedAtMs = android.os.SystemClock.elapsedRealtime();
            startupProgress = new com.winlator.wowmobile.StartupProgress(wrathrtStartupStartedAtMs);
            com.winlator.wowmobile.GameSessionRecord.bindStartup(startupProgress);
            startupHandler.postDelayed(startupSlowNotice, com.winlator.wowmobile.StartupProgress.NOTICE_AFTER_MS);
            android.util.Log.i("WrathRTStartup", "stage=activity_ready elapsedRealtimeMs=" + wrathrtStartupStartedAtMs);
        }
        xServer.windowManager.addOnResourceLifecycleListener(new XResourceManager.OnResourceLifecycleListener() {
            @Override
            public void onFreeResource(XResource resource) {
                if (classicCompatibilityStartupRecovery)
                    com.winlator.wowmobile.GameRuntimeEvidence.classicCompatibilitySurfaceRetired(
                            startupEvidenceGeneration, Integer.toUnsignedLong(resource.id));
            }
        });
        xServer.windowManager.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onUpdateWindowContent(Window window) {
                if (waitForGameContent && !startupPreloaderDismissed.get() && isGameContentWindow(window))
                    dismissStartupPreloader();
                else if (waitForGameContent && !startupPreloaderDismissed.get() &&
                        window.isRenderable() &&
                        (window.getType() == Window.Type.DIALOG ||
                                (window.getWidth() < ScreenInfo.MIN_WIDTH && window.getHeight() < ScreenInfo.MIN_HEIGHT)) &&
                        window.getWidth() >= 100 && window.getHeight() >= 40 &&
                        GameFolder.isGameExecutable(window.getClassName()) && startupPromptShown.compareAndSet(false, true)) {
                    // Original and modified clients can show hardware/error
                    // dialogs before D3D initialization, regardless of expansion.
                    // Show the real blocking prompt. It is NOT a successful 3D
                    // frame: retain graphics validation until the game renders.
                    runOnUiThread(() -> { if (preloaderDialog != null) preloaderDialog.close(); });
                }
                if (window.id == frameRatingWindowId) frameRating.update();
            }

            @Override
            public void onModifyWindowProperty(Window window, Property property) {
                if (waitForGameContent && !startupPreloaderDismissed.get()
                        && (property.name == Atom.WM_CLASS || property.name == Atom._NET_WM_SURFACE)
                        && hasMappedStartupFrame(window)) dismissStartupPreloader();
            }

            @Override
            public void onReparentWindow(Window window, boolean parentChanged) {
                if (waitForGameContent && !startupPreloaderDismissed.get() && hasMappedStartupFrame(window))
                    dismissStartupPreloader();
            }

            @Override
            public void onUpdateWindowGeometry(Window window, boolean resized) {
                // A resized ancestor can reveal a child that already rendered a static image.
                if (resized && waitForGameContent && !startupPreloaderDismissed.get() && hasMappedStartupFrame(window))
                    dismissStartupPreloader();
            }

            @Override
            public void onMapWindow(Window window) {
                if (waitForGameContent && !startupPreloaderDismissed.get() && hasMappedStartupFrame(window))
                    dismissStartupPreloader();
                if (waitForGameContent && classicPanvkStartupRecovery && isGameContentWindow(window, gameExecutable))
                    classicMappedGameWindowId = Integer.toUnsignedLong(window.id);
                if (waitForGameContent && isGameContentWindow(window) && wrathrtGameWindowMapped.compareAndSet(false, true)) {
                    if (startupProgress != null) startupProgress.advance(
                            com.winlator.wowmobile.StartupProgress.GAME_WINDOW_MAPPED, android.os.SystemClock.elapsedRealtime());
                    android.util.Log.i("WrathRTStartup", "stage=game_window_mapped elapsedMs=" +
                            (android.os.SystemClock.elapsedRealtime() - wrathrtStartupStartedAtMs));
                }
                if (!waitForGameContent && window.isRenderable() && !window.getClassName().isEmpty())
                    dismissStartupPreloader();

                if (hideDesktopWindow && window.attributes.isViewable() && window.isDesktopWindow()) {
                    window.attributes.setViewable(false);
                    if (window.attributes.isEnabled()) window.disableAllDescendants();
                }

                if (win32AppWorkarounds != null) win32AppWorkarounds.applyWindowWorkarounds(window);
                changeFrameRatingVisibility(window, true);
            }

            @Override
            public void onUnmapWindow(Window window) {
                forgetHiddenCompatibilitySurface(window);
                changeFrameRatingVisibility(window, false);
            }
        });

        setupUI();
        if(wrathrtSession) xServerView.setTargetFrameRate(com.winlator.wowmobile.FramePacingPolicy.checkedLimit(getIntent().getIntExtra("wrathrt_fps_limit",com.winlator.wowmobile.FramePacingPolicy.DEFAULT_FPS)));

        runtimeSession.prepare(() -> {
            try {
            if (runtimeSession.isStopping()) return;
            if (gameClientLease!=null && gameClientLease.isRestoredGame()) {
                String realm=getIntent().getStringExtra("wrathrt_realm");
                if(realm==null)realm=com.winlator.wowmobile.WrathRTRealmSettings.selected(this);
                com.winlator.wowmobile.TouchLayoutBackupController.recoverRestoredClassic(
                        this,new File(leasedClient),realm);
                if (runtimeSession.isStopping()) return;
            }
            if (!isGenerateWineprefix()) {
                setupWineSystemFiles();
                if (runtimeSession.isStopping()) return;
                if (!extractGraphicsDriverFiles()) {
                    runOnUiThread(() -> {
                        if (runtimeSession.isStopping() || isFinishing() || isDestroyed()) return;
                        preloaderDialog.close();
                        android.widget.Toast.makeText(this, R.string.wrathrt_graphics_prepare_failed,
                            android.widget.Toast.LENGTH_LONG).show();
                        finish();
                    });
                    return;
                }
                if (runtimeSession.isStopping()) return;
                changeWineAudioDriver();
            }
            if (!runtimeSession.isStopping()) setupXEnvironment();
            } catch (IOException recovery) {
                runOnUiThread(() -> {
                    if (runtimeSession.isStopping() || isFinishing() || isDestroyed()) return;
                    preloaderDialog.close();
                    android.widget.Toast.makeText(this, com.winlator.wowmobile.ImitoLanguage.text(this,recovery.getMessage()),
                            android.widget.Toast.LENGTH_LONG).show();
                    finish();
                });
            } catch (RuntimeException error) {
                if (runtimeSession.isStopping()) return;
                // Do not log exception messages that could contain a launch handoff.
                android.util.Log.e("WrathRTRuntime", "Runtime preparation failed: " + error.getClass().getSimpleName());
                if (wrathrtSession && error instanceof FramePacingConfigurationException)
                    com.winlator.wowmobile.WrathRTGraphicsRecovery.finished(this);
                final boolean retry = !(error instanceof FramePacingConfigurationException) && wrathrtSession && !sessionExiting.get() &&
                        com.winlator.wowmobile.WrathRTGraphicsRecovery.failedStartup(this);
                runOnUiThread(() -> {
                    if (runtimeSession.isStopping() || isFinishing() || isDestroyed()) return;
                    preloaderDialog.close();
                    if (retry) exit();
                    else {
                        CharSequence message=error instanceof com.winlator.wowmobile.ClassicVulkanDrivers.SelectionException?
                                com.winlator.wowmobile.ImitoLanguage.text(this,error.getMessage()):getText(R.string.wrathrt_graphics_prepare_failed);
                        android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show();
                        finish();
                    }
                });
            }
        });
    }

    private static boolean isGameContentWindow(Window window) {
        return isGameContentWindow(window, null);
    }

    private static boolean isGameContentWindow(Window window, String executable) {
        // Wine's GL surface can be a child whose WM_CLASS is on the application window.
        // A mapped auxiliary window or a cleared desktop is not a presented game frame.
        if (!window.isSurface() || window.getWidth() < ScreenInfo.MIN_WIDTH || window.getHeight() < ScreenInfo.MIN_HEIGHT)
            return false;
        Window displayed = window.getSceneWindow();
        if (displayed == null || displayed.getWidth() < ScreenInfo.MIN_WIDTH || displayed.getHeight() < ScreenInfo.MIN_HEIGHT)
            return false;
        for (Window owner = window; owner != null; owner = owner.getParent()) {
            String className = owner.getClassName();
            if (className.isEmpty()) continue;
            if (owner.isDesktopWindow()) return false;
            if (executable == null ? GameFolder.isGameExecutable(className) : executable.equalsIgnoreCase(className))
                return true;
            if (!window.hasPresentedFrame() || className.toLowerCase(java.util.Locale.ROOT).contains(".exe")) return false;
        }
        return false;
    }

    /** A static login screen can present before Wine maps the window or assigns its WM_CLASS. */
    private static boolean hasMappedStartupFrame(Window window) {
        if (!window.isRenderable()) return false;
        if (window.hasPresentedFrame() && isGameContentWindow(window)) return true;
        for (Window child : window.getChildren()) {
            if (hasMappedStartupFrame(child)) return true;
        }
        return false;
    }

    private void forgetHiddenCompatibilitySurface(Window hidden) {
        for (Window surface = classicCompatibilitySurface; surface != null; surface = surface.getParent()) {
            if (surface != hidden) continue;
            classicCompatibilitySurface = null;
            classicCompatibilityWindow = null;
            break;
        }
    }

    private com.winlator.wowmobile.ClassicStartupCompatibility.MappedWindow compatibilityStartupWindow() {
        if (!classicCompatibilityStartupRecovery || xServer == null) return null;
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
            return liveCompatibilityStartupWindow();
        }
    }

    /** Caller holds the window-manager lock, including during a restart choice. */
    private com.winlator.wowmobile.ClassicStartupCompatibility.MappedWindow liveCompatibilityStartupWindow() {
        long id = com.winlator.wowmobile.GameRuntimeEvidence.classicWindowAwaitingFirstPresent(startupEvidenceGeneration);
        Window surface = id == 0 ? null : xServer.windowManager.getWindow((int) id);
        if (surface == null || surface.getMapState() != Window.MapState.VIEWABLE
                || !isGameContentWindow(surface, gameExecutable)) {
            classicCompatibilitySurface = null;
            classicCompatibilityWindow = null;
            return null;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (classicCompatibilitySurface != null && classicCompatibilitySurface != surface
                && classicCompatibilityWindow.id == id) {
            com.winlator.wowmobile.GameRuntimeEvidence.classicCompatibilitySurfaceRetired(startupEvidenceGeneration, id);
            return null;
        }
        if (classicCompatibilitySurface != surface) {
            classicCompatibilitySurface = surface;
            classicCompatibilityWindow = new com.winlator.wowmobile.ClassicStartupCompatibility.MappedWindow(id, now);
        }
        com.winlator.wowmobile.ClassicStartupCompatibility.MappedWindow window = classicCompatibilityWindow;
        return com.winlator.wowmobile.ClassicStartupCompatibility.canOffer(now,
                wrathrtStartupStartedAtMs, window.mappedAt,
                com.winlator.wowmobile.GameRuntimeEvidence.classicReadyWithoutPresent(startupEvidenceGeneration, window.id))
                ? window : null;
    }

    private boolean canShowStartupNotice() {
        return startupActivityResumed && !runtimeSession.isStopping() && !sessionExiting.get()
                && !isFinishing() && !isDestroyed() && !startupOutcomeResolved.get()
                && !startupPreloaderDismissed.get() && preloaderDialog != null && preloaderDialog.isShowing();
    }

    private void showSlowStartupNotice() {
        com.winlator.wowmobile.StartupProgress progress = startupProgress;
        if (progress == null) return;
        com.winlator.wowmobile.ClassicStartupCompatibility.MappedWindow window = compatibilityStartupWindow();
        if (progress.claimNotice(android.os.SystemClock.elapsedRealtime(), canShowStartupNotice(), window != null)) {
            preloaderDialog.showSlowStartup(progress.stageLabel(), () -> {
                progress.choose(com.winlator.wowmobile.StartupProgress.NoticeChoice.WAIT);
                com.winlator.wowmobile.GameSessionRecord.sampleStartup();
            }, () -> {
                // A real frame or fatal error may have won since this notice appeared.
                if (startupProgress != progress || runtimeSession.isStopping() || sessionExiting.get()
                        || isFinishing() || isDestroyed() || !startupOutcomeResolved.compareAndSet(false, true)) return;
                progress.choose(com.winlator.wowmobile.StartupProgress.NoticeChoice.CANCEL);
                exit();
            }, window == null ? null : () -> retryStartupWithCompatibility(compatibilityStartupWindow()));
            com.winlator.wowmobile.GameSessionRecord.sampleStartup();
        }
    }

    private boolean retryStartupWithCompatibility(com.winlator.wowmobile.ClassicStartupCompatibility.MappedWindow offered) {
        if (offered == null || !classicCompatibilityStartupRecovery || xServer == null) return false;
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
            synchronized (startupOutcomeResolved) {
                if (!canShowStartupNotice() || liveCompatibilityStartupWindow() != offered
                        || !com.winlator.wowmobile.WrathRTGraphicsRecovery.retryStartupWithCompatibility(
                                this, startupEvidenceGeneration, offered.id)) return false;
                startupOutcomeResolved.set(true);
            }
        }
        exit();
        return true;
    }

    private void finishStartupNotice() {
        startupHandler.removeCallbacks(startupSlowNotice);
        if (startupProgress != null) startupProgress.finish(android.os.SystemClock.elapsedRealtime());
    }

    private void dismissStartupPreloader() {
        synchronized (startupOutcomeResolved) {
            if (runtimeSession.isStopping() || sessionExiting.get()) return;
            if (!startupOutcomeResolved.compareAndSet(false, true)) return;
            startupPreloaderDismissed.set(true);
        }
        if (startupProgress != null) startupProgress.advance(
                com.winlator.wowmobile.StartupProgress.GAME_CONTENT_SEEN, android.os.SystemClock.elapsedRealtime());
        finishStartupNotice();
        if (wrathrtSession) {
            com.winlator.wowmobile.GameSessionRecord.classicPresented();
            com.winlator.wowmobile.WrathRTGraphicsRecovery.presented(this);
        }
        if (wrathrtSession) android.util.Log.i("WrathRTStartup", "stage=game_window_content elapsedMs=" +
                (android.os.SystemClock.elapsedRealtime() - wrathrtStartupStartedAtMs));
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (xServerView != null) xServerView.getRenderer().setCursorVisible(!wrathrtSession);
            if (preloaderDialog != null) preloaderDialog.close();
            if (wrathrtKeyboard != null) wrathrtKeyboard.refresh();
            if (secondScreen != null) secondScreen.gameAvailable(true);
            if (wrathrtSession) com.winlator.wowmobile.WowMobileActivity.releaseAfterGameReady();
        });
    }

    private void readClassicGraphicsExit(boolean presented) {
        if (!presented && classicGraphicsLog != null && classicGraphicsLog.outputDeviceFailed())
            com.winlator.wowmobile.WrathRTRuntimeFailure.graphicsContextFailed();
    }

    private void watchGameLifetime() {
        if (!wrathrtSession || runtimeSession.isStopping() || sessionExiting.get()) return;
        // The persistent Wine desktop can outlive a game that exits before its
        // first frame. Watch once the runtime starts, not only after rendering.
        // The watcher never treats slow discovery or an unseen process as exit.
        gameLifetime.start(gameExecutable, wrathrtStartupStartedAtMs, status -> {
            final boolean presented;
            synchronized (startupOutcomeResolved) {
                if (runtimeSession.isStopping() || sessionExiting.get()) return;
                presented = startupPreloaderDismissed.get();
                if (!presented && !startupOutcomeResolved.compareAndSet(false, true)) return;
            }
            readClassicGraphicsExit(presented);
            if (!presented && classicPanvkStartupRecovery)
                com.winlator.wowmobile.WrathRTRuntimeFailure.classicGameExitedBeforePresent(status, classicMappedGameWindowId);
            classicGameEndedBeforeWorld = com.winlator.wowmobile.GameSessionRecord.gameEndedBeforeWorld(status);
            classicGameEndedWithLowAvailableMemory = presented &&
                    com.winlator.wowmobile.GameSessionRecord.gameEndedWithLowAvailableMemory(status);
            com.winlator.wowmobile.GameStartupRecord.gameEnded(this, status, presented, classicGameEndedBeforeWorld);
            if (!presented || com.winlator.wowmobile.WrathRTRuntimeFailure.graphics()) {
                finishStartupNotice();
                com.winlator.wowmobile.WrathRTGraphicsRecovery.failedStartup(this);
            }
            runOnUiThread(this::exit);
        });
    }

    private void onGuestProgramEnded(int status) {
        final boolean presented;
        synchronized (startupOutcomeResolved) {
            if (runtimeSession.isStopping() || sessionExiting.get()) return;
            presented = startupPreloaderDismissed.get();
            // The first frame, watched game exit and runtime exit resolve the
            // same startup attempt. Only the first one can classify it.
            if (wrathrtSession && !presented && !startupOutcomeResolved.compareAndSet(false, true)) return;
        }
        if (wrathrtSession) readClassicGraphicsExit(presented);
        if (wrathrtSession && !presented && status != 0) classicGameEndedBeforeWorld = true;
        if (wrathrtSession) com.winlator.wowmobile.GameStartupRecord.ended(this,status,presented);
        if (wrathrtSession && (!presented || com.winlator.wowmobile.WrathRTRuntimeFailure.graphics()))
            com.winlator.wowmobile.WrathRTGraphicsRecovery.failedStartup(this);
        else if (wrathrtSession) com.winlator.wowmobile.WrathRTGraphicsRecovery.finished(this);
        if (wrathrtSession && status != 0) android.util.Log.e("WrathRTRuntime", "Runtime exit status=" + status);
        runOnUiThread(this::exit);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(com.winlator.wowmobile.ImitoLanguage.context(LocaleHelper.setSystemLocale(newBase)));
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (secondScreen != null) secondScreen.focus(hasFocus);

        if (!hasFocus) releaseWrathRTInputs();
        if (hasFocus) {
            // Returning from Android dialogs/IME must reactivate the Wine game,
            // not just resume its surface. Otherwise WoW can retain maxFPSBk.
            if(wrathrtSession && startupPreloaderDismissed.get() && !sessionExiting.get() && xServer!=null)
                com.winlator.xserver.DesktopHelper.restoreApplicationFocus(xServer,
                        window -> !window.isDesktopWindow() && GameFolder.isGameExecutable(window.getClassName()));
            if (capturePointerOnExternalMouse && touchpadView != null) touchpadView.requestPointerCapture();

            if (winHandler != null && clipboardManager != null && clipboardManager.hasPrimaryClip()) {
                ClipData primaryClip = clipboardManager.getPrimaryClip();
                if (primaryClip != null && primaryClip.getItemCount() > 0) {
                    winHandler.setClipboardData(primaryClip.getItemAt(0).getText().toString());
                }
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        vortekBackground.endPause();
        startupActivityResumed = true;
        if (wrathrtKeyboard != null) wrathrtKeyboard.refresh();
        if (secondScreen != null) secondScreen.resume();
        if (startupProgress != null) {
            startupHandler.removeCallbacks(startupSlowNotice);
            startupHandler.postDelayed(startupSlowNotice, startupProgress.remaining(android.os.SystemClock.elapsedRealtime()));
        }
        if(wrathrtSession) com.winlator.wowmobile.GameSessionRecord.phase("foreground");
        if (environment != null) {
            xServerView.onResume();
            environment.onResume();
        }
    }

    @Override
    public void onPause() {
        startupActivityResumed = false;
        if (wrathrtKeyboard != null) wrathrtKeyboard.refresh();
        if (secondScreen != null) secondScreen.pause();
        if(wrathrtSession) com.winlator.wowmobile.GameSessionRecord.phase("background");
        if (wrathrtSession && !isFinishing()) com.winlator.wowmobile.BenchmarkSupport.background(this);
        releaseWrathRTInputs();
        if (wrathrtIme != null) wrathrtIme.hide();
        super.onPause();
        if (environment != null && !isInPictureInPictureMode()) {
            environment.onPause();
            if (wrathrtSession && !isFinishing() && !sessionExiting.get() && !runtimeSession.isStopping())
                vortekBackground.beginPause(android.os.SystemClock.elapsedRealtimeNanos());
            xServerView.onPause();
        }
    }

    @Override
    public void finish() {
        vortekBackground.endPause();
        super.finish();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPictureInPicture, Configuration configuration) {
        if (inPictureInPicture) vortekBackground.endPause();
        super.onPictureInPictureModeChanged(inPictureInPicture, configuration);
    }

    @Override
    protected void onDestroy() {
        vortekBackground.endPause();
        if (secondScreen != null) secondScreen.close();
        sessionExiting.set(true);
        if (wrathrtSession) com.winlator.wowmobile.WrathRTGraphicsRecovery.finished(this);
        finishStartupNotice();
        runtimeSession.requestStop();
        startupHandler.removeCallbacks(startupFailureCheck);
        if(wrathrtSession) com.winlator.wowmobile.GameSessionRecord.phase("activity-ended");
        gameLifetime.close();
        if (android.os.Build.VERSION.SDK_INT >= 33 && gameBackCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(gameBackCallback);
            gameBackCallback = null;
        }
        clearActiveWrathRT();
        releaseWrathRTInputs();
        if (wrathrtIme != null) wrathrtIme.dispose();
        if (wrathrtSession && xServerView != null)
            xServerView.getRenderer().setWrathRTStateSampler(null);
        startupPreloaderDismissed.set(true);
        if (preloaderDialog != null) preloaderDialog.close();
        runtimeSession.stop(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        releaseWrathRTInputs();
        if (wrathrtIme != null && wrathrtIme.hide()) return;
        if (wrathrtTouchView != null && wrathrtTouchView.dismissGamePopup()) return;
        if (wrathrtSession) {
            xServer.injectKeyPress(XKeycode.KEY_ESC);
            xServer.injectKeyRelease(XKeycode.KEY_ESC);
            return;
        }
        if (xServer != null) {
            xServer.injectKeyPress(XKeycode.KEY_ESC);
            xServer.injectKeyRelease(XKeycode.KEY_ESC);
        }
    }

    public SharedPreferences getPreferences() {
        return preferences;
    }

    private void exit() {
        vortekBackground.endPause();
        startupHandler.removeCallbacks(startupFailureCheck);
        if (!sessionExiting.compareAndSet(false, true)) return;
        if (wrathrtSession) com.winlator.wowmobile.WrathRTGraphicsRecovery.finished(this);
        finishStartupNotice();
        runtimeSession.requestStop();
        gameLifetime.close();
        releaseWrathRTInputs();
        if (wrathrtIme != null) wrathrtIme.hide();
        clearActiveWrathRT();
        // Teardown follows all preparation/start work on the same worker. Never
        // release the client lease while a delayed native start can still run.
        runtimeSession.stop(() -> runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) returnToLauncher();
        }));
    }

    private void stopRuntime() {
        if (wrathrtSession) com.winlator.wowmobile.GameSessionRecord.flushForExit();
        winHandler.stop();
        stopEnvironmentOnce();
    }

    private void stopEnvironmentOnce() {
        if (environment != null && !environmentStopped.get()) {
            environment.stopEnvironmentComponents();
            environmentStopped.set(true);
        }
        if (gameClientLease != null) {
            gameClientLease.close();
            gameClientLease = null;
        }
    }

    private void returnToLauncher() {
        if (wrathrtSession)
            com.winlator.wowmobile.GameStartupRecord.markExpectedHostExit(this, android.os.Process.myPid(),
                    !removedWrathRTTask && classicGameEndedWithLowAvailableMemory);
        if (removedWrathRTTask) {
            // Swiping the task away ends the session; do not reopen the launcher.
            Runtime.getRuntime().exit(0);
            return;
        }
        Intent intent = getIntent();
        AppUtils.RestartApplicationOptions options = new AppUtils.RestartApplicationOptions();
        // Failed graphics startup still takes the normal probe/recovery path.
        // This only skips the redundant launcher probe after a displayed game;
        // Play always checks the driver again before preparing a new runtime.
        options.returnedFromGame = wrathrtSession && startupPreloaderDismissed.get();
        options.gameEndedBeforeWorld = classicGameEndedBeforeWorld;
        if (intent.hasExtra("exec_path")) {
            options.containerId = container.id;
            options.startPath = FileUtils.getDirname(intent.getStringExtra("exec_path"));
        }
        AppUtils.restartApplication(this, options);
    }

    private void setupWineSystemFiles() {
        if (wrathrtSession)
            com.winlator.wowmobile.GameStartupRecord.recordClassicHost(this, android.os.Process.myPid());
        String appVersion = String.valueOf(AppUtils.getVersionCode(this));
        String rfsVersion = String.valueOf(rootFS.getVersion());
        boolean containerDataChanged = false;

        boolean wineprefixWasUpdated = WineUtils.isWineprefixWasUpdated(container);
        if (!container.getExtra("appVersion").equals(appVersion) || !container.getExtra("rfsVersion").equals(rfsVersion) || wineprefixWasUpdated) {
            applyGeneralPatches(container);
            container.putExtra("appVersion", appVersion);
            container.putExtra("rfsVersion", rfsVersion);
            containerDataChanged = true;
        }

        if (verifyUserRegistry()) containerDataChanged = true;
        if (extractDXWrapperFiles()) containerDataChanged = true;

        if (!wincomponents.equals(container.getExtra("wincomponents"))) {
            extractWinComponentFiles();
            container.putExtra("wincomponents", wincomponents);
            containerDataChanged = true;
        }

        // Run after all DLL extraction so prefix updates cannot undo the fix.
        // The helper recognizes only the two reviewed Wine10.10 module hashes.
        if (wrathrtSession && dxwrapper.equals(DXWrappers.WINED3D)
                && com.winlator.wowmobile.WowContainerHelper.CONTAINER_NAME.equals(container.getName())) {
            com.winlator.wowmobile.WrathRTWineAlphaFix.Report alpha =
                    com.winlator.wowmobile.WrathRTWineAlphaFix.prepare(container.getRootDir());
            android.util.Log.i("WrathRTStartup", "stage=alpha_prepare system32=" + alpha.system32
                    + " syswow64=" + alpha.syswow64);
            if (WineInfo.isMainWineVersion(container.getWineVersion())) {
                com.winlator.wowmobile.WrathRTWineAlphaFix.Report builtins =
                        com.winlator.wowmobile.WrathRTWineAlphaFix.prepareBuiltins(rootFS.getRootDir());
                android.util.Log.i("WrathRTStartup", "stage=alpha_builtin_prepare x64=" + builtins.system32
                        + " x86=" + builtins.syswow64);
            }
        }

        String desktopTheme = container.getDesktopTheme();
        if (!(desktopTheme+","+xServer.screenInfo).equals(container.getExtra("desktopTheme"))) {
            WineThemeManager.apply(this, new WineThemeManager.ThemeInfo(desktopTheme), xServer.screenInfo);
            container.putExtra("desktopTheme", desktopTheme+","+xServer.screenInfo);
            containerDataChanged = true;
        }

        WineStartMenuCreator.removeGeneratedMenu(container);
        WineUtils.createDosdevicesSymlinks(container, true);

        String startupSelection = String.valueOf(container.getStartupSelection());
        if (!startupSelection.equals(container.getExtra("startupSelection")) || wineprefixWasUpdated) {
            WineUtils.changeServicesStatus(container, container.getStartupSelection());
            container.putExtra("startupSelection", startupSelection);
            containerDataChanged = true;
        }

        if (wrathrtSession && com.winlator.wowmobile.WowContainerHelper.CONTAINER_NAME.equals(container.getName())) {
            try {
                boolean managedVirgl = com.winlator.wowmobile.WrathRTVirglCompatibility.eligible(
                        com.winlator.wowmobile.WrathRTVirglCompatibility.POLICY_ENABLED,
                        usesNativeFexRuntime(), graphicsDriver[1], DefaultVersion.VIRGL,
                        wineInfo.fullVersion(), dxwrapper, dxwrapperConfig[0].get("version", DefaultVersion.WINED3D),
                        dxwrapperConfig[0].get("renderer", "gl"), graphicsDriverConfig[1].get("glVersion", "auto"));
                new com.winlator.wowmobile.WrathRTVirglCompatibility(new File(container.getRootDir(), ".wine"))
                        .prepare(managedVirgl);
                // Never expose the restored capability set before its Wine filter commits.
                restoreVirglCoreCapabilities = managedVirgl;
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("Cannot prepare the graphics compatibility setting.", failure);
            }
            EnvVars startupEnv = new EnvVars(container.getEnvVars());
            if (shortcut != null) startupEnv.putAll(shortcut.getExtra("envVars"));
            if (overrideEnvVars != null) startupEnv.putAll(overrideEnvVars);
            com.winlator.wowmobile.WrathRTStartupRegistry.Result result =
                    com.winlator.wowmobile.WrathRTStartupRegistry.prepare(container.getRootDir(),
                            startupEnv.get("WINEDLLOVERRIDES"));
            android.util.Log.i("WrathRTStartup", "stage=desktop_integration_prepare result=" + result);
            com.winlator.wowmobile.GameHardwareHistory.Result hardwareHistory =
                    com.winlator.wowmobile.GameHardwareHistory.prepare(new File(container.getRootDir(), ".wine"));
            android.util.Log.i("WrathRTStartup", "stage=hardware_history_prepare result=" + hardwareHistory);
            try {
                com.winlator.wowmobile.dualdisplay.DualHudLaunch.Layout layout =
                        com.winlator.wowmobile.dualdisplay.DualHudLaunch.get(getIntent());
                boolean nativeFex = usesNativeFexRuntime();
                String displayMode = layout != null ? layout.canvasResolution()
                        : getIntent().getStringExtra(com.winlator.wowmobile.WowContainerHelper.DISPLAY_MODE_EXTRA);
                new com.winlator.wowmobile.dualdisplay.DualHudDesktopMode(new File(container.getRootDir(), ".wine"))
                        .injectResolution(!nativeFex ? displayMode : null);
                if (!nativeFex) android.util.Log.i("WrathRTStartup", "stage=display_mode_prepare mode=" + displayMode);
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("Cannot prepare the game display mode.", failure);
            }
        }

        boolean openAndroidBrowserFromWine = preferences.getBoolean("open_android_browser_from_wine", true);
        String openAndroidBrowserFromWineStr = openAndroidBrowserFromWine ? "t" : "f";
        if (!openAndroidBrowserFromWineStr.equals(container.getExtra("openAndroidBrowserFromWine")) || wineprefixWasUpdated) {
            WineUtils.changeBrowsersRegistryKey(container, openAndroidBrowserFromWine);
            container.putExtra("openAndroidBrowserFromWine", openAndroidBrowserFromWineStr);
            containerDataChanged = true;
        }

        if (containerDataChanged) container.saveData();
    }

    private boolean usesNativeFexRuntime() {
        return customVulkanDriver==null && wrathrtSession && shortcut != null &&
                (BuildConfig.WRATHRT_LOCAL_TEST && "fex-review".equals(shortcut.getExtra("imitoRuntime")) ||
                        "fex9".equals(shortcut.getExtra("imitoRuntime")) &&
                                com.winlator.wowmobile.WrathRTHardware.useFex(this));
    }

    private void setupXEnvironment() {
        boolean nativeRuntime = usesNativeFexRuntime();
        if (nativeRuntime) com.winlator.wowmobile.WrathRTGraphicsRecovery.nativeRuntime(this);
        boolean fexVortekReview = BuildConfig.WRATHRT_LOCAL_TEST && nativeRuntime &&
                "vortek-review".equals(shortcut.getExtra("imitoFexBridge"));
        xServer.nativeHardwareBuffers = nativeRuntime && !fexVortekReview;
        String rootPath = rootFS.getRootDir().getPath();
        envVars.put("MESA_DEBUG", "silent");
        envVars.put("MESA_NO_ERROR", "1");
        envVars.put("WINEPREFIX", rootPath+RootFS.WINEPREFIX);
        envVars.put("WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", "1");

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels", SettingsFragment.DEFAULT_WINE_DEBUG_CHANNELS);
        envVars.put("WINEDEBUG", enableWineDebug && !wineDebugChannels.isEmpty() ? "+"+wineDebugChannels.replace(",", ",+") : "-all");

        FileUtils.clear(rootFS.getTmpDir());

        GuestProgramLauncherComponent guestProgramLauncherComponent = new GuestProgramLauncherComponent(wrathrtSession
                ? com.winlator.wowmobile.GameSessionRecord.classicLauncherStopMarker() : null);
        if(customVulkanDriver!=null)guestProgramLauncherComponent.setCustomShaderCacheIdentity(customVulkanDriver.libraryHash);
        guestProgramLauncherComponent.setWrathRTLaunch(wrathrtSession);
        final com.winlator.wowmobile.StartupProgress progress = startupProgress;
        if (progress != null) guestProgramLauncherComponent.setRuntimeStartedCallback(() -> {
            progress.advance(com.winlator.wowmobile.StartupProgress.RUNTIME_SPAWNED, android.os.SystemClock.elapsedRealtime());
            watchGameLifetime();
        });

        if (container != null) {
            if (container.getHUDMode() == FrameRating.Mode.FULL.ordinal()) envVars.put("X11_WND_GPU_INFO", "1");

            String desktopName = shortcut != null || getIntent().hasExtra("exec_path") ? "nogui" : "shell";
            // Resolve the executable explicitly: the extensionless shell lookup
            // can retain start.exe as an extra process waiting on Explorer.
            String guestExecutable = "wine C:\\windows\\system32\\explorer.exe /desktop="+desktopName+","+xServer.screenInfo+" "+getWineStartCommand();
            guestProgramLauncherComponent.setGuestExecutable(guestExecutable);

            envVars.putAll(container.getEnvVars());
            if (shortcut != null) envVars.putAll(shortcut.getExtra("envVars"));
            com.winlator.wowmobile.CoaRuntimePolicy.apply(envVars, wrathrtSession && !nativeRuntime,
                    getIntent().getBooleanExtra(com.winlator.wowmobile.CoaRuntimePolicy.INTENT_EXTRA, false));
            // Modified clients are native; avoid an unnecessary Mono installer.
            if (getIntent().getBooleanExtra("modified_glue", false)) {
                String overrides = envVars.get("WINEDLLOVERRIDES");
                envVars.put("WINEDLLOVERRIDES", overrides + (overrides.isEmpty() || overrides.endsWith(";") ? "" : ";") + "mscoree=d");
            }
            if (!envVars.has("WINEESYNC")) envVars.put("WINEESYNC", "1");

            guestProgramLauncherComponent.setBox64Preset(shortcut != null ? shortcut.getExtra("box64Preset", container.getBox64Preset()) : container.getBox64Preset());
        }

        environment = new XEnvironment(this, rootFS);
        environment.addComponent(new SysVSharedMemoryComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.SYSVSHM_SERVER_PATH)));
        environment.addComponent(new XServerComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.XSERVER_PATH)));
        environment.addComponent(new NetworkInfoUpdateComponent());

        if (audioDriver.equals(AudioDrivers.ALSA)) {
            envVars.put("ANDROID_ALSA_SERVER", rootPath+UnixSocketConfig.ALSA_SERVER_PATH);
            envVars.put("ANDROID_ASERVER_USE_SHM", ALSAClient.USE_SHARED_MEMORY ? "true" : "false");

            ALSAClient.Options options = ALSAClient.Options.fromKeyValueSet(audioDriverConfig);
            options.rawSharedBuffer = nativeRuntime;
            environment.addComponent(new ALSAServerComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.ALSA_SERVER_PATH), options));
        }
        else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
            PulseAudioComponent pulseAudioComponent = new PulseAudioComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.PULSE_SERVER_PATH));
            envVars.put("PULSE_SERVER", rootPath+UnixSocketConfig.PULSE_SERVER_PATH);

            if (!audioDriverConfig.isEmpty()) {
                envVars.put("PULSE_LATENCY_MSEC", audioDriverConfig.getInt("latencyMillis", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS));
                pulseAudioComponent.setVolume(audioDriverConfig.getFloat("volume", AudioDriverConfigDialog.DEFAULT_VOLUME));
                pulseAudioComponent.setPerformanceMode(audioDriverConfig.getInt("performanceMode", AudioDriverConfigDialog.DEFAULT_PERFORMANCE_MODE));
            }
            else envVars.put("PULSE_LATENCY_MSEC", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS);
            environment.addComponent(pulseAudioComponent);
        }

        if ((!nativeRuntime || fexVortekReview) && graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) {
            VortekRendererComponent.Options options = VortekRendererComponent.Options.fromKeyValueSet(this, graphicsDriverConfig[0]);
            if (wrathrtSession) {
                options.respectNativeMemoryBudget = automaticClassicMemoryPolicy();
                if (!nativeRuntime && DXWrappers.DXVK.equals(dxwrapper)
                        && "1.10.3".equals(dxwrapperConfig[0].get("version", "")))
                    options.classicResizeGameExecutable = gameExecutable;
                options.backgroundPresentation = vortekBackground;
                if(customVulkanDriver!=null)customVulkanDriver.verify();
                options.vkMaxVersion = com.winlator.wowmobile.WrathRTGraphicsProfile.boundedVulkanVersion(
                        options.vkMaxVersion,
                        customVulkanDriver==null?com.winlator.wowmobile.WrathRTHardware.selectedVulkanApi(this):customVulkanDriver.api);
                options.libvulkanPath = customVulkanDriver==null?com.winlator.wowmobile.WrathRTHardware.selectedVulkanPath(this):customVulkanDriver.library.getAbsolutePath();
                options.measuredRenderer = com.winlator.wowmobile.WrathRTHardware.facts(this).optString("renderer");
                boolean importedLinear = false;
                if (!nativeRuntime && options.libvulkanPath != null) {
                    org.json.JSONObject gpu = com.winlator.wowmobile.WrathRTHardware.facts(this);
                    String hash = customVulkanDriver == null ? gpu.optString("alternativeHash") : customVulkanDriver.libraryHash;
                    long version = customVulkanDriver == null ? gpu.optLong("alternativeDriver") : customVulkanDriver.driver;
                    if (customVulkanDriver != null) importedLinear = com.winlator.wowmobile.WrathRTVulkanDriver.classicImportedPanvkLinear(
                            gpu.optLong("vkDevice"), gpu.optInt("vkDriver"), hash, version, customVulkanDriver.api, customVulkanDriver.flags);
                    options.exactPanvkTextures = com.winlator.wowmobile.WrathRTVulkanDriver.classicPanvkExactTextures(
                            gpu.optLong("vkDevice"), gpu.optInt("vkDriver"), hash, version);
                }
                options.recoverAutomaticPresentation = !nativeRuntime && customVulkanDriver == null && options.libvulkanPath != null;
                classicPanvkStartupRecovery = classicGraphicsLog != null && options.recoverAutomaticPresentation
                        && "2.4.1".equals(dxwrapperConfig[0].get("version", ""))
                        && com.winlator.wowmobile.WrathRTHardware.classicPanvkStartupExitMatches(this)
                        && classicGraphicsLog.isWrathClient(gameExecutable);
                classicCompatibilityStartupRecovery = !nativeRuntime && customVulkanDriver == null && options.libvulkanPath == null
                        && classicGraphicsLog != null && "1.10.3".equals(dxwrapperConfig[0].get("version", ""))
                        && com.winlator.wowmobile.WrathRTHardware.classicStartupCompatibilityMatches(this)
                        && classicGraphicsLog.isWrathClient(gameExecutable);
                options.linearDmaPresentation = importedLinear || com.winlator.wowmobile.WrathRTVulkanDriver.requiresLinearDma(
                        customVulkanDriver==null?com.winlator.wowmobile.WrathRTHardware.selectedVulkanApi(this):customVulkanDriver.api,
                        customVulkanDriver==null?com.winlator.wowmobile.WrathRTHardware.selectedVulkanFlags(this):customVulkanDriver.flags)
                        || (customVulkanDriver == null && !nativeRuntime &&
                            com.winlator.wowmobile.WrathRTHardware.useLinearPanvkAfterLoss(this));
                if (options.libvulkanPath != null)
                    com.winlator.wowmobile.WrathRTShaderCache.configureNative(this, rootFS.getRootDir(),
                            customVulkanDriver==null?null:customVulkanDriver.libraryHash);
                int budget = com.winlator.wowmobile.WrathRTHardware.compilerThreads(this);
                options.compilerThreads = sharesLegacyCompilerBudget()
                        ? com.winlator.wowmobile.WrathRTCompilerBudget.hostWorkers(budget) : budget;
                com.winlator.wowmobile.WrathRTPerformanceProfile performance =
                        com.winlator.wowmobile.WrathRTHardware.performance(this);
                if (performance.compact) {
                    if (options.maxDeviceMemory == 0) options.maxDeviceMemory = (short)performance.videoMemoryMb;
                    options.imageCacheSize = (short)Math.min(options.imageCacheSize, performance.cacheMb);
                }
            }
            VortekRendererComponent vortekRendererComponent = new VortekRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VORTEK_SERVER_PATH), options);
            environment.addComponent(vortekRendererComponent);
        }
        if (!nativeRuntime && graphicsDriver[1].equals(GraphicsDrivers.VIRGL)) {
            environment.addComponent(new VirGLRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VIRGL_SERVER_PATH)));
        }

        if (classicGraphicsLog != null) envVars.put("IMITO_CLASSIC_D3D_DIALOG", "1");
        guestProgramLauncherComponent.setEnvVars(envVars);
        if (nativeRuntime) {
            try {
                guestProgramLauncherComponent.setFexRuntime(new com.winlator.wowmobile.FexRuntime(this,
                        rootFS.getRootDir(), envVars, BuildConfig.WRATHRT_LOCAL_TEST &&
                        "1".equals(shortcut.getExtra("imitoFexTurnip")), fexVortekReview));
            } catch (java.io.IOException failure) {
                com.winlator.wowmobile.WrathRTRuntimeFailure.nativePreparationFailed("initialize", failure);
                throw new IllegalStateException("Native runtime preparation failed.", failure);
            }
        }
        guestProgramLauncherComponent.setTerminationCallback(this::onGuestProgramEnded);
        environment.addComponent(guestProgramLauncherComponent);

        if (isGenerateWineprefix()) {
            wineInfo = getIntent().getParcelableExtra("wine_info");
            if (wineInfo != null) WineInstaller.generateWineprefix(wineInfo, environment);
        }
        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars = null;
        }
        if (runtimeSession.isStopping()) return;
        environment.startEnvironmentComponents(runtimeSession::isStopping);
        if (runtimeSession.isStopping()) return;
        if (wrathrtSession) {
            startupNativeRuntime = nativeRuntime;
            startupHandler.postDelayed(startupFailureCheck, 500);
        }

        winHandler.start();
        envVars.clear();
        graphicsDriver = null;
        dxwrapperConfig = null;
        graphicsDriverConfig = null;
        audioDriver = null;
        audioDriverConfig = null;
        wincomponents = null;
    }

    private void setupUI() {
        FrameLayout rootView = findViewById(R.id.FLXServerDisplay);
        xServerView = new XServerView(this, xServer);
        final GLRenderer renderer = xServerView.getRenderer();
        renderer.setCursorVisible(false);
        renderer.setCursorColor(preferences.getInt("cursor_color", 0xffffff));
        renderer.setCursorScale(preferences.getFloat("cursor_scale", 1.0f));
        renderer.setForceWindowsFullscreen(shortcut != null && shortcut.getExtra("forceFullscreen", "0").equals("1"));

        xServer.setRenderer(renderer);
        rootView.addView(xServerView);

        globalCursorSpeed = preferences.getFloat("cursor_speed", 1.0f);
        capturePointerOnExternalMouse = preferences.getBoolean("capture_pointer_on_external_mouse", true);
        touchpadView = new TouchpadView(this, xServer, capturePointerOnExternalMouse);
        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setMoveCursorToTouchpoint(preferences.getBoolean("move_cursor_to_touchpoint", false));
        rootView.addView(touchpadView);

        if (container != null && container.getHUDMode() != FrameRating.Mode.DISABLED.ordinal()) {
            frameRating = new FrameRating(this);
            frameRating.setMode(FrameRating.Mode.values()[container.getHUDMode()]);
            frameRating.setVisibility(View.GONE);
            rootView.addView(frameRating);
        }

        if (wrathrtSession) {
            touchpadView.setExternalMouseCursorListener(renderer::setPhysicalMouseCursorVisible);
            // Keep TouchpadView laid out underneath for its physical-mouse transform.
            // The WrathRT layer owns touchscreen input and never enables a console profile.
            wrathrtTouchView = new WrathRTTouchView(this, xServer);
            secondScreen = com.winlator.wowmobile.dualdisplay.DualDisplayPreparation.adopt(this,xServer,wrathrtTouchView::secondaryTargetsReady,wrathrtTouchView::controllerSessionFocusChanged);
            secondScreen.configureHud(xServerView.getRenderer(),
                    com.winlator.wowmobile.dualdisplay.DualHudLaunch.get(getIntent()));
            if(com.winlator.wowmobile.dualdisplay.DualDisplayController.enabled(this))
                wrathrtTouchView.setControllerSessionFocus(secondScreen::hasSessionFocus);
            if (startupActivityResumed) secondScreen.resume();
            touchpadView.setControllerCapturedPointer(event -> wrathrtTouchView.onControllerPointer(event, true),
                    () -> wrathrtTouchView.onControllerCaptureLost());
            // Chat focuses the IME editor. Android sends captured mouse deltas to
            // that view until focus changes again, even after the keyboard closes.
            wrathrtTouchView.setOnCapturedPointerListener((view, event) ->
                    (event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) || event.isFromSource(InputDevice.SOURCE_MOUSE))
                            && touchpadView.onCapturedPointer(view, event));
            wrathrtTouchView.setControllerCursorListener(renderer::setControllerCursorVisible);
            renderer.setWrathRTViewportListener(area -> {
                if (!runtimeSession.isStopping() && !isFinishing() && !isDestroyed() && wrathrtTouchView != null) {
                    wrathrtTouchView.setRenderArea(area);
                    touchpadView.setWrathRTRenderArea(area);
                }
            });
            wrathrtTouchView.setModeChangedListener(mode ->
                    renderer.setCursorVisible(false));
            wrathrtTouchView.setPlayModeAvailable(true);
            wrathrtTouchView.setMode(WrathRTInputRouter.Mode.INTERFACE);
            renderer.setWrathRTStateSampler(new WrathRTFrameStateSampler(state -> {
                final long queuedAt=android.os.SystemClock.uptimeMillis();
                if (state.world() && state.fresh(queuedAt)) renderer.recordWorldViewport(queuedAt);
                runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && wrathrtTouchView != null) {
                    com.winlator.wowmobile.touch.WrathRTBridgeDiagnostics.delivered(queuedAt,android.os.SystemClock.uptimeMillis());
                    com.winlator.wowmobile.GameSessionRecord.observe(state, hasWindowFocus(),
                            renderer.isCursorVisible(), xServerView.getWidth(), xServerView.getHeight());
                    // Bridge heartbeats use uptime; deep sleep must not make fresh state look stale.
                    if (foregroundRecovery.observe(state, hasWindowFocus(), android.os.SystemClock.uptimeMillis()))
                        com.winlator.xserver.DesktopHelper.restoreApplicationFocus(xServer,
                                window -> GameFolder.isGameExecutable(window.getClassName()));
                    wrathrtTouchView.acceptGameState(state);
                    boolean showCursor = wrathrtTouchView.isControllerCursorVisible();
                    renderer.setControllerCursorVisible(showCursor);
                }
                });
            }, (confirmed, sampledAt) -> runOnUiThread(() -> {
                if (!runtimeSession.isStopping() && !isFinishing() && !isDestroyed() && wrathrtTouchView != null)
                    wrathrtTouchView.acceptLoginScreen(confirmed, sampledAt);
            }), new com.winlator.wowmobile.touch.WrathRTSurfaceReadback(xServerView, xServerView::requestRender),
                    com.winlator.wowmobile.touch.WrathRTLoginProfile.fromFlags(
                    getIntent().getBooleanExtra("modified_glue", false),
                    getIntent().getBooleanExtra("rebuffed_glue", false),
                    getIntent().getBooleanExtra("original_glue", false),
                    getIntent().getBooleanExtra("grimfall_glue", false))));
            wrathrtTouchView.setKeyboardCallback(() -> {
                releaseWrathRTInputs();
                if (wrathrtIme != null) wrathrtIme.showAutomatically();
            });
            wrathrtTouchView.setControllerKeyboardCallback(() -> {
                releaseWrathRTInputs();
                if (wrathrtIme != null) wrathrtIme.show();
            });
            wrathrtTouchView.setMenuCallback(() -> {
                releaseWrathRTInputs();
                if (wrathrtIme != null) wrathrtIme.hide();
                xServer.injectKeyPress(XKeycode.KEY_ESC);
                xServer.injectKeyRelease(XKeycode.KEY_ESC);
            });
            wrathrtTouchView.addOnLayoutChangeListener((view, left, top, right, bottom,
                    oldLeft, oldTop, oldRight, oldBottom) ->
                    updateWrathRTTouchViewport(renderer.isFullscreen()));
            rootView.addView(wrathrtTouchView);
            wrathrtIme = new WrathRTImeController(this, rootView, gameRoot, wrathrtTouchView,
                    preferences.getBoolean(WrathRTImeController.PREF_AUTO_KEYBOARD, true),
                    preferences.getBoolean(WrathRTImeController.PREF_AUTO_ZOOM, true));
            wrathrtKeyboard = new WrathRTKeyboardButton(this, (FrameLayout)gameRoot,
                    () -> startupPreloaderDismissed.get() && startupActivityResumed &&
                            !runtimeSession.isStopping() && !sessionExiting.get() && hasWindowFocus() &&
                            wrathrtTouchView.needsKeyboardFallback(),
                    () -> {
                        wrathrtTouchView.prepareManualEditor();
                        wrathrtIme.show();
                    });
            wrathrtTouchView.setKeyboardFallbackRefresh(wrathrtKeyboard::refresh);
            renderer.setScreenOffsetYRelativeToCursor(false);
        }
        else {
            AppUtils.observeSoftKeyboardVisibility(gameRoot, renderer::setScreenOffsetYRelativeToCursor);
        }

        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));
    }

    private void releaseWrathRTInputs() {
        if (wrathrtTouchView != null) wrathrtTouchView.releaseAllInputs();
    }

    private void updateWrathRTTouchViewport(boolean fullscreen) {
        if (wrathrtTouchView == null || wrathrtTouchView.getWidth() <= 0 ||
                wrathrtTouchView.getHeight() <= 0) return;
        if (fullscreen) wrathrtTouchView.setViewport(new RectF(0, 0,
                wrathrtTouchView.getWidth(), wrathrtTouchView.getHeight()));
        else wrathrtTouchView.clearViewportOverride();
    }

    private boolean extractGraphicsDriverFiles() {
        envVars.put("vblank_mode", "0");

        String cacheId = "";
        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            cacheId += graphicsDriver[0]+"-"+graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
        }
        else cacheId += graphicsDriver[0]+"-"+DefaultVersion.valueOf(graphicsDriver[0]);
        cacheId += "-"+graphicsDriver[1]+"-"+DefaultVersion.valueOf(graphicsDriver[1]);

        File rootDir = rootFS.getRootDir();
        File libDir = rootFS.getLibDir();
        // Driver files are shared by containers and are removed by a rootfs reinstall.
        File driverMarker = new File(rootDir, ".winlator/.wrathrt-graphics-driver");
        byte[] markerBytes = FileUtils.read(driverMarker);
        String installedDriver = markerBytes == null ? ""
            : new String(markerBytes, java.nio.charset.StandardCharsets.UTF_8);
        boolean changed = !cacheId.equals(container.getExtra("graphicsDriver"))
            || !cacheId.equals(installedDriver)
            || !new File(libDir, "libGL.so.1.7.0").isFile();

        if (changed) {
            if (driverMarker.exists() && !driverMarker.delete()) return false;
            FileUtils.delete(new File(libDir, "libvulkan_freedreno.so"));
            FileUtils.delete(new File(libDir, "libvulkan_vortek.so"));
            FileUtils.delete(new File(libDir, "libGL.so.1.7.0"));

            File vulkanICDDir = new File(rootDir, "/usr/share/vulkan/icd.d");
            FileUtils.delete(vulkanICDDir);
            vulkanICDDir.mkdirs();
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            envVars.put("MESA_VK_WSI_PRESENT_MODE", "mailbox");
            TurnipConfigDialog.setEnvVars(this, graphicsDriverConfig[0], envVars);

            if (changed) {
                String version = graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
                GeneralComponents.extractFile(GeneralComponents.Type.TURNIP, this, version, DefaultVersion.TURNIP);
                if (!new File(libDir, "libvulkan_freedreno.so").isFile()) return false;
            }
        }
        else if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK) && (changed || MainActivity.DEBUG_MODE)) {
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/vortek-" + DefaultVersion.VORTEK + ".tzst", rootDir)) return false;
        }

        switch (graphicsDriver[1]) {
            case GraphicsDrivers.ZINK:
                envVars.put("GALLIUM_DRIVER", "zink");
                envVars.put("ZINK_CONTEXT_THREADED", "1");
                if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) envVars.put("MESA_GL_VERSION_OVERRIDE", "3.3");

                if (changed && !TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/zink-"+DefaultVersion.ZINK+".tzst", rootDir)) return false;
                break;
            case GraphicsDrivers.VIRGL:
                envVars.put("GALLIUM_DRIVER", "virpipe");
                envVars.put("VIRGL_NO_READBACK", "true");
                envVars.put("VIRGL_SERVER_PATH", rootDir+UnixSocketConfig.VIRGL_SERVER_PATH);
                VirGLConfigDialog.setEnvVars(graphicsDriverConfig[1], envVars, restoreVirglCoreCapabilities);

                if (changed && !TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/virgl-"+DefaultVersion.VIRGL+".tzst", rootDir)) return false;
                break;
            case GraphicsDrivers.GLADIO:
                envVars.put("GLADIO_NO_ERROR", "1");

                if ((changed || MainActivity.DEBUG_MODE) && !TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/gladio-"+DefaultVersion.GLADIO+".tzst", rootDir)) return false;
                break;
        }
        try {
            if (!new File(libDir, "libGL.so.1.7.0").isFile()) return false;
            GraphicsDriverGlapi.select(this, libDir, graphicsDriver[1],
                DefaultVersion.valueOf(graphicsDriver[1]));
            if (changed) {
                File markerDir = driverMarker.getParentFile();
                if (!markerDir.isDirectory() && !markerDir.mkdirs()) return false;
                if (!FileUtils.writeString(driverMarker, cacheId)) return false;
                container.putExtra("graphicsDriver", cacheId);
                container.saveData();
            }
            return true;
        }
        catch (IOException error) {
            android.util.Log.e("WrathRTRuntime", "Unable to select graphics dispatch library", error);
            return false;
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (wrathrtSession && touchpadView != null && event.getActionMasked() == MotionEvent.ACTION_DOWN &&
                event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) touchpadView.hideExternalMouseCursor();
        if (wrathrtTouchView != null && wrathrtTouchView.onControllerPointer(event, false)) return true;
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (wrathrtTouchView != null && wrathrtTouchView.onControllerMotion(event)) return true;
        return winHandler.onGenericMotionEvent(event) || touchpadView.onExternalMouseEvent(event) || super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // Hiding the IME in onKeyPreIme can send key-up here instead. The
        // editor owns both halves; do not turn the same press into guest ESC.
        if (android.os.Build.VERSION.SDK_INT < 33 && wrathrtTouchView != null &&
                wrathrtTouchView.consumeImeBack(event)) return true;
        if (wrathrtTouchView != null && wrathrtTouchView.onControllerKey(event)) return true;
        // Android 12 and physical Back keys use this path. Newer system Back
        // gestures use the callback above. Consume the whole key pair here so
        // controller/key mappings cannot swallow it or send a second Escape.
        if (wrathrtSession && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            // Android 13+ dispatches Back through the registered callback,
            // including IME dismissal. Do not also inject ESC on key-up.
            if (android.os.Build.VERSION.SDK_INT >= 33 && gameBackCallback != null)
                return super.dispatchKeyEvent(event);
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) onBackPressed();
            return true;
        }
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && wrathrtIme != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
                wrathrtImeBack = wrathrtIme.hide();
            if (wrathrtImeBack) {
                if (event.getAction() == KeyEvent.ACTION_UP) wrathrtImeBack = false;
                return true;
            }
        }
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) releaseWrathRTInputs();
        if (ExternalController.isGameControllerKey(event)) return winHandler.onKeyEvent(event);
        return xServer.keyboard.onKeyEvent(event) || super.dispatchKeyEvent(event);
    }

    private static final class FramePacingConfigurationException extends IllegalStateException {}

    private boolean automaticClassicMemoryPolicy() {
        return wrathrtSession && customVulkanDriver == null && !usesNativeFexRuntime()
                && GraphicsDrivers.VORTEK.equals(graphicsDriver[0]) && DXWrappers.DXVK.equals(dxwrapper)
                && graphicsDriverConfig[0].getInt("maxDeviceMemory", 0) == 0
                && dxwrapperConfig[0].getInt("maxDeviceMemory", 0) == 0
                && !(BuildConfig.WRATHRT_DIAGNOSTICS && new File(getFilesDir(), "wrathrt-manual-graphics").isFile());
    }

    private boolean classicRuntimeMemoryPressure() {
        if (com.winlator.wowmobile.GameStartupRecord.classicMemoryRetry(this)) return true;
        try {
            android.app.ActivityManager manager = getSystemService(android.app.ActivityManager.class);
            if (manager == null) return false;
            android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
            manager.getMemoryInfo(memory);
            return com.winlator.wowmobile.WrathRTPerformanceProfile.hasSevereStartupMemoryPressure(
                    memory.lowMemory, memory.availMem, memory.threshold);
        } catch (RuntimeException unavailable) { return false; }
    }

    private boolean extractDXWrapperFiles() {
        boolean useDxvk = dxwrapper.equals(DXWrappers.DXVK);
        String version = dxwrapperConfig[0].get("version", DefaultVersion.DXVK(graphicsDriver[0]));
        // Only signed, bundled D3D9 variants. Never restore an old desktop wrapper.
        if (!version.equals(DefaultVersion.MINOR_DXVK) && !version.equals(DefaultVersion.MAJOR_DXVK))
            version = DefaultVersion.DXVK(graphicsDriver[0]);
        if (useDxvk) {
            dxwrapperConfig[0].put("version", version);
            // Never start an uncapped game if its renderer configuration could
            // not be saved. Recovery will restore the in-game cap on OpenGL.
            int workers = com.winlator.wowmobile.WrathRTHardware.compilerThreads(this);
            if (sharesLegacyCompilerBudget()) workers = com.winlator.wowmobile.WrathRTCompilerBudget.guestWorkers(workers);
            boolean reclaimUnusedPipelines = automaticClassicMemoryPolicy() && classicRuntimeMemoryPressure();
            if (!DXVKConfigDialog.setEnvVars(this, dxwrapperConfig[0], envVars, workers, reclaimUnusedPipelines))
                throw new FramePacingConfigurationException();
        } else {
            dxwrapperConfig[0].put("version", DefaultVersion.WINED3D);
            WineD3DConfigDialog.setEnvVars(dxwrapperConfig[0], envVars);
        }
        return com.winlator.wowmobile.WrathRTD3D9Runtime.prepare(this, rootFS, container,
                useDxvk ? version : null);
    }

    private void extractWinComponentFiles() {
        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File systemRegFile = new File(rootDir, RootFS.WINEPREFIX+"/system.reg");

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(FileUtils.readString(this, "wincomponents/wincomponents.json"));
            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();
            ArrayList<String> builtinDlls = new ArrayList<>();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                if (wincomponent[1].equals(oldWinComponentsIter.next()[1])) continue;
                String identifier = wincomponent[0];
                boolean useNative = wincomponent[1].equals("1");

                if (useNative) {
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir);
                }
                else {
                    JSONObject wincomponentJSONObject = wincomponentsJSONObject.getJSONObject(identifier);
                    if (wincomponentJSONObject.getBoolean("restoreBuiltinDlls")) {
                        JSONArray dlnames = wincomponentJSONObject.getJSONArray("dlnames");
                        for (int i = 0; i < dlnames.length(); i++) {
                            String dlname = dlnames.getString(i);
                            builtinDlls.add(!dlname.endsWith(".exe") ? dlname+".dll" : dlname);
                        }
                    }
                    else {
                        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir, (destination, size) -> {
                            String name = destination.getName();
                            if (name.endsWith(".dll") || name.endsWith(".manifest") || name.endsWith("_deadbeef")) FileUtils.delete(destination);
                            return null;
                        });
                    }
                }

                WineUtils.setWinComponentRegistryKeys(systemRegFile, identifier, useNative);
            }

            if (!builtinDlls.isEmpty()) restoreBuiltinDllFiles(builtinDlls.toArray(new String[0]));
            WineUtils.overrideWinComponentDlls(this, container, wincomponents);
        }
        catch (JSONException e) {}
    }

    private void restoreBuiltinDllFiles(final String... dlls) {
        File rootDir = rootFS.getRootDir();
        File wineDir = new File(rootDir, rootFS.getWinePath());
        File wineSystem32Dir = new File(wineDir, "/lib/wine/x86_64-windows");
        File wineSysWoW64Dir = new File(wineDir, "/lib/wine/i386-windows");
        File containerSystem32Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/system32");
        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");;

        for (String dll : dlls) {
            FileUtils.copy(new File(wineSysWoW64Dir, dll), new File(containerSysWoW64Dir, dll));
            FileUtils.copy(new File(wineSystem32Dir, dll), new File(containerSystem32Dir, dll));
        }
    }

    private boolean isGenerateWineprefix() {
        return getIntent().getBooleanExtra("generate_wineprefix", false);
    }

    private String getWineStartCommand() {
        String cmdArgs = "";
        String execPath = null;
        String execArgs = "";

        if (shortcut != null) {
            execArgs = shortcut.getExtra("execArgs");
            execArgs = !execArgs.isEmpty() ? " "+execArgs : "";

            if (shortcut.isLinkPath()) {
                cmdArgs = "\""+shortcut.path+"\""+execArgs;
            }
            else execPath = shortcut.path;
        }
        else {
            Intent intent = getIntent();
            if (intent.hasExtra("exec_path")) {
                execPath = WineUtils.unixToDOSPath(intent.getStringExtra("exec_path"), container);

                if (execPath.endsWith(".lnk")) {
                    cmdArgs = "\""+execPath+"\"";
                    execPath = null;
                }
            }
        }

        if (execPath != null) {
            String execDir = FileUtils.getDirname(execPath);
            String filename = FileUtils.getName(execPath);
            int dotIndex, spaceIndex;
            if ((dotIndex = filename.lastIndexOf(".")) != -1 && (spaceIndex = filename.indexOf(" ", dotIndex)) != -1) {
                execArgs = filename.substring(spaceIndex+1)+execArgs;
                filename = filename.substring(0, spaceIndex);
            }
            cmdArgs = "/dir "+StringUtils.escapeDOSPath(execDir)+" \""+filename+"\""+execArgs;
        }

        if (cmdArgs.isEmpty()) cmdArgs = "/dir C:\\windows \"wfm.exe\"";

        if (overrideEnvVars != null && overrideEnvVars.has("EXTRA_EXEC_ARGS")) {
            cmdArgs += " "+overrideEnvVars.get("EXTRA_EXEC_ARGS");
            overrideEnvVars.remove("EXTRA_EXEC_ARGS");
        }
        return "C:\\windows\\winhandler.exe "+cmdArgs;
    }

    public XServer getXServer() {
        return xServer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public XServerView getXServerView() {
        return xServerView;
    }

    public Container getContainer() {
        return container;
    }

    public RootFS getRootFs() {
        return rootFS;
    }

    public EnvVars getOverrideEnvVars() {
        if (overrideEnvVars == null) overrideEnvVars = new EnvVars();
        return overrideEnvVars;
    }

    public String getDXWrapper() {
        return dxwrapper;
    }

    public void setDXWrapper(String dxwrapper) {
        this.dxwrapper = dxwrapper;
    }

    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }

    public void setScreenInfo(ScreenInfo screenInfo) {
        this.screenInfo = screenInfo;
    }

    public String getWinComponents() {
        return wincomponents;
    }

    public void setWinComponents(String wincomponents) {
        this.wincomponents = wincomponents;
    }

    public DebugDialog getDebugDialog() {
        return debugDialog;
    }

    public String getScreenEffectProfile() {
        return screenEffectProfile;
    }

    public void setScreenEffectProfile(String screenEffectProfile) {
        this.screenEffectProfile = screenEffectProfile;
    }

    private void changeWineAudioDriver() {
        if (!audioDriver.equals(container.getExtra("audioDriver"))) {
            File rootDir = rootFS.getRootDir();
            File userRegFile = new File(rootDir, RootFS.WINEPREFIX+"/user.reg");
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                if (audioDriver.equals(AudioDrivers.ALSA)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "alsa");
                }
                else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "pulse");
                }
            }
            container.putExtra("audioDriver", audioDriver);
            container.saveData();
        }
    }

    private void applyGeneralPatches(Container container) {
        File rootDir = rootFS.getRootDir();
        FileUtils.delete(new File(rootDir, "/opt/apps"));
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "rootfs_patches.tzst", rootDir);
        WineUtils.applySystemTweaks(this, wineInfo);
        container.putExtra("graphicsDriver", null);
        container.putExtra("dxwrapper", null);
        container.putExtra("desktopTheme", null);
        DefaultVersion.resetBox64Version(this);
    }

    private void changeFrameRatingVisibility(Window window, boolean visible) {
        if (frameRating == null) return;
        if (visible) {
            Window child = window.getChildCount() > 0 ? window.getChildren().get(0) : null;
            boolean viewable = window.attributes.isMapped() && window.getWidth() >= ScreenInfo.MIN_WIDTH && window.getHeight() >= ScreenInfo.MIN_HEIGHT;
            if (viewable && (window.isSurface() || (child != null && child.isSurface()))) {
                Window frameRatingWindow = window.isSurface() ? window : child;
                if (frameRating.getMode() == FrameRating.Mode.FULL) {
                    Property gpuInfo = frameRatingWindow.getProperty(Atom._NET_WM_GPU_INFO);
                    frameRating.setGPUInfo(gpuInfo != null ? new String(gpuInfo.data.array()) : "N/A");
                }
                frameRatingWindowId = frameRatingWindow.id;
                frameRating.reset();
            }
        }
        else if (window.id == frameRatingWindowId) {
            frameRatingWindowId = -1;
            runOnUiThread(() -> frameRating.setVisibility(View.GONE));
        }
    }

    public boolean verifyUserRegistry() {
        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        String lastModified = String.valueOf(userRegFile.lastModified());

        if (!lastModified.equals(container.getExtra("userRegLastModified"))) {
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                registryEditor.removeKey("Software\\Wow6432Node\\Wine", true);
            }

            container.putExtra("userRegLastModified", lastModified);
            return true;
        }
        else return false;
    }
}
