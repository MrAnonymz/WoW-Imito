package com.winlator.wowmobile.touch;

import com.winlator.xserver.XKeycode;
import java.util.EnumSet;

/** Device-independent controller state. All calls run on the Android UI thread. */
public final class WowGamepadRouter {
    public enum Button { A, B, X, Y, LB, RB, LT, RT, UP, RIGHT, DOWN, LEFT, START, SELECT, L3, R3 }
    public interface Sink {
        void key(XKeycode key, boolean down);
        void camera(boolean down);
        void cameraMove(float x, float y);
        void pointer(float x, float y);
        void mouse(boolean right, boolean down);
        void scroll(int ticks);
        void cursor(boolean visible);
        void escape();
        void keyboard();
        void bank(boolean second);
        void inventory();
    }
    private final Sink sink;
    private final int modifierLayout;
    private final EnumSet<XKeycode> keys = EnumSet.noneOf(XKeycode.class);
    private int buttons;
    private boolean world, ui = true, manualCursor, camera, autorun, neutralRequired;
    private boolean leftMouse, rightMouse, cursorVisible, active, targetPending, chatPending;
    private boolean faceLeftMouse, faceRightMouse, padLeftMouse, padRightMouse, padCamera;
    private long padGeneration;
    private int sentBank;
    private float lx, ly, rx, ry, scrollRemainder;
    private float cursorX = WrathRTTouchLayout.WIDTH / 2, cursorY = WrathRTTouchLayout.HEIGHT / 2;
    private long previousFrame, uiGuardUntil;
    private boolean consolePort, utilityRing, legacyController, bindingCapture;
    private long nextNavigation;

    public WowGamepadRouter(Sink sink) { this(sink, 0); }
    public WowGamepadRouter(Sink sink, int modifierLayout) {
        this.sink = sink;
        this.modifierLayout = modifierLayout >= 0 && modifierLayout <= 2 ? modifierLayout : 0;
    }
    private Button firstModifier() { return modifierLayout == 0 ? Button.LT : Button.LB; }
    private Button secondModifier() { return modifierLayout == 1 ? Button.LT : modifierLayout == 2 ? Button.RB : Button.RT; }
    public boolean isModifier(Button button) {
        return consolePort && world ? button == firstModifier() || button == secondModifier() :
                button == Button.LT || button == Button.RT;
    }
    public boolean cursorMode() { return !world || (!utilityRing && ui) || manualCursor; }
    public boolean wantsCursor() { return active && cursorMode(); }
    public boolean needsFrames() { return active && !neutralRequired && (rx != 0 || ry != 0 || (cursorMode() && (ly != 0 || (consolePort && lx != 0)))); }
    public boolean canTakeMotion() { return !neutralRequired; }
    public long padGeneration() { return padGeneration; }
    public void activate() { active = true; if (consolePort) modifiers(); updateCursor(); updateBank(); }
    public void consolePort(boolean enabled, boolean ring) {
        consolePort(enabled, ring, false);
    }
    public void consolePort(boolean enabled, boolean ring, boolean legacy) {
        consolePort(enabled, ring, legacy, false);
    }
    public void consolePort(boolean enabled, boolean ring, boolean legacy, boolean capture) {
        bindingCapture = enabled && legacy && capture;
        if (consolePort != enabled || legacyController != (enabled && legacy)) {
            releaseHeld(); lx = ly = rx = ry = 0; neutralRequired = true;
            consolePort = enabled; utilityRing = enabled && ring;
            legacyController = enabled && legacy;
            if (active && consolePort) modifiers();
            updateCursor();
        } else if (utilityRing != (enabled && ring)) {
            // A utility ring is held open by a face key plus modifiers. Keep
            // those down until the physical release, including across bridge updates.
            stopMovement(); setCamera(false); padCamera = false;
            lx = ly = rx = ry = 0; neutralRequired = true;
            utilityRing = enabled && ring; updateCursor();
        }
    }

    public void context(boolean inWorld, boolean interfaceOpen) {
        if (world == inWorld && ui == interfaceOpen) return;
        if (consolePort && world == inWorld) {
            stopMovement(); setCamera(false); padEnd();
        } else releaseHeld();
        neutralRequired = lx != 0 || ly != 0 || rx != 0 || ry != 0;
        lx = ly = rx = ry = 0;
        previousFrame = 0;
        world = inWorld;
        ui = interfaceOpen;
        updateCursor();
        updateBank();
        if (active && consolePort) modifiers();
    }

    /** Both sticks must return to rest after focus loss or a UI transition. */
    public void axes(float leftX, float leftY, float rightX, float rightY) {
        if (neutralRequired) {
            if (leftX == 0 && leftY == 0 && rightX == 0 && rightY == 0) neutralRequired = false;
            return;
        }
        lx = leftX; ly = leftY; rx = rightX; ry = rightY;
        if (!active) return;
        if (!consolePort && !cursorMode() && held(Button.LB) && (rx != 0 || ry != 0)) chatPending = false;
        if (lx != 0 || ly != 0) autorun = false;
        movement();
        if (rx == 0 && ry == 0) {
            if (!padCamera) setCamera(false);
            if (!cursorMode() || ly == 0) previousFrame = 0;
        }
    }

    public void button(Button button, boolean down, long now) {
        int bit = 1 << button.ordinal();
        if (((buttons & bit) != 0) == down) return;
        buttons = down ? buttons | bit : buttons & ~bit;
        if (consolePort && world) { consoleButton(button, down, now); return; }
        // In item windows LT is Shift, not Jump. Keep the modifier held across
        // the full mouse press/release so native socketing and stack split work.
        if (button == Button.LT && cursorMode()) {
            key(XKeycode.KEY_SHIFT_L, down && active && world); return;
        }
        if (button == Button.RT) { updateBank(); return; }
        if (!down) {
            if (button == Button.LT) key(XKeycode.KEY_SPACE, false);
            if (button == Button.RB) {
                // RB targets on release unless its autorun chord was used.
                if (targetPending && active && world && !cursorMode() && now >= uiGuardUntil)
                    pulse(XKeycode.KEY_TAB);
                targetPending = false;
            }
            if (button == Button.LB) {
                // LB toggles chat in gameplay and UI. Camera zoom consumes
                // the tap, so releasing its modifier never opens chat.
                if (chatPending && active && world) {
                    releaseHeld(); pulse(XKeycode.KEY_F12); uiGuardUntil = now + 500;
                }
                chatPending = false;
            }
            if (button == Button.A) mouse(false, false);
            if (button == Button.X) mouse(true, false);
            return;
        }
        if (!active) return;
        if (button == Button.START || (button == Button.B && cursorMode())) {
            boolean wasCursor = cursorMode();
            releaseHeld(); uiGuardUntil = now + 500;
            if (wasCursor) sink.escape(); else pulse(XKeycode.KEY_F11);
            return;
        }
        if (button == Button.SELECT) {
            releaseHeld(); manualCursor = !manualCursor; neutralRequired = true;
            lx = ly = rx = ry = 0; updateCursor(); updateBank();
            if (cursorMode()) sink.pointer(cursorX, cursorY);
            return;
        }
        if (world && button == Button.LEFT) {
            releaseHeld(); sink.inventory(); uiGuardUntil = now + 500; return;
        }
        if (world && cursorMode() && button == Button.LB) {
            chatPending = true; return;
        }
        if (cursorMode()) {
            if (button == Button.A) { sink.pointer(cursorX, cursorY); mouse(false, true); }
            else if (button == Button.X) { sink.pointer(cursorX, cursorY); mouse(true, true); }
            else if (button == Button.Y) sink.keyboard();
            else if (button == Button.UP) sink.scroll(1);
            else if (button == Button.DOWN) sink.scroll(-1);
            return;
        }
        if (now < uiGuardUntil) return;
        switch (button) {
            case A: pulse(XKeycode.KEY_F1); break;
            case B: pulse(XKeycode.KEY_F2); break;
            case X: pulse(XKeycode.KEY_F3); break;
            case Y: pulse(XKeycode.KEY_F4); break;
            case R3:
                targetPending = chatPending = false;
                pulse(XKeycode.KEY_F5);
                break;
            case L3:
                if (held(Button.RB)) { targetPending = chatPending = false; autorun = !autorun; movement(); }
                else pulse(XKeycode.KEY_F6);
                break;
            case LT: key(XKeycode.KEY_SPACE, true); break;
            case RB:
                targetPending = true;
                break;
            case LB:
                chatPending = rx == 0 && ry == 0;
                setCamera(false);
                break;
            case UP: pulse(XKeycode.KEY_F7); break;
            case RIGHT: pulse(XKeycode.KEY_F8); break;
            case DOWN: pulse(XKeycode.KEY_F9); break;
            default: break;
        }
    }

    private void modifiers() {
        key(XKeycode.KEY_SHIFT_L, held(firstModifier()));
        key(XKeycode.KEY_CTRL_L, held(secondModifier()));
    }
    private XKeycode consoleKey(Button button) {
        // The two unused shoulders retain the original F7/F8 action slots.
        if (button == (modifierLayout == 1 ? Button.RB : modifierLayout == 2 ? Button.LT : Button.LB)) return XKeycode.KEY_F7;
        if (button == (modifierLayout == 0 ? Button.RB : Button.RT)) return XKeycode.KEY_F8;
        switch (button) {
            case UP: return XKeycode.KEY_F1;
            case RIGHT: return XKeycode.KEY_F2;
            case DOWN: return XKeycode.KEY_F3;
            case LEFT: return XKeycode.KEY_F4;
            case SELECT: return XKeycode.KEY_F5;
            case START: return XKeycode.KEY_F6;
            case Y: return XKeycode.KEY_F9;
            case B: return XKeycode.KEY_F10;
            case A: return XKeycode.KEY_F11;
            case X: return XKeycode.KEY_F12;
            default: return null;
        }
    }
    private void consoleButton(Button button, boolean down, long now) {
        if (!active) return;
        if (isModifier(button)) { modifiers(); return; }
        if (button == Button.R3) {
            if (down) {
                releaseHeld(); manualCursor = !manualCursor; neutralRequired = true;
                lx = ly = rx = ry = 0; modifiers(); updateCursor();
                if (cursorMode()) sink.pointer(cursorX, cursorY);
            }
            return;
        }
        if (button == Button.L3) {
            if (cursorMode()) { sink.pointer(cursorX, cursorY); mouse(false, down); }
            return;
        }
        // Raw cursor is a deliberate escape hatch for arbitrary third-party UI.
        // Otherwise ConsolePort receives held keys for its secure focus/ring UI.
        if (legacyController && (button == Button.A || button == Button.B || button == Button.X || button == Button.Y)) {
            XKeycode face = consoleKey(button);
            // The native editor closes capture on key-down. Release that same key
            // even if the next state packet already switched back to pointer input.
            if ((down && ui && bindingCapture) || (!down && keys.contains(face))) {
                key(face, down);
                return;
            }
        }
        if (manualCursor || (legacyController && cursorMode())) {
            if (button == Button.A || button == Button.X) {
                sink.pointer(cursorX, cursorY); mouse(button == Button.X, down); return;
            }
            if (button == Button.B) { if (down) sink.escape(); return; }
            if (button == Button.Y) { if (down) sink.keyboard(); return; }
        }
        XKeycode output = consoleKey(button);
        if (output != null) key(output, down);
    }

    public void frame(long now) {
        if (!needsFrames()) { previousFrame = 0; return; }
        float dt = previousFrame == 0 ? 1f / 60 : Math.min(.04f, Math.max(0, (now - previousFrame) / 1000f));
        previousFrame = now;
        if (cursorMode()) {
            setCamera(false);
            if (rx != 0 || ry != 0) {
                cursorX = clamp(cursorX + rx * dt * 750, 0, WrathRTTouchLayout.WIDTH - 1);
                cursorY = clamp(cursorY + ry * dt * 750, 0, WrathRTTouchLayout.HEIGHT - 1);
                sink.pointer(cursorX, cursorY);
            }
            if (consolePort && !legacyController && !manualCursor && (lx != 0 || ly != 0)) {
                if (now >= nextNavigation) {
                    pulse(Math.abs(lx) > Math.abs(ly) ? (lx > 0 ? XKeycode.KEY_F2 : XKeycode.KEY_F4)
                            : (ly > 0 ? XKeycode.KEY_F3 : XKeycode.KEY_F1));
                    nextNavigation = now + 160;
                }
            } else {
                scrollRemainder -= ly * dt * 9;
                int ticks = (int) scrollRemainder;
                if (ticks != 0) { sink.scroll(ticks); scrollRemainder -= ticks; }
            }
        } else if (consolePort && utilityRing) {
            setCamera(false);
        } else if (!consolePort && now >= uiGuardUntil && held(Button.LB)) {
            setCamera(false);
            chatPending = false;
            scrollRemainder -= ry * dt * 8;
            int ticks = (int) scrollRemainder;
            if (ticks != 0) { sink.scroll(ticks); scrollRemainder -= ticks; }
        } else if (now >= uiGuardUntil) {
            setCamera(true);
            sink.cameraMove(rx * dt * 650, ry * dt * 500);
        }
    }

    public void release() {
        releaseHeld(); buttons = 0; lx = ly = rx = ry = 0;
        if (!consolePort && sentBank == 2 && world) sink.bank(false);
        sentBank = 0;
        active = false; manualCursor = false; neutralRequired = true;
        previousFrame = 0; uiGuardUntil = 0; updateCursor();
    }
    /** Touch can place an action in the layer selected by held controller modifiers. */
    public int releaseForTouch(boolean keepModifiers) {
        int retained = buttons & ((1 << firstModifier().ordinal()) | (1 << secondModifier().ordinal()));
        if (!keepModifiers || !active || !consolePort || !world || !ui || utilityRing || retained == 0) {
            release(); return 0;
        }
        releaseHeld(true);
        buttons = retained; lx = ly = rx = ry = 0;
        manualCursor = false; neutralRequired = true;
        previousFrame = 0; uiGuardUntil = 0; updateCursor();
        return retained;
    }
    private void releaseHeld() {
        releaseHeld(false);
    }
    private void releaseHeld(boolean keepModifiers) {
        padGeneration++;
        padCamera = padLeftMouse = padRightMouse = false;
        // Release actions before their modifiers (radial actions execute on up).
        for (XKeycode key : EnumSet.copyOf(keys))
            if (key != XKeycode.KEY_SHIFT_L && key != XKeycode.KEY_CTRL_L) key(key, false);
        setCamera(false); mouse(false, false); mouse(true, false);
        if (!keepModifiers) {
            key(XKeycode.KEY_SHIFT_L, false); key(XKeycode.KEY_CTRL_L, false);
        }
        autorun = false; targetPending = chatPending = false; scrollRemainder = 0;
        nextNavigation = 0;
    }
    private void movement() {
        if (!world || cursorMode() || neutralRequired) return;
        if (consolePort) {
            axis(XKeycode.KEY_UP, -ly); axis(XKeycode.KEY_DOWN, ly);
            axis(XKeycode.KEY_LEFT, -lx); axis(XKeycode.KEY_RIGHT, lx);
            return;
        }
        axis(XKeycode.KEY_W, autorun ? 1 : -ly);
        axis(XKeycode.KEY_S, ly);
        axis(XKeycode.KEY_Q, -lx);
        axis(XKeycode.KEY_E, lx);
    }
    private void stopMovement() {
        for (XKeycode code : new XKeycode[]{XKeycode.KEY_UP, XKeycode.KEY_DOWN,
                XKeycode.KEY_LEFT, XKeycode.KEY_RIGHT, XKeycode.KEY_W,
                XKeycode.KEY_S, XKeycode.KEY_Q, XKeycode.KEY_E}) key(code, false);
    }
    private void axis(XKeycode key, float value) {
        key(key, value >= (keys.contains(key) ? .12f : .20f));
    }
    private void key(XKeycode key, boolean down) {
        if (down ? keys.add(key) : keys.remove(key)) sink.key(key, down);
    }
    private void pulse(XKeycode key) { sink.key(key, true); sink.key(key, false); }
    private void setCamera(boolean value) { if (camera != value) { camera = value; sink.camera(value); } }
    private void mouse(boolean right, boolean down) {
        if (right) faceRightMouse = down; else faceLeftMouse = down;
        emitMouse(right, right ? faceRightMouse || padRightMouse : faceLeftMouse || padLeftMouse);
    }
    private void emitMouse(boolean right, boolean down) {
        if ((right ? rightMouse : leftMouse) == down) return;
        if (right) rightMouse = down; else leftMouse = down;
        sink.mouse(right, down);
    }
    /** Touchpad deltas share the stick cursor, but never need an idle frame loop. */
    public void padMove(float dx, float dy, long now) {
        if (!active || !Float.isFinite(dx) || !Float.isFinite(dy) ||
                Math.abs(dx) > WrathRTTouchLayout.WIDTH / 4 || Math.abs(dy) > WrathRTTouchLayout.HEIGHT / 4) return;
        dx = clamp(dx, -128, 128); dy = clamp(dy, -128, 128);
        if (dx == 0 && dy == 0) return;
        if (cursorMode()) {
            cursorX = clamp(cursorX + dx, 0, WrathRTTouchLayout.WIDTH - 1);
            cursorY = clamp(cursorY + dy, 0, WrathRTTouchLayout.HEIGHT - 1);
            sink.pointer(cursorX, cursorY);
        } else if (!utilityRing && now >= uiGuardUntil) {
            padCamera = true;
            // A gesture while L1 is held must not open chat on L1 release.
            if (held(Button.LB)) chatPending = false;
            setCamera(true); sink.cameraMove(dx, dy);
        }
    }
    public void padEnd() {
        padCamera = false;
        if (cursorMode() || (rx == 0 && ry == 0) || (!consolePort && held(Button.LB))) setCamera(false);
    }
    public void padButton(boolean right, boolean down) {
        down = down && active && cursorMode();
        if (down && !(right ? rightMouse : leftMouse)) sink.pointer(cursorX, cursorY);
        if (right) padRightMouse = down; else padLeftMouse = down;
        emitMouse(right, right ? faceRightMouse || padRightMouse : faceLeftMouse || padLeftMouse);
    }
    public void padTap() {
        if (!active || !cursorMode() || leftMouse) return;
        sink.pointer(cursorX, cursorY);
        padButton(false, true); padButton(false, false);
    }
    private boolean held(Button button) { return (buttons & (1 << button.ordinal())) != 0; }
    private void updateBank() {
        if (consolePort || !active || !world) { sentBank = 0; return; }
        int bank = !cursorMode() && held(Button.RT) ? 2 : 1;
        if (bank != sentBank) { sentBank = bank; sink.bank(bank == 2); }
    }
    private void updateCursor() {
        if (!consolePort) key(XKeycode.KEY_SHIFT_L, active && world && cursorMode() && held(Button.LT));
        boolean next = wantsCursor();
        if (cursorVisible != next) { cursorVisible = next; sink.cursor(next); }
    }
    private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
}
