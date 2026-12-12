package com.winlator.wowmobile.touch;

/** Conservative signature of standard 3.3.5 login field borders, never their text. */
public final class WrathRTLoginDetector {
    // Compatibility aliases for border-fixture callers; profiles own the geometry.
    public static final float[] EDGE_Y = WrathRTLoginProfile.LOGIN_EDGES;
    public static final float[] TBC_EDGE_Y = WrathRTLoginProfile.TBC_LOGIN_EDGES;
    public static final float[] TBC_NAME_EDGE_Y = WrathRTLoginProfile.TBC_NAME_EDGES;
    public static final float[] MEMORY_EDGE_Y = WrathRTLoginProfile.MEMORY_EDGES;
    public static final float[] TOKEN_EDGE_Y = WrathRTLoginProfile.TOKEN_EDGES;
    public static final float[] NAME_EDGE_Y = WrathRTLoginProfile.NAME_EDGES;
    public static final float[] GRIMFALL_NAME_EDGE_Y = WrathRTLoginProfile.GRIMFALL_NAME_EDGES;
    public static final float[] MODIFIED_EDGE_Y = WrathRTLoginProfile.COA_LOGIN_EDGES;
    public static final float[] MODIFIED_NAME_EDGE_Y = WrathRTLoginProfile.COA_NAME_EDGES;
    public static final float[] REBUFFED_EDGE_Y = WrathRTLoginProfile.REBUFFED_LOGIN_EDGES;
    public static final float[] REBUFFED_ACCOUNT_EDGE_Y = WrathRTLoginProfile.REBUFFED_ACCOUNT_EDGES;
    public static final float EDGE_LEFT = WrathRTLoginProfile.EDGE_LEFT, EDGE_RIGHT = WrathRTLoginProfile.EDGE_RIGHT, HALF_HEIGHT = WrathRTLoginProfile.HALF_HEIGHT;
    private int consecutive;
    private long confirmedAt = -10000;
    public boolean observe(boolean borders, long now) {
        if (!borders) { consecutive = 0; confirmedAt = -10000; return false; }
        if (++consecutive >= 2) confirmedAt = now;
        return isFresh(now);
    }
    public boolean isFresh(long now) { return now >= confirmedAt && now - confirmedAt <= 900; }
    /** Each border needs the gray or bronze Glue artwork across most of its width. */
    public static boolean matchesEdge(int[] pixels, int width, int height) {
        return matchesEdge(pixels, width, height, false);
    }
    /** Vertical borders use the same hue/contrast test, with axes exchanged. */
    public static boolean matchesEdge(int[] pixels, int width, int height, boolean vertical) {
        if (vertical) { int swap = width; width = height; height = swap; }
        // A 720-high physical display has only ~11 pixels along the sampled
        // password side. Repeated sample positions still require the same
        // contrast and majority; do not require a 1080p device for this fallback.
        if (pixels == null || width < (vertical ? 6 : 12) || height < 1 || pixels.length < width * height) return false;
        int matches = 0;
        for (int column = 0; column < 12; column++) {
            int x = (2 * column + 1) * width / 24;
            boolean match = false;
            int minimum = 255, maximum = 0;
            for (int y = 0; y < height; y++) {
                int rgb = pixels[vertical ? x * height + y : y * width + x];
                int r = rgb >>> 16 & 255, g = rgb >>> 8 & 255, b = rgb & 255;
                int lo = Math.min(r, Math.min(g, b)), hi = Math.max(r, Math.max(g, b));
                minimum = Math.min(minimum, (r + g + b) / 3);
                maximum = Math.max(maximum, (r + g + b) / 3);
                // Epoch retains the standard edit geometry but tints the lower
                // border bronze. Keep the contrast and four-edge requirements;
                // do not mistake green scenery or a flat fill for an edit box.
                boolean bronze = r >= g && g >= b && r - g <= 24 && r - b <= 64;
                // A 640x360 render averages the thin highlight with the black
                // outline: the real password edge can be RGB 39/31/28. Keep
                // its contrast, hue, multi-column and multi-edge constraints;
                // absolute brightness must not reject that downsampled border.
                if (lo >= 20 && hi <= 215 && (hi - lo <= 30 || bronze)) match = true;
            }
            if (match && maximum - minimum >= 12) matches++;
        }
        return matches >= 10;
    }
    /** Hit boxes and focus bounds share the named screen profile. */
    public static int fieldAt(float designX,float designY) {
        return WrathRTLoginProfile.Screen.LOGIN.fieldAt(designX,designY,1280f/720);
    }
    public static int fieldAt(int screen,float designX,float designY) {
        return fieldAt(screen,designX,designY,1280f/720);
    }
    public static float memoryX(float referenceX,float aspect) {
        return WrathRTLoginProfile.memoryX(referenceX,aspect);
    }
    public static int fieldAt(int screen,float designX,float designY,float aspect) {
        return WrathRTLoginProfile.Screen.fromId(screen).fieldAt(designX,designY,aspect);
    }
}
