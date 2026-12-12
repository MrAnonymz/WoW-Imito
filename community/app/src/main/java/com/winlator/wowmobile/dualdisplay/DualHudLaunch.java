package com.winlator.wowmobile.dualdisplay;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.view.Display;
import com.winlator.wowmobile.WrathRTDisplayPolicy;
import com.winlator.wowmobile.WrathRTHardware;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Immutable launch capabilities; a single-screen launch never allocates a HUD atlas. */
public final class DualHudLaunch {
    private static final String EXTRA = "imito.dual.hud.";
    private final boolean available;
    private final DualHudCanvasSettings.Limits limits;
    private final String defaultResolution;
    private final int measuredWidth, measuredHeight;

    /** Snapshot on the main thread, before background client preparation. */
    public DualHudLaunch(Activity activity) {
        this(activity,null);
    }
    public DualHudLaunch(Activity activity,DualDisplayPreparation.Selection selected) {
        JSONObject facts = WrathRTHardware.facts(activity);
        Display main = activity.getDisplay();
        Display.Mode mode = main == null ? null : main.getMode();
        WrathRTDisplayPolicy display = mode == null ? WrathRTHardware.display(activity) :
                new WrathRTDisplayPolicy(mode.getPhysicalWidth(), mode.getPhysicalHeight(),
                        facts.optInt("maxTextureSize"), facts.optInt("maxRenderbufferSize"),
                        facts.optInt("maxViewportWidth"), facts.optInt("maxViewportHeight"));
        defaultResolution = display.defaultsResolution();
        limits = new DualHudCanvasSettings.Limits(display.width, display.height,
                facts.optInt("maxTextureSize"), facts.optInt("maxRenderbufferSize"),
                facts.optInt("maxViewportWidth"), facts.optInt("maxViewportHeight"));
        measuredWidth=selected==null?0:selected.contentWidth;
        measuredHeight=selected==null?0:selected.contentHeight;
        available = selected!=null && DualDisplayController.enabled(activity) && hasSecondary(activity,selected.displayId);
    }

    private static boolean hasSecondary(Activity activity,int selected) {
        DisplayManager manager = activity.getSystemService(DisplayManager.class);
        Display main = activity.getDisplay();
        if (manager == null || main == null) return false;
        ActivityManager activities = activity.getSystemService(ActivityManager.class);
        boolean activitySupport = activity.getPackageManager().hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS);
        for (Display screen : manager.getDisplays()) {
            if(screen.getDisplayId()!=selected)continue;
            if (screen.getDisplayId() == main.getDisplayId() || !screen.isValid() || screen.getState() == Display.STATE_OFF) continue;
            if ((screen.getFlags() & Display.FLAG_PRESENTATION) != 0) return true;
            if (activitySupport && activities != null) try {
                if (activities.isActivityStartAllowedOnDisplay(activity, screen.getDisplayId(),
                        new Intent(activity, DualDisplayActivity.class))) return true;
            } catch (SecurityException | IllegalArgumentException unavailable) { /* Try another independent display. */ }
        }
        return false;
    }

    /** Call after ordinary graphics defaults, while the game is stopped. */
    public DualHudCanvasSettings.Plan plan(File config, DualHudCanvasSettings.Client client) throws IOException {
        if (!available || client == null) return null;
        if (!config.isFile()) {
            String[] size = defaultResolution.split("x");
            return DualHudCanvasSettings.plan(client, Integer.parseInt(size[0]), Integer.parseInt(size[1]), limits, true, true,measuredWidth,measuredHeight);
        }
        String text;
        try (InputStream input = java.nio.file.Files.newInputStream(config.toPath())) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096]; int count;
            while ((count = input.read(chunk)) != -1) {
                if (buffer.size() + count > 1024 * 1024) throw new IOException("Game display settings are too large.");
                buffer.write(chunk, 0, count);
            }
            text = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
        Matcher settings = Pattern.compile("(?im)^[ \\t]*SET[ \\t]+" + Pattern.quote(client.key) +
                "[ \\t]+\"([0-9]{3,4})x([0-9]{3,4})\"[ \\t]*$").matcher(text);
        int width = 0, height = 0;
        while (settings.find()) { width = Integer.parseInt(settings.group(1)); height = Integer.parseInt(settings.group(2)); }
        return DualHudCanvasSettings.plan(client, width, height, limits, true, true,measuredWidth,measuredHeight);
    }

    public static String addonConfig(DualHudCanvasSettings.Plan plan, String table) {
        if (plan == null) return "";
        return "\n" + table + ".dualMainWidth = " + plan.mainWidth + "\n" + table +
                ".dualMainHeight = " + plan.mainHeight + "\n" + table + ".dualCanvasWidth = " +
                plan.canvasWidth + "\n" + table + ".dualCanvasHeight = " + plan.canvasHeight + "\n" +
                table + ".dualDelayedStart = true\n" + table + ".dualLaunchToken = \"" +
                java.util.UUID.randomUUID().toString().replace("-", "") + "\"\n";
    }

    /** Recovery commits first; native world entry may later apply the canvas. */
    public static void apply(File gameRoot, DualHudCanvasSettings.Plan plan) throws IOException {
        if (plan == null) return;
        File root = gameRoot.getCanonicalFile();
        String addon = plan.client == DualHudCanvasSettings.Client.VANILLA ||
                plan.client == DualHudCanvasSettings.Client.TBC ? "ImitoLegacy" : "WoWImito";
        File display = new File(root, "Interface/AddOns/" + addon + "/Display.lua").getCanonicalFile();
        if (!display.toPath().startsWith(root.toPath()) || !display.isFile() || display.length() > 64 * 1024)
            throw new IOException("Cannot prepare the second-screen game interface.");
        String generated = new String(java.nio.file.Files.readAllBytes(display.toPath()), StandardCharsets.UTF_8);
        new DualHudCanvasStore(root).arm(plan, true);
        java.nio.file.Path staged = java.nio.file.Files.createTempFile(display.getParentFile().toPath(), ".imito-display-", ".tmp");
        try {
            java.nio.file.Files.write(staged, (generated + addonConfig(plan, addon + ".Display")).getBytes(StandardCharsets.UTF_8));
            java.nio.file.Files.move(staged, display.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally { java.nio.file.Files.deleteIfExists(staged); }
    }

    public static void put(Intent intent, DualHudCanvasSettings.Plan plan) {
        if (plan == null) return;
        intent.putExtra(EXTRA + "mainWidth", plan.mainWidth).putExtra(EXTRA + "mainHeight", plan.mainHeight)
                .putExtra(EXTRA + "hudWidth", plan.hudWidth).putExtra(EXTRA + "desktopWidth", plan.desktopWidth)
                .putExtra(EXTRA + "desktopHeight", plan.desktopHeight);
    }

    /** Only small integer geometry crosses the internal activity boundary. */
    public static Layout get(Intent intent) {
        int mainWidth = intent.getIntExtra(EXTRA + "mainWidth", 0), mainHeight = intent.getIntExtra(EXTRA + "mainHeight", 0);
        int hudWidth = intent.getIntExtra(EXTRA + "hudWidth", 0), desktopWidth = intent.getIntExtra(EXTRA + "desktopWidth", 0);
        int desktopHeight = intent.getIntExtra(EXTRA + "desktopHeight", 0);
        if (mainWidth < 640 || mainHeight < 360 || hudWidth < 300 || mainWidth > 4096 || hudWidth > 4096 ||
                mainWidth + hudWidth > 4032 || mainHeight > 4032 || desktopWidth > 4096 || desktopHeight > 4096 ||
                desktopWidth < mainWidth + hudWidth + 64 || desktopHeight < mainHeight + 64) return null;
        float fraction = mainWidth / (float) (mainWidth + hudWidth);
        return fraction >= .35f && fraction <= .85f ? new Layout(mainWidth, mainHeight, hudWidth, desktopWidth, desktopHeight) : null;
    }

    public static final class Layout {
        public final int mainWidth, mainHeight, hudWidth, desktopWidth, desktopHeight;
        private Layout(int mainWidth, int mainHeight, int hudWidth, int desktopWidth, int desktopHeight) {
            this.mainWidth = mainWidth; this.mainHeight = mainHeight; this.hudWidth = hudWidth;
            this.desktopWidth = desktopWidth; this.desktopHeight = desktopHeight;
        }
        public String desktopResolution() { return desktopWidth + "x" + desktopHeight; }
        public String canvasResolution() { return (mainWidth + hudWidth) + "x" + mainHeight; }
        public float mainFraction() { return mainWidth / (float) (mainWidth + hudWidth); }
        public boolean matches(DualHudGeometry geometry) {
            return geometry != null && geometry.world.width == mainWidth && geometry.world.height == mainHeight &&
                    geometry.hud.width == hudWidth && geometry.hud.height == mainHeight;
        }
    }
}
