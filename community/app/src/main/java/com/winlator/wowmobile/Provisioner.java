package com.winlator.wowmobile;

import android.content.Context;

import com.winlator.core.FileUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Idempotent provisioning of a WoW 3.3.5a folder for WoW Imito touch controls.
 *
 * Everything runs off an WrathRT-specific marker in the game folder, so
 * re-running is cheap and only applies pending or out-of-date steps.
 */
public class Provisioner {
    public static final int PROVISION_VERSION = 2;
    public static final String DEFAULT_REALMLIST = WrathRTRealm.DEFAULT;

    public enum Status {
        INVALID_FOLDER,      // WrathRT executable or client data missing
        PENDING,             // first-run game settings are pending
        READY                // ready before the first account login
    }

    private final Context context;
    private final GameFolder gameFolder;
    private final String realm;
    private JSONObject marker;
    private String lastError;
    private java.util.function.Consumer<String> progress;

    public void setProgress(java.util.function.Consumer<String> listener) { progress = listener; }
    private void stage(String text) { if (progress != null) progress.accept(text); }

    public Provisioner(Context context, GameFolder gameFolder) {
        this(context, gameFolder, WrathRTRealmSettings.selected(context));
    }

    public Provisioner(Context context, GameFolder gameFolder, String realm) {
        this.context = context;
        this.gameFolder = gameFolder;
        this.realm = WrathRTRealm.normalize(realm);
        loadMarker();
    }

    private void loadMarker() {
        marker = new JSONObject();
        File file = gameFolder.getMarkerFile();
        if (file.isFile()) {
            try {
                marker = new JSONObject(readText(file));
            }
            catch (JSONException | IllegalStateException e) {
                // A damaged marker must not prevent retrying preparation.
            }
        }
    }

    public String getLastError() {
        return lastError;
    }

    private boolean fail(String message) {
        lastError = message;
        return false;
    }

    private static String readText(File file) {
        byte[] data = FileUtils.read(file);
        if (data == null) throw new IllegalStateException("Client file is not readable.");
        return new String(data, StandardCharsets.UTF_8);
    }

    private boolean saveMarker() {
        File target = gameFolder.getMarkerFile();
        File temporary = new File(target.getParentFile(), target.getName() + ".tmp");
        try {
            if (!isClientPath(target) || !isClientPath(temporary))
                return fail("Cannot safely save preparation status.");
            if (target.isFile() && marker.toString().equals(readText(target))) return true;
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write(marker.toString().getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            Files.move(temporary.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        }
        catch (IOException e) {
            // Keep the previous marker so an interrupted migration can be retried.
        }
        return fail("Cannot save preparation status. Check storage access and free space.");
    }

    public Status getStatus() {
        if (!gameFolder.isValid()) return Status.INVALID_FOLDER;
        if (marker.optInt("provisionVersion", 0) < PROVISION_VERSION)
            return Status.PENDING;
        return Status.READY;
    }

    public String getActiveRealmlist() {
        try {
            File file = gameFolder.getRealmlistFile();
            if (file != null && file.isFile()) {
                for (String line : readText(file).split("\n")) {
                    String trimmed = line.trim();
                    if (trimmed.toLowerCase(Locale.ROOT).startsWith("set realmlist")) {
                        return trimmed.substring("set realmlist".length()).trim();
                    }
                }
            }
        }
        catch (IllegalStateException | SecurityException e) {
            fail("Cannot read the game server setting.");
        }
        return DEFAULT_REALMLIST;
    }

    /**
     * Applies all pending steps. Safe to call repeatedly.
     * @return true if everything applicable succeeded
     */
    public boolean provision() {
        return provision(null);
    }

    boolean provision(String dualMainResolution) {
        lastError = null;
        if (!gameFolder.isValid()) return fail("Wow.exe (or Ascension.exe for CoA) and the complete Data folder are required.");
        if (!com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS && !BenchmarkSupport.enabled()) {
            // This addon is installed only by our USB test tools. Disable its
            // entry point on a production upgrade; retain measurement data.
            File probe = new File(gameFolder.root, "Interface/AddOns/WrathRTPerfProbe/WrathRTPerfProbe.toc");
            File disabled = new File(probe.getParentFile(), "WrathRTPerfProbe.toc.disabled");
            try {
                if (probe.isFile()) {
                    if (!isClientPath(probe) || !isClientPath(disabled))
                        return fail("Cannot safely disable test instrumentation.");
                    Files.move(probe.toPath(), disabled.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException error) {
                return fail("Cannot disable test instrumentation.");
            }
        }
        try {
            int previousVersion = marker.optInt("provisionVersion", 0);
            boolean missingConfig = !gameFolder.getConfigWtf().isFile();
            // The user requested acceptance on the first prepared launch only.
            // The separate marker also migrates existing v2 clients exactly once.
            if (!acceptUserAgreements()) return false;
            // Reapply the user's endpoint after client updates or game shutdown.
            if (WrathRTRealmSettings.hasSelection(context) && !ensureRealmlist(realm)) return false;
            File addonCache = new File(context.getCacheDir(), "verified-addons");
            String packageStamp = context.getApplicationInfo().sourceDir;
            try { packageStamp += ":" + context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime; }
            catch (android.content.pm.PackageManager.NameNotFoundException impossible) { throw new IllegalStateException(impossible); }
            if(gameFolder.isVanilla())return provisionVanilla(addonCache,packageStamp,missingConfig);
            if(isTbc())return provisionTbc(addonCache,packageStamp,missingConfig);
            int addonNumber = 0;
            File optionalReceipts = new File(context.getFilesDir(), TouchAddonInstaller.OPTIONAL_RECEIPTS);
            OptionalAddons optional = new OptionalAddons(gameFolder.root);
            optional.prepareDefaults(TouchAddonInstaller.BUNDLED_ADDONS, addon -> new TouchAddonInstaller(gameFolder.root,
                    path -> context.getAssets().open("wrathrt/addons/" + addon + "/" + path), addon).disableBundledDefault(optionalReceipts, addonCache));
            int addonTotal = 0;
            for (String addon : TouchAddonInstaller.BUNDLED_ADDONS) if (optional.includes(addon)) addonTotal++;
            for (String addon : TouchAddonInstaller.BUNDLED_ADDONS) {
                if (!optional.includes(addon)) continue;
                stage("Preparing addons " + (++addonNumber) + "/" + addonTotal + " - " + addon);
                TouchAddonInstaller installer = new TouchAddonInstaller(gameFolder.root,
                        relative -> context.getAssets().open("wrathrt/addons/" + addon + "/" + relative), addon);
                if (OptionalAddons.group(addon) == null) installer.install(addonCache, packageStamp);
                else installer.installOptional(optionalReceipts, addonCache, packageStamp);
            }
            stage("Preparing touch controls...");
            TouchAddonInstaller.Result touch = new TouchAddonInstaller(gameFolder.root,
                    relative -> context.getAssets().open("wrathrt/addons/WoWImito/" + relative))
                    .install(addonCache, packageStamp, true);
            stage("Applying game and display settings...");
            WrathRTDisplayPolicy display = WrathRTHardware.display(context);
            if ((previousVersion == 0 || missingConfig) && !patchConfigWtf(dualMainResolution)) return false;
            if (previousVersion < PROVISION_VERSION) {
                // Already prepared clients retain all existing graphics choices.
                marker.put("provisionVersion", Math.max(previousVersion, PROVISION_VERSION));
                marker.remove("accounts");
                marker.put("touchAddonManifest", touch.manifestHash);
                if (!saveMarker()) return false;
            }
            else if (!touch.manifestHash.equals(marker.optString("touchAddonManifest", ""))) {
                marker.put("touchAddonManifest", touch.manifestHash);
                if (!saveMarker()) return false;
            }
            String token = marker.optString("graphicsDefaultsToken", "");
            if (!token.matches("[a-f0-9-]{36}")) token = "";
            java.util.Map<String,String> expectedGraphics = new java.util.LinkedHashMap<>();
            JSONObject expected = marker.optJSONObject("graphicsDefaultsExpected");
            if (expected != null) {
                java.util.Iterator<String> keys = expected.keys();
                while (keys.hasNext()) { String key = keys.next(); expectedGraphics.put(key, expected.optString(key, "")); }
            }
            writeAtomic(new File(gameFolder.root, "Interface/AddOns/WoWImito/Display.lua"),
                    "-- Device display bounds; generated by the launcher.\nWoWImito.Display = { width = " +
                    display.width + ", height = " + display.height + ", controllerProfile = " +
                    com.winlator.wowmobile.touch.WowGamepadController.startupProfile(context) +
                    ", controllerModifiers = " + com.winlator.wowmobile.touch.WowGamepadController.modifierLayout(context) +
                    ", secondScreen = " + com.winlator.wowmobile.dualdisplay.DualDisplayController.enabled(context) +
                    ", controllerSession = \"" + java.util.UUID.randomUUID().toString() +
                    "\", preserveEpochScenery = " +
                    "Project Epoch Reborn".equals(GameClientIdentity.detect(gameFolder.root)) +
                    ", coaUnlimitedForeground = " + (PublicClientValidator.isAscension(gameFolder.root) &&
                    "dxvk".equals(ClassicVulkanDrivers.profile(context,gameFolder.root).wrapper)) +
                    ", resetToken = \"" + token + "\", expected = " +
                    WrathRTGraphicsDefaults.resetExpectationLua(expectedGraphics) + ", lowSpecs = " +
                    marker.optBoolean("graphicsLowSpecs", false) + ", overrides = " +
                    (marker.optBoolean("graphicsLowSpecs", false) ? WrathRTGraphicsDefaults.lowSpecLuaOverrides() : "{}") + " }\n" +
                    display.lua("WoWImito.DeviceDisplay", display.selectableResolutions(360, null)) +
                    "WoWImito.Display.resolutions = WoWImito.DeviceDisplay.resolutions\n" +
                    ImitoLanguage.addonConfig(context,"WoWImito.Display"));
            ImitoLanguageAssets.configure(context,gameFolder.root,"WoWImito");
            // The Android viewport fills the app; Wine keeps an unmaximized
            // client surface so changing resolution changes the actual render size.
            File config = gameFolder.getConfigWtf();
            String before = config.isFile() ? readText(config) : "";
            boolean rebuffed = PublicClientValidator.isRebuffed(gameFolder.root);
            String language;
            try {
                language = rebuffed ? gameFolder.getLocale() :
                        WrathStartupLanguage.forLaunch(gameFolder.root, gameFolder.getLocaleDir());
            } catch (IOException missingGameData) {
                return fail(missingGameData.getMessage());
            }
            String after = PublicClientSettings.reconcileWrath(before, language, display, rebuffed, dualMainResolution);
            if (!before.equals(after)) writeAtomic(config, after);
            return true;
        }
        catch (IOException e) {
            return fail("Cannot install the touch controls: " + e.getMessage());
        }
        catch (JSONException | IllegalStateException | SecurityException e) {
            return fail("Cannot read or prepare game settings. Check storage access and try again.");
        }
    }

    private boolean isTbc() {
        try {return WowClientVersion.read(gameFolder.getWowExe()).family==WowClientVersion.Family.TBC;}
        catch(IOException ignored){return false;}
    }

    private boolean provisionTbc(File addonCache,String packageStamp,boolean missingConfig) throws IOException,JSONException {
        stage("Preparing The Burning Crusade controls...");
        TouchAddonInstaller.Result touch=new TouchAddonInstaller(gameFolder.root,
                relative->context.getAssets().open("wrathrt/legacy/tbc/ImitoLegacy/"+relative),"ImitoLegacy")
                .install(addonCache,packageStamp,true);
        installLegacyAddons("tbc",TouchAddonInstaller.TBC_ADDONS,addonCache,packageStamp);
        WrathRTDisplayPolicy display=WrathRTHardware.display(context);
        writeLegacyDisplay(display, 360);
        if(missingConfig || !"2.4.3".equals(marker.optString("legacyClient",""))) {
            String resolution = WrathRTHardware.performance(context).initialResolution(configuredGraphicsResolution(), display, 360);
            java.util.Map<String,String> defaults=TbcClientSettings.defaults(resolution);
            defaults.put("locale",gameFolder.getLocale());defaults.put("accounttype","BC");defaults.put("movie","0");
            defaults.put("readTerminationWithoutNotice","1");
            if(!setConfigValues(defaults))return false;
        }
        File config=gameFolder.getConfigWtf();String before=config.isFile()?readText(config):"";
        String after=TbcClientSettings.reconcile(before,gameFolder.getLocale(),display);
        if(!before.equals(after))writeAtomic(config,after);
        marker.put("legacyClient","2.4.3").put("provisionVersion",PROVISION_VERSION)
                .put("touchAddonManifest",touch.manifestHash);
        return saveMarker();
    }

    private boolean provisionVanilla(File addonCache,String packageStamp,boolean missingConfig) throws IOException,JSONException {
        stage("Preparing WoW touch controls...");
        TouchAddonInstaller.Result touch=new TouchAddonInstaller(gameFolder.root,
                relative->context.getAssets().open("wrathrt/legacy/vanilla/ImitoLegacy/"+relative),"ImitoLegacy")
                .install(addonCache,packageStamp,true);
        installLegacyAddons("vanilla",TouchAddonInstaller.VANILLA_ADDONS,addonCache,packageStamp);
        WrathRTDisplayPolicy display=WrathRTHardware.display(context);
        writeLegacyDisplay(display, 480);
        File config=gameFolder.getConfigWtf();
        String before=config.isFile()?readText(config):"";
        if(missingConfig || !"1.12.1".equals(marker.optString("legacyClient",""))) {
            WrathRTPerformanceProfile performance=WrathRTHardware.performance(context);
            String resolution=performance.initialResolution(PublicClientSettings.selectedResolution(before),display,480);
            boolean lowGroundClutter=performance.compact && WrathRTGraphicsDefaults.value(before,"frillDensity")==null;
            java.util.Map<String,String> defaults=VanillaClientSettings.defaults(resolution,lowGroundClutter);
            if(WrathRTGraphicsDefaults.value(before,"shadowLOD")!=null)defaults.remove("shadowLOD");
            if(!setConfigValues(defaults))return false;
            before=readText(config);
        }
        String after=VanillaClientSettings.reconcile(before,display);
        if(!before.equals(after))writeAtomic(config,after);
        marker.put("legacyClient","1.12.1").put("provisionVersion",PROVISION_VERSION)
                .put("touchAddonManifest",touch.manifestHash);
        return saveMarker();
    }

    private void writeLegacyDisplay(WrathRTDisplayPolicy display, int minimumHeight) throws IOException {
        ImitoLanguageAssets.configure(context,gameFolder.root,"ImitoLegacy");
        writeAtomic(new File(gameFolder.root, "Interface/AddOns/ImitoLegacy/Display.lua"),
                display.lua("ImitoLegacy.Display", display.selectableResolutions(minimumHeight, null)) +
                "ImitoLegacy.Display.controllerProfile = " + com.winlator.wowmobile.touch.WowGamepadController.startupProfile(context) + "\n" +
                "ImitoLegacy.Display.controllerModifiers = " + com.winlator.wowmobile.touch.WowGamepadController.modifierLayout(context) + "\n" +
                com.winlator.wowmobile.dualdisplay.DualDisplayController.addonConfig(context,"ImitoLegacy.Display") +
                ImitoLanguage.addonConfig(context,"ImitoLegacy.Display"));
    }

    private void installLegacyAddons(String family,String[] addons,File cache,String stamp) throws IOException {
        File receipts = new File(context.getFilesDir(), TouchAddonInstaller.OPTIONAL_RECEIPTS);
        OptionalAddons optional = new OptionalAddons(gameFolder.root);
        optional.prepareDefaults(addons, addon -> new TouchAddonInstaller(gameFolder.root,
                path -> context.getAssets().open("wrathrt/legacy/"+family+"/"+addon+"/"+path), addon).disableBundledDefault(receipts,cache));
        for(String addon:addons) {
            if (!optional.includes(addon)) continue;
            stage("Preparing addons...");
            new TouchAddonInstaller(gameFolder.root,
                    relative->context.getAssets().open("wrathrt/legacy/"+family+"/"+addon+"/"+relative),addon)
                    .installOptional(receipts,cache,stamp);
        }
    }

    private boolean acceptUserAgreements() {
        if (marker.optBoolean("userAgreementsAccepted", false) && gameFolder.getConfigWtf().isFile()) return true;
        try {
            ClientAgreementSettings.apply(gameFolder.root);
            marker.put("userAgreementsAccepted", true);
            if (saveMarker()) return true;
            marker.remove("userAgreementsAccepted");
            return false;
        }
        catch (IOException | JSONException | SecurityException e) {
            return fail("Cannot save the requested EULA and Terms of Use acceptance.");
        }
    }

    private boolean isClientPath(File file) throws IOException {
        String rootPath = gameFolder.root.getAbsolutePath() + File.separator;
        String path = file.getAbsolutePath();
        if (!path.startsWith(rootPath)) return false;
        // Reject redirected status files as well as escapes outside the client.
        File expected = new File(gameFolder.root.getCanonicalFile(), path.substring(rootPath.length()));
        return file.getCanonicalFile().equals(expected);
    }

    /**
     * Sets the selected endpoint in both Wrath configuration files.
     */
    public boolean ensureRealmlist(String host) {
        try {
            return writeRealmlist(host);
        }
        catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            return fail("Cannot read or write the game server setting.");
        }
    }

    private boolean writeRealmlist(String host) {
        host = WrathRTRealm.normalize(host);
        File file = gameFolder.getRealmlistFile();
        if (file == null) {
            File localeDir = gameFolder.getLocaleDir();
            if (localeDir == null) return fail("The client's Data locale folder is missing.");
            file = new File(localeDir, "realmlist.wtf");
        }

        try {
            if (!isClientPath(file)) return fail("Cannot safely save the server address.");
            String before = file.isFile() ? readText(file) : "";
            String after = WrathRTRealm.rewriteRealmlist(before, host);
            if (!before.equals(after)) writeAtomic(file, after);
        } catch (IOException error) {
            return fail("Cannot save the server address.");
        }
        // On a realm switch, do not carry the last realm/visible login name to
        // a different service. The encrypted WrathRT vault is never touched.
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        values.put("realmList", host);
        if (!host.equalsIgnoreCase(marker.optString("realmlist", DEFAULT_REALMLIST))) {
            values.put("realmName", "");
            values.put("accountName", "");
        }
        if (!setConfigValues(values)) return false;
        try {
            marker.put("realmlist", host);
        }
        catch (JSONException e) {
            return fail("Cannot store the server address.");
        }
        return saveMarker();
    }

    /** Conservative first-run defaults; later user graphics changes are preserved. */
    private boolean patchConfigWtf(String dualMainResolution) {
        String locale = gameFolder.getLocale();
        String[][] defaults = {
            {"locale", locale != null ? locale : "enUS"},
            {"movie", "0"},
            {"accounttype", "LK"},
            {"maxFPS", "0"},
            {"maxFPSBk", "15"},
            {"useUiScale", "1"},
            {"uiScale", "1"}
        };
        WrathRTDisplayPolicy display = WrathRTHardware.display(context);
        String supported = PublicClientSettings.supportedWrathResolution(configuredGraphicsResolution(), display, dualMainResolution);
        String resolution = WrathRTHardware.performance(context).initialResolution(supported, display, 360);
        java.util.Map<String, String> values = WrathRTGraphicsDefaults.settings(resolution);
        for (String[] pair : defaults) values.put(pair[0], pair[1]);
        return applyGraphicsDefaults(values);
    }

    public boolean setTextRendererMode(int mode) {
        if (!PublicClientValidator.isRebuffed(gameFolder.root) || mode < 0 || mode > 2)
            return fail("This text rendering option is not available for this client.");
        return writeConfigValue("MSDFMode", Integer.toString(mode));
    }

    public boolean resetGraphicsDefaults() {
        if (!gameFolder.isValid()) return fail("The downloaded game is not ready.");
        boolean vanilla=gameFolder.isVanilla();
        WrathRTPerformanceProfile performance=WrathRTHardware.performance(context);
        String resolution=performance.defaultResolution(WrathRTHardware.display(context),vanilla?480:360);
        if(vanilla)return applyGraphicsDefaults(VanillaClientSettings.defaults(resolution,performance.compact));
        if(isTbc())return applyGraphicsDefaults(TbcClientSettings.defaults(resolution));
        return applyGraphicsDefaults(WrathRTGraphicsDefaults.settings(resolution));
    }

    private String configuredGraphicsResolution() {
        File config = gameFolder.getConfigWtf();
        return config.isFile() ? PublicClientSettings.selectedResolution(readText(config)) : null;
    }

    public boolean applyLowSpecGraphics() {
        if (!gameFolder.isValid()) return fail("The downloaded game is not ready.");
        WrathRTDisplayPolicy display=WrathRTHardware.display(context);
        String resolution=WrathRTPerformanceProfile.lowSpecResolution(display,gameFolder.isVanilla()?480:360);
        if(gameFolder.isVanilla()) {
            java.util.Map<String,String> defaults=VanillaClientSettings.defaults(resolution,true);
            defaults.put("shadowLOD","0");
            return applyGraphicsDefaults(defaults,true);
        }
        if(isTbc())return applyGraphicsDefaults(TbcClientSettings.defaults(resolution),true);
        java.util.Map<String,String> values=WrathRTGraphicsDefaults.lowSpecSettings();
        values.put("gxResolution",resolution);
        return applyGraphicsDefaults(values, true);
    }

    /** Reconcile Eco, player edits and renderer recovery in one atomic config write.
     * DXVK supplies the foreground cap; WineD3D/OpenGL retains WoW's own cap. */
    public boolean applyFramePacing(boolean eco) {
        return applyFramePacing(eco,EcoModeSettings.selected(context));
    }
    public boolean applyFramePacing(boolean eco,int ecoFps) {
        String before=marker.toString();
        String current=getConfigValue("maxFPS");
        // A failed config write can leave a saved transaction. Reuse its logical
        // cap if the file is still unchanged; a different value is a player edit.
        String effective=current;
        if(marker.has("pacingPendingFrom") && java.util.Objects.equals(current,marker.optString("pacingPendingFrom",null)))
            effective=marker.optString("pacingAppliedCap",null);
        FramePacingPolicy.Plan plan=FramePacingPolicy.plan(effective,
                marker.optString("pacingAppliedCap", null), marker.optString("pacingLogicalCap", null),
                marker.optBoolean("ecoModeApplied", false), marker.optString("ecoPreviousMaxFPS", "0"),
                eco, ecoFps, "dxvk".equals(ClassicVulkanDrivers.profile(context,gameFolder.root).wrapper), marker.optInt("pacingPolicyVersion",0));
        try {
            marker.put("pacingAppliedCap",plan.gameCap).put("pacingLogicalCap",plan.logicalCap)
                    .put("ecoModeApplied",eco).put("ecoPreviousMaxFPS",plan.previousEcoCap)
                    .put("pacingPolicyVersion",FramePacingPolicy.POLICY_VERSION);
            if(!plan.gameCap.equals(current))marker.put("pacingPendingFrom",current==null?JSONObject.NULL:current);
            // Preserve the player's logical value before changing Config.wtf.
            // If either write fails, do not launch; retry can reconcile the
            // actual file value against this pending state without losing it.
            if (!before.equals(marker.toString()) && !saveMarker()) return false;
            if(!plan.gameCap.equals(current) && !setConfigValue("maxFPS", plan.gameCap))return false;
            if(marker.has("pacingPendingFrom")) {marker.remove("pacingPendingFrom");return saveMarker();}
            return true;
        } catch(JSONException error) { return fail("Cannot save frame pacing settings."); }
    }
    public int preparedFrameLimit() {
        String current=getConfigValue("maxFPS");
        return FramePacingPolicy.limit(current!=null && current.equals(marker.optString("pacingAppliedCap",null))
                ? marker.optString("pacingLogicalCap","0") : current);
    }

    private boolean applyGraphicsDefaults(java.util.Map<String, String> values) {
        return applyGraphicsDefaults(values, false);
    }

    private boolean applyGraphicsDefaults(java.util.Map<String, String> values, boolean lowSpecs) {
        if (!setConfigValues(values)) return false;
        try {
            // Native Wrath setters also handle TerrainMip and device-specific
            // slider ranges. A new token requests this once, never every Play.
            marker.put("graphicsDefaultsToken", java.util.UUID.randomUUID().toString());
            marker.put("graphicsDefaultsExpected", new JSONObject(WrathRTGraphicsDefaults.resetExpectation(values)));
            marker.put("graphicsLowSpecs", lowSpecs);
            return saveMarker();
        } catch (JSONException error) { return fail("Cannot save graphics reset status."); }
    }

    private boolean setConfigValues(java.util.Map<String, String> values) {
        try {
            File file = gameFolder.getConfigWtf();
            String before = file.isFile() ? readText(file) : "";
            String after = WrathRTGraphicsDefaults.rewrite(before, values);
            if (!before.equals(after)) writeAtomic(file, after);
            return true;
        } catch (IOException | IllegalStateException | SecurityException error) {
            return fail("Cannot save game settings. Check storage access and free space.");
        }
    }

    private void writeAtomic(File target, String text) throws IOException {
        if (!isClientPath(target)) throw new IOException("Unsafe settings path.");
        if (target.isFile() && text.equals(readText(target))) return;
        File parent = target.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create settings folder.");
        File temporary = File.createTempFile(".wrathrt-settings-", ".tmp", parent);
        try {
            if (!isClientPath(temporary)) throw new IOException("Unsafe temporary path.");
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write(text.getBytes(StandardCharsets.UTF_8)); output.getFD().sync();
            }
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }

    /** Sets (or replaces) a single SET key in WTF/Config.wtf. */
    public boolean setConfigValue(String key, String value) {
        try {
            return writeConfigValue(key, value);
        }
        catch (IllegalStateException | SecurityException e) {
            return fail("Cannot read or write game settings.");
        }
    }

    private boolean writeConfigValue(String key, String value) {
        java.util.Map<String,String> values = new java.util.LinkedHashMap<>();
        values.put(key,value);
        try { return setConfigValues(values); }
        catch (IllegalArgumentException error) { return fail("Invalid game setting."); }
    }

    public String getConfigValue(String key) {
        try {
            File file = gameFolder.getConfigWtf();
            if (file.isFile()) {
                return WrathRTGraphicsDefaults.value(readText(file), key);
            }
        }
        catch (IllegalStateException | SecurityException e) {
            fail("Cannot read game settings.");
        }
        return null;
    }

}
