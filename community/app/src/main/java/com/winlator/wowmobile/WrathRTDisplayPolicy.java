package com.winlator.wowmobile;

/** Resolution bounds shared by initial setup, Defaults and the virtual desktop. */
public final class WrathRTDisplayPolicy {
    // Leave space for Wine's window decorations inside the virtual desktop.
    public static final int BORDER = 64;
    public final int width, height;

    public WrathRTDisplayPolicy(int displayWidth, int displayHeight, int textureLimit,
                                int renderbufferLimit, int viewportWidth, int viewportHeight) {
        int w = Math.max(displayWidth, displayHeight), h = Math.min(displayWidth, displayHeight);
        if (w < 640 || h < 360) { w = 1280; h = 720; }
        int limit = Math.min(positive(textureLimit), positive(renderbufferLimit));
        int maxW = Math.min(3840, Math.min(limit, positive(viewportWidth)) - BORDER);
        int maxH = Math.min(2160, Math.min(limit, positive(viewportHeight)) - BORDER);
        double scale = Math.min(1, Math.min((double) maxW / w, (double) maxH / h));
        width = Math.max(640, (int) Math.floor(w * scale));
        height = Math.max(360, (int) Math.floor(h * scale));
    }

    // All selected paths support at least 4096; unknown facts never imply unlimited resolution.
    private static int positive(int value) { return value > 0 ? Math.min(value, 4096) : 4096; }
    public String resolution() { return width + "x" + height; }
    /** HD refers to 720 lines; width follows the actual landscape display. */
    public String defaultsResolution() { return fittedResolution(720); }
    public String fittedResolution(int requestedHeight) {
        int h = Math.min(height, Math.max(Math.max(360, requestedHeight),
                (int)Math.ceil(640d * height / width)));
        int w = Math.min(width, (int)Math.round((double)width * h / height));
        return w + "x" + h;
    }
    public String[] resolutions(int minimumHeight) {
        java.util.Set<String> choices = new java.util.LinkedHashSet<>();
        for (int h : new int[]{360, 450, 480, 540, 600, 720, 900, 1080, 1200, 1440, 1800, 2160}) {
            if (h >= minimumHeight && h <= height) {
                String value = fittedResolution(h);
                if (accepts(value)) choices.add(value);
            }
        }
        if (height >= minimumHeight) choices.add(resolution());
        return choices.toArray(new String[0]);
    }
    /** Launcher choices are prepared as Wine modes before the next game starts.
     * Include fixed low modes even after a different desktop was selected. */
    public String[] selectableResolutions(int minimumHeight, String current) {
        java.util.Set<String> choices = new java.util.LinkedHashSet<>();
        for (String mode : new String[]{"640x360", "640x480", "800x450", "800x480", "800x600",
                "960x540", "1024x768", "1280x720", "1280x800", "1280x960", "1280x1024",
                "1366x768", "1440x900", "1600x900", "1680x1050", "1920x1080", "1920x1200",
                "2560x1440", "2560x1600", "3840x2160"}) {
            if (accepts(mode) && Integer.parseInt(mode.substring(mode.indexOf('x') + 1)) >= minimumHeight)
                choices.add(mode);
        }
        java.util.Collections.addAll(choices, resolutions(minimumHeight));
        if (accepts(current) && Integer.parseInt(current.substring(current.indexOf('x') + 1)) >= minimumHeight)
            choices.add(current);
        java.util.List<String> sorted = new java.util.ArrayList<>(choices);
        sorted.sort(java.util.Comparator.comparingLong(WrathRTDisplayPolicy::pixels).thenComparing(s -> s));
        return sorted.toArray(new String[0]);
    }
    private static long pixels(String mode) {
        String[] parts = mode.split("x");
        return (long) Integer.parseInt(parts[0]) * Integer.parseInt(parts[1]);
    }
    /** Only generated integers and resolution strings are emitted into addon data. */
    public String lua(String table, int minimumHeight) {
        return lua(table, resolutions(minimumHeight));
    }
    String lua(String table, String[] modes) {
        StringBuilder text = new StringBuilder(table).append(" = { width = ").append(width)
                .append(", height = ").append(height).append(", resolutions = {");
        for (String mode : modes) text.append('"').append(mode).append("\",");
        return text.append("} }\n").toString();
    }
    public String desktop() { return (width + BORDER) + "x" + (height + BORDER); }
    public boolean accepts(String value) {
        if (value == null || !value.matches("[0-9]{3,4}x[0-9]{3,4}")) return false;
        String[] parts = value.split("x");
        int w = Integer.parseInt(parts[0]), h = Integer.parseInt(parts[1]);
        return w >= 640 && w <= width && h >= 360 && h <= height;
    }
}
