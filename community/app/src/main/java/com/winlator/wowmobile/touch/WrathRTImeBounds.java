package com.winlator.wowmobile.touch;

/** Window-coordinate geometry, independent of Android's consumed child insets. */
public final class WrathRTImeBounds {
    private WrathRTImeBounds() {}
    /** Scale and translate both game surface and touch overlay as one Android view. */
    public static float[] focusTransform(float width, float availableHeight, float fieldLeft,
            float fieldTop, float fieldRight, float fieldBottom, float padding) {
        return focusTransform(width, availableHeight, fieldLeft, fieldTop, fieldRight, fieldBottom, padding, true);
    }
    public static float[] focusTransform(float width, float availableHeight, float fieldLeft,
            float fieldTop, float fieldRight, float fieldBottom, float padding, boolean automaticZoom) {
        if (width <= 0 || availableHeight <= 0 || fieldRight <= fieldLeft || fieldBottom <= fieldTop)
            return new float[]{1,0,0};
        float zoom = automaticZoom ? Math.max(1, Math.min(2.5f, (width - 2*padding) / (fieldRight-fieldLeft))) : 1;
        float x = width/2 - (fieldLeft+fieldRight)*.5f*zoom;
        x = Math.min(0, Math.max(width*(1-zoom), x));
        float y = automaticZoom ? Math.min(0, availableHeight*.5f - (fieldTop+fieldBottom)*.5f*zoom)
                : Math.min(0, availableHeight - Math.max(0, padding) - fieldBottom);
        return new float[]{zoom,x,y};
    }
    public static float chatTranslation(float viewportTop, float viewportHeight,
            int availableHeight, float padding) {
        if (availableHeight <= 0 || viewportHeight <= 0) return 0;
        float editBottom = viewportTop + viewportHeight * 720f / WrathRTTouchLayout.HEIGHT;
        return Math.min(0, availableHeight - Math.max(0,padding) - editBottom);
    }
    public static int contentHeight(int parentHeight, int parentTop, int windowHeight,
            int imeBottom, boolean visible) {
        if (!visible || imeBottom <= 0 || parentHeight <= 0 || windowHeight <= 0) return -1;
        int available = Math.max(1, windowHeight - imeBottom - parentTop);
        return available < parentHeight ? available : -1;
    }
}
