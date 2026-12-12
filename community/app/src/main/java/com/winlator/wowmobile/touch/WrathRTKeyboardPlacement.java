package com.winlator.wowmobile.touch;

/** Relative button position survives rotation without leaving the safe display area. */
public final class WrathRTKeyboardPlacement {
    private float horizontal, vertical;
    private float left, top, width, height;

    public void bounds(float left, float top, float right, float bottom, float buttonSize) {
        this.left = left;
        this.top = top;
        width = Math.max(0, right - left - buttonSize);
        height = Math.max(0, bottom - top - buttonSize);
    }

    public void move(float x, float y) {
        if (width > 0) horizontal = Math.max(0, Math.min(1, (x - left) / width));
        if (height > 0) vertical = Math.max(0, Math.min(1, (y - top) / height));
    }

    public float x() { return left + width * horizontal; }
    public float y() { return top + height * vertical; }
}
