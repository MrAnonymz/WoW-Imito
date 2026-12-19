package com.winlator.wowmobile.official;

import com.winlator.wowmobile.WrathRTRenderArea;

/** Phone-sized launcher content. The game's viewport always retains its full image. */
public final class ForeverWindowLayout {
    private ForeverWindowLayout() {}
    private static final int LAUNCHER_TITLE_HEIGHT = 24;
    // The viewport selector admits 240x160 windows before we crop their title.
    static final int MIN_LAUNCHER_CONTENT_HEIGHT = 160 - LAUNCHER_TITLE_HEIGHT;

    /** A same-aspect buffer lets Android scale the final image in the display compositor. */
    public static boolean useGameBuffer(int viewWidth, int viewHeight, WrathRTRenderArea area) {
        return area.width >= 640 && area.height >= 360 && area.width < viewWidth && area.height < viewHeight
                && Math.abs((long) viewWidth * area.height - (long) viewHeight * area.width) <= area.height;
    }

    public static int keyboardScroll(int canvasHeight, int viewportHeight, float fieldPosition) {
        if (canvasHeight <= viewportHeight || viewportHeight <= 0) return 0;
        int requested = Math.round(Math.max(0f, Math.min(1f, fieldPosition)) * canvasHeight - viewportHeight * .42f);
        return Math.max(0, Math.min(canvasHeight - viewportHeight, requested));
    }

    public static WrathRTRenderArea content(int x, int y, int width, int height, boolean fullWindow) {
        // Battle.net draws its own minimize/close controls in the first 24 pixels.
        // Imito owns session lifetime; keep those controls outside both image and hit area.
        int title = fullWindow ? 0 : Math.min(LAUNCHER_TITLE_HEIGHT, height - 1);
        return new WrathRTRenderArea(x, y + title, width, height - title);
    }

    static int clampOrigin(int position, int size, int start, int end) {
        return Math.max(start, Math.min(position, end - size));
    }

    public static int canvasHeight(int viewportWidth, int viewportHeight,
            WrathRTRenderArea content, float density, boolean game) {
        if (viewportWidth <= 0 || viewportHeight <= 0) return 1;
        if (game) return viewportHeight;
        // Keep the launcher in landscape. A bounded enlargement retains the
        // middle of a tall login dialog; scrolling keeps its ends reachable.
        float scale = Math.min((float)viewportWidth / content.width,
                Math.max((float)viewportHeight / content.height, Math.max(1f, Math.min(2f, density))));
        return Math.max(viewportHeight, Math.round(content.height * scale));
    }
}
