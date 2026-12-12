package com.winlator.wowmobile.dualdisplay;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure, opt-in preparation of an extended guest canvas. No files, Android state,
 * account data, global display policy or ordinary graphics settings are changed
 * here. The caller restores a previous record BEFORE normal settings preparation,
 * then arms a verified plan AFTER it. The native game API changes resolution
 * only after entering the world and choosing the second-screen HUD.
 */
public final class DualHudCanvasSettings {
    public static final String JOURNAL_PATH = "WTF/.imito-dual-display.json";
    public static final int RECORD_VERSION = 1, BORDER = 64, MAX_DIMENSION = 4096;
    private static final int MAX_CONFIG_CHARS = 1024 * 1024;
    private static final Pattern RESOLUTION = Pattern.compile("([0-9]{3,4})[xX]([0-9]{3,4})");

    public enum Client {
        VANILLA("gxResolution", 480), TBC("gxResolution", 360),
        WRATH("gxResolution", 360), FOREVER("gxWindowedResolution", 360);
        public final String key;
        final int minimumHeight;
        Client(String key, int minimumHeight) { this.key = key; this.minimumHeight = minimumHeight; }
    }

    /** Physical bounds are the existing landscape policy; the resulting canvas is NOT rotated. */
    public static final class Limits {
        public final int physicalWidth, physicalHeight, texture, renderbuffer, viewportWidth, viewportHeight;
        public Limits(int physicalWidth, int physicalHeight, int texture, int renderbuffer,
                      int viewportWidth, int viewportHeight) {
            this.physicalWidth = physicalWidth; this.physicalHeight = physicalHeight;
            this.texture = texture; this.renderbuffer = renderbuffer;
            this.viewportWidth = viewportWidth; this.viewportHeight = viewportHeight;
        }
    }

    public static final class Plan {
        public final Client client;
        public final int mainWidth, mainHeight, hudWidth, canvasWidth, canvasHeight, desktopWidth, desktopHeight;
        private Plan(Client client, int mainWidth, int mainHeight, int hudWidth, int desktopWidth, int desktopHeight) {
            this.client = client; this.mainWidth = mainWidth; this.mainHeight = mainHeight; this.hudWidth = hudWidth;
            this.canvasWidth = mainWidth + hudWidth; this.canvasHeight = mainHeight;
            this.desktopWidth = desktopWidth; this.desktopHeight = desktopHeight;
        }
        public String mainResolution() { return mainWidth + "x" + mainHeight; }
        public String canvasResolution() { return canvasWidth + "x" + canvasHeight; }
        public String desktopResolution() { return desktopWidth + "x" + desktopHeight; }
        public float mainFraction() { return (float) mainWidth / canvasWidth; }
    }

    /**
     * Retains the caller's already resolved main resolution, including HD. Only
     * the extra HUD region may shrink to fit a GPU limit or the .35 Lua ratio.
     * Null means keep the normal single-screen launch unchanged.
     */
    public static Plan plan(Client client, int mainWidth, int mainHeight, Limits limits,
                            boolean enabled, boolean eligible) {
        return planForHud(client, mainWidth, mainHeight, limits, enabled, eligible,
                (mainHeight * 4L + 2) / 3); // original 4:3 layout, including the marker strip
    }

    /**
     * Use the measured companion content area, excluding its controls/insets.
     * The view hides the top 2% beacon strip, so match the remaining visible
     * guest region to that content area's aspect without stretching the world.
     * Missing measurements do not authorize a guessed allocation.
     */
    public static Plan plan(Client client, int mainWidth, int mainHeight, Limits limits,
                            boolean enabled, boolean eligible, int measuredContentWidth, int measuredContentHeight) {
        if (measuredContentWidth <= 0 || measuredContentHeight <= 0 || mainHeight <= 0 ||
                mainHeight > MAX_DIMENSION) return null;
        int visibleHeight = mainHeight - (mainHeight + 49) / 50;
        long desiredHud = ((long) visibleHeight * measuredContentWidth + measuredContentHeight / 2L) /
                measuredContentHeight;
        return planForHud(client, mainWidth, mainHeight, limits, enabled, eligible, desiredHud);
    }

    private static Plan planForHud(Client client, int mainWidth, int mainHeight, Limits limits,
                                   boolean enabled, boolean eligible, long desiredHud) {
        if (!enabled || !eligible || client == null || limits == null) return null;
        if (!validMain(client, mainWidth, mainHeight) || limits.physicalWidth < mainWidth ||
                limits.physicalHeight < mainHeight || limits.physicalWidth > MAX_DIMENSION ||
                limits.physicalHeight > MAX_DIMENSION) return null;
        int maxWidth = Math.min(MAX_DIMENSION, Math.min(limits.texture, Math.min(limits.renderbuffer, limits.viewportWidth)));
        int maxHeight = Math.min(MAX_DIMENSION, Math.min(limits.texture, Math.min(limits.renderbuffer, limits.viewportHeight)));
        // Unknown/nonpositive capabilities never mean unlimited allocation.
        if (maxWidth <= BORDER || maxHeight <= BORDER || limits.physicalWidth > maxWidth - BORDER ||
                limits.physicalHeight > maxHeight - BORDER) return null;
        int hudWidth = (int) Math.min(desiredHud, Math.min(mainWidth * 9 / 5, maxWidth - BORDER - mainWidth));
        if (hudWidth < 300 || (float) mainWidth / (mainWidth + hudWidth) > .85f) return null;
        return new Plan(client, mainWidth, mainHeight, hudWidth,
                Math.max(mainWidth + hudWidth, limits.physicalWidth) + BORDER,
                Math.max(mainHeight, limits.physicalHeight) + BORDER);
    }

    /** Value-only journal DTO. JSON/IO adapters must use this validated factory. */
    public static final class Record {
        public final int version, mainWidth, mainHeight, hudWidth;
        public final Client client;
        public final String before, applied;
        private Record(Client client, int mainWidth, int mainHeight, int hudWidth, String before) {
            this.version = RECORD_VERSION; this.client = client; this.mainWidth = mainWidth;
            this.mainHeight = mainHeight; this.hudWidth = hudWidth; this.before = before;
            this.applied = (mainWidth + hudWidth) + "x" + mainHeight;
        }
        public static Record fromStored(int version, Client client, int mainWidth, int mainHeight,
                                        int hudWidth, String before, String applied) {
            if (version != RECORD_VERSION || client == null || !validMain(client, mainWidth, mainHeight) ||
                    hudWidth < 300 || hudWidth > mainWidth * 9 / 5 || mainWidth + hudWidth > MAX_DIMENSION ||
                    (float) mainWidth / (mainWidth + hudWidth) > .85f ||
                    before != null && !sameResolution(before, mainWidth, mainHeight))
                throw new IllegalArgumentException("Invalid dual-display recovery record");
            Record record = new Record(client, mainWidth, mainHeight, hudWidth, before);
            if (!record.applied.equals(applied)) throw new IllegalArgumentException("Invalid dual-display injected resolution");
            return record;
        }
    }

    public enum Order {
        NONE,
        /** Persist recovery while leaving the normal startup resolution untouched. */
        JOURNAL_ONLY,
        /** Restore Config.wtf if needed; only then remove the old journal. */
        CONFIG_THEN_REMOVE_JOURNAL
    }

    public static final class Change {
        public final String text;
        public final Record journal;
        public final Order order;
        public final boolean configChanged;
        private Change(String old, String text, Record journal, Order order) {
            this.text = text; this.journal = journal; this.order = order; this.configChanged = !old.equals(text);
        }
    }

    /** Call even when the option/display is disabled, so a crashed prior launch can recover. */
    public static Change restore(String config, Record previous) {
        checkText(config);
        if (previous == null) return new Change(config, config, null, Order.NONE);
        Setting current = read(config, previous.client.key);
        // Preserve player changes, including unfamiliar future-client syntax.
        boolean stillInjected = !current.malformed && sameResolution(current.value,
                previous.mainWidth + previous.hudWidth, previous.mainHeight);
        String restored = stillInjected ? replace(config, previous.client.key, previous.before) : config;
        return new Change(config, restored, null, Order.CONFIG_THEN_REMOVE_JOURNAL);
    }

    /**
     * modeAvailable must be established by the caller. In particular, original
     * Vanilla rejects arbitrary windowed modes that Wine does not enumerate.
     * Unsupported plans leave the original launch/settings untouched.
     */
    public static Change arm(String config, Plan plan, boolean modeAvailable) {
        checkText(config);
        if (plan == null || !modeAvailable) return new Change(config, config, null, Order.NONE);
        Setting current = read(config, plan.client.key);
        if (current.malformed || current.value != null && !sameResolution(current.value, plan.mainWidth, plan.mainHeight))
            throw new IllegalArgumentException("Main resolution changed after dual-display planning");
        Record record = new Record(plan.client, plan.mainWidth, plan.mainHeight, plan.hudWidth, current.value);
        return new Change(config, config, record, Order.JOURNAL_ONLY);
    }

    private static boolean validMain(Client client, int width, int height) {
        return width >= 640 && width <= MAX_DIMENSION && height >= client.minimumHeight && height <= MAX_DIMENSION;
    }
    private static boolean sameResolution(String value, int width, int height) {
        if (value == null || value.length() > 9) return false;
        Matcher m = RESOLUTION.matcher(value);
        return m.matches() && Integer.parseInt(m.group(1)) == width && Integer.parseInt(m.group(2)) == height;
    }
    private static void checkText(String text) {
        if (text == null || text.length() > MAX_CONFIG_CHARS) throw new IllegalArgumentException("Invalid game settings length");
    }
    private static final class Setting { String value; boolean malformed; }
    private static Pattern keyLines(String key) {
        return Pattern.compile("(?im)^[ \\t]*SET[ \\t]+" + Pattern.quote(key) + "(?=[ \\t]|$)[^\\r\\n]*(?:\\r?\\n|$)");
    }
    private static Pattern valueLine(String key) {
        return Pattern.compile("(?i)^[ \\t]*SET[ \\t]+" + Pattern.quote(key) + "[ \\t]+\"([^\"\\r\\n]*)\"[ \\t]*(?:\\r?\\n)?$");
    }
    private static Setting read(String text, String key) {
        String body = text.startsWith("\ufeff") ? text.substring(1) : text;
        Matcher lines = keyLines(key).matcher(body);
        Pattern valuePattern = valueLine(key);
        Setting setting = new Setting();
        while (lines.find()) {
            Matcher value = valuePattern.matcher(lines.group());
            if (value.matches()) setting.value = value.group(1);
            else setting.malformed = true;
        }
        return setting;
    }
    private static String replace(String text, String key, String value) {
        String bom = text.startsWith("\ufeff") ? "\ufeff" : "";
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        String body = keyLines(key).matcher(text.substring(bom.length())).replaceAll("");
        if (value == null) return bom + body;
        return bom + body + (body.isEmpty() || body.endsWith("\n") ? "" : newline) +
                "SET " + key + " \"" + value + "\"" + newline;
    }

    private DualHudCanvasSettings() {}
}
