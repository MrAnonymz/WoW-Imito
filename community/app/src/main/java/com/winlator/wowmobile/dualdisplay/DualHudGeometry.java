package com.winlator.wowmobile.dualdisplay;

import com.winlator.wowmobile.WrathRTRenderArea;

/** A landscape atlas: main world at left, HUD at right; both retain a zero bottom origin. */
public final class DualHudGeometry {
    private static final int[] MARKER = {5,6,3,1,4,7,2,0,6,1,5,2,7,3,0,4};
    public final WrathRTRenderArea canvas, world, hud;

    public DualHudGeometry(WrathRTRenderArea canvas, int mainWidth) {
        if (canvas == null || mainWidth < 640 || canvas.height < 360 || mainWidth > canvas.width - 300)
            throw new IllegalArgumentException("Invalid companion geometry");
        this.canvas = canvas;
        hud = new WrathRTRenderArea(canvas.x + mainWidth, canvas.y, canvas.width - mainWidth, canvas.height);
        world = new WrathRTRenderArea(canvas.x, canvas.y, mainWidth, canvas.height);
    }

    /** Sampling coordinates are measured in the already upright capture, not GL coordinates. */
    public static int markerX(int cell, int width) {
        if (cell < 0 || cell >= MARKER.length || width < 32)
            throw new IllegalArgumentException("Invalid companion marker");
        return Math.min(width - 1, (2 * cell + 1) * width / (2 * MARKER.length));
    }
    public static int markerY(int height) { return Math.max(0, height / 100); }
    public static int contentTop(int height) { return Math.max(1, (height * 2 + 99) / 100); }

    /** A complete versioned visual acknowledgement; arbitrary game pixels never enable a crop. */
    public static boolean acknowledges(int[] argb) {
        return markerState(argb) != 0;
    }

    /** 0 invalid, 1 main-display HUD, 2 HUD docked on the companion region. */
    public static int markerState(int[] argb) {
        if (argb == null || argb.length != MARKER.length) return 0;
        int state = 0;
        for (int i = 0; i < MARKER.length; i++) {
            int color = argb[i], bits = 0;
            for (int channel = 0; channel < 3; channel++) {
                int component = (color >>> (16 - channel * 8)) & 255;
                // Reject interpolation, transparent/blank frames, and partially painted cells.
                if (component > 210) bits |= 1 << channel;
                else if (component >= 45) return 0;
            }
            if ((color >>> 24) != 255) return 0;
            if (i == MARKER.length - 1) {
                if (bits != 4 && bits != 5) return 0;
                state = bits == 5 ? 2 : 1;
            } else if (bits != MARKER[i]) return 0;
        }
        return state;
    }

    /** Protocol-only full-resolution bounds; views map their actual readback crop for input. */
    public WrathRTRenderArea interactiveHud() {
        int top = contentTop(hud.height);
        return new WrathRTRenderArea(hud.x, hud.y + top, hud.width, hud.height - top);
    }
}
