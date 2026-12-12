package com.winlator.wowmobile.official;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import org.json.JSONObject;

/** Temporary ordinary CVars. The journal contains only the changed values,
 * never a copy of Config.wtf or any account settings. Recover before every launch. */
final class ForeverEcoSettings {
    private static final String[] KEYS = {"RenderScale", "maxFPSBk", "useMaxFPSBk", "maxFPS", "useMaxFPS"};
    private final File config, journal;

    ForeverEcoSettings(File game) throws IOException {
        File root = game.getCanonicalFile();
        config = new File(root, "WTF/Config.wtf").getCanonicalFile();
        journal = new File(root, "WTF/.imito-eco-settings.json").getCanonicalFile();
        if (!config.toPath().startsWith(root.toPath()) || !journal.toPath().startsWith(root.toPath()))
            throw new IOException("Unsafe Forever Eco settings path.");
    }

    boolean apply(double sceneScale, int fps) throws IOException {
        return apply(sceneScale, fps, true);
    }

    boolean apply(double sceneScale, int fps, boolean allowNativeForegroundLimit) throws IOException {
        if (fps != 30 && fps != 40 && fps != 50 && fps != 60)
            throw new IllegalArgumentException("Unsupported Eco frame limit.");
        // Idempotent even if Battle.net announces readiness more than once.
        restore();
        String before = read(config, 1048576), after = before;
        String foreground = ForeverGameSettings.setting(before, "maxFPS");
        String enabled = ForeverGameSettings.setting(before, "useMaxFPS");
        boolean knownForeground = allowNativeForegroundLimit &&
                (foreground == null || foreground.matches("[0-9]{1,5}(?:\\.[0-9]{1,6})?")) &&
                (enabled == null || enabled.equals("0") || enabled.equals("1"));
        // Let the engine pace its work before Present. The runtime gives DXVK
        // a nearby safety ceiling when the native cap was prepared before
        // Battle.net started. Keep the existing DXVK-only cap on a late install.
        // Respect an already enabled lower limit.
        int foregroundLimit = fps;
        if (knownForeground && "1".equals(enabled) && foreground != null && Double.parseDouble(foreground) > 0)
            foregroundLimit = Math.max(1, (int)Math.min(fps, Double.parseDouble(foreground)));
        JSONObject saved = new JSONObject();
        try {
            for (String key : KEYS) {
                if ((key.equals("maxFPS") || key.equals("useMaxFPS")) && !knownForeground) continue;
                String original = ForeverGameSettings.setting(before, key);
                // Do not replace a future client's unfamiliar setting syntax.
                if (original != null && !original.matches("[0-9]{1,5}(?:\\.[0-9]{1,6})?")) continue;
                double current = original == null ? 0 : Double.parseDouble(original);
                String value = key.equals("RenderScale") ?
                        Double.toString(current > 0 ? Math.min(current, sceneScale) : sceneScale) :
                        key.equals("maxFPSBk") ? Integer.toString(current > 0 ? Math.max(1, (int)Math.min(current, 8)) : 8) :
                        key.equals("maxFPS") ? Integer.toString(foregroundLimit) : "1";
                // Save the foreground switch and slider together, even when
                // one already matches. A player changing either during play
                // must not have that choice undone by restoring its partner.
                if (same(original, value) && !key.equals("maxFPS") && !key.equals("useMaxFPS")) continue;
                saved.put(key, new JSONObject().put("before", original == null ? JSONObject.NULL : original).put("applied", value));
                after = ForeverGameSettings.set(after, key, value);
            }
            if (saved.length() == 0) return false;
            // Persist the recovery record BEFORE changing any game setting.
            write(journal, saved.toString());
            write(config, after);
            return knownForeground;
        } catch (org.json.JSONException invalid) { throw new IOException("Cannot prepare Eco settings.", invalid); }
    }

    void restore() throws IOException {
        if (!journal.isFile()) return;
        try {
            JSONObject saved = new JSONObject(read(journal, 4096));
            String before = read(config, 1048576), after = before;
            boolean foregroundEdited = false;
            for (String key : new String[]{"maxFPS", "useMaxFPS"}) {
                JSONObject item = saved.optJSONObject(key);
                if (item != null && !same(ForeverGameSettings.setting(before, key), item.optString("applied", "")))
                    foregroundEdited = true;
            }
            for (String key : KEYS) {
                JSONObject item = saved.optJSONObject(key);
                if (item == null) continue;
                String applied = item.optString("applied", "");
                String original = item.isNull("before") ? null : item.optString("before", "");
                if (!applied.matches("[0-9]{1,5}(?:\\.[0-9]{1,6})?") ||
                        (original != null && !original.matches("[0-9]{1,5}(?:\\.[0-9]{1,6})?")))
                    throw new IOException("Invalid Eco recovery value.");
                // A different value was chosen by the player: retain it.
                boolean foreground = key.equals("maxFPS") || key.equals("useMaxFPS");
                if (!(foreground && foregroundEdited) && same(ForeverGameSettings.setting(before, key), applied))
                    after = ForeverGameSettings.set(after, key, original);
            }
            if (!after.equals(before)) write(config, after);
            Files.delete(journal.toPath());
        } catch (org.json.JSONException invalid) { throw new IOException("Invalid Eco recovery record.", invalid); }
    }

    private static boolean same(String a, String b) {
        if (a == null || b == null) return a == b;
        try { return Double.parseDouble(a) == Double.parseDouble(b); }
        catch (NumberFormatException invalid) { return a.equals(b); }
    }
    private static String read(File file, int limit) throws IOException {
        if (!file.exists()) return "";
        if (!file.isFile() || file.length() > limit || Files.isSymbolicLink(file.toPath()))
            throw new IOException("Invalid Eco settings file.");
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
    private static void write(File file, String text) throws IOException {
        File parent = file.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot prepare Eco settings.");
        File temporary = File.createTempFile(".imito-eco-", ".tmp", parent);
        try {
            Files.write(temporary.toPath(), text.getBytes(StandardCharsets.UTF_8));
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }
}
