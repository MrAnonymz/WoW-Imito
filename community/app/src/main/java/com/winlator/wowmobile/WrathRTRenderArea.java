package com.winlator.wowmobile;

/** Actual game client rectangle in X coordinates, independent of the host desktop. */
public final class WrathRTRenderArea {
    public final int x, y, width, height;

    public WrathRTRenderArea(int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Empty game area");
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public int pointerX(float fraction) {
        return x + Math.max(0, Math.min(width - 1, Math.round(fraction * width)));
    }

    public int pointerY(float fraction) {
        return y + Math.max(0, Math.min(height - 1, Math.round(fraction * height)));
    }

    public boolean sameBounds(WrathRTRenderArea other) {
        return other != null && x == other.x && y == other.y &&
                width == other.width && height == other.height;
    }

    /** Full coverage only; a one-pixel gap must retain the windows behind it. */
    public boolean coveredBy(int left, int top, int otherWidth, int otherHeight) {
        return otherWidth > 0 && otherHeight > 0 && left <= x && top <= y &&
                (long)left + otherWidth >= (long)x + width &&
                (long)top + otherHeight >= (long)y + height;
    }
}
