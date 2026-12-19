package com.winlator.wowmobile.official;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.winlator.BuildConfig;
import com.winlator.alsaserver.ALSAClient;
import com.winlator.core.AppUtils;
import com.winlator.widget.TouchpadView;
import com.winlator.widget.XServerView;
import com.winlator.wowmobile.RuntimeSession;
import com.winlator.wowmobile.WrathRTRenderArea;
import com.winlator.wowmobile.ForeverPanvkR10;
import com.winlator.wowmobile.touch.WrathRTTextInput;
import com.winlator.wowmobile.touch.WrathRTTouchContract;
import com.winlator.wowmobile.touch.WrathRTTouchView;
import com.winlator.wowmobile.touch.WrathRTInputRouter;
import com.winlator.wowmobile.touch.WrathRTFrameStateSampler;
import com.winlator.wowmobile.touch.WrathRTSurfaceReadback;
import com.winlator.wowmobile.touch.WrathRTImeController;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.*;
import com.winlator.xenvironment.components.*;
import com.winlator.xserver.*;
import java.io.File;
import java.lang.ref.WeakReference;

/** Internal screen of Imito. Uses the same X11 renderer/input stack in its own process. */
public final class ForeverActivity extends AppCompatActivity {
    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(com.winlator.wowmobile.ImitoLanguage.context(base));
    }
    public static final String EXTRA_ECO_ENABLED = "imito.forever.eco.enabled";
    public static final String EXTRA_ECO_FPS = "imito.forever.eco.fps";
    public static final String EXTRA_ACCOUNT_ACTION = "imito.forever.account.action";
    public static final String EXTRA_LANGUAGE = "imito.forever.language";
    public static final String EXTRA_PANVK_R10 = "imito.forever.panvk_r10";
    public static final String EXTRA_VIRTUAL_CAMERA = "imito.forever.virtual.camera";
    public static final String PREF_VIRTUAL_CAMERA = "forever_virtual_camera";
    private static final String EXTRA_CANCELLED_RETRY = "imito.forever.retry.cancelled";
    private static final String EXTRA_SETUP_RETRY = "imito.forever.retry.setup";
    private static final String EXTRA_MANUAL_RECOVERY = "imito.forever.retry.manual_play";
    private static WeakReference<ForeverActivity> active = new WeakReference<>(null);
    private XServer server;
    private XServerView display;
    private TouchpadView touch;
    private WrathRTTouchView gameTouch;
    private com.winlator.wowmobile.dualdisplay.DualDisplayController secondScreen;
    private com.winlator.wowmobile.dualdisplay.DualDisplayPreparation dualPreparation;
    private volatile boolean activityResumed;
    private com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Plan dualHudPlan;
    private WrathRTImeController gameIme;
    private ScrollView launcherScroll;
    private FrameLayout guestCanvas;
    private WrathRTRenderArea windowArea;
    private boolean gameViewport;
    private boolean useNativeGameBuffer;
    private int bufferWidth, bufferHeight;
    private boolean keyboardVisible;
    private float keyboardAnchor = -1;
    private int keyboardRestoreScroll;
    private volatile com.winlator.xserver.Window launcherWindow;
    private volatile com.winlator.xserver.Window selectedGameWindow;
    private volatile com.winlator.xserver.extensions.NativePresentTrace nativePresentTrace;
    private ForeverKeyboard editor;
    private XEnvironment environment;
    private volatile ForeverRuntime runtime;
    private TextView status;
    private View loadingCover;
    private TextView loadingHint;
    private boolean gameStarting;
    private boolean launcherContentReady;
    private boolean launcherStalled;
    private boolean launcherLoginPageStalled;
    private boolean launcherDialog;
    private boolean gameWithoutWindow;
    private Runnable firstPaintTimeout;
    private com.winlator.xserver.Window awaitingPaint;
    private boolean retryWithManualPlay;
    private boolean retryServerStopped;
    private View launcherBar;
    private View gameKeyboard;
    private long lastWorldStateAt = -10000;
    private long gameInputGeneration;
    private com.winlator.xserver.Window reloadingWindow;
    private Button reload;
    private android.app.AlertDialog accountDialog;
    private String offeredAccount = "";
    private boolean accountChoiceHandled;
    private final RuntimeSession session = new RuntimeSession(this::cleanup);
    // The main thread can change the exit choice while the worker cleans up.
    private boolean retryAfterCleanup;
    private String retrySetupStage;
    private boolean cleanupComplete;
    private Intent pendingRetryIntent;
    private ForeverStorage storageLease;

    @Override protected void onCreate(Bundle state) {
        boolean cancelledRetry = getIntent().getBooleanExtra(EXTRA_CANCELLED_RETRY, false);
        if (!cancelledRetry)
            com.winlator.wowmobile.ImitoLanguage.useSessionLanguage(getIntent().getStringExtra(EXTRA_LANGUAGE));
        super.onCreate(state);
        if (cancelledRetry) { finish(); return; }
        retrySetupStage = getIntent().getStringExtra(EXTRA_SETUP_RETRY);
        getIntent().removeExtra(EXTRA_SETUP_RETRY);
        if (!BuildConfig.IMITO_FOREVER) { finish(); return; }
        String unsupported = ForeverClient.unavailableReason(this);
        if (unsupported != null) {
            com.winlator.wowmobile.PublicTheme.dialog(this).setTitle("WoW Forever").setMessage(com.winlator.wowmobile.ImitoLanguage.text(this,unsupported))
                    .setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this,"Close"), (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish()).show();
            return;
        }
        try { storageLease = ForeverStorage.acquire(getFilesDir()); }
        catch (java.io.IOException unavailable) {
            android.widget.Toast.makeText(this, com.winlator.wowmobile.ImitoLanguage.text(this,unavailable.getMessage()), android.widget.Toast.LENGTH_LONG).show();
            finish(); return;
        }
        active = new WeakReference<>(this);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // Modern immersive insets keep the launcher fullscreen while still
        // reporting the keyboard's occupied area. FLAG_FULLSCREEN suppresses resize.
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN |
                android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS |
                android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        AppUtils.hideSystemUI(this);
        FrameLayout preparing=new FrameLayout(this);
        preparing.setBackgroundColor(0xff090d14);
        TextView preparingText=new TextView(this);
        com.winlator.wowmobile.ImitoLanguage.set(preparingText,"Preparing game files...");
        preparingText.setTextColor(0xffedce87);preparingText.setTextSize(18);preparingText.setGravity(Gravity.CENTER);
        preparing.addView(preparingText,new FrameLayout.LayoutParams(-1,-1));setContentView(preparing);
        // This preflight runs inside :forever, like its eventual companion host.
        dualPreparation=com.winlator.wowmobile.dualdisplay.DualDisplayPreparation.start(this,selected->{
            if(session.isStopping() || isFinishing() || isDestroyed())return;
            if(dualPreparation!=null)dualPreparation.handoff(getIntent());
            startPreparedRuntime(selected);
        });
    }

    private void startPreparedRuntime(com.winlator.wowmobile.dualdisplay.DualDisplayPreparation.Selection selected) {
        String desktop = com.winlator.wowmobile.WrathRTHardware.display(this).desktop();
        try {
            File game = ForeverExternalStorage.gameFolder(getFilesDir(),true);
            if (game.isDirectory()) new com.winlator.wowmobile.dualdisplay.DualHudCanvasStore(game).restore();
            dualHudPlan = new com.winlator.wowmobile.dualdisplay.DualHudLaunch(this,selected).plan(new File(game, "WTF/Config.wtf"),
                    com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Client.FOREVER);
            if (dualHudPlan != null) {
                desktop = dualHudPlan.desktopResolution();
                com.winlator.wowmobile.dualdisplay.DualHudLaunch.put(getIntent(), dualHudPlan);
            }
        } catch (java.io.IOException failure) {
            String reason=failure.getMessage();
            android.widget.Toast.makeText(this, com.winlator.wowmobile.ImitoLanguage.label(this,
                    reason==null?"Cannot restore the game display settings.":reason), android.widget.Toast.LENGTH_LONG).show();
            finish(); return;
        }
        server = new XServer(this, new ScreenInfo(desktop));
        server.nativeHardwareBuffers = true;
        server.windowGraphicsCompatibility = true;
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xff090d14);
        display = new XServerView(this, server);
        org.json.JSONObject gpu = com.winlator.wowmobile.WrathRTHardware.facts(this);
        useNativeGameBuffer = dualHudPlan == null && !com.winlator.wowmobile.dualdisplay.DualDisplayController.enabled(this)
                && ForeverGraphicsPolicy.measuredXclipse(gpu.optInt("vkVendor"), gpu.optInt("vkDevice"), gpu.optInt("vkDriver"));
        display.setTargetFrameRate(getIntent().getBooleanExtra(EXTRA_ECO_ENABLED, false)
                ? com.winlator.wowmobile.FramePacingPolicy.ecoLimit(getIntent().getIntExtra(
                    EXTRA_ECO_FPS, com.winlator.wowmobile.FramePacingPolicy.ECO_FPS)) : 0);
        server.setRenderer(display.getRenderer());
        display.getRenderer().setCursorVisible(true);
        guestCanvas = new FrameLayout(this);
        guestCanvas.addView(display, new FrameLayout.LayoutParams(-1, -1));
        touch = new TouchpadView(this, server, false);
        touch.setMoveCursorToTouchpoint(true);
        touch.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !gameViewport && runtime != null)
                return !runtime.launcherInteraction();
            return false;
        });
        guestCanvas.addView(touch, new FrameLayout.LayoutParams(-1, -1));
        gameTouch = new WrathRTTouchView(this, server, WrathRTTouchContract.BATCH_STRIP_CELLS);
        gameTouch.setVirtualCameraEnabled(getIntent().getBooleanExtra(EXTRA_VIRTUAL_CAMERA,false));
        secondScreen = com.winlator.wowmobile.dualdisplay.DualDisplayPreparation.adopt(this,server,gameTouch::secondaryTargetsReady,gameTouch::controllerSessionFocusChanged);
        dualPreparation=null;
        secondScreen.configureHud(display.getRenderer(), com.winlator.wowmobile.dualdisplay.DualHudLaunch.get(getIntent()));
        if(activityResumed)secondScreen.resume();
        if(com.winlator.wowmobile.dualdisplay.DualDisplayController.enabled(this))
            gameTouch.setControllerSessionFocus(secondScreen::hasSessionFocus);
        gameTouch.setVisibility(View.GONE);
        gameTouch.setPlayModeAvailable(true);
        gameTouch.setMode(WrathRTInputRouter.Mode.INTERFACE);
        gameTouch.setKeyboardCallback(() -> { if (gameIme != null) gameIme.showAutomatically(); });
        gameTouch.setControllerKeyboardCallback(() -> { if (gameIme != null) gameIme.show(); });
        gameTouch.setMenuCallback(() -> {
            gameTouch.releaseAllInputs();
            if (gameIme != null) gameIme.hide();
            server.injectKeyPress(XKeycode.KEY_ESC); server.injectKeyRelease(XKeycode.KEY_ESC);
        });
        gameTouch.setControllerCursorListener(display.getRenderer()::setControllerCursorVisible);
        touch.setExternalMouseCursorListener(display.getRenderer()::setPhysicalMouseCursorVisible);
        touch.setControllerCapturedPointer(event -> blockLauncherPointer(event) || gameTouch.onControllerPointer(event, true),
                gameTouch::onControllerCaptureLost);
        gameTouch.setOnCapturedPointerListener((view, event) ->
                (event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) || event.isFromSource(InputDevice.SOURCE_MOUSE))
                        && touch.onCapturedPointer(view, event));
        guestCanvas.addView(gameTouch, new FrameLayout.LayoutParams(-1, -1));
        launcherScroll = new ScrollView(this) {
            @Override public boolean onInterceptTouchEvent(MotionEvent event) {
                return !gameViewport && super.onInterceptTouchEvent(event);
            }
        };
        launcherScroll.setFillViewport(true);
        launcherScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        launcherScroll.addView(guestCanvas, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams guestLayout = new FrameLayout.LayoutParams(-1, -1);
        guestLayout.topMargin = 0;
        frame.addView(launcherScroll, guestLayout);
        FrameLayout cover = new FrameLayout(this);
        ImageView art = new ImageView(this);
        art.setImageResource(com.winlator.R.drawable.imito_hero_forever);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.addView(art, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout loading = new LinearLayout(this);
        loading.setOrientation(LinearLayout.VERTICAL); loading.setGravity(Gravity.CENTER);
        loading.setPadding(dp(24), dp(12), dp(24), dp(12));
        loading.setBackgroundColor(0xa0090d14);
        ImageView logo = new ImageView(this);
        logo.setContentDescription("World of Warcraft - Forever");
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int logoHeight = dp(Math.max(64, Math.min(156,
                getResources().getConfiguration().screenHeightDp - 140)));
        // Keep the official source image unchanged, but decode only the pixels
        // needed here instead of allocating a full 4550 x 3850 bitmap at startup.
        android.graphics.BitmapFactory.Options logoOptions = new android.graphics.BitmapFactory.Options();
        logoOptions.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeResource(getResources(), com.winlator.R.drawable.imito_forever_logo, logoOptions);
        logoOptions.inSampleSize = 1;
        while (logoOptions.outHeight / (logoOptions.inSampleSize * 2) >= logoHeight)
            logoOptions.inSampleSize *= 2;
        logoOptions.inJustDecodeBounds = false;
        logo.setImageBitmap(android.graphics.BitmapFactory.decodeResource(getResources(),
                com.winlator.R.drawable.imito_forever_logo, logoOptions));
        LinearLayout.LayoutParams logoLayout = new LinearLayout.LayoutParams(-1, logoHeight);
        logoLayout.bottomMargin = dp(12);
        loading.addView(logo, logoLayout);
        loading.addView(new ProgressBar(this), new LinearLayout.LayoutParams(dp(32), dp(32)));
        TextView hint = new TextView(this); com.winlator.wowmobile.ImitoLanguage.set(hint,"Opening Battle.net...");
        loadingHint = hint;
        hint.setTextColor(0xffeeeeee); hint.setTextSize(16); hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(12), 0, dp(4));
        hint.setMinHeight(dp(48));
        loading.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        cover.addView(loading, new FrameLayout.LayoutParams(-1, -1));
        cover.setClickable(true);
        frame.addView(cover, guestLayout);
        loadingCover = cover;
        launcherScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            resizeGuestCanvas();
            if (keyboardVisible) launcherScroll.post(this::positionKeyboardField);
        });
        configureViewport();
        editor = new ForeverKeyboard();
        frame.addView(editor, new FrameLayout.LayoutParams(1, 1));
        LinearLayout bar = new LinearLayout(this);
        launcherBar = bar;
        bar.setVisibility(View.GONE);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xe618202c);
        Button keyboard = new Button(this, null, 0, com.winlator.R.style.ImitoSettingsAction); com.winlator.wowmobile.ImitoLanguage.set(keyboard,"Keyboard");
        keyboard.setTextSize(14); keyboard.setMinHeight(0); keyboard.setMinimumHeight(0);
        keyboard.setGravity(Gravity.CENTER); keyboard.setPadding(dp(8), 0, dp(8), 0);
        keyboard.setOnClickListener(v -> {
            if (blockLauncherInput()) return;
            if (!keyboardVisible && windowArea != null) {
                keyboardRestoreScroll = launcherScroll.getScrollY();
                keyboardAnchor = (server.pointer.getY() - windowArea.y) / (float)windowArea.height;
            }
            focusLauncher(true);
            if (editor.requestFocus()) {
                // Let Android connect this editor to the IME after window focus.
                // An immediate showSoftInput call can be ignored during startup
                // or after returning from another app. Do not force a persistent IME.
                androidx.core.view.WindowCompat.getInsetsController(getWindow(), editor)
                        .show(androidx.core.view.WindowInsetsCompat.Type.ime());
            }
        });
        Button close = new Button(this, null, 0, com.winlator.R.style.ImitoSettingsAction); com.winlator.wowmobile.ImitoLanguage.set(close,"Close");
        close.setTextSize(14); close.setMinHeight(0); close.setMinimumHeight(0);
        close.setGravity(Gravity.CENTER); close.setPadding(dp(8), 0, dp(8), 0);
        close.setOnClickListener(v -> stopSession());
        status = new TextView(this); status.setTextColor(0xffe7c77e);
        status.setTextSize(14); status.setPadding(dp(12), 0, dp(12), 0);
        status.setGravity(Gravity.CENTER);
        status.setMaxLines(2);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setOnClickListener(v -> {
            android.text.Layout layout = status.getLayout();
            if (layout == null || layout.getLineCount() == 0) return;
            int last = layout.getLineCount() - 1;
            if (layout.getEllipsisCount(last) == 0 && layout.getLineBottom(last) <= status.getHeight()) return;
            com.winlator.wowmobile.PublicTheme.dialog(this).setTitle("Battle.net")
                    .setMessage(status.getText())
                    .setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this,"OK"), null).show();
        });
        com.winlator.wowmobile.ImitoLanguage.set(status,"Preparing Battle.net...");
        bar.addView(keyboard, new LinearLayout.LayoutParams(dp(104), -1));
        bar.addView(status, new LinearLayout.LayoutParams(0, -1, 1));
        Button loginHelp = new Button(this, null, 0, com.winlator.R.style.ImitoSettingsAction);
        com.winlator.wowmobile.ImitoLanguage.set(loginHelp,"Sign-in help");
        loginHelp.setTextSize(14); loginHelp.setMinHeight(0); loginHelp.setMinimumHeight(0);
        loginHelp.setGravity(Gravity.CENTER); loginHelp.setPadding(dp(8), 0, dp(8), 0);
        loginHelp.setVisibility(View.GONE);
        loginHelp.setOnClickListener(v -> showLoginHelp());
        bar.addView(loginHelp, new LinearLayout.LayoutParams(dp(112), -1));
        reload = new Button(this, null, 0, com.winlator.R.style.ImitoSettingsAction);
        com.winlator.wowmobile.ImitoLanguage.set(reload,"Reload"); reload.setTextSize(14); reload.setMinHeight(0); reload.setMinimumHeight(0);
        reload.setGravity(Gravity.CENTER); reload.setPadding(dp(8), 0, dp(8), 0);
        reload.setVisibility(View.GONE);
        reload.setOnClickListener(v -> {
            if (gameWithoutWindow) showRestartConfirmation();
            else reloadLauncher();
        });
        bar.addView(reload, new LinearLayout.LayoutParams(dp(88), -1));
        bar.addView(close, new LinearLayout.LayoutParams(dp(88), -1));
        FrameLayout.LayoutParams barLayout = new FrameLayout.LayoutParams(-1, dp(40), Gravity.TOP);
        frame.addView(bar, barLayout);
        ImageButton gameKeys = new ImageButton(this);
        gameKeyboard = gameKeys;
        gameKeys.setImageResource(com.winlator.R.drawable.icon_keyboard);
        gameKeys.setImageTintList(android.content.res.ColorStateList.valueOf(0xffe7c77e));
        gameKeys.setContentDescription(com.winlator.wowmobile.ImitoLanguage.label(this,"Keyboard"));
        gameKeys.setTooltipText(com.winlator.wowmobile.ImitoLanguage.label(this,"Tap a text field, then Keyboard"));
        gameKeys.setPadding(dp(10), dp(10), dp(10), dp(10));
        android.graphics.drawable.GradientDrawable keyBackground = new android.graphics.drawable.GradientDrawable();
        keyBackground.setColor(0xe618202c); keyBackground.setCornerRadius(dp(10));
        keyBackground.setStroke(dp(1), 0xffb29a65); gameKeys.setBackground(keyBackground);
        gameKeys.setVisibility(View.GONE);
        FrameLayout.LayoutParams keyLayout = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.LEFT);
        keyLayout.leftMargin = dp(8); keyLayout.topMargin = dp(8);
        frame.addView(gameKeys, keyLayout);
        gameKeys.setOnClickListener(v -> {
            if (!gameViewport || gameIme == null || session.isStopping()) return;
            gameTouch.prepareManualEditor();
            gameIme.show(); // Explicit request also works with automatic keyboard disabled.
        });
        frame.setOnApplyWindowInsetsListener((view, insets) -> {
            boolean visible = insets.isVisible(WindowInsets.Type.ime());
            android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
            android.graphics.Insets navigation = insets.getInsets(WindowInsets.Type.navigationBars());
            view.setPadding(navigation.left, 0, navigation.right,
                    gameViewport ? navigation.bottom : Math.max(ime.bottom, navigation.bottom));
            if (keyboardVisible != visible) {
                android.util.Log.w("ImitoForever", "ime-visible=" + visible + ",bottom=" + ime.bottom);
                keyboardVisible = visible;
                launcherScroll.post(() -> {
                    if (keyboardVisible) positionKeyboardField();
                    else launcherScroll.scrollTo(0, keyboardRestoreScroll);
                });
            }
            return view.onApplyWindowInsets(insets);
        });
        setContentView(frame);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        startForegroundService(new Intent(this, ForeverSessionService.class));
        showStatus("Checking graphics...");
        // Measure in this runtime process: a retained Forever process must not
        // use stale SharedPreferences cached before the launcher inspected it.
        boolean requestedR10 = getIntent().getBooleanExtra(EXTRA_PANVK_R10, false);
        com.winlator.wowmobile.WrathRTHardware.inspectForForever(this, requestedR10, error -> {
            if (session.isStopping() || isFinishing() || isDestroyed()) return;
            if (error != null) { showFailure(error); return; }
            // A successful probe publishes a fresh facts object. Keep that object for the
            // entire startup, even if a later probe replaces the process-wide cache.
            org.json.JSONObject measured = com.winlator.wowmobile.WrathRTHardware.facts(this);
            configureNativePresent(measured);
            prepareRuntime(loginHelp, measured, requestedR10);
        });
    }

    private void configureNativePresent(org.json.JSONObject measured) {
        boolean alternativeDriver = com.winlator.wowmobile.WrathRTHardware.usesAlternativeForForever(measured);
        long vendor = measured.optLong("vkVendor"), device = measured.optLong("vkDevice");
        long systemDriver = measured.optLong("vkDriver"), selectedDriver = measured.optLong("alternativeDriver");
        server.refreshNativeImports = alternativeDriver
                && ForeverGraphicsPolicy.refreshPanvkPresent(vendor, device, systemDriver, selectedDriver);
        boolean tracePresent = alternativeDriver
                ? ForeverGraphicsPolicy.tracePanvkPresent(vendor, device, systemDriver, selectedDriver)
                : ForeverGraphicsPolicy.traceSystemPresent(vendor, device, systemDriver);
        if (tracePresent) {
            com.winlator.xserver.extensions.NativePresentTrace trace = new com.winlator.xserver.extensions.NativePresentTrace();
            trace.setResumed(activityResumed, android.os.SystemClock.elapsedRealtime());
            ((com.winlator.xserver.extensions.PresentExtension) server.getExtensionByName("Present")).setNativeTrace(trace);
            nativePresentTrace = trace;
        }
    }

    private void prepareRuntime(Button loginHelp, org.json.JSONObject measured, boolean requestedR10) {
        session.prepare(() -> {
            try {
                if (session.isStopping()) return;
                com.winlator.wowmobile.TouchLayoutBackupController.recoverForever(getFilesDir());
                String driverPath = null;
                long[] r10 = requestedR10 ? ForeverPanvkR10.probeResult(measured) : null;
                String r10Identity = null;
                if (r10 != null) {
                    String directory = getApplicationInfo().nativeLibraryDir;
                    File file = new File(directory, ForeverPanvkR10.FILE);
                    File guard = new File(directory, "libimito_forever_panvk_guard.so");
                    try {
                        android.system.StructStat before = android.system.Os.lstat(file.getPath());
                        if (guard.isFile() && ForeverPanvkR10.verifiedLibrary(directory) != null) {
                            android.system.StructStat after = android.system.Os.lstat(file.getPath());
                            if (before.st_dev == after.st_dev && before.st_ino == after.st_ino) {
                                driverPath = file.getAbsolutePath();
                                r10Identity = Long.toUnsignedString(after.st_dev) + ":" + Long.toUnsignedString(after.st_ino);
                            }
                        }
                    } catch (android.system.ErrnoException unavailable) { /* Run the baseline. */ }
                    if (r10Identity == null) r10 = null;
                }
                if (session.isStopping()) return;
                if (r10 != null) server.refreshNativeImports = true;
                else driverPath = com.winlator.wowmobile.WrathRTHardware.foreverVulkanPath(this, measured);
                if (requestedR10 && r10 == null)
                    runOnUiThread(() -> android.widget.Toast.makeText(this,
                            com.winlator.wowmobile.ImitoLanguage.label(this, ForeverPanvkR10.FALLBACK_MESSAGE),
                            android.widget.Toast.LENGTH_LONG).show());
                runtime = new ForeverRuntime(this, getIntent().getBooleanExtra(EXTRA_ECO_ENABLED, false),
                        getIntent().getIntExtra(EXTRA_ECO_FPS, com.winlator.wowmobile.FramePacingPolicy.ECO_FPS),
                        ForeverAccountAction.parse(getIntent().getStringExtra(EXTRA_ACCOUNT_ACTION)), measured, driverPath, r10, r10Identity);
                runtime.setDualHudPlan(dualHudPlan);
                runtime.setActivityResumed(activityResumed);
                if (getIntent().getBooleanExtra(EXTRA_MANUAL_RECOVERY, false)) runtime.requireManualPlay();
                runtime.noteSetupRetry(retrySetupStage);
                if (nativePresentTrace != null) runtime.bindPresentTrace(nativePresentTrace);
                if (session.isStopping()) return;
                RootFS fs = RootFS.forever(this);
                File root = fs.getRootDir();
                environment = new XEnvironment(this, fs, new File(root, "session-tmp"));
                environment.addComponent(new SysVSharedMemoryComponent(server, UnixSocketConfig.create(root.getPath(), UnixSocketConfig.SYSVSHM_SERVER_PATH)));
                environment.addComponent(new XServerComponent(server, UnixSocketConfig.create(root.getPath(), UnixSocketConfig.XSERVER_PATH)));
                ALSAClient.Options audio = new ALSAClient.Options(); audio.rawSharedBuffer = true;
                environment.addComponent(new ALSAServerComponent(UnixSocketConfig.create(root.getPath(), UnixSocketConfig.ALSA_SERVER_PATH), audio));
                environment.startEnvironmentComponents(session::isStopping);
                if (session.isStopping()) return;
                showStatus("Starting Battle.net...");
                runtime.start(session::isStopping, update -> runOnUiThread(() -> {
                    if (session.isStopping() || gameViewport) return;
                    showAccountChoice(update);
                    // Keep the cover informative while no guest window is visible,
                    // including launcher reloads and final installation work.
                    com.winlator.wowmobile.ImitoLanguage.set(loadingHint,update.text);
                    // Setup may need input before the launcher can ever report a login form.
                    launcherContentReady = update.showLauncherWindow && !runtime.launcherGraphicsBlocked();
                    launcherStalled = update.stalled;
                    launcherLoginPageStalled = update.loginPageStalled;
                    gameStarting = update.gameStarting;
                    gameWithoutWindow = update.gameWithoutWindow;
                    updateLauncherVisibility();
                    com.winlator.wowmobile.ImitoLanguage.set(status,update.loginPageStalled ? "Battle.net" : update.text);
                    if (update.showLoginHelp)
                        com.winlator.wowmobile.ImitoLanguage.set(loginHelp, launcherRecoveryCovered() ? "Help" : "Sign-in help");
                    loginHelp.setVisibility(update.showLoginHelp ? View.VISIBLE : View.GONE);
                    com.winlator.wowmobile.ImitoLanguage.set(reload, update.gameWithoutWindow ? "Retry" : "Reload");
                    reload.setVisibility(update.gameWithoutWindow || update.stalled || update.formReady ? View.VISIBLE : View.GONE);
                    runtime.setLauncherSurface(launcherSurface());
                }), failure -> runOnUiThread(() -> {
                    if (session.isStopping()) return;
                    if (failure == null) stopSession();
                    else showFailure(failure);
                }));
            } catch (Exception failure) {
                android.util.Log.w("ImitoForever", "startup_failed=" + failure.getClass().getSimpleName());
                runOnUiThread(() -> {
                    if (isFinishing() || session.isStopping()) return;
                    showFailure(failure.getMessage() == null ? "The runtime could not start." : failure.getMessage());
                });
            }
        });
    }

    private String launcherSurface() {
        com.winlator.xserver.Window window = launcherWindow;
        if (window == null || windowArea == null) return "no-viewport";
        if (!window.attributes.isViewable()) return "not-viewable";
        if (windowArea.width < 240 || windowArea.height < ForeverWindowLayout.MIN_LAUNCHER_CONTENT_HEIGHT)
            return "undersized";
        return loadingCover.getVisibility() == View.VISIBLE ? "viewable-covered" : "visible";
    }

    private void updateLauncherVisibility() {
        com.winlator.xserver.Window window = launcherWindow;
        boolean visible = window != null && window != reloadingWindow && window.attributes.isViewable()
                && windowArea != null && windowArea.width >= 240
                && windowArea.height >= ForeverWindowLayout.MIN_LAUNCHER_CONTENT_HEIGHT;
        boolean show = visible && !gameWithoutWindow && (runtime == null || !runtime.launcherGraphicsBlocked())
                && (launcherDialog || !gameStarting && !launcherLoginPageStalled && launcherContentReady);
        loadingCover.setVisibility(show ? View.GONE : View.VISIBLE);
        showLauncherBar(show || gameWithoutWindow || !gameStarting && launcherStalled);
    }

    private void configureViewport() {
        display.getRenderer().setApplicationViewportClearedListener(() -> {
            if (nativePresentTrace != null)
                nativePresentTrace.select(null, android.os.SystemClock.elapsedRealtime());
            launcherWindow = null;
            runOnUiThread(() -> {
                if (session.isStopping() || launcherWindow != null) return;
                watchFirstPaint(null);
                boolean lostGame = gameViewport;
                gameViewport = false;
                if (lostGame) setGameInput(false);
                windowArea = null;
                launcherDialog = false;
                if (runtime != null) runtime.setGameVisible(false);
                loadingCover.setVisibility(View.VISIBLE);
                showLauncherBar(true);
                updateGameKeyboard();
                if (runtime != null) runtime.setLauncherSurface(launcherSurface());
            });
        });
        server.windowManager.addOnWindowModificationListener(new com.winlator.xserver.WindowManager.OnWindowModificationListener() {
            @Override public void onMapWindow(com.winlator.xserver.Window window) {
                keepLauncherDialogOnScreen(window);
            }
            @Override public void onUpdateWindowGeometry(com.winlator.xserver.Window window, boolean resized) {
                keepLauncherDialogOnScreen(window);
            }
            @Override public void onReparentWindow(com.winlator.xserver.Window window, boolean changed) {
                if (changed) keepLauncherDialogOnScreen(window);
            }
            @Override public void onModifyWindowProperty(com.winlator.xserver.Window window, Property property) {
                keepLauncherDialogOnScreen(window);
            }
            @Override public void onUnmapWindow(com.winlator.xserver.Window window) {
                // WindowManager removes children immediately after this event.
                // Capture ancestry while its tree still exists; the Android
                // callback can run after every child has been detached.
                final com.winlator.xserver.Window selectedAtUnmap = selectedGameWindow;
                final boolean lostGame = lostSelectedGameWindow(window, selectedAtUnmap);
                runOnUiThread(() -> {
                    if (session.isStopping()) return;
                    // A remapped or replacement game may already be visible by
                    // now. An obsolete unmap must not rearm its exit watcher.
                    if (lostGame && selectedGameWindow == selectedAtUnmap && !window.attributes.isMapped()) {
                        if (runtime != null) runtime.gameWindowUnmapped();
                    }
                });
            }
        });
        display.getRenderer().setApplicationViewport(window -> {
            String name = window.getClassName().toLowerCase(java.util.Locale.ROOT);
            if (isGameWindow(window)) return window.isSurface() || isGameClass(name);
            return isTopLevelLauncherWindow(window);
        }, window -> {
            boolean newWindow = launcherWindow != window;
            launcherWindow = window;
            boolean game = isGameWindow(window);
            boolean dialog = !game && isLauncherDialog(window);
            if (game) selectedGameWindow = window;
            if (nativePresentTrace != null)
                nativePresentTrace.select(game ? window : null, android.os.SystemClock.elapsedRealtime());
            WrathRTRenderArea area = ForeverWindowLayout.content(window.getRootX(), window.getRootY(),
                    window.getWidth(), window.getHeight(), game || dialog);
            runOnUiThread(() -> {
                if (session.isStopping() || launcherWindow != window) return;
                boolean changed = !area.sameBounds(windowArea) || game != gameViewport;
                boolean gameChanged = game != gameViewport;
                windowArea = area; gameViewport = game;
                launcherDialog = dialog;
                if (game && (newWindow || window.hasPresentedFrame())) gameWithoutWindow = false;
                watchFirstPaint(game ? window : null);
                if (gameChanged) setGameInput(game);
                if (runtime != null) runtime.setGameVisible(game, game && window.hasPresentedFrame());
                if (game) {
                    loadingCover.setVisibility(View.GONE);
                    showLauncherBar(gameWithoutWindow);
                } else {
                    updateLauncherVisibility();
                    if (runtime != null) runtime.setLauncherSurface(launcherSurface());
                }
                updateGameKeyboard();
                if ((newWindow || gameChanged) && !game) focusLauncher(false);
                if (game && !gameWithoutWindow) { reload.setVisibility(View.GONE); com.winlator.wowmobile.ImitoLanguage.set(status,"WoW Forever"); }
                if (changed) {
                    android.util.Log.w("ImitoForever", "viewport=" + area.width + "x" + area.height + " game=" + game);
                    resizeGuestCanvas();
                    launcherScroll.post(() -> launcherScroll.scrollTo(0, game ? 0 :
                            Math.max(0, guestCanvas.getHeight() - launcherScroll.getHeight()) / 2));
                }
            });
            return area;
        }, area -> {
            if (!session.isStopping()) {
                touch.setWrathRTRenderArea(area);
                gameTouch.setRenderArea(area);
            }
        }, ForeverActivity::compareViewports);
    }

    // Never block input or revealing the game on driver validation. A mapped
    // wrapper without pixels still needs a way out if Play stalls indefinitely.
    private void watchFirstPaint(com.winlator.xserver.Window window) {
        if (!activityResumed || window != null && window.hasPresentedFrame()) window = null;
        if (window == awaitingPaint) return;
        if (firstPaintTimeout != null) reload.removeCallbacks(firstPaintTimeout);
        awaitingPaint = window;
        firstPaintTimeout = null;
        if (window == null || !activityResumed) return;
        final com.winlator.xserver.Window expected = window;
        firstPaintTimeout = () -> {
            if (expected != awaitingPaint || expected != launcherWindow || !gameViewport ||
                    !activityResumed || session.isStopping() || expected.hasPresentedFrame()) return;
            gameWithoutWindow = true;
            com.winlator.wowmobile.ImitoLanguage.set(status, "WoW Forever has no visible game window. You can retry.");
            com.winlator.wowmobile.ImitoLanguage.set(reload, "Retry");
            reload.setVisibility(View.VISIBLE);
            showLauncherBar(true);
        };
        reload.postDelayed(firstPaintTimeout, 60000);
    }

    private boolean canRestartMissingGame() {
        return !session.isStopping() && gameWithoutWindow && activityResumed && (!gameViewport ||
                launcherWindow != null && launcherWindow == awaitingPaint && !launcherWindow.hasPresentedFrame());
    }

    private static int compareViewports(com.winlator.xserver.Window a, com.winlator.xserver.Window b) {
        int pa = isGameWindow(a) ? (a.isSurface() ? 3 : 2) : 0;
        int pb = isGameWindow(b) ? (b.isSurface() ? 3 : 2) : 0;
        // Wine sets the surface property before supplying pixels. A mapped login
        // window must not outrank a smaller, already presenting game during load.
        if (pa == 3 && a.hasPresentedFrame() && a.getWidth() >= 640 && a.getHeight() >= 360) pa++;
        if (pb == 3 && b.hasPresentedFrame() && b.getWidth() >= 640 && b.getHeight() >= 360) pb++;
        if (pa != pb) return Integer.compare(pa, pb);
        // Hit testing and the compositor both prefer the topmost live game.
        // Size remains a fallback until the first full game frame.
        return pa == 0 || pa == 4 ? 0 : Integer.compare(a.getWidth() * a.getHeight(), b.getWidth() * b.getHeight());
    }

    private boolean isTopLevelLauncherWindow(com.winlator.xserver.Window window) {
        if (window.isDesktopWindow() || isGameWindow(window)) return false;
        com.winlator.xserver.Window parent = window.getParent();
        return parent != null && (parent == server.windowManager.rootWindow || parent.isDesktopWindow())
                && (isLauncherWindow(window) || sharesLauncherProcess(window));
    }

    private boolean sharesLauncherProcess(com.winlator.xserver.Window window) {
        int pid = window.getProcessId();
        if (pid <= 0 || window.getTransientFor() != 0) return false;
        // Wine also creates plain top-level file pickers without WM_TRANSIENT_FOR.
        // Establish ownership from a visible, identified launcher in the same process.
        for (com.winlator.xserver.Window sibling : window.getParent().getChildren()) {
            if (sibling != window && sibling.attributes.isViewable() && sibling.getProcessId() == pid
                    && isLauncherClass(sibling.getClassName())) return true;
        }
        return false;
    }

    private boolean isLauncherDialog(com.winlator.xserver.Window window) {
        return window.getType() == com.winlator.xserver.Window.Type.DIALOG || window.getTransientFor() > 0
                || !isLauncherClass(window.getClassName())
                || (window.getRootX() == 0 && window.getRootY() == 0 && window.getWidth() < 1000);
    }

    private void keepLauncherDialogOnScreen(com.winlator.xserver.Window window) {
        if (!window.attributes.isViewable() || window.getWidth() < 240 || window.getHeight() < 160
                || !isTopLevelLauncherWindow(window) || !isLauncherDialog(window)) return;
        if (dialogFitsDesktop(window)) return;
        // A geometry callback occurs before ConfigureWindow sends its own
        // notification. Move after that request and recheck under the X locks.
        display.post(() -> {
            if (session.isStopping() || gameViewport) return;
            try (XLock lock = server.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
                if (!window.attributes.isViewable() || !isTopLevelLauncherWindow(window)
                        || !isLauncherDialog(window) || dialogFitsDesktop(window)) return;
                com.winlator.xserver.Window parent = window.getParent();
                int left = Math.max(0, -parent.getRootX()), top = Math.max(0, -parent.getRootY());
                int right = Math.min(parent.getWidth(), server.screenInfo.width - parent.getRootX());
                int bottom = Math.min(parent.getHeight(), server.screenInfo.height - parent.getRootY());
                if (right <= left || bottom <= top) return;
                short x = (short) ForeverWindowLayout.clampOrigin(window.getX(), window.getWidth(), left, right);
                short y = (short) ForeverWindowLayout.clampOrigin(window.getY(), window.getHeight(), top, bottom);
                if (x == window.getX() && y == window.getY()) return;
                window.setX(x);
                window.setY(y);
                server.windowManager.triggerOnUpdateWindowGeometry(window, false);
                boolean overrideRedirect = window.attributes.isOverrideRedirect();
                com.winlator.xserver.Window previous = window.previousSibling();
                window.sendEvent(com.winlator.xserver.events.Event.STRUCTURE_NOTIFY,
                        new com.winlator.xserver.events.ConfigureNotify(window, window, previous, x, y,
                                window.getWidth(), window.getHeight(), window.getBorderWidth(), overrideRedirect));
                parent.sendEvent(com.winlator.xserver.events.Event.SUBSTRUCTURE_NOTIFY,
                        new com.winlator.xserver.events.ConfigureNotify(parent, window, previous, x, y,
                                window.getWidth(), window.getHeight(), window.getBorderWidth(), overrideRedirect));
            }
        });
    }

    private boolean dialogFitsDesktop(com.winlator.xserver.Window window) {
        com.winlator.xserver.Window parent = window.getParent();
        return window.getX() >= 0 && window.getY() >= 0
                && window.getX() + window.getWidth() <= parent.getWidth()
                && window.getY() + window.getHeight() <= parent.getHeight()
                && window.getRootX() >= 0 && window.getRootY() >= 0
                && window.getRootX() + window.getWidth() <= server.screenInfo.width
                && window.getRootY() + window.getHeight() <= server.screenInfo.height;
    }

    private static boolean isLauncherClass(String className) {
        String name = className.toLowerCase(java.util.Locale.ROOT);
        return name.contains("battle.net") || name.contains("blizzard") || name.contains("agent.exe");
    }

    private boolean isLauncherWindow(com.winlator.xserver.Window window) {
        // Wine setup dialogs may use a generic WM_CLASS. Follow only an actual
        // parent or WM_TRANSIENT_FOR link back to a known launcher window.
        for (int depth = 0; window != null && depth < 12; depth++) {
            if (isLauncherClass(window.getClassName())) return true;
            com.winlator.xserver.Window owner = window.getTransientFor() > 0
                    ? server.windowManager.getWindow(window.getTransientFor()) : null;
            window = owner != null ? owner : window.getParent();
        }
        return false;
    }

    // Wine also unmaps helper windows, dialogs and the previous login surface
    // while the selected game surface continues presenting.
    private static boolean lostSelectedGameWindow(com.winlator.xserver.Window hidden, com.winlator.xserver.Window selected) {
        return selected != null && !hidden.attributes.isMapped() && (hidden == selected || hidden.isAncestorOf(selected));
    }

    private static boolean isGameClass(String name) {
        return name.contains("wow-arm64.exe") || name.equals("wow.exe");
    }
    private static boolean isGameWindow(com.winlator.xserver.Window window) {
        // A named Wine child can still present the game owned by its top-level window.
        for (com.winlator.xserver.Window owner = window; owner != null; owner = owner.getParent()) {
            String name = owner.getClassName().toLowerCase(java.util.Locale.ROOT);
            if (isGameClass(name)) return true;
        }
        return false;
    }

    private void setGameInput(boolean enabled) {
        long generation = ++gameInputGeneration;
        if (secondScreen != null) secondScreen.gameAvailable(enabled);
        gameTouch.releaseAllInputs();
        gameTouch.setVisibility(enabled ? View.VISIBLE : View.GONE);
        display.getRenderer().setCursorVisible(!enabled);
        lastWorldStateAt = -10000;
        if (enabled) {
            android.content.SharedPreferences preferences =
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
            gameIme = new WrathRTImeController(this, guestCanvas, launcherScroll, gameTouch,
                    preferences.getBoolean(WrathRTImeController.PREF_AUTO_KEYBOARD, true),
                    preferences.getBoolean(WrathRTImeController.PREF_AUTO_ZOOM, true));
            display.getRenderer().setWrathRTStateSampler(new WrathRTFrameStateSampler(state -> runOnUiThread(() -> {
                if (!session.isStopping() && gameViewport && generation == gameInputGeneration) {
                    if (state != null && state.world()) lastWorldStateAt = android.os.SystemClock.uptimeMillis();
                    gameTouch.acceptGameState(state);
                    if (state != null) com.winlator.wowmobile.GameSessionRecord.observe(state,
                            hasWindowFocus(), !gameViewport, display.getWidth(), display.getHeight());
                    updateGameKeyboard();
                }
            }), null, new WrathRTSurfaceReadback(display,
                    display.getRenderer()::queueCompletedStatus)));
        } else {
            display.getRenderer().setWrathRTStateSampler(null);
            gameTouch.acceptGameState(null);
            if (gameIme != null) { gameIme.dispose(); gameIme = null; }
            getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        launcherScroll.getRootView().requestApplyInsets();
        updateGameKeyboard();
    }

    private void updateGameKeyboard() {
        if (gameKeyboard == null) return;
        boolean visible = gameViewport && !session.isStopping() && loadingCover.getVisibility() != View.VISIBLE &&
                android.os.SystemClock.uptimeMillis() - lastWorldStateAt > 3000;
        int value = visible ? View.VISIBLE : View.GONE;
        if (gameKeyboard.getVisibility() != value) gameKeyboard.setVisibility(value);
    }

    private void showStatus(String value) { runOnUiThread(() -> { if (!session.isStopping()) com.winlator.wowmobile.ImitoLanguage.set(status,value); }); }
    private boolean launcherRecoveryCovered() {
        return launcherStalled && loadingCover.getVisibility() == View.VISIBLE;
    }

    private void showLoginHelp() {
        String signInHelp = "If the Google sign-in page does not load, tap Reload. Then sign in with the email and password of your existing Battle.net account. If you need a password, use Battle.net account recovery in your browser.";
        if (launcherRecoveryCovered()) {
            String recovery = com.winlator.wowmobile.ImitoLanguage.label(this,
                    "Reload Battle.net and wait for its window to open. If this screen stays open, close it and use Report a problem from the main screen.");
            if (launcherLoginPageStalled)
                recovery += "\n\n" + com.winlator.wowmobile.ImitoLanguage.text(this, signInHelp);
            com.winlator.wowmobile.PublicTheme.dialog(this).setTitle("Battle.net")
                    .setMessage(recovery)
                    .setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this,"Reload"), (dialog, which) -> reloadLauncher())
                    .setNegativeButton(com.winlator.wowmobile.ImitoLanguage.label(this,"Cancel"), null)
                    .show();
            return;
        }
        com.winlator.wowmobile.PublicTheme.dialog(this)
                .setTitle(com.winlator.wowmobile.ImitoLanguage.label(this,"Sign-in help"))
                .setMessage(com.winlator.wowmobile.ImitoLanguage.text(this, signInHelp))
                .setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this,"OK"), null)
                .show();
    }

    private void reloadLauncher() {
        if (runtime == null || gameViewport || session.isStopping()) return;
        reloadingWindow = launcherWindow;
        launcherContentReady = false;
        launcherStalled = false;
        launcherLoginPageStalled = false;
        loadingCover.setVisibility(View.VISIBLE);
        showLauncherBar(false);
          reload.setEnabled(false);
          com.winlator.wowmobile.ImitoLanguage.set(status,"Loading Battle.net...");
          com.winlator.wowmobile.ImitoLanguage.set(loadingHint,status.getText());
        new Thread(() -> {
            String failure = null;
            try { runtime.reloadLauncher(); }
            catch (java.io.IOException error) { failure = error.getMessage(); }
            final String message = failure;
            runOnUiThread(() -> {
                if (session.isStopping()) return;
                reload.setEnabled(true);
                if (message != null) {
                    reloadingWindow = null;
                    loadingCover.setVisibility(!runtime.launcherGraphicsBlocked() && launcherWindow != null && launcherWindow.attributes.isViewable()
                            ? View.GONE : View.VISIBLE);
                    showLauncherBar(true);
                    com.winlator.wowmobile.PublicTheme.dialog(this).setTitle("Battle.net")
                            .setMessage(com.winlator.wowmobile.ImitoLanguage.text(this,message)).setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this,"OK"), null).show();
                }
            });
        }, "ForeverLauncherReload").start();
    }
    private void positionKeyboardField() {
        if (!keyboardVisible || gameViewport || keyboardAnchor < 0) return;
        launcherScroll.scrollTo(0, ForeverWindowLayout.keyboardScroll(guestCanvas.getHeight(),
                launcherScroll.getHeight(), keyboardAnchor));
    }
    private void showLauncherBar(boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        // The sign-in recovery instruction belongs on the cover, beside the toolbar actions.
        if (loadingHint != null) loadingHint.setVisibility(visible && !launcherLoginPageStalled ? View.INVISIBLE : View.VISIBLE);
        if (launcherBar == null || launcherBar.getVisibility() == visibility) return;
        launcherBar.setVisibility(visibility);
        for (View view : new View[]{launcherScroll, loadingCover}) {
            FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams)view.getLayoutParams();
            layout.topMargin = visible ? dp(40) : 0;
            view.setLayoutParams(layout);
        }
    }
    private void focusLauncher(boolean notify) {
        com.winlator.xserver.Window target = launcherWindow;
        if (target == null || server == null || gameViewport || session.isStopping()) return;
        try (XLock lock = server.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
            if (!target.attributes.isViewable()) return;
            com.winlator.xserver.Window previous = server.windowManager.getFocusedWindow();
            // Preserve an active child/modal within the same application.
            if (previous != null && target.isAncestorOf(previous) && previous.attributes.isViewable()) target = previous;
            if (previous != target) {
                if (previous != null) previous.sendEvent(com.winlator.xserver.events.Event.FOCUS_CHANGE,
                        new com.winlator.xserver.events.FocusNotify(false, previous.id));
                server.windowManager.setFocus(target, com.winlator.xserver.WindowManager.FocusRevertTo.PARENT);
                notify = true;
            }
            if (notify) target.sendEvent(com.winlator.xserver.events.Event.FOCUS_CHANGE,
                    new com.winlator.xserver.events.FocusNotify(true, target.id));
        }
    }
    private void resizeGuestCanvas() {
        if (windowArea == null || launcherScroll.getHeight() == 0 || launcherScroll.getWidth() == 0) return;
        int height = ForeverWindowLayout.canvasHeight(launcherScroll.getWidth(), launcherScroll.getHeight(),
                windowArea, getResources().getDisplayMetrics().density, gameViewport);
        if (useNativeGameBuffer) {
            boolean fit = gameViewport && ForeverWindowLayout.useGameBuffer(launcherScroll.getWidth(), height, windowArea);
            int width = fit ? windowArea.width : 0;
            int bufferH = fit ? windowArea.height : 0;
            if (bufferWidth != width || bufferHeight != bufferH) {
                bufferWidth = width;
                bufferHeight = bufferH;
                if (fit) display.getHolder().setFixedSize(width, bufferH);
                else display.getHolder().setSizeFromLayout();
            }
        }
        // ScrollView measures children with an UNSPECIFIED height; a plain
        // FrameLayout with MATCH_PARENT children otherwise collapses to the viewport.
        // View.setMinimumHeight requests another layout even when unchanged.
        // This method is also called from the parent's layout listener, so
        // setting it on every pass otherwise keeps the entire view tree busy
        // at the display refresh rate while the canvas is already the right size.
        if (guestCanvas.getMinimumHeight() != height) guestCanvas.setMinimumHeight(height);
        android.view.ViewGroup.LayoutParams layout = guestCanvas.getLayoutParams();
        if (layout.height != height) android.util.Log.w("ImitoForever", "canvas=" + height + " host=" +
                launcherScroll.getWidth() + "x" + launcherScroll.getHeight() + " density=" + getResources().getDisplayMetrics().density);
        if (layout.height != height) { layout.height = height; guestCanvas.setLayoutParams(layout); }
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void showAccountChoice(ForeverRuntime.ProgressUpdate update) {
        if (accountDialog != null && (update.gameStarting || !offeredAccount.equals(update.accountHash))) {
            accountDialog.dismiss(); accountDialog = null;
        }
        if (accountChoiceHandled || accountDialog != null || update.accountHash.isEmpty() ||
                update.accountLabel.isEmpty() || !activityResumed || isFinishing() || isDestroyed()) return;
        final String choice = update.accountHash;
        offeredAccount = choice;
        accountDialog = com.winlator.wowmobile.PublicTheme.dialog(this)
                .setTitle(com.winlator.wowmobile.ImitoLanguage.format(this, "Use %1$s?", update.accountLabel))
                .setMessage(com.winlator.wowmobile.ImitoLanguage.label(this,
                        "Your choice will be remembered. You can change it in Settings."))
                .setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this, "Play"), (dialog, which) -> {
                    accountChoiceHandled = true; accountDialog = null;
                    if (runtime != null && !session.isStopping()) runtime.confirmAccount(choice);
                })
                .setNegativeButton(com.winlator.wowmobile.ImitoLanguage.label(this, "Choose another account"), (dialog, which) -> {
                    accountChoiceHandled = true; accountDialog = null;
                    if (runtime != null && !session.isStopping()) runtime.chooseAnotherAccount();
                }).setCancelable(false).create();
        accountDialog.show();
        com.winlator.wowmobile.ImitoLanguage.fonts(accountDialog.getWindow().getDecorView());
    }
    private void showFailure(String message) {
        android.app.AlertDialog.Builder dialog = com.winlator.wowmobile.PublicTheme.dialog(this).setTitle("WoW Forever")
                .setMessage(com.winlator.wowmobile.ImitoLanguage.label(this,message))
                .setCancelable(false);
        String close = com.winlator.wowmobile.ImitoLanguage.label(this,"Close");
        if (ForeverRuntime.SETUP_TIMEOUT.equals(message)) {
            dialog.setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this,"Retry"),
                    (ignored, which) -> stopSession(true))
                    .setNegativeButton(close, (ignored, which) -> stopSession());
        } else dialog.setPositiveButton(close, (ignored, which) -> stopSession());
        dialog.show();
    }
    private void showRestartConfirmation() {
        if (!canRestartMissingGame()) return;
        com.winlator.wowmobile.PublicTheme.dialog(this).setTitle("WoW Forever")
                .setMessage(com.winlator.wowmobile.ImitoLanguage.label(this, "Restart this WoW Forever session?"))
                .setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this, "Retry"), (dialog, which) -> {
                    if (!canRestartMissingGame()) return;
                    retryWithManualPlay = true;
                    stopSession(true);
                })
                .setNegativeButton(com.winlator.wowmobile.ImitoLanguage.label(this, "Cancel"), null)
                .show();
    }
    private void stopSession() {
        stopSession(false);
    }
    private void stopSession(boolean retry) {
        if (retry && (session.isStopping() || isFinishing() || isDestroyed())) return;
        retryAfterCleanup = retry;
        if (cleanupComplete) {
            // Android can already have a local relaunch queued for this Intent.
            if (pendingRetryIntent != null) pendingRetryIntent.putExtra(EXTRA_CANCELLED_RETRY, true);
            if (!isFinishing() && !isDestroyed()) finish();
            return;
        }
        if (gameTouch != null) gameTouch.releaseAllInputs();
        session.requestStop();
        watchFirstPaint(null);
        if (status != null) com.winlator.wowmobile.ImitoLanguage.set(status,"Closing...");
        session.stop(() -> runOnUiThread(this::completeSessionStop));
    }
    private void completeSessionStop() {
        cleanupComplete = true;
        if (isFinishing() || isDestroyed()) return;
        if (!retryAfterCleanup) { finish(); return; }
        retryAfterCleanup = false;
        if (retryWithManualPlay && !retryServerStopped) {
            showFailure("WoW Forever did not close completely. Return to the launcher before trying again.");
            return;
        }
        // Keep launch choices and discard the old session's derived display handoff.
        Intent launch = getIntent();
        Bundle options = new Bundle();
        options.putString(EXTRA_LANGUAGE, launch.getStringExtra(EXTRA_LANGUAGE));
        options.putString(EXTRA_ACCOUNT_ACTION, launch.getStringExtra(EXTRA_ACCOUNT_ACTION));
        options.putBoolean(EXTRA_PANVK_R10, launch.getBooleanExtra(EXTRA_PANVK_R10, false));
        options.putBoolean(EXTRA_VIRTUAL_CAMERA, launch.getBooleanExtra(EXTRA_VIRTUAL_CAMERA,false));
        options.putBoolean(EXTRA_MANUAL_RECOVERY, retryWithManualPlay
                || launch.getBooleanExtra(EXTRA_MANUAL_RECOVERY, false));
        if (runtime != null) options.putString(EXTRA_SETUP_RETRY, runtime.setupTimeoutStage());
        options.putBoolean(EXTRA_ECO_ENABLED, launch.getBooleanExtra(EXTRA_ECO_ENABLED, false));
        options.putInt(EXTRA_ECO_FPS, launch.getIntExtra(EXTRA_ECO_FPS,
                com.winlator.wowmobile.FramePacingPolicy.ECO_FPS));
        launch.replaceExtras(options);
        pendingRetryIntent = launch;
        recreate();
    }
    private void cleanup() {
        if (storageLease == null) return;
        try { if (runtime != null) retryServerStopped = runtime.stop(retryWithManualPlay); }
        finally {
            com.winlator.wowmobile.GameSessionRecord.flushForExit();
            try { if (environment != null) environment.stopEnvironmentComponents(); }
            finally {
                stopService(new Intent(this, ForeverSessionService.class));
                if (storageLease != null) {
                    try { storageLease.close(); }
                    catch (java.io.IOException ignored) { }
                    storageLease = null;
                }
            }
        }
    }
    static boolean isActive() { ForeverActivity value = active.get(); return value != null && !value.session.isStopping(); }
    static void closeRemovedTask() { ForeverActivity value = active.get(); if (value != null) value.runOnUiThread(value::stopSession); }
    @Override protected void onDestroy() {
        retryAfterCleanup = false;
        if (accountDialog != null) { accountDialog.dismiss(); accountDialog = null; }
        if(dualPreparation!=null){dualPreparation.cancel();dualPreparation=null;}
        if (secondScreen != null) secondScreen.close();
        if (gameIme != null) { gameIme.dispose(); gameIme = null; }
        if (display != null) display.getRenderer().setWrathRTStateSampler(null);
        session.requestStop(); session.stop(null);
        if (active.get() == this) active.clear();
        super.onDestroy();
    }
    @Override protected void onPause() {
        activityResumed=false;
        watchFirstPaint(null);
        if (runtime != null) runtime.setActivityResumed(false);
        if (nativePresentTrace != null) nativePresentTrace.setResumed(false, android.os.SystemClock.elapsedRealtime());
        if (secondScreen != null) secondScreen.pause();
        com.winlator.wowmobile.GameSessionRecord.phase("background");
        if (gameTouch != null) gameTouch.releaseAllInputs();
        if (display != null) display.onPause(); super.onPause();
    }
    @Override protected void onResume() { super.onResume();activityResumed=true;if (display != null) display.onResume();
        if (gameViewport) watchFirstPaint(launcherWindow);
        if (runtime != null) runtime.setActivityResumed(true);
        if (nativePresentTrace != null) nativePresentTrace.setResumed(true, android.os.SystemClock.elapsedRealtime());
        if (secondScreen != null) secondScreen.resume();
        com.winlator.wowmobile.GameSessionRecord.phase("foreground"); }
    @Override protected void onStop() {
        super.onStop();
        if(dualPreparation!=null){dualPreparation.cancel();dualPreparation=null;session.requestStop();finish();}
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);if(secondScreen!=null)secondScreen.focus(focus);
    }
    @Override public void onBackPressed() {
        if (gameIme != null && gameIme.hide()) return;
        android.app.AlertDialog.Builder menu = com.winlator.wowmobile.PublicTheme.dialog(this)
                .setTitle(gameViewport ? "WoW Forever" : "Battle.net")
                .setPositiveButton(com.winlator.wowmobile.ImitoLanguage.label(this,"Close"), (dialog, which) -> stopSession())
                .setNegativeButton(com.winlator.wowmobile.ImitoLanguage.label(this,"Keep playing"), null);
        if (gameViewport) menu.setNeutralButton(com.winlator.wowmobile.ImitoLanguage.label(this,"Keyboard"), (dialog, which) -> {
            if (gameIme != null) gameIme.show();
        });
        menu.show();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // Joystick and spell taps emit keys without a native mouse click.
        // DesktopHelper's click-to-focus cannot recover them after a launcher
        // window takes focus or the previous focused window disappears.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && gameViewport &&
                activityResumed && hasWindowFocus() && !session.isStopping())
            ForeverInputFocus.restore(server, selectedGameWindow);
        if (touch != null && event.getActionMasked() == MotionEvent.ACTION_DOWN &&
                event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) touch.hideExternalMouseCursor();
        return super.dispatchTouchEvent(event);
    }
    // The clickable cover intercepts touchscreen taps, but external input and a
    // previous IME connection can bypass it. Always drain buttons held on Reload.
    private boolean blockLauncherInput() {
        return !gameViewport && (gameWithoutWindow || runtime != null
                && (runtime.launcherGraphicsBlocked() || runtime.appPlayInFlight()));
    }

    private boolean blockLauncherPointer(MotionEvent event) {
        int action = event.getActionMasked();
        return blockLauncherInput() && action != MotionEvent.ACTION_BUTTON_RELEASE
                && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (gameViewport && gameTouch != null && gameTouch.onControllerMotion(event)) return true;
        if (blockLauncherPointer(event)) return super.dispatchGenericMotionEvent(event);
        if (!gameViewport && runtime != null && event.getActionMasked() == MotionEvent.ACTION_BUTTON_PRESS
                && !runtime.launcherInteraction()) return true;
        return touch != null && touch.onExternalMouseEvent(event) || super.dispatchGenericMotionEvent(event);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event);
        if (blockLauncherInput()) {
            if (event.getAction() == KeyEvent.ACTION_UP && server != null) server.keyboard.onKeyEvent(event);
            return super.dispatchKeyEvent(event);
        }
        if (!gameViewport && runtime != null && event.getAction() == KeyEvent.ACTION_DOWN
                && !runtime.launcherInteraction()) return true;
        if (event.getAction() == KeyEvent.ACTION_DOWN && gameViewport &&
                activityResumed && hasWindowFocus() && !session.isStopping())
            ForeverInputFocus.restore(server, selectedGameWindow);
        if (gameViewport && gameTouch != null && gameTouch.onControllerKey(event)) return true;
        focusLauncher(false);
        return server != null && server.keyboard.onKeyEvent(event) || super.dispatchKeyEvent(event);
    }

    /** The editor never mirrors or persists the account name, password, or authenticator. */
    private final class ForeverKeyboard extends View {
        private final KeyCharacterMap characters = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        private final XKeycode[] unicode = XKeycode.getCustomKeys();
        private int slot;
        ForeverKeyboard() {
            super(ForeverActivity.this); setFocusable(true); setFocusableInTouchMode(true);
            setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
        private void key(int code) {
            if (blockLauncherInput()) return;
            if (code == KeyEvent.KEYCODE_ENTER && runtime != null && !runtime.launcherInteraction()) return;
            focusLauncher(false);
            server.keyboard.onKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            server.keyboard.onKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        }
        @Override public boolean onCheckIsTextEditor() { return true; }
        @Override public InputConnection onCreateInputConnection(EditorInfo info) {
            info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
            info.imeOptions = EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            WrathRTTextInput text = new WrathRTTextInput(new WrathRTTextInput.Sink() {
                @Override public void codePoint(int cp) {
                    if (session.isStopping() || blockLauncherInput()) return;
                    focusLauncher(false);
                    if (cp == '\n' || cp == '\r') { key(KeyEvent.KEYCODE_ENTER); return; }
                    if (cp == '\t') { key(KeyEvent.KEYCODE_TAB); return; }
                    if (cp < 32 || cp == 127) return;
                    KeyEvent[] events = cp < 128 ? characters.getEvents(Character.toChars(cp)) : null;
                    if (events != null) { for (KeyEvent event : events) server.keyboard.onKeyEvent(event); return; }
                    int keysym = WrathRTTextInput.xKeysym(cp);
                    XKeycode chosen = null;
                    for (XKeycode candidate : unicode) if (server.keyboard.hasKeysym(candidate.id, keysym)) { chosen = candidate; break; }
                    if (chosen == null) chosen = unicode[slot++ % unicode.length];
                    server.injectKeyPress(chosen, keysym); server.injectKeyRelease(chosen);
                }
                @Override public void backspace() { key(KeyEvent.KEYCODE_DEL); }
                @Override public void deleteForward() { key(KeyEvent.KEYCODE_FORWARD_DEL); }
            });
            return new BaseInputConnection(this, false) {
                @Override public boolean commitText(CharSequence value, int cursor) {
                    if (blockLauncherInput()) text.finishComposition(); else text.commit(value);
                    return true;
                }
                @Override public boolean setComposingText(CharSequence value, int cursor) {
                    if (blockLauncherInput()) text.finishComposition(); else text.compose(value);
                    return true;
                }
                @Override public boolean finishComposingText() { text.finishComposition(); return true; }
                @Override public boolean deleteSurroundingText(int before, int after) { text.delete(before, after); return true; }
                @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) { return deleteSurroundingText(before, after); }
                @Override public CharSequence getTextBeforeCursor(int length, int flags) { return ""; }
                @Override public CharSequence getTextAfterCursor(int length, int flags) { return ""; }
                @Override public CharSequence getSelectedText(int flags) { return ""; }
                @Override public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) { return null; }
                @Override public boolean performContextMenuAction(int id) { return false; }
                @Override public boolean sendKeyEvent(KeyEvent event) {
                    if (blockLauncherInput() && event.getAction() != KeyEvent.ACTION_UP) return true;
                    if (event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN
                            && runtime != null && !runtime.launcherInteraction()) return true;
                    return server.keyboard.onKeyEvent(event);
                }
                @Override public boolean performEditorAction(int action) {
                    text.finishComposition(); key(action == EditorInfo.IME_ACTION_NEXT ? KeyEvent.KEYCODE_TAB : KeyEvent.KEYCODE_ENTER);
                    ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0);
                    return true;
                }
                @Override public void closeConnection() { text.finishComposition(); super.closeConnection(); }
            };
        }
    }
}
