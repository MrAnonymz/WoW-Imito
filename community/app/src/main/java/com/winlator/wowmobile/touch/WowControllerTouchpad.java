package com.winlator.wowmobile.touch;

/** One physical finger, independent of Android display coordinates and refresh rate. */
public final class WowControllerTouchpad {
    private final WowGamepadRouter router;
    private int pointer = -1;
    private long generation = -1, downTime;
    private float x, y, startX, startY;
    private boolean tap;

    public WowControllerTouchpad(WowGamepadRouter router) { this.router = router; }
    private void sync() {
        if (generation != router.padGeneration()) {
            cancel(); generation = router.padGeneration();
        }
    }
    public void down(int id, float px, float py, long now) {
        sync(); router.padEnd();
        pointer = id; x = startX = px; y = startY = py;
        downTime = now; tap = router.cursorMode();
    }
    public void move(int id, float px, float py, long now) {
        sync();
        if (!Float.isFinite(px) || !Float.isFinite(py)) { cancel(); return; }
        if (id != pointer) {
            // First sample, recontact or another finger: establish a baseline,
            // never jump from the previous finger's final absolute position.
            router.padEnd(); pointer = id; x = px; y = py; tap = false; return;
        }
        if (Math.hypot(px - startX, py - startY) > 8) tap = false;
        router.padMove(px - x, py - y, now); x = px; y = py;
    }
    public void up(int id, float px, float py, long now) {
        sync();
        if (id == pointer) {
            move(id, px, py, now);
            if (tap && now >= downTime && now - downTime <= 250) router.padTap();
        }
        pointer = -1; tap = false; router.padEnd();
    }
    public void buttons(boolean left, boolean right) {
        sync();
        if (left || right) tap = false;
        router.padButton(false, left); router.padButton(true, right);
    }
    public void relative(float dx, float dy, long now) {
        sync(); pointer = -1; tap = false; router.padMove(dx, dy, now);
    }
    public void endMotion() {
        pointer = -1; tap = false;
        router.padEnd();
    }
    public void cancel() {
        endMotion(); router.padButton(false, false); router.padButton(true, false);
    }
}
