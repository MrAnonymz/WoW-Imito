package com.winlator.wowmobile;

import android.content.Context;
import android.content.Intent;

import com.winlator.XServerDisplayActivity;
import com.winlator.box64.Box64Preset;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.GraphicsDrivers;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.StringUtils;
import com.winlator.core.WineUtils;
import com.winlator.core.WineInfo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;

/**
 * Manages the single Winlator container used to run WoW, plus the launch shortcut
 * that ties the container and game executable together.
 */
public class WowContainerHelper {
    public static final String CONTAINER_NAME = "WrathRT";
    public static final String SHORTCUT_NAME = "WoW Imito";
    public static final String GAME_DRIVE_LETTER = "F";
    public static final String DEFAULT_SCREEN_SIZE = "1280x720";
    public static final String DISPLAY_MODE_EXTRA = "imito_classic_display_mode";
    private static final String RUNTIME_PROFILE_KEY = "wrathrtRuntimeProfile";

    private final Context context;
    private final ContainerManager manager;
    private WrathRTGraphicsProfile profile;
    private ClassicVulkanDrivers.Selection customDriver;

    public WowContainerHelper(Context context) {
        this.context = context;
        this.manager = new ContainerManager(context);
        this.profile = WrathRTHardware.profile(context);
    }

    public Container getContainer() {
        for (Container container : manager.getContainers()) {
            if (CONTAINER_NAME.equals(container.getName())) return container;
        }
        return null;
    }

    /** Creates the WoW container with tuned defaults if it does not exist yet. */
    public void ensureContainerAsync(GameFolder gameFolder, Callback<Container> callback) {
        // This callback runs on the UI thread. Content hashes are checked by
        // the runtime preparation worker before opening the immutable ICD.
        customDriver=ClassicVulkanDrivers.selection(context,gameFolder.root,false);
        profile=customDriver==null?WrathRTHardware.profile(context, gameFolder.root):customDriver.profile(context);
        Container existing = getContainer();
        if (existing != null) {
            migrateUntouchedRuntimeDefaults(existing);
            ensureGameDrive(existing, gameFolder);
            String screenSize = getGameScreenSize(gameFolder);
            if (!screenSize.equals(existing.getScreenSize())) {
                existing.setScreenSize(screenSize);
                existing.saveData();
            }
            callback.call(existing);
            return;
        }

        try {
            JSONObject data = new JSONObject();
            data.put("name", CONTAINER_NAME);
            data.put("screenSize", getGameScreenSize(gameFolder));
            data.put("envVars", getDefaultEnvVars(profile));
            data.put("graphicsDriver", profile.driver);
            data.put("graphicsDriverConfig", profile.driverConfig);
            data.put("dxwrapper", profile.wrapper);
            data.put("dxwrapperConfig", profile.wrapperConfig);
            data.put("box64Preset", Box64Preset.INTERMEDIATE);
            data.put("audioDriver", Container.DEFAULT_AUDIO_DRIVER);
            data.put("wincomponents", Container.DEFAULT_WINCOMPONENTS);
            data.put("drives", GAME_DRIVE_LETTER+":"+gameFolder.root.getPath());
            data.put("startupSelection", Container.STARTUP_SELECTION_AGGRESSIVE);
            data.put("extraData", new JSONObject().put(RUNTIME_PROFILE_KEY, profile.id));
            manager.createContainerAsync(data, callback);
        }
        catch (JSONException e) {
            callback.call(null);
        }
    }

    private static String getDefaultEnvVars(WrathRTGraphicsProfile profile) {
        EnvVars values = new EnvVars(Container.DEFAULT_ENV_VARS)
            .put("mesa_glthread", "false")
            .put("WINEESYNC", WrathRTSyncPolicy.enabled() ? "1" : "0");
        if (profile.legacyGlsl) values.put("MESA_GLSL_VERSION_OVERRIDE", "130");
        else values.remove("MESA_GLSL_VERSION_OVERRIDE");
        return values.toString();
    }

    /** Reconcile the complete runtime before every launch, including older installs.
     * Player graphics/UI, accounts and client data live outside this configuration. */
    private void migrateUntouchedRuntimeDefaults(Container container) {
        // Explicit local regression tests may pin a renderer. This branch is
        // compiled out of public releases and cannot be enabled by a player.
        if (com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS && context != null &&
                new File(context.getFilesDir(), "wrathrt-manual-graphics").isFile()) return;
        boolean graphicsMatch = profile.matches(container.getGraphicsDriver(),
                container.getGraphicsDriverConfig(), container.getDXWrapper(), container.getDXWrapperConfig());
        boolean runtimeMatch = WineInfo.isMainWineVersion(container.getWineVersion()) &&
                Box64Preset.INTERMEDIATE.equals(container.getBox64Preset()) &&
                container.getCPUList() == null && container.getCPUListWoW64() == null;
        if (graphicsMatch && runtimeMatch && getDefaultEnvVars(profile).equals(container.getEnvVars()) &&
                profile.id.equals(container.getExtra(RUNTIME_PROFILE_KEY))) return;
        container.setWineVersion(WineInfo.MAIN_WINE_INFO.identifier());
        container.setBox64Preset(Box64Preset.INTERMEDIATE);
        // CPU numbering differs between SoCs; Android schedules the available cores.
        container.setCPUList(null);
        container.setCPUListWoW64(null);
        applyProfile(container);
    }

    private static String signature(Container container) {
        return container.getGraphicsDriver() + "|" + container.getGraphicsDriverConfig() + "|" +
                container.getDXWrapper() + "|" + container.getDXWrapperConfig() + "|" + container.getEnvVars();
    }

    private void applyProfile(Container container) {
        container.setEnvVars(getDefaultEnvVars(profile));
        container.setGraphicsDriver(profile.driver);
        container.setGraphicsDriverConfig(profile.driverConfig);
        container.setDXWrapper(profile.wrapper);
        container.setDXWrapperConfig(profile.wrapperConfig);
        container.putExtra(RUNTIME_PROFILE_KEY, profile.id);
        container.putExtra("wrathrtProfileSignature", signature(container));
        container.saveData();
    }

    private String getGameScreenSize(GameFolder gameFolder) {
        // Root pointer bounds and Wine's desktop must accommodate every offered
        // resolution, even when the current game renders at 640x360.
        return WrathRTHardware.display(context).desktop();
    }

    /** This dedicated game container only needs access to its private client files. */
    private void ensureGameDrive(Container container, GameFolder gameFolder) {
        String drives = container.getDrives();
        String gameDrive = GAME_DRIVE_LETTER+":"+gameFolder.root.getPath();
        if (!gameDrive.equals(drives)) {
            container.setDrives(gameDrive);
            container.saveData();
        }
    }

    /** Writes the game shortcut; native touch controls need no legacy profile. */
    public File ensureShortcut(Container container, File gameExecutable) {
        if (container.getExtra(RUNTIME_PROFILE_KEY).equals(profile.id) &&
                profile.matches(container.getGraphicsDriver(), container.getGraphicsDriverConfig(),
                        container.getDXWrapper(), container.getDXWrapperConfig()) &&
                container.getExtra("wrathrtProfileSignature").isEmpty()) {
            container.putExtra("wrathrtProfileSignature", signature(container));
            container.saveData();
        }
        File desktopDir = new File(container.getUserDir(), "Desktop");
        if (!desktopDir.isDirectory()) desktopDir.mkdirs();

        File shortcutFile = new File(desktopDir, SHORTCUT_NAME+".desktop");
        String executable = gameExecutable.getName();
        if (!gameExecutable.isFile() || gameExecutable.length() == 0) return null;
        String dosPath = WineUtils.unixToDOSPath(gameExecutable.getPath(), container);

        // Shortcut.unescapeDOSPath applies its unescape pass twice, so the stored
        // Exec path needs two rounds of escaping to survive parsing.
        String content = "[Desktop Entry]\n" +
            "Name="+SHORTCUT_NAME+"\n" +
            "Exec=wine "+StringUtils.escapeDOSPath(StringUtils.escapeDOSPath(dosPath))+"\n" +
            "StartupWMClass="+executable.toLowerCase(java.util.Locale.ROOT)+"\n" +
            "\n[Extra Data]\n";

        if (!Coa64LaunchMode.usesCoa64(gameExecutable) && customDriver==null && WrathRTHardware.useFex(context))
            content += "imitoRuntime=fex9\n";

        if (!FileUtils.writeString(shortcutFile, content)) return null;
        return shortcutFile;
    }

    public Intent createLaunchIntent(Container container, File shortcutFile, String realm, boolean coa64) {
        Intent intent = new Intent(context, XServerDisplayActivity.class);
        if(customDriver!=null)customDriver.put(intent);
        intent.putExtra("container_id", container.id);
        String clientPath = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getString(WowMobileActivity.PREF_GAME_FOLDER, null);
        intent.putExtra("modified_glue", clientPath != null && PublicClientValidator.isAscension(new File(clientPath)));
        intent.putExtra("rebuffed_glue", clientPath != null && PublicClientValidator.isRebuffed(new File(clientPath)));
        if (clientPath != null) try {
            intent.putExtra("grimfall_glue", GrimfallClient.matches(new File(clientPath)));
        } catch (java.io.IOException ignored) { }
        // Original Vanilla/TBC share an edit-field layout. Modified Wrath
        // clients keep their independently detected layout.
        boolean originalGlue = false;
        boolean coaNativeFlags = false;
        if (clientPath != null) try {
            GameFolder folder = new GameFolder(clientPath);
            File versionExe = folder.getWowExe();
            WowClientVersion.Family family = PublicClientValidator.clientFamily(versionExe);
            originalGlue = family == WowClientVersion.Family.TBC || family == WowClientVersion.Family.VANILLA;
            // Wine's virtual display enumerates only standard sizes unless the
            // chosen custom mode is registered before startup. Vanilla validates
            // even windowed gxResolution against that enumeration.
            String displayMode = new Provisioner(context, folder).getConfigValue("gxResolution");
            if (WrathRTHardware.display(context).accepts(displayMode))
                intent.putExtra(DISPLAY_MODE_EXTRA, displayMode);
            File launchExe = folder.getLaunchExe(realm);
            coaNativeFlags = coa64 || versionExe.getCanonicalFile().equals(launchExe.getCanonicalFile()) &&
                    CoaRuntimePolicy.recognizes(folder.root, launchExe, family);
        } catch (java.io.IOException ignored) { }
        // Original 1.12 and 2.4 share login/name field heights. The Vanilla
        // eight-unit horizontal offset stays inside the sampled center area.
        intent.putExtra("original_glue", originalGlue);
        intent.putExtra(CoaRuntimePolicy.INTENT_EXTRA, coaNativeFlags);
        intent.putExtra("shortcut_path", shortcutFile.getPath());
        intent.putExtra("wrathrt_realm", realm);
        intent.putExtra("wrathrt_fps_limit", androidx.preference.PreferenceManager
                .getDefaultSharedPreferences(context).getBoolean(WowMobileActivity.PREF_ECO_MODE, false) ? EcoModeSettings.selected(context) : FramePacingPolicy.DEFAULT_FPS);
        return intent;
    }
}
