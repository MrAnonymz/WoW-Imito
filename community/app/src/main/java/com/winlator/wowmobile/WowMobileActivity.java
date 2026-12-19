package com.winlator.wowmobile;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Matrix;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;
import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.FileUtils;
import com.winlator.xenvironment.RootFSInstaller;
import com.winlator.wowmobile.touch.WrathRTImeController;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One quiet scene for downloading, preparing and opening WrathRT. */
public class WowMobileActivity extends AppCompatActivity {
    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(ImitoLanguage.context(base));
    }
    private static WeakReference<WowMobileActivity> visibleLauncher = new WeakReference<>(null);

    /** Called on the UI thread only after the game has presented its first frame.
     * Startup errors can still return to Play; a running game retains no launcher UI. */
    public static void releaseAfterGameReady() {
        WowMobileActivity launcher = visibleLauncher.get();
        visibleLauncher.clear();
        if (launcher != null && !launcher.isFinishing() && !launcher.isDestroyed()) launcher.finish();
    }

    public static final String EXTRA_RETURNED_FROM_GAME = "imito_returned_from_game";
    public static final String EXTRA_GAME_ENDED_BEFORE_WORLD = "imito_game_ended_before_world";
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        if(touchLayouts!=null && touchLayouts.result(requestCode,resultCode,data))return;
        if(classicDrivers!=null&&classicDrivers.result(requestCode,resultCode,data))return;
        if(GameCrashReport.saveResult(this,requestCode,resultCode,data,preparationExecutor))return;
        if(appUpdates!=null && appUpdates.installerResult(requestCode,resultCode,data))return;
        super.onActivityResult(requestCode,resultCode,data);
    }
    @Override protected void onSaveInstanceState(@NonNull Bundle outState) {
        if(touchLayouts!=null)touchLayouts.save(outState);
        super.onSaveInstanceState(outState);
    }
    public static final String PREF_ECO_MODE = EcoModeSettings.PREF_ENABLED;
    public static final String PREF_GAME_FOLDER = "wow_game_folder";
    private SharedPreferences preferences;
    private SharedPreferences downloadPreferences;
    private ClientUpdateController clientUpdates;
    private AppUpdateController appUpdates;
    private ClientLibrary clientLibrary;
    private ClassicDriverOptions classicDrivers;
    private TouchLayoutBackupController touchLayouts;
    private ClientUpdateLease.Preparation clientPreparation;
    private com.winlator.wowmobile.dualdisplay.DualDisplayPreparation dualPreparation;
    private GameReportController gameReports;
    private ImageView hero;
    private LauncherScene launcherScene;
    private LinearLayout panel;
    private ProgressBar progress;
    private TextView status, currentFile, percent, eta;
    private Button play, retry;
    private View account, settingsButton;
    private android.widget.CheckBox ecoMode;
    private boolean launching, autoStartRequested, clientReady;
    private boolean languageSelectionPending;
    private AlertDialog languageDialog;
    private LauncherTutorial tutorial;
    private boolean startupPromptsStarted;
    private boolean returnedFromGame;
    private boolean hardwareChecking = true;
    private String hardwareError;
    private String inspectedPath;
    private PublicGameFiles gameFiles;
    private long requestedAt;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService preparationExecutor = Executors.newSingleThreadExecutor();
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            renderDownload();
            renderClientLibrary();
            if (clientLibrary != null) clientLibrary.resume();
            retryGraphicsStartupIfReady();
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        GameJavaReport.install(this);
        if (com.winlator.XServerDisplayActivity.resumeWrathRTSession(this)) {
            finish();
            return;
        }
        setContentView(R.layout.wow_main_activity);
        ImitoLanguage.fonts(findViewById(android.R.id.content));
        visibleLauncher = new WeakReference<>(this);
        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        // An explicit English choice counts too. Existing saved languages must
        // survive updates without another prompt or a change to the selection.
        languageSelectionPending = !preferences.contains(ImitoLanguage.PREF);
        tutorial = new LauncherTutorial(this, preferences, this::createSettingsDialog,
                page -> gameFiles.fileDialog(page, true), () -> showEcoFpsChoice(false, null), this::resumeLauncher);
        gameReports = new GameReportController(this, this::newDialogBuilder);
        downloadPreferences = getSharedPreferences(GameDownloadService.PREFS, MODE_PRIVATE);
        clientUpdates = new ClientUpdateController(this, preparationExecutor, this::newDialogBuilder, this::renderDownload);
        hero = findViewById(R.id.WrathRTHero);
        launcherScene = new LauncherScene(this, hero, findViewById(R.id.ImitoSceneSubtitle),
                preparationExecutor, this::positionScene);
        panel = findViewById(R.id.WrathRTDownloadPanel);
        progress = findViewById(R.id.WrathRTProgress);
        status = findViewById(R.id.TVWrathRTStatus);
        currentFile = findViewById(R.id.TVWrathRTFile);
        percent = findViewById(R.id.TVWrathRTPercent);
        eta = findViewById(R.id.TVWrathRTEta);
        play = findViewById(R.id.BTPlay);
        retry = findViewById(R.id.BTWrathRTRetry);
        account = findViewById(R.id.BTWrathRTAccount);
        settingsButton = findViewById(R.id.BTImitoSettings);
        settingsButton.setOnClickListener(v -> showSettings());
        settingsButton.setEnabled(false); settingsButton.setAlpha(.32f);
        findViewById(R.id.BTImitoDonateCoffee).setOnClickListener(v -> ProjectDonate.show(this));
        findViewById(R.id.BTImitoDistribution).setOnClickListener(v -> showInstalledReleaseNotes());
        ((TextView)findViewById(R.id.BTImitoDistribution)).setText("WoW Imito\n" + com.winlator.BuildConfig.VERSION_NAME);
        appUpdates = new AppUpdateController(this, this::newDialogBuilder,
                () -> !tutorial.pending() && !clientSelectionBusy());
        ecoMode = findViewById(R.id.WrathRTEcoMode);
        refreshEcoChoice();
        ecoMode.setOnClickListener(v -> {
            boolean forever = com.winlator.wowmobile.official.ForeverClient.selected(this);
            boolean wasEnabled = EcoModeSettings.enabled(preferences,forever);
            // A checkbox toggles before onClick. Keep Eco off until a limit
            // is chosen; Cancel, Back and dismissal leave its saved state off.
            ecoMode.setChecked(false);
            if (wasEnabled) EcoModeSettings.setEnabled(preferences,forever,false);
            else showEcoFpsChoice(true, null);
        });
        play.setOnClickListener(v -> onPlay());
        clientLibrary = new ClientLibrary(this, preparationExecutor, () -> clientSelectionBusy() || (gameFiles != null && gameFiles.busy()),
                this::newDialogBuilder, () -> { inspectClient(true); renderDownload(); renderClientLibrary(); });
        classicDrivers=new ClassicDriverOptions(this,preparationExecutor,this::getGameFolder,
                ()->driverChangeBusy()||(clientLibrary!=null&&clientLibrary.working()),
                ()->{renderDownload();renderClientLibrary();});
        touchLayouts = new TouchLayoutBackupController(this, this::getGameFolder, savedInstanceState);
        findViewById(R.id.BTClientSelect).setOnClickListener(v -> clientLibrary.show());
        findViewById(R.id.BTClientSearch).setOnClickListener(v -> clientLibrary.findClients());
        findViewById(R.id.BTGameFiles).setVisibility(View.GONE);
        play.setOnLongClickListener(v -> { clientLibrary.show(); return true; });
        gameFiles = new PublicGameFiles(this, preparationExecutor, () -> { inspectClient(true); renderDownload(); renderClientLibrary(); }, () -> clientLibrary.findClients(), folder -> clientLibrary.choose(folder), () -> clientSelectionBusy() || clientLibrary.working());
        account.setOnClickListener(v -> { if (clientLibrary != null) clientLibrary.cancelDiscovery(); gameFiles.show(); });
        retry.setOnClickListener(v -> { if (hardwareError != null) inspectHardware(); else startDownload(); });
        findViewById(R.id.WrathRTWordmark).setOnLongClickListener(v -> {
            showHelp();
            return true;
        });
        hero.addOnLayoutChangeListener((view, left, top, right, bottom,
                                       oldLeft, oldTop, oldRight, oldBottom) -> positionScene());
        enterImmersiveMode();
        hero.post(this::positionScene);
        GameDownloadService.ensureNotificationChannel(this);
        // Returning to this scene does not start a runtime. Do not probe the GPU
        // just to show Play after exiting the game. Consume this UI-only hint;
        // prepareRuntime still performs a fresh check before EVERY game launch.
        returnedFromGame = getIntent().getBooleanExtra(EXTRA_RETURNED_FROM_GAME, false);
        getIntent().removeExtra(EXTRA_RETURNED_FROM_GAME);
        boolean endedBeforeWorld = getIntent().getBooleanExtra(EXTRA_GAME_ENDED_BEFORE_WORLD, false);
        getIntent().removeExtra(EXTRA_GAME_ENDED_BEFORE_WORLD);
        if (returnedFromGame && GameStartupRecord.consumeLowAvailableMemoryReturn(this)) {
            android.widget.Toast.makeText(this, R.string.imito_classic_low_memory_after_exit,
                    android.widget.Toast.LENGTH_LONG).show();
        } else if (endedBeforeWorld && !WrathRTGraphicsRecovery.retryPending(this)) {
            android.widget.Toast.makeText(this, ImitoLanguage.text(this,
                    "The game closed. Press Play again or use Report a problem."),
                    android.widget.Toast.LENGTH_LONG).show();
        }
        if (returnedFromGame) hardwareChecking = false;
        else if (!languageSelectionPending) inspectHardware();
        BenchmarkSupport.attach(this);
    }

    private void inspectHardware() {
        hardwareChecking = true;
        hardwareError = null;
        WrathRTHardware.inspect(this, error -> {
            if (isFinishing() || isDestroyed()) return;
            hardwareChecking = false;
            hardwareError = error;
            if (error == null) WrathRTGraphicsRecovery.inspectPreviousCrash(this);
            renderDownload();
            retryGraphicsStartupIfReady();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        AppUpdateRelaunch.foreground(this);
        if (isFinishing() || preferences == null) return;
        if (com.winlator.XServerDisplayActivity.resumeWrathRTSession(this)) {
            finish();
            return;
        }
        // Choose the language before discovery permissions, update prompts or
        // other first-run dialogs. Recreation then starts them in that language.
        if (languageSelectionPending) {
            showLanguageChoice(true);
            return;
        }
        if (tutorial.pending()) {
            inspectClient(true);
            renderDownload();
            renderClientLibrary();
            tutorial.show();
            return;
        }
        resumeLauncher();
    }

    private void resumeLauncher() {
        if (!startupPromptsStarted) {
            startupPromptsStarted = true;
            requestStartupNotifications();
            appUpdates.checkAtStartup(returnedFromGame);
        }
        resumeEdition();
        inspectClient(true);
        if (clientLibrary != null) {
            clientLibrary.foreground();
            clientLibrary.resume();
        }
        handler.removeCallbacks(refresh);
        handler.post(refresh);
        enterImmersiveMode();
        gameReports.resume(getGameFolder());
        if (appUpdates != null) appUpdates.resume();
    }

    /** Public-edition lifecycle integration is supplied explicitly by its source preparation. */
    private void resumeEdition() {
        if (gameFiles != null) gameFiles.resume();
    }

    private void requestStartupNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !preferences.getBoolean("download_notification_asked", false)) {
            preferences.edit().putBoolean("download_notification_asked", true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 7301);
        }
    }

    private void showLanguageChoice(boolean firstLaunch) {
        if (isFinishing() || isDestroyed() || (languageDialog != null && languageDialog.isShowing())) return;
        AlertDialog.Builder builder = newDialogBuilder().setTitle("Language");
        android.widget.ArrayAdapter<String> languages = new android.widget.ArrayAdapter<String>(
                builder.getContext(), android.R.layout.simple_list_item_single_choice, ImitoLanguage.NAMES) {
            @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
                TextView row = (TextView) super.getView(position, recycled, parent);
                // All native names must be readable even while English uses
                // the game's Latin-only font elsewhere in the launcher.
                row.setTypeface(android.graphics.Typeface.DEFAULT);
                return row;
            }
        };
        builder.setSingleChoiceItems(languages, ImitoLanguage.index(this), (dialog, which) -> {
            String old = ImitoLanguage.selected(this);
            String selected = ImitoLanguage.CODES[which];
            ImitoLanguage.select(this, selected);
            dialog.dismiss();
            // Keep first-run work paused until the new Activity has the locale.
            if (firstLaunch || !old.equals(selected)) recreate();
        });
        if (firstLaunch) builder.setCancelable(false);
        else builder.setNegativeButton("Cancel", null);
        languageDialog = builder.create();
        languageDialog.setOnDismissListener(dialog -> languageDialog = null);
        languageDialog.show();
    }

    @Override protected void onPause() {
        if (clientLibrary != null) clientLibrary.cancelDiscovery();
        if (gameReports != null) gameReports.pause();
        if (appUpdates != null) appUpdates.pause();
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (tutorial != null) tutorial.dispose();
        if (languageDialog != null) languageDialog.dismiss();
        if (classicDrivers != null) classicDrivers.dispose();
        if (touchLayouts != null) touchLayouts.dispose();
        if (launcherScene != null) launcherScene.dispose();
        if (appUpdates != null) appUpdates.dispose();
        if (clientLibrary != null) clientLibrary.dispose();
        if (clientUpdates != null) clientUpdates.dispose();
        cancelPreparation();
        if (gameReports != null) gameReports.pause();
        handler.removeCallbacksAndMessages(null);
        preparationExecutor.shutdown();
        if (visibleLauncher.get() == this) visibleLauncher.clear();
        // The loading dialog can share this resource: release our reference,
        // never recycle a bitmap that another window may still be displaying.
        if (hero != null) hero.setImageDrawable(null);
        super.onDestroy();
    }
    @Override protected void onStop() {
        super.onStop();
        if(dualPreparation!=null)cancelPreparation();
    }

    @Override public void onConfigurationChanged(@NonNull Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (hero != null) hero.post(this::positionScene);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enterImmersiveMode();
            retryGraphicsStartupIfReady();
        }
    }

    private void retryGraphicsStartupIfReady() {
        if (preferences == null || tutorial.pending() || hardwareChecking || hardwareError != null || launching ||
                !hasWindowFocus() || isFinishing() || isDestroyed() || !WrathRTGraphicsRecovery.retryPending(this)) return;
        // Focus often returns before the library scan finishes. Consuming the
        // one-shot retry at that point makes onPlay return without starting a game.
        boolean ready = !clientSelectionBusy() && (clientLibrary == null || !clientLibrary.working()) &&
                (appUpdates == null || !appUpdates.blocksGameLaunch());
        GameFolder folder = ready ? getGameFolder() : null;
        try {
            if (WrathRTGraphicsRecovery.takeRetry(this, folder == null ? null : folder.root.getCanonicalPath(), ready))
                onPlay();
        } catch (java.io.IOException unavailable) {
            // The selected volume may still be mounting after returning to the launcher.
        }
    }

    private void enterImmersiveMode() {
        AppUtils.hideSystemUI(this);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void positionScene() {
        int width = hero.getWidth(), height = hero.getHeight();
        if (width <= 0 || height <= 0 || hero.getDrawable() == null) return;
        boolean landscape = width > height;
        int drawableWidth = hero.getDrawable().getIntrinsicWidth();
        int drawableHeight = hero.getDrawable().getIntrinsicHeight();
        float scale = Math.max((float) width / drawableWidth, (float) height / drawableHeight);
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate((width - drawableWidth * scale) / 2f,
            landscape ? 0 : (height - drawableHeight * scale) / 2f);
        hero.setImageMatrix(matrix);

        View wordmark = findViewById(R.id.WrathRTWordmark);
        FrameLayout.LayoutParams wordmarkParams = (FrameLayout.LayoutParams) wordmark.getLayoutParams();
        wordmarkParams.gravity = Gravity.TOP | (landscape ? Gravity.START : Gravity.CENTER_HORIZONTAL);
        wordmarkParams.topMargin = dp(landscape ? 26 : 56);
        wordmarkParams.setMarginStart(dp(landscape ? 44 : 0));
        wordmark.setLayoutParams(wordmarkParams);

        FrameLayout.LayoutParams panelParams = (FrameLayout.LayoutParams) panel.getLayoutParams();
        panelParams.width = Math.min(width - dp(landscape ? 88 : 64), dp(650));
        panelParams.bottomMargin = dp(130);
        panelParams.setMarginStart(0);
        panelParams.setMarginEnd(0);
        panel.setLayoutParams(panelParams);
        FrameLayout.LayoutParams playParams = (FrameLayout.LayoutParams) play.getLayoutParams();
        playParams.bottomMargin = dp(landscape ? 54 : 70);
        play.setLayoutParams(playParams);
        FrameLayout.LayoutParams selectorParams = (FrameLayout.LayoutParams) findViewById(R.id.BTClientSelect).getLayoutParams();
        selectorParams.bottomMargin = playParams.bottomMargin;
        findViewById(R.id.BTClientSelect).setLayoutParams(selectorParams);
        FrameLayout.LayoutParams captionParams = (FrameLayout.LayoutParams) findViewById(R.id.TVClientSelection).getLayoutParams();
        captionParams.bottomMargin = playParams.bottomMargin + dp(68);
        findViewById(R.id.TVClientSelection).setLayoutParams(captionParams);
        View shade = findViewById(R.id.WrathRTBottomShade);
        positionDonateButton();
        FrameLayout.LayoutParams shadeParams = (FrameLayout.LayoutParams) shade.getLayoutParams();
        shadeParams.height = Math.min(height, dp(landscape ? 245 : 360));
        shade.setLayoutParams(shadeParams);
    }

    private void positionDonateButton() {
        View donate = findViewById(R.id.BTImitoDonateCoffee);
        FrameLayout.LayoutParams donateParams = (FrameLayout.LayoutParams) donate.getLayoutParams();
        boolean narrow = getResources().getDisplayMetrics().widthPixels < dp(600);
        boolean searchVisible = findViewById(R.id.BTClientSearch).getVisibility() == View.VISIBLE;
        int end = dp(searchVisible ? (narrow ? 20 : 140) : 80);
        int bottom = dp(searchVisible && narrow ? 66 : 6);
        if (donateParams.getMarginEnd() != end || donateParams.bottomMargin != bottom) {
            donateParams.setMarginEnd(end);
            donateParams.bottomMargin = bottom;
            donate.setLayoutParams(donateParams);
        }
    }

    public GameFolder getGameFolder() {
        if (com.winlator.wowmobile.official.ForeverClient.selected(this)) return null;
        String path = preferences.getString(PREF_GAME_FOLDER, null);
        return path == null ? null : new GameFolder(path);
    }

    private boolean clientSelectionBusy() {
        return driverChangeBusy() || classicDrivers != null && classicDrivers.busy();
    }
    private boolean driverChangeBusy() {
        return launching || hardwareChecking || clientUpdates.checking() || GameDownloadService.pending(this) ||
                ClientUpdateController.operation(this) || com.winlator.XServerDisplayActivity.hasActiveWrathRTSession();
    }
    private void renderClientLibrary() {
        View files=findViewById(R.id.BTGameFiles);
        boolean canChoose=clientLibrary!=null&&!clientSelectionBusy()&&!clientLibrary.working();
        boolean canPick=clientLibrary!=null&&!clientSelectionBusy()&&clientLibrary.canOpenPicker();
        files.setEnabled(canPick);files.setAlpha(canPick?1f:.35f);
        TextView selection = findViewById(R.id.TVClientSelection);
        if (clientLibrary != null) clientLibrary.render(findViewById(R.id.BTClientSelect),
                selection,play,findViewById(R.id.BTClientSearch),panel.getVisibility()==View.VISIBLE);
        boolean suggestPanvk = canChoose && suggestForeverDriver();
        selection.setOnClickListener(suggestPanvk ? v -> {
            if (suggestForeverDriver()) showForeverDriverChoice(null, true);
        } : null);
        selection.setClickable(suggestPanvk);
        if (suggestPanvk) ImitoLanguage.set(selection, "WoW Forever · Try PanVK r10");
        positionDonateButton();
    }

    private void inspectClient(boolean force) {
        boolean forever = com.winlator.wowmobile.official.ForeverClient.selected(this);
        String path = forever ? com.winlator.wowmobile.official.ForeverClient.ID : preferences.getString(PREF_GAME_FOLDER, null);
        if (force || !Objects.equals(path, inspectedPath)) {
            inspectedPath = path;
            GameFolder folder = path == null || forever ? null : new GameFolder(path);
            clientReady = folder != null && folder.isValid();
            launcherScene.refresh(folder);
        }
    }

    private void renderDownload() {
        if (launching || isFinishing() || isDestroyed()) return;
        refreshEcoChoice();
        if (renderForeverSelection()) return;
        if (renderClientUpdate()) return;
        settingsButton.setVisibility(View.VISIBLE);
        account.setVisibility(View.VISIBLE); ImitoLanguage.set((TextView)account,"Game files");
        inspectClient(false);
        boolean active = GameDownloadService.pending(this);
        boolean ready = clientReady && !active && !PublicOfficialDownloads.operation(this) && !hardwareChecking && hardwareError == null;
        boolean needsClient = !clientReady && !active && !hardwareChecking && hardwareError == null;
        status.setGravity(Gravity.CENTER);
        status.setTextColor(needsClient ? 0xfff0d690 : getColor(R.color.imito_progress_gold));
        status.setTextSize(needsClient ? 16 : 18);
        status.setShadowLayer(dp(3),0,dp(1),0xff000000);
        boolean settingsReady = !active && !hardwareChecking;
        settingsButton.setEnabled(settingsReady); settingsButton.setAlpha(settingsReady ? 1f : .32f);
        boolean playReady = ready && (appUpdates == null || !appUpdates.blocksGameLaunch());
        play.setVisibility(View.VISIBLE); play.setEnabled(playReady); play.setAlpha(playReady ? 1f : .32f);
        ecoMode.setVisibility(View.VISIBLE);
        if (ready) { panel.setVisibility(View.GONE); return; }
        panel.setVisibility(View.VISIBLE);
        currentFile.setVisibility(View.GONE); eta.setVisibility(View.GONE); percent.setVisibility(View.GONE);
        retry.setVisibility(View.GONE); progress.setVisibility(View.GONE);
        if (hardwareChecking || hardwareError != null) {
            ImitoLanguage.set(status,hardwareChecking ? "Checking device..." : hardwareError);
            progress.setVisibility(hardwareChecking ? View.VISIBLE : View.GONE); progress.setIndeterminate(true);
            if (!hardwareChecking) { retry.setVisibility(View.VISIBLE);retry.setEnabled(true); }
            return;
        }
        Map<String, ?> snapshot = downloadPreferences.getAll();
        String state = value(snapshot,"state","idle");
        String phase = value(snapshot,"phase","");
        if (active) {
            long done=number(snapshot,"done",0), total=number(snapshot,"total",0);
            boolean checking="checking".equals(phase) || "verifying".equals(phase);
            ImitoLanguage.set(status,checking ? "Preparing your client" : PublicOfficialDownloads.operation(this) ? "Downloading client files" : "Downloading and unpacking");
            currentFile.setVisibility(View.VISIBLE); ImitoLanguage.set(currentFile,value(snapshot,"current_file", ""));
            long filesDone=number(snapshot,"files_done",0),filesTotal=number(snapshot,"files_total",0);
            if(filesTotal>0) currentFile.setText(String.format(java.util.Locale.getDefault(),
                "%d / %d · %s",filesDone,filesTotal,DownloadMessages.file(value(snapshot,"current_file",""))));
            progress.setVisibility(View.VISIBLE);
            percent.setVisibility(total<=0 ? View.GONE : View.VISIBLE);showProgress(done,total);
            eta.setVisibility(View.VISIBLE);
            long elapsed=Math.max(0,(System.currentTimeMillis()-number(snapshot,"started_wall_ms",System.currentTimeMillis()))/1000);
            ImitoLanguage.set(eta,checking && PublicOfficialDownloads.operation(this) ? "Checking files and available storage..." : checking ? "Elapsed " + elapsed + " s - checking archive contents and available storage." : formatEta(number(snapshot,"eta_seconds",-1)));
            if ("downloading_unknown".equals(phase)) ImitoLanguage.set(eta,String.format(java.util.Locale.ROOT,
                "Unpacked size unavailable; 20 GiB storage budget checked. %.2f GiB unpacked.", done/1073741824.0));
        } else if ("paused".equals(state) || "error".equals(state) || "running".equals(state)) {
            ImitoLanguage.set(status,"paused".equals(state) ? "Download paused." : value(snapshot,"message","Download interrupted. Tap Resume."));
            retry.setVisibility(View.VISIBLE);retry.setEnabled(true);
        } else ImitoLanguage.set(status,"Choose your WoW client using Game files.");
    }

    private static String value(Map<String, ?> values, String key, String fallback) {
        Object value = values.get(key);
        return value instanceof String ? (String) value : fallback;
    }

    private static long number(Map<String, ?> values, String key, long fallback) {
        Object value = values.get(key);
        return value instanceof Number ? ((Number) value).longValue() : fallback;
    }

    private int phaseLabel(String phase) {
        if ("downloading".equals(phase)) return R.string.wrathrt_phase_downloading;
        if ("checking".equals(phase) || "verifying".equals(phase))
            return R.string.wrathrt_phase_verifying;
        if ("installing".equals(phase) || "extracting".equals(phase))
            return R.string.wrathrt_phase_installing;
        return R.string.wrathrt_phase_preparing;
    }

    private String formatEta(long seconds) {
        if (seconds < 0) return getString(R.string.wrathrt_eta_pending);
        if (seconds < 60) return getString(R.string.wrathrt_eta_short);
        long minutes = (seconds + 59) / 60;
        if (minutes < 60) return getString(R.string.wrathrt_eta_minutes, minutes);
        return getString(R.string.wrathrt_eta_hours, minutes / 60, minutes % 60);
    }

    private void showProgress(long done, long total) {
        boolean measured = total > 0;
        progress.setIndeterminate(!measured);
        if (measured) {
            double fraction = Math.max(0, Math.min(1, (double) done / total));
            progress.setProgress((int) Math.round(fraction * 10000));
            percent.setText(String.format(Locale.getDefault(), "%.0f %%", fraction * 100));
        }
        else percent.setText("");
    }

    private boolean renderClientUpdate() {
        if (clientUpdates == null) return false;
        boolean checking = clientUpdates.checking();
        boolean operation = ClientUpdateController.operation(this);
        GameFolder folder = getGameFolder();
        boolean incomplete = folder != null && ClientUpdateEngine.incomplete(folder.root);
        if (!checking && !operation && !incomplete) {
            account.setEnabled(true); settingsButton.setEnabled(true); settingsButton.setAlpha(1f);
            ImitoLanguage.set((TextView)retry,"Resume");
            return false;
        }
        boolean active = operation && GameDownloadService.pending(this);
        status.setGravity(Gravity.CENTER);
        status.setTextSize(18);
        status.setTextColor(getColor(R.color.imito_progress_gold));
        ecoMode.setVisibility(View.GONE);
        settingsButton.setVisibility(View.VISIBLE);
        settingsButton.setEnabled(!checking && !active);
        settingsButton.setAlpha(checking || active ? .32f : 1f);
        account.setVisibility(View.VISIBLE); account.setEnabled(!checking && !active);
        play.setVisibility(View.VISIBLE); play.setEnabled(false); play.setAlpha(.32f);
        panel.setVisibility(View.VISIBLE);
        // The progress panel owns this space until checking/updating has finished.
        findViewById(R.id.TVClientSelection).setVisibility(View.GONE);
        currentFile.setVisibility(View.VISIBLE); eta.setVisibility(View.INVISIBLE);
        retry.setVisibility(View.VISIBLE); retry.setEnabled(true);
        ImitoLanguage.set((TextView)retry,checking ? "Cancel" : active ? "Pause" : "Resume");
        boolean waiting = "waiting".equals(downloadPreferences.getString("phase", ""));
        boolean verifying = "checking".equals(downloadPreferences.getString("phase", "")) ||
                "verifying".equals(downloadPreferences.getString("phase", ""));
        boolean installing = "installing".equals(downloadPreferences.getString("phase", ""));
        boolean paused = "paused".equals(downloadPreferences.getString("state", ""));
        // A streamed update downloads and installs thousands of small entries.
        // Keep its heading and layout stable instead of flashing between verbs.
        ImitoLanguage.set(status,checking ? "Checking for updates..." : active ? (waiting ? "Waiting for connection..." : verifying ? "Checking game files..." : "Updating game files...") : paused ? "Update paused." : downloadPreferences.getString("message", "Finish the update before playing."));
        if(checking)ImitoLanguage.set(currentFile,clientUpdates.message());
        else currentFile.setText(downloadPreferences.getString("current_file", ""));
        if(!checking && !active)currentFile.setVisibility(View.GONE);
        long done = checking ? clientUpdates.done() : downloadPreferences.getLong("done", 0);
        long total = checking ? clientUpdates.total() : downloadPreferences.getLong("total", 0);
        progress.setVisibility(checking || active ? View.VISIBLE : View.GONE);
        percent.setVisibility(total > 0 && (checking || active) ? View.VISIBLE : View.GONE);
        showProgress(done, total);
        if (active && !waiting && !verifying && !installing) { eta.setVisibility(View.VISIBLE); ImitoLanguage.set(eta,formatEta(downloadPreferences.getLong("eta_seconds", -1))); }
        return true;
    }

    private void startDownload() {
        if (clientUpdates.retry(getGameFolder())) return;
        if (hardwareChecking || hardwareError != null) return;
        if (GameDownloadService.pending(this)) return;
        if (downloadPreferences.getString("zip_url", "").isEmpty()) { gameFiles.show(); return; }
        autoStartRequested = true;
        requestedAt = SystemClock.elapsedRealtime();
        retry.setEnabled(false);
        retry.setVisibility(View.GONE);
        try {
            GameDownloadService.start(this);
        }
        catch (RuntimeException error) {
            requestedAt = 0;
            downloadPreferences.edit().putString("state", "error")
                .putString("message", getString(R.string.wrathrt_phase_error)).apply();
            android.util.Log.e("WrathRT", "Unable to start download", error);
        }
        renderDownload();
    }

    private void onPlay() {
        if (classicDrivers != null && classicDrivers.busy()) return;
        if (appUpdateBlocksPlay()) return;
        if (clientLibrary != null && clientLibrary.working()) return;
        if (com.winlator.wowmobile.official.ForeverClient.selected(this)) { openForever(); return; }
        if (launching || hardwareChecking || hardwareError != null) return;
        GameFolder folder = getGameFolder();
        if (folder == null || !folder.isValid()) {
            inspectClient(true);
            renderDownload();
            return;
        }
        String realm = WrathRTRealmSettings.selected(this);
        File executable = folder.getLaunchExe(realm);
        if (!executable.isFile() || executable.length() == 0) {
            newDialogBuilder().setTitle("Game server")
                    .setMessage("The downloaded client is missing Wow.exe. Custom servers require the standard WoW 3.3.5a executable.")
                    .setPositiveButton("Close", null).show();
            return;
        }
        prepareRuntime(folder);
    }

    private boolean showStartupMemoryWarning(Runnable start) {
        if (BenchmarkSupport.enabled()) return false;
        android.app.ActivityManager manager = getSystemService(android.app.ActivityManager.class);
        if (manager == null) return false;
        android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        if (!WrathRTPerformanceProfile.hasSevereStartupMemoryPressure(memory.lowMemory, memory.availMem, memory.threshold))
            return false;
        if (launching) finishPreparation();
        newDialogBuilder().setTitle("Low memory")
                .setMessage("Android has very little memory available. Close other apps and tap Play again, or try starting the game anyway.")
                .setPositiveButton("Start anyway", (dialog, which) -> start.run())
                .setNegativeButton("Cancel", null).show();
        return true;
    }

    private void showPreparing() {
        launching = true;
        settingsButton.setVisibility(View.GONE);
        ecoMode.setVisibility(View.GONE);
        findViewById(R.id.WrathRTLoadingAnimation).setVisibility(View.VISIBLE);
        play.setVisibility(View.GONE);
        account.setVisibility(View.GONE);
        panel.setVisibility(View.VISIBLE);
        retry.setVisibility(View.GONE);
        currentFile.setVisibility(View.GONE);
        eta.setVisibility(View.GONE);
        percent.setVisibility(View.VISIBLE);
        progress.setVisibility(View.VISIBLE);
        ImitoLanguage.set(status,R.string.wrathrt_phase_preparing);
        showProgress(0, 0);
    }

    private void prepareRuntime(GameFolder folder) {
        if (appUpdateBlocksPlay()) return;
        Runnable start = () -> clientUpdates.beforePlay(folder, () -> prepareRuntimeAfterUpdate(folder));
        if (!showStartupMemoryWarning(start)) start.run();
    }

    private void prepareRuntimeAfterUpdate(GameFolder folder) {
        if (isFinishing() || isDestroyed()) return;
        if (appUpdateBlocksPlay()) return;
        cancelPreparation();
        final ClientUpdateLease.Preparation preparation;
        try { preparation = ClientUpdateLease.prepare(folder.root); clientPreparation = preparation; }
        catch (java.io.IOException error) { showLaunchError(error.getMessage()); return; }
        showPreparing();
        // Recheck the actual driver before every launch (also after an OS/driver
        // update or a startup failure while the launcher stayed open).
        com.winlator.wowmobile.ImitoLanguage.set(status,"Checking device...");
        WrathRTHardware.inspect(this, error -> {
            if (!preparationCurrent(preparation)) return;
            hardwareError = error;
            if (error != null) {
                showLaunchError(error);
                return;
            }
            WrathRTGraphicsRecovery.inspectPreviousCrash(this);
            prepareCheckedRuntime(folder, preparation);
        });
    }

    private boolean appUpdateBlocksPlay() {
        if (appUpdates == null || !appUpdates.blocksGameLaunch()) return false;
        cancelPreparation();
        if (launching) finishPreparation();
        appUpdates.showInstallationStatus();
        return true;
    }

    private void prepareCheckedRuntime(GameFolder folder, ClientUpdateLease.Preparation preparation) {
        if (!preparationCurrent(preparation)) return;
        com.winlator.xenvironment.RootFS root = com.winlator.xenvironment.RootFS.find(this);
        boolean needsInstall = true;
        try { needsInstall = !root.isValid() || root.getVersion() < RootFSInstaller.LATEST_VERSION || new WowContainerHelper(this).getContainer() == null; }
        catch (RuntimeException ignored) {}
        long available = getFilesDir().getUsableSpace();
        if (needsInstall && available < 2L*1024*1024*1024) {
            showLaunchError(String.format(java.util.Locale.ROOT,
                "Not enough internal storage for installation. Need 2.00 GiB; available %.2f GiB. Game files can stay on your SD card.", available/1073741824.0));
            return;
        }
        ClientUpdateLease.Work installation = preparation.beginWrite();
        if (installation == null) return;
        try {
            RootFSInstaller.prepareSilently(this, this::showProgress, success -> {
                installation.close();
                if (!preparationCurrent(preparation)) return;
                if (!success) {
                    showLaunchError(null);
                    return;
                }
                showProgress(0, 0);
                provisionAndLaunch(folder, preparation);
            });
        } catch (RuntimeException failure) {
            installation.close();
            if (preparationCurrent(preparation)) showLaunchError(null);
        }
    }

    private void refreshEcoChoice() {
        boolean forever = com.winlator.wowmobile.official.ForeverClient.selected(this);
        ecoMode.setText(ImitoLanguage.format(this,"Eco mode (%1$d FPS)",EcoModeSettings.selected(preferences,forever)));
        ecoMode.setChecked(EcoModeSettings.enabled(preferences,forever));
    }

    private AlertDialog showEcoFpsChoice(boolean enableOnSelect, android.widget.Button settingsLabel) {
        final boolean forever = com.winlator.wowmobile.official.ForeverClient.selected(this);
        AlertDialog.Builder builder = newDialogBuilder();
        TextView title = new TextView(builder.getContext());
        PublicTheme.text(title);
        com.winlator.wowmobile.ImitoLanguage.set(title,"Eco FPS limit");
        title.setTextSize(18);
        title.setTextColor(0xffefcf82);
        title.setGravity(android.view.Gravity.CENTER);
        title.setAccessibilityHeading(true);
        title.setPadding(dp(12), dp(12), dp(12), dp(8));
        android.widget.LinearLayout choices = new android.widget.LinearLayout(builder.getContext());
        choices.setOrientation(android.widget.LinearLayout.VERTICAL);
        choices.setPadding(dp(12), 0, dp(12), 0);
        if (com.winlator.wowmobile.official.ForeverClient.selected(this)) {
            TextView explanation = new TextView(builder.getContext());
            PublicTheme.text(explanation);
            com.winlator.wowmobile.ImitoLanguage.set(explanation,"Reduces 3D render scale and background activity. HD interface stays sharp. Graphics settings return after playing.");
            explanation.setTextSize(12);
            explanation.setPadding(0, 0, 0, dp(8));
            choices.addView(explanation);
        }
        AlertDialog dialog = builder.setTitle("Eco FPS limit").setCustomTitle(title)
                .setView(choices).setNegativeButton("Cancel", null).create();
        for (int row = 0; row < 2; row++) {
            android.widget.LinearLayout line = new android.widget.LinearLayout(builder.getContext());
            for (int column = 0; column < 2; column++) {
                final int fps = 30 + (row * 2 + column) * 10;
                android.widget.RadioButton choice = new android.widget.RadioButton(builder.getContext());
                PublicTheme.text(choice);
                choice.setText(fps + " FPS");
                if (fps == 40) choice.setId(R.id.ImitoEcoForty);
                choice.setTextSize(16);
                choice.setMinHeight(dp(48));
                choice.setChecked(fps == EcoModeSettings.selected(preferences,forever));
                choice.setOnClickListener(v -> {
                    EcoModeSettings.select(preferences, fps,forever);
                    if (enableOnSelect) {
                        EcoModeSettings.setEnabled(preferences,forever,true);
                        ecoMode.setChecked(true);
                    }
                    ecoMode.setText(ImitoLanguage.format(this,"Eco mode (%1$d FPS)",fps));
                    if (settingsLabel != null) settingsLabel.setText(ImitoLanguage.format(this,"Eco limit: %1$d FPS",fps));
                    dialog.dismiss();
                });
                line.addView(choice, new android.widget.LinearLayout.LayoutParams(
                        0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            }
            choices.addView(line);
        }
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextSize(14);
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(
                Math.min(dp(300), getResources().getDisplayMetrics().widthPixels - dp(32)),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        return dialog;
    }

    private void showSettings() {
        if (classicDrivers != null && classicDrivers.busy()) return;
        if (launching || hardwareChecking || GameDownloadService.pending(this)) return;
        if (clientLibrary != null) clientLibrary.cancelDiscovery();
        if (clientLibrary != null && clientLibrary.working()) return;
        if (clientUpdates.checking() || GameDownloadService.pending(this)) return;
        createSettingsDialog();
    }

    private AlertDialog createSettingsDialog() {
        boolean foreverAccounts = com.winlator.wowmobile.official.ForeverClient.selected(this);
        View content = getLayoutInflater().inflate(R.layout.wow_settings_dialog, null);
        if(classicDrivers!=null)classicDrivers.bind(content.findViewById(R.id.ImitoSettingsGraphicsPage),getGameFolder());
        ImitoLanguage.fonts(content);
        bindForeverDriver(content.findViewById(R.id.BTImitoForeverDriver));
        android.widget.TextView language = content.findViewById(R.id.BTImitoLanguage);
        language.setText(ImitoLanguage.format(this, "Language: %1$s", ImitoLanguage.NAMES[ImitoLanguage.index(this)]));
        language.setOnClickListener(v -> showLanguageChoice(false));
        android.widget.Button ecoFps = content.findViewById(R.id.BTImitoEcoFps);
        ecoFps.setText(ImitoLanguage.format(this,"Eco limit: %1$d FPS",EcoModeSettings.selected(preferences,com.winlator.wowmobile.official.ForeverClient.selected(this))));
        ecoFps.setOnClickListener(v -> showEcoFpsChoice(false, ecoFps));
        content.findViewById(R.id.BTPublicRealm).setOnClickListener(v -> PublicRealmDialog.show(this, preparationExecutor, getGameFolder()));
        content.findViewById(R.id.BTPublicRealm).setVisibility(com.winlator.wowmobile.official.ForeverClient.selected(this) ? View.GONE : View.VISIBLE);
        content.findViewById(R.id.BTServerAccount).setVisibility(View.GONE);
        View textRenderer = content.findViewById(R.id.BTPublicTextRendering);
        GameFolder textFolder = getGameFolder();
        android.widget.Switch coa64 = content.findViewById(R.id.ImitoCoa64Launch);
        if (!foreverAccounts && textFolder != null) {
            String realm = WrathRTRealmSettings.selected(this);
            if (CoaRuntimePolicy.recognizes(textFolder.root,
                    textFolder.getLaunchExe(realm), WowClientVersion.Family.WOTLK)) {
                String key = coa64Preference(textFolder);
                coa64.setVisibility(View.VISIBLE);
                ImitoLanguage.set(coa64,"Use CoA64 (Box64)");
                coa64.setChecked(preferences.getBoolean(key,false));
                coa64.setOnCheckedChangeListener((button, checked) -> preferences.edit().putBoolean(key,checked).apply());
            }
        }
        textRenderer.setVisibility(textFolder != null && PublicClientValidator.isRebuffed(textFolder.root) ? View.VISIBLE : View.GONE);
        textRenderer.setOnClickListener(v -> PublicTextRendering.show(this, preparationExecutor, getGameFolder()));
        content.findViewById(R.id.BTImitoGameCrashReport).setOnClickListener(v ->
                gameReports.show(getGameFolder()));
        android.widget.Switch zoom = content.findViewById(R.id.ImitoAutoZoom);
        android.widget.Switch autoUpdates = content.findViewById(R.id.ImitoAutoAppUpdates);
        autoUpdates.setChecked(appUpdates.automatic());
        autoUpdates.setOnCheckedChangeListener((button, checked) -> appUpdates.setAutomatic(checked));
        android.widget.Switch autoFind = content.findViewById(R.id.ImitoAutoFindClients);
        autoFind.setChecked(clientLibrary.automaticDetection());
        autoFind.setOnCheckedChangeListener((button, checked) -> {
            clientLibrary.setAutomaticDetection(checked);
            renderClientLibrary();
        });
        android.widget.Switch keyboard = content.findViewById(R.id.ImitoAutoKeyboard);
        android.widget.Switch cameraPad = content.findViewById(R.id.ImitoForeverVirtualCamera);
        if (foreverAccounts) {
            String key = com.winlator.wowmobile.official.ForeverActivity.PREF_VIRTUAL_CAMERA;
            cameraPad.setVisibility(View.VISIBLE);
            ImitoLanguage.set(cameraPad,"Camera pad (drag to turn)");
            cameraPad.setChecked(preferences.getBoolean(key,false));
            cameraPad.setOnCheckedChangeListener((button, checked) -> preferences.edit().putBoolean(key,checked).apply());
        }
        android.widget.Switch controller = content.findViewById(R.id.ImitoControllerEnabled);
        controller.setChecked(preferences.getBoolean(com.winlator.wowmobile.touch.WowGamepadController.PREF_ENABLED, true));
        controller.setOnCheckedChangeListener((button, checked) -> preferences.edit()
                .putBoolean(com.winlator.wowmobile.touch.WowGamepadController.PREF_ENABLED, checked).apply());
        String labelsKey = com.winlator.wowmobile.touch.WowGamepadController.PREF_LABELS;
        String[] labelNames = {"Automatic", "Xbox", "PlayStation / DualShock", "PlayStation / DualSense", "Android / generic", "Odin 2 / Xbox mode", "Odin 2 / Odin mode", "Nintendo Switch Pro", "Razer Kishi V2 / Android"};
        String[] labelValues = {"auto", "xbox", "playstation", "dualsense", "generic", "odin_xbox", "odin_native", "switch", "kishi"};
        android.widget.TextView labels = content.findViewById(R.id.BTImitoControllerLabels);
        int labelIndex = java.util.Arrays.asList(labelValues).indexOf(preferences.getString(labelsKey, "auto"));
        labels.setText(ImitoLanguage.format(this,"Controller labels: %1$s",ImitoLanguage.label(this,labelNames[Math.max(0,labelIndex)])));
        labels.setOnClickListener(v -> newDialogBuilder().setTitle("Controller labels")
                .setSingleChoiceItems(labelNames, Math.max(0, java.util.Arrays.asList(labelValues).indexOf(
                        preferences.getString(labelsKey, "auto"))), (dialog, which) -> {
                    preferences.edit().putString(labelsKey, labelValues[which]).apply();
                    labels.setText(ImitoLanguage.format(this,"Controller labels: %1$s",ImitoLanguage.label(this,labelNames[which])));
                    dialog.dismiss();
                }).setNegativeButton("Cancel", null).show());
        android.widget.Switch secondScreen = content.findViewById(R.id.ImitoSecondScreen);
        secondScreen.setChecked(com.winlator.wowmobile.dualdisplay.DualDisplayController.enabled(this));
        secondScreen.setOnCheckedChangeListener((button, checked) -> preferences.edit()
                .putBoolean(com.winlator.wowmobile.dualdisplay.DualDisplayController.PREF_ENABLED, checked).apply());
        android.widget.TextView modifiers = content.findViewById(R.id.BTImitoControllerModifiers);
        modifiers.setVisibility(foreverAccounts ? View.GONE : View.VISIBLE);
        content.findViewById(R.id.ImitoControllerModifierHint).setVisibility(foreverAccounts ? View.GONE : View.VISIBLE);
        if (foreverAccounts) ImitoLanguage.set((TextView) content.findViewById(R.id.ImitoControllerSetupHint),
                "Enable WoW Imito Input and WoW Imito Touch UI in the game's AddOns menu.");
        String[] modifierNames = {"LT / RT (L2 / R2)", "LB / LT (L1 / L2)", "LB / RB (L1 / R1)"};
        modifiers.setText(ImitoLanguage.format(this,"ConsolePort modifiers: %1$s",modifierNames[com.winlator.wowmobile.touch.WowGamepadController.modifierLayout(this)]));
        modifiers.setOnClickListener(v -> newDialogBuilder().setTitle("ConsolePort action layers")
                .setSingleChoiceItems(modifierNames, com.winlator.wowmobile.touch.WowGamepadController.modifierLayout(this), (dialog, which) -> {
                    preferences.edit().putInt(com.winlator.wowmobile.touch.WowGamepadController.PREF_MODIFIERS, which).apply();
                    modifiers.setText(ImitoLanguage.format(this,"ConsolePort modifiers: %1$s",modifierNames[which]));
                    dialog.dismiss();
                }).setNegativeButton("Cancel", null).show());
        zoom.setChecked(preferences.getBoolean(WrathRTImeController.PREF_AUTO_ZOOM, true));
        keyboard.setChecked(preferences.getBoolean(WrathRTImeController.PREF_AUTO_KEYBOARD, true));
        zoom.setOnCheckedChangeListener((button, checked) -> preferences.edit()
                .putBoolean(WrathRTImeController.PREF_AUTO_ZOOM, checked).apply());
        keyboard.setOnCheckedChangeListener((button, checked) -> preferences.edit()
                .putBoolean(WrathRTImeController.PREF_AUTO_KEYBOARD, checked).apply());
        content.findViewById(R.id.BTImitoDistributionDetails).setOnClickListener(v -> showDistributionNotice());
        content.findViewById(R.id.BTImitoDonate).setOnClickListener(v -> ProjectDonate.show(this));
        LauncherOptions.bindPages(content);
        View header = content.findViewById(R.id.ImitoSettingsHeader);
        ((android.view.ViewGroup) header.getParent()).removeView(header);
        AlertDialog dialog = newDialogBuilder().setTitle("Options").setCustomTitle(header).setView(content).create();
        TextView layoutBackup = content.findViewById(R.id.BTImitoTouchLayoutBackup);
        layoutBackup.setVisibility(foreverAccounts || getGameFolder() != null ? View.VISIBLE : View.GONE);
        ImitoLanguage.set(layoutBackup,"Touch UI layout backup");
        layoutBackup.setOnClickListener(v -> {
            dialog.dismiss();
            touchLayouts.show(foreverAccounts);
        });
        content.findViewById(R.id.BTImitoLauncherGuide).setOnClickListener(v -> {
            dialog.dismiss();
            gameReports.pause();
            appUpdates.pause();
            handler.removeCallbacks(refresh);
            tutorial.restart();
        });
        header.findViewById(R.id.ImitoSettingsClose).setOnClickListener(v -> dialog.dismiss());
        content.findViewById(R.id.BTImitoManageAddons).setOnClickListener(v -> {
            dialog.dismiss();
            AddonManager.show(this, preparationExecutor, getGameFolder(), com.winlator.wowmobile.official.ForeverClient.selected(this));
        });
        Runnable optionalControllerAddons = foreverAccounts ? null : () -> {
            dialog.dismiss();
            AddonManager.show(this, preparationExecutor, getGameFolder(), false);
        };
        content.findViewById(R.id.BTImitoControllerGuide).setOnClickListener(v ->
                LauncherOptions.showControllerGuide(this, optionalControllerAddons));
        content.findViewById(R.id.ImitoForeverAccounts).setVisibility(foreverAccounts ? View.VISIBLE : View.GONE);
        content.findViewById(R.id.BTImitoForeverSwitchAccount).setOnClickListener(v -> {
            dialog.dismiss(); openForeverAccount(com.winlator.wowmobile.official.ForeverAccountAction.SWITCH_WOW_ACCOUNT);
        });
        content.findViewById(R.id.BTImitoForeverSignOut).setOnClickListener(v -> {
            dialog.dismiss(); openForeverAccount(com.winlator.wowmobile.official.ForeverAccountAction.SIGN_OUT);
        });
        content.findViewById(R.id.BTImitoFindClients).setOnClickListener(v -> { dialog.dismiss(); clientLibrary.show(); });
        android.widget.Button updateClient = content.findViewById(R.id.BTImitoClientUpdates);
        String clientName = clientLibrary.selectedLabel();
        updateClient.setText(clientName == null ? ImitoLanguage.label(this,"Update selected client") : ImitoLanguage.format(this,"Update %1$s",clientName));
        updateClient.setEnabled(false);
        updateClient.setAlpha(.35f);
        updateClient.setOnClickListener(v -> {
            dialog.dismiss();
            if (com.winlator.wowmobile.official.ForeverClient.selected(this))
                openForever(com.winlator.wowmobile.official.ForeverAccountAction.MANAGE_DOWNLOAD);
            else clientUpdates.show(getGameFolder());
        });
        View defaults = content.findViewById(R.id.BTWrathRTDefaults);
        View low = content.findViewById(R.id.BTImitoLowSpecs);
        View resolutionChoice = content.findViewById(R.id.BTImitoResolution);
        resolutionChoice.setVisibility(getGameFolder() == null ? View.GONE : View.VISIBLE);
        boolean ready = clientReady && !hardwareChecking && hardwareError == null;
        defaults.setEnabled(ready); low.setEnabled(ready);
        resolutionChoice.setEnabled(ready && !clientSelectionBusy());
        resolutionChoice.setOnClickListener(v -> { dialog.dismiss(); showResolutionChoice(); });
        android.widget.TextView lowHint=content.findViewById(R.id.ImitoLowSpecsHint);
        GameFolder graphicsFolder=getGameFolder();
        if(graphicsFolder!=null) {
            lowHint.setText(ImitoLanguage.format(this,"Minimum detail at %1$s. Keeps your Eco setting.",
                    WrathRTPerformanceProfile.lowSpecResolution(WrathRTHardware.display(this),graphicsFolder.isVanilla()?480:360)));
            lowHint.setVisibility(View.VISIBLE);
        }
        defaults.setOnClickListener(v -> { dialog.dismiss(); resetGraphicsDefaults(false); });
        low.setOnClickListener(v -> { dialog.dismiss(); resetGraphicsDefaults(true); });
        dialog.show();
        LauncherOptions.size(dialog);
        resolveClientUpdateButton(dialog, updateClient, getGameFolder());
        bindVanillaShadows(dialog, content.findViewById(R.id.ImitoVanillaShadows), textFolder);
        return dialog;
    }

    private void resolveClientUpdateButton(AlertDialog dialog, android.widget.Button button, GameFolder folder) {
        if (com.winlator.wowmobile.official.ForeverClient.selected(this)) {
            button.setEnabled(true); button.setAlpha(1f); return;
        }
        if (folder == null) return;
        // Provider detection reads client files. Keep stock clients disabled and
        // perform those reads off the UI thread, using the updater's own policy.
        preparationExecutor.execute(() -> {
            boolean supported;
            try { supported = ClientUpdateSources.detect(folder.root) != null; }
            catch (IOException | SecurityException unavailable) { supported = false; }
            final boolean available = supported;
            runOnUiThread(() -> {
                GameFolder current = getGameFolder();
                if (isFinishing() || isDestroyed() || !dialog.isShowing() ||
                        current == null || !folder.root.equals(current.root)) return;
                button.setEnabled(available);
                button.setAlpha(available ? 1f : .35f);
            });
        });
    }

    private void bindVanillaShadows(AlertDialog dialog, android.widget.Switch toggle, GameFolder folder) {
        if (folder == null) return;
        preparationExecutor.execute(() -> {
            if (!folder.isValid() || !folder.isVanilla()) return;
            Provisioner provisioner = new Provisioner(this, folder);
            String saved = provisioner.getConfigValue("shadowLOD");
            boolean readable = saved != null || provisioner.getLastError() == null;
            runOnUiThread(() -> {
                if (!readable || !isClientSettingsOpen(dialog, folder)) return;
                toggle.setVisibility(View.VISIBLE);
                ImitoLanguage.set(toggle, "Vanilla shadows");
                toggle.setChecked(!"0".equals(saved));
                toggle.setOnClickListener(v -> {
                    boolean desired = toggle.isChecked();
                    if (clientSelectionBusy() || !isClientSettingsOpen(dialog, folder)) {
                        toggle.setChecked(!desired);
                        return;
                    }
                    toggle.setEnabled(false);
                    preparationExecutor.execute(() -> {
                        boolean written = provisioner.setConfigValue("shadowLOD", desired ? "1" : "0");
                        runOnUiThread(() -> {
                            if (!isClientSettingsOpen(dialog, folder)) return;
                            toggle.setEnabled(true);
                            if (!written) {
                                toggle.setChecked(!desired);
                                android.widget.Toast.makeText(this, ImitoLanguage.label(this, "Cannot read or write game settings."),
                                        android.widget.Toast.LENGTH_LONG).show();
                            }
                        });
                    });
                });
            });
        });
    }

    private boolean isClientSettingsOpen(AlertDialog dialog, GameFolder folder) {
        GameFolder current = getGameFolder();
        return !isFinishing() && !isDestroyed() && dialog.isShowing()
                && current != null && folder.root.equals(current.root);
    }

    private void bindForeverDriver(Button button) {
        if (!com.winlator.wowmobile.official.ForeverClient.selected(this)) return;
        org.json.JSONObject measured = WrathRTHardware.facts(this);
        boolean eligible = "complete".equals(measured.optString("systemProbeState"))
                && ForeverPanvkR10.hardware(measured, Build.SOC_MODEL);
        boolean selected = preferences.getBoolean(ForeverPanvkR10.PREFERENCE, false);
        if (!eligible && !selected) return;
        button.setVisibility(View.VISIBLE);
        updateForeverDriverLabel(button, selected);
        button.setOnClickListener(v -> showForeverDriverChoice(button, eligible));
    }

    private boolean suggestForeverDriver() {
        return com.winlator.wowmobile.official.ForeverClient.selected(this)
                && com.winlator.wowmobile.official.ForeverClient.unavailableSummary(this) == null
                && ForeverPanvkR10.suggestForOppo(WrathRTHardware.facts(this), Build.SOC_MODEL,
                        Build.MANUFACTURER, Build.MODEL, preferences.contains(ForeverPanvkR10.PREFERENCE));
    }

    private String optionalForeverDriverLabel() {
        return ForeverPanvkR10.experimental(Build.MANUFACTURER, Build.MODEL)
                ? ForeverPanvkR10.EXPERIMENTAL_LABEL : ForeverPanvkR10.LABEL;
    }

    private void updateForeverDriverLabel(Button button, boolean r10) {
        button.setText(ImitoLanguage.format(this, "Graphics driver: %1$s",
                ImitoLanguage.label(this, r10 ? optionalForeverDriverLabel() : ForeverPanvkR10.BASELINE_LABEL)));
    }

    private void showForeverDriverChoice(Button button, boolean eligible) {
        if (clientSelectionBusy()) return;
        String[] choices = eligible ? new String[]{ForeverPanvkR10.BASELINE_LABEL, optionalForeverDriverLabel()}
                : new String[]{ForeverPanvkR10.BASELINE_LABEL};
        newDialogBuilder().setTitle("Graphics driver")
                .setSingleChoiceItems(ImitoLanguage.items(this, choices),
                        eligible && preferences.getBoolean(ForeverPanvkR10.PREFERENCE, false) ? 1 : 0, (dialog, which) -> {
                            preferences.edit().putBoolean(ForeverPanvkR10.PREFERENCE, which == 1).apply();
                            if (button != null) {
                                updateForeverDriverLabel(button, which == 1);
                                if (!eligible) button.setVisibility(View.GONE);
                            }
                            renderClientLibrary();
                            dialog.dismiss();
                        }).setNegativeButton("Cancel", null).show();
    }

    /** Forever has no realmlist and never enters the legacy provisioning/patching path. */
    private void openForever() {
        openForever(com.winlator.wowmobile.official.ForeverAccountAction.PLAY);
    }

    private void openForeverAccount(com.winlator.wowmobile.official.ForeverAccountAction action) {
        newDialogBuilder().setTitle(action.title()).setMessage(action.instructions())
                .setPositiveButton("Open Battle.net", (dialog, which) -> openForever(action))
                .setNegativeButton("Cancel", null).show();
    }

    private void openForever(com.winlator.wowmobile.official.ForeverAccountAction action) {
        if (!com.winlator.wowmobile.official.ForeverClient.selected(this) || clientSelectionBusy() ||
                (clientLibrary != null && clientLibrary.working()) || appUpdateBlocksPlay()) return;
        String unsupported = com.winlator.wowmobile.official.ForeverClient.unavailableReason(this);
        if (unsupported != null) {
            newDialogBuilder().setTitle("WoW Forever").setMessage(unsupported)
                    .setPositiveButton("Close", null).show();
            return;
        }
        if (!action.automaticPlay()) {
            // ForeverActivity is singleTask. An existing session would keep its
            // original Play request; do not silently reuse it for account changes.
            try (com.winlator.wowmobile.official.ForeverStorage ignored =
                         com.winlator.wowmobile.official.ForeverStorage.acquire(getFilesDir())) {
                // The activity acquires its own lease when this one is released.
            } catch (java.io.IOException busy) {
                newDialogBuilder().setTitle(action.title())
                        .setMessage("Close WoW Forever and Battle.net first, then open this option again.")
                        .setPositiveButton("OK", null).show();
                return;
            }
        }
        // Pass this launch's choice across processes; SharedPreferences caches
        // in the retained Forever process would otherwise keep an older limit.
        startActivity(new Intent(this, com.winlator.wowmobile.official.ForeverActivity.class)
                .putExtra(com.winlator.wowmobile.official.ForeverActivity.EXTRA_LANGUAGE, ImitoLanguage.selected(this))
                .putExtra(com.winlator.wowmobile.official.ForeverActivity.EXTRA_PANVK_R10,
                        preferences.getBoolean(ForeverPanvkR10.PREFERENCE, false))
                .putExtra(com.winlator.wowmobile.official.ForeverActivity.EXTRA_VIRTUAL_CAMERA,
                        preferences.getBoolean(com.winlator.wowmobile.official.ForeverActivity.PREF_VIRTUAL_CAMERA,false))
                .putExtra(com.winlator.wowmobile.official.ForeverActivity.EXTRA_ACCOUNT_ACTION, action.name())
                .putExtra(com.winlator.wowmobile.official.ForeverActivity.EXTRA_ECO_ENABLED, EcoModeSettings.enabled(preferences,true))
                .putExtra(com.winlator.wowmobile.official.ForeverActivity.EXTRA_ECO_FPS, EcoModeSettings.selected(preferences,true)));
    }

    private boolean renderForeverSelection() {
        if (!com.winlator.wowmobile.official.ForeverClient.selected(this)) return false;
        inspectClient(false);
        boolean available = !clientSelectionBusy() && (appUpdates == null || !appUpdates.blocksGameLaunch());
        panel.setVisibility(View.GONE);
        settingsButton.setVisibility(View.VISIBLE); settingsButton.setEnabled(available); settingsButton.setAlpha(available ? 1f : .32f);
        boolean supported = com.winlator.wowmobile.official.ForeverClient.unavailableReason(this) == null;
        play.setVisibility(View.VISIBLE); play.setEnabled(available && supported); play.setAlpha(available && supported ? 1f : .32f);
        ecoMode.setVisibility(View.VISIBLE); ecoMode.setEnabled(available);
        account.setVisibility(View.VISIBLE); ImitoLanguage.set((TextView)account,"Game files");
        return true;
    }

    private void showResolutionChoice() {
        if (clientSelectionBusy() || hardwareError != null) return;
        GameFolder folder = getGameFolder();
        if (folder == null || !folder.isValid()) return;
        WrathRTDisplayPolicy display = WrathRTHardware.display(this);
        int minimumHeight = folder.isVanilla() ? 480 : 360;
        showPreparing();
        preparationExecutor.execute(() -> {
            Provisioner provisioner = new Provisioner(getApplicationContext(), folder);
            String current = provisioner.getConfigValue("gxResolution");
            String error = provisioner.getLastError();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                finishPreparation();
                GameFolder selected = getGameFolder();
                if (selected == null || !folder.root.equals(selected.root) || clientSelectionBusy()) return;
                if (error != null) {
                    newDialogBuilder().setTitle("Game resolution").setMessage(error)
                            .setPositiveButton("Close", null).show();
                    return;
                }
                String[] choices = display.selectableResolutions(minimumHeight, current);
                if (choices.length == 0) return;
                String chosen = current != null ? current :
                        WrathRTHardware.performance(this).defaultResolution(display, minimumHeight);
                int[] index = {java.util.Arrays.asList(choices).indexOf(chosen)};
                AlertDialog.Builder builder = newDialogBuilder().setTitle("Game resolution");
                android.widget.LinearLayout header = new android.widget.LinearLayout(builder.getContext());
                header.setOrientation(android.widget.LinearLayout.VERTICAL);
                TextView title = new TextView(builder.getContext());
                PublicTheme.text(title); ImitoLanguage.set(title, "Game resolution");
                title.setTextSize(23); title.setTextColor(0xffefcf82);
                title.setGravity(android.view.Gravity.CENTER); title.setAccessibilityHeading(true);
                title.setPadding(dp(16), dp(12), dp(16), 0); header.addView(title);
                TextView hint = new TextView(builder.getContext());
                PublicTheme.text(hint);
                hint.setTextSize(14); hint.setPadding(dp(20), dp(8), dp(20), dp(8));
                ImitoLanguage.set(hint, "Applies to this client at the next launch. Higher resolutions need more performance.");
                header.addView(hint);
                AlertDialog choice = builder.setCustomTitle(header).setSingleChoiceItems(choices, index[0],
                        (d, which) -> index[0] = which).setPositiveButton("Apply", (d, which) -> {
                    GameFolder active = getGameFolder();
                    if (index[0] < 0 || clientSelectionBusy() || active == null || !folder.root.equals(active.root)) return;
                    String resolution = choices[index[0]];
                    showPreparing();
                    preparationExecutor.execute(() -> {
                        boolean saved = provisioner.setConfigValue("gxResolution", resolution);
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            finishPreparation();
                            CharSequence message = saved ? ImitoLanguage.format(this,
                                    "Resolution %1$s saved for the next launch.", resolution) :
                                    ImitoLanguage.text(this, provisioner.getLastError());
                            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
                        });
                    });
                }).setNegativeButton("Cancel", null).create();
                choice.show();
                if (choice.getWindow() != null) {
                    android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
                    choice.getWindow().setLayout(Math.min(dp(520), metrics.widthPixels - dp(32)),
                            Math.min(dp(600), metrics.heightPixels - dp(16)));
                }
            });
        });
    }

    private void resetGraphicsDefaults(boolean useLowSpecs) {
        if (launching || hardwareChecking || hardwareError != null) return;
        GameFolder folder = getGameFolder();
        if (folder == null || !folder.isValid()) return;
        WrathRTDisplayPolicy display=WrathRTHardware.display(this);
        int minimumHeight=folder.isVanilla()?480:360;
        String defaultsResolution=WrathRTHardware.performance(this).defaultResolution(display,minimumHeight);
        String resolution = useLowSpecs ? WrathRTPerformanceProfile.lowSpecResolution(display,minimumHeight) : defaultsResolution;
        newDialogBuilder().setTitle(useLowSpecs ? "Low specs" : "Graphics defaults")
                .setMessage(useLowSpecs ? "Use " + resolution + " resolution, minimum graphics, no ground grass or blood effects, and no floating combat numbers? Nameplates may overlap.\n\nEco mode keeps its current setting. Defaults restores normal Low graphics and " + defaultsResolution + "."
                        : "Reset graphics to Low and resolution to " + resolution + "?")
                .setPositiveButton(useLowSpecs ? "Apply" : "Reset", (dialog, which) -> {
                    showPreparing();
                    com.winlator.wowmobile.ImitoLanguage.set(status,"Resetting graphics...");
                    preparationExecutor.execute(() -> {
                        Provisioner provisioner = new Provisioner(getApplicationContext(), folder);
                        boolean success = useLowSpecs ? provisioner.applyLowSpecGraphics() : provisioner.resetGraphicsDefaults();
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            finishPreparation();
                            android.widget.Toast.makeText(this, ImitoLanguage.text(this,success ?
                                    (useLowSpecs ? "Low specs applied. Resolution " : "Graphics set to Low, resolution ") + resolution + "." : provisioner.getLastError()),
                                    android.widget.Toast.LENGTH_LONG).show();
                        });
                    });
                }).setNegativeButton("Cancel", null).show();
    }

    private void provisionAndLaunch(GameFolder folder, ClientUpdateLease.Preparation preparation) {
        if (!preparationCurrent(preparation)) return;
        if(dualPreparation!=null)dualPreparation.cancel();
        dualPreparation=com.winlator.wowmobile.dualdisplay.DualDisplayPreparation.start(this,selected->{
            if(!preparationCurrent(preparation))return;
            provisionAndLaunchMeasured(folder,preparation,selected);
        });
    }

    private static String coa64Preference(GameFolder folder) {
        return "coa64_launch:" + folder.root.getAbsolutePath();
    }

    private void provisionAndLaunchMeasured(GameFolder folder,ClientUpdateLease.Preparation preparation,
            com.winlator.wowmobile.dualdisplay.DualDisplayPreparation.Selection selected) {
        if (!preparationCurrent(preparation)) return;
        final com.winlator.wowmobile.dualdisplay.DualHudLaunch dualLaunch =
                new com.winlator.wowmobile.dualdisplay.DualHudLaunch(this,selected);
        com.winlator.wowmobile.ImitoLanguage.set(status,"Preparing game files...");
        final ClientUpdateLease.Work writing = preparation.beginWrite();
        if (writing == null) return;
        String realm = WrathRTRealmSettings.selected(this);
        boolean requestCoa64 = preferences.getBoolean(coa64Preference(folder),false);
        try {
        preparationExecutor.execute(() -> {
            Provisioner candidate = null;
            boolean provisioned;
            com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Plan dualPlan = null;
            String validationError = null;
            boolean canRepairLibraries = false;
            File launchExecutable = null;
            try (ClientUpdateLease.Work ignored = writing) {
                if (preparation.isCancelled()) return;
                new com.winlator.wowmobile.dualdisplay.DualHudCanvasStore(folder.root).restore();
                candidate = new Provisioner(getApplicationContext(), folder);
                candidate.setProgress(message -> runOnUiThread(() -> {
                    if (preparationCurrent(preparation)) ImitoLanguage.set(status,message);
                }));
                File standard = folder.getLaunchExe(realm);
                WowClientVersion.Family family = PublicClientValidator.validate(folder.root,standard,null);
                TouchLayoutBackupController.recoverClassic(this,folder.root,family);
                launchExecutable = Coa64LaunchMode.select(folder.root,standard,family,requestCoa64);
                PublicClientGraphics.prepare(folder.root);
                PublicClientPerformance.prepare(folder.root);
                String dualMainResolution = null;
                if (family == WowClientVersion.Family.WOTLK &&
                        PublicClientSettings.isPortraitResolution(candidate.getConfigValue("gxResolution"))) {
                    // This is the one case where display planning can preserve a mode that single-screen Wine rejects.
                    com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Plan portrait = dualLaunch.plan(
                            folder.getConfigWtf(), com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Client.WRATH);
                    if (portrait != null && portrait.canvasWidth >= portrait.canvasHeight)
                        dualMainResolution = portrait.mainResolution();
                }
                provisioned = candidate.provision(dualMainResolution);
                if (provisioned) provisioned = candidate.applyFramePacing(preferences.getBoolean(PREF_ECO_MODE, false));
                if (provisioned) {
                    com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Client client =
                            family == WowClientVersion.Family.VANILLA ? com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Client.VANILLA :
                            family == WowClientVersion.Family.TBC ? com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Client.TBC :
                            com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Client.WRATH;
                    dualPlan = dualLaunch.plan(folder.getConfigWtf(), client);
                }
                if (provisioned) BenchmarkSupport.prepare(getApplicationContext(), folder);
                if (provisioned) GameReportController.recordLaunch(getApplicationContext(), folder,
                        Coa64LaunchMode.usesCoa64(launchExecutable));
            }
            catch (Coa64LaunchMode.Invalid invalid) {
                if (invalid.component.isEmpty())
                    validationError = ImitoLanguage.label(this,"Could not read the CoA64 client files. Turn the option off to use Ascension.exe.");
                else validationError = ImitoLanguage.format(this,"CoA64 requires a valid 64-bit copy of %1$s. Turn the option off to use Ascension.exe.",invalid.component);
                provisioned = false;
            }
            catch (TouchLayoutBackupController.RecoveryFailure interruptedImport) {
                validationError = ImitoLanguage.label(this,interruptedImport.getMessage());
                provisioned = false;
            }
            catch (RuntimeException | java.io.IOException error) {
                android.util.Log.e("WrathRT", "Game preparation failed", error);
                validationError = PublicClientValidator.launchErrorDetail(error);
                if (validationError != null) {
                    try { canRepairLibraries = OctoClient.matches(folder.root); }
                    catch (java.io.IOException unavailable) { /* Keep the original missing-library message. */ }
                } else validationError = ClassicDriverOptions.launchErrorDetail(error);
                provisioned = false;
            }
            final boolean success = provisioned;
            final boolean offerRepair = canRepairLibraries;
            final Provisioner provisioner = candidate;
            final File selectedExecutable = launchExecutable;
            final com.winlator.wowmobile.dualdisplay.DualHudCanvasSettings.Plan preparedDualPlan = dualPlan;
            final String failureDetail = validationError != null ? validationError :
                    (provisioner == null ? null : provisioner.getLastError());
            runOnUiThread(() -> {
                if (!preparationCurrent(preparation)) return;
                if (!success) {
                    if (offerRepair) {
                        clientUpdates.forgetVerification(preparation.path());
                        showLaunchError(failureDetail, folder);
                    } else showLaunchError(failureDetail);
                    return;
                }
                ImitoLanguage.set(status,R.string.wrathrt_launching);
                ClientUpdateLease.Work containerWriting = preparation.beginWrite();
                if (containerWriting == null) return;
                try {
                    WowContainerHelper helper = new WowContainerHelper(this);
                    helper.ensureContainerAsync(folder, container -> {
                        Intent launch;
                        try {
                            if (!preparationCurrent(preparation)) return;
                            if (container == null) {
                                showLaunchError(null);
                                return;
                            }
                            File shortcut = helper.ensureShortcut(container, selectedExecutable);
                            if (shortcut == null || !shortcut.isFile()) {
                                showLaunchError(null);
                                return;
                            }
                            launch = helper.createLaunchIntent(container, shortcut, realm,
                                    Coa64LaunchMode.usesCoa64(selectedExecutable));
                            if (preparedDualPlan != null) {
                                com.winlator.wowmobile.dualdisplay.DualHudLaunch.apply(folder.root, preparedDualPlan);
                                com.winlator.wowmobile.dualdisplay.DualHudLaunch.put(launch, preparedDualPlan);
                            }
                            launch.putExtra("wrathrt_fps_limit", provisioner.preparedFrameLimit());
                            BenchmarkSupport.runtime(this, container);
                        } catch (RuntimeException | java.io.IOException failure) {
                            if (preparationCurrent(preparation)) showLaunchError(ClassicDriverOptions.launchErrorDetail(failure));
                            return;
                        } finally { containerWriting.close(); }
                        openGame(launch, preparation);
                    });
                } catch (RuntimeException failure) {
                    containerWriting.close();
                    if (preparationCurrent(preparation)) showLaunchError(ClassicDriverOptions.launchErrorDetail(failure));
                }
            });
        });
        } catch (java.util.concurrent.RejectedExecutionException cancelled) {
            writing.close();
            if (preparationCurrent(preparation)) showLaunchError(null);
        }
    }

    private void openGame(Intent launch, ClientUpdateLease.Preparation preparation) {
        if (!preparationCurrent(preparation)) return;
        if (dualPreparation!=null && dualPreparation.isCancelled() ||
                !hasWindowFocus() && (dualPreparation==null || !dualPreparation.belongsToPanelFocus()) ||
                isFinishing() || isDestroyed()) {
            cancelPreparation();
            finishPreparation();
            return;
        }
        String handoff = null;
        try {
            handoff = preparation.handoff();
            launch.putExtra("imito_client_lease", preparation.path());
            launch.putExtra("imito_client_lease_token", handoff);
            if(dualPreparation!=null)dualPreparation.handoff(launch);
            startActivity(launch);
            // The process-local handoff owns the selected window until adoption.
            dualPreparation=null;
            clientPreparation = null;
            finishPreparation();
        }
        catch (RuntimeException error) {
            if (handoff != null) ClientUpdateLease.cancelHandoff(handoff);
            android.util.Log.e("WrathRT", "Game activity could not be opened", error);
            showLaunchError(null);
        }
    }

    private boolean preparationCurrent(ClientUpdateLease.Preparation preparation) {
        return clientPreparation == preparation && !preparation.isCancelled() && !isFinishing() && !isDestroyed();
    }

    private void cancelPreparation() {
        if(dualPreparation!=null){dualPreparation.cancel();dualPreparation=null;}
        ClientUpdateLease.Preparation previous = clientPreparation;
        clientPreparation = null;
        if (previous != null) previous.close();
    }

    private void finishPreparation() {
        findViewById(R.id.WrathRTLoadingAnimation).setVisibility(View.GONE);
        launching = false;
        inspectClient(true);
        renderDownload();
    }

    private void showLaunchError(String detail) {
        showLaunchError(detail, null);
    }

    private void showLaunchError(String detail, GameFolder repairFolder) {
        cancelPreparation();
        if (detail != null) android.util.Log.e("WrathRT", detail);
        finishPreparation();
        AlertDialog.Builder dialog = newDialogBuilder().setTitle(R.string.app_name)
            .setMessage(detail != null ? detail : getString(R.string.wrathrt_start_failed));
        if (repairFolder != null) {
            dialog.setNegativeButton(R.string.wow_close, null)
                .setPositiveButton(ImitoLanguage.text(this, "Game update"), (d, which) -> {
                    GameFolder current = getGameFolder();
                    if (current != null && current.root.equals(repairFolder.root)) clientUpdates.show(current);
                });
        } else dialog.setPositiveButton(R.string.wow_close, null);
        dialog.show();
    }

    private AlertDialog.Builder newDialogBuilder() {
        return PublicTheme.dialog(this);
    }

    private void showDistributionNotice() {
        newDialogBuilder().setTitle(R.string.imito_distribution_title)
                .setMessage(R.string.imito_distribution_notice)
                .setPositiveButton(R.string.wow_close, null).show();
    }

    private void showInstalledReleaseNotes() {
        String version = com.winlator.BuildConfig.VERSION_NAME;
        String notes = ReleaseNotesLoader.load(path -> getAssets().open(path), version, ImitoLanguage.selected(this));
        AlertDialog.Builder builder = newDialogBuilder();
        String title = "WoW Imito " + version;
        ReleaseNotesView scroll = new ReleaseNotesView(builder.getContext(), notes == null
                ? ImitoLanguage.label(this, "Release notes for this installed version are unavailable.")
                : notes, title);
        LinearLayout content = new LinearLayout(builder.getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        Button github = new Button(builder.getContext(), null, android.R.attr.borderlessButtonStyle);
        github.setText("WoW Imito · GitHub");
        github.setAllCaps(false);
        github.setTextColor(0xffebd39d);
        github.setMinHeight(dp(48));
        github.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/MrAnonymz/WoW-Imito"))
                        .addCategory(Intent.CATEGORY_BROWSABLE));
            } catch (android.content.ActivityNotFoundException e) {
                android.widget.Toast.makeText(this, ImitoLanguage.label(this, "No browser is available."),
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(github);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        AlertDialog dialog = builder.setTitle(title).setView(content)
            .setPositiveButton(ImitoLanguage.label(this, "Close"), null).create();
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(
                Math.min(dp(720), getResources().getDisplayMetrics().widthPixels - dp(32)),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void showHelp() {
        AlertDialog.Builder builder = newDialogBuilder();
        ScrollView scroll = new ScrollView(builder.getContext());
        TextView body = new TextView(builder.getContext());
        body.setPadding(dp(20), dp(20), dp(20), dp(20));
        body.setText(getString(R.string.wrathrt_touch_help) + "\n\n" +
                getString(R.string.imito_distribution_notice) + "\n\n" + getString(R.string.wow_credits));
        body.setTextSize(16);
        body.setTextIsSelectable(true);
        scroll.addView(body);
        builder.setTitle(R.string.wow_help_title).setView(scroll)
            .setNeutralButton(R.string.wow_licenses, (dialog, which) -> showLicenses())
            .setPositiveButton(R.string.wow_close, null).show();
    }

    private void showLicenses() {
        String[] assets = {"wrathrt/WOW-IMITO-NOTICE.txt", "wrathrt/OPEN-SOURCE-NOTICES.txt", "wrathrt/LGPL-2.1.txt",
            "wrathrt/ConsolePort-LICENSE.md"};
        StringBuilder text = new StringBuilder();
        for (String asset : assets) {
            if (text.length() > 0) text.append("\n\n");
            text.append(FileUtils.readString(this, asset));
        }
        AlertDialog.Builder builder = newDialogBuilder();
        ScrollView scroll = new ScrollView(builder.getContext());
        TextView body = new TextView(builder.getContext());
        body.setPadding(dp(20), dp(20), dp(20), dp(20));
        body.setText(text);
        body.setTextSize(14);
        body.setTextIsSelectable(true);
        scroll.addView(body);
        builder.setTitle(R.string.wow_licenses).setView(scroll)
            .setPositiveButton(R.string.wow_close, null).show();
    }
}
