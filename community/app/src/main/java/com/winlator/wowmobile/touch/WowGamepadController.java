package com.winlator.wowmobile.touch;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Build;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import androidx.preference.PreferenceManager;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.Locale;
import com.winlator.xserver.XKeycode;

/** Standard Android HID input, shared by Bluetooth and USB controllers. No polling when idle. */
public final class WowGamepadController implements InputManager.InputDeviceListener {
    public static final String PREF_ENABLED = "wow_controller_enabled";
    public static final String PREF_LABELS = "wow_controller_labels";
    public static final String PREF_MODIFIERS = "wow_consoleport_modifiers";
    public static int modifierLayout(Context context) {
        int value=PreferenceManager.getDefaultSharedPreferences(context).getInt(PREF_MODIFIERS, 0);
        return value >= 0 && value <= 2 ? value : 0;
    }
    private final View view;
    private final InputManager manager;
    private final Runnable takeTouchOwnership;
    private final WowGamepadRouter router;
    private final WowControllerTouchpad touchpad;
    private final Runnable endPadMotion = this::endTouchpadMotion;
    private final boolean enabled;
    private final WrathRTInputRouter.Sink sink;
    private final String labelStyle;
    private Consumer<Boolean> cursorListener;
    private BooleanSupplier sessionFocus;
    public void setSessionFocus(BooleanSupplier focus) { sessionFocus=focus; }
    public void sessionFocusChanged() { if(!focused())release(); }
    private boolean focused() { return sessionFocus==null ? view.hasWindowFocus() : sessionFocus.getAsBoolean(); }
    private int deviceId = -1, keyMask, axisMask;
    private boolean active, registered, frameQueued;
    private boolean world, shortcutMenu, consolePortCamera, cameraKeyHeld;
    private WrathRTGameState gameState = WrathRTGameState.UNKNOWN;
    private int profile, sentProfile = -1, sentMode = -1;
    private final Runnable frame = new Runnable() {
        @Override public void run() {
            frameQueued = false;
            if (!focused() || !view.isShown()) { release(); return; }
            router.frame(SystemClock.uptimeMillis());
            scheduleFrame();
        }
    };

    public WowGamepadController(Context context, View view, WrathRTInputRouter.Sink sink, Runnable takeover, Runnable keyboard) {
        this.view = view;
        this.sink = sink;
        manager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
        enabled = PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_ENABLED, true);
        labelStyle = PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_LABELS, "auto");
        takeTouchOwnership = takeover;
        router = new WowGamepadRouter(new WowGamepadRouter.Sink() {
            public void key(XKeycode key, boolean down) { sink.key(key, down); }
            public void camera(boolean down) {
                // ConsolePort's dedicated mouselook binding cannot turn a short
                // stick movement into a world right-click. Preserve the route
                // until key-up, including UI/profile transitions.
                if (down) cameraKeyHeld = consolePortCamera;
                sink.cameraDrag(down, cameraKeyHeld);
                if (!down) cameraKeyHeld = false;
            }
            public void cameraMove(float x, float y) { sink.relativePointer(x, y); }
            public void pointer(float x, float y) { sink.pointer(x, y); }
            public void mouse(boolean right, boolean down) {
                sink.button(right ? WrathRTInputRouter.MouseButton.RIGHT : WrathRTInputRouter.MouseButton.LEFT, down);
            }
            public void scroll(int ticks) {
                if (shortcutMenu) {
                    for (int i = 0; i < Math.min(20, Math.abs(ticks)); i++)
                        chord(XKeycode.KEY_CTRL_L, ticks > 0 ? XKeycode.KEY_F11 : XKeycode.KEY_F12);
                } else sink.scroll(ticks);
            }
            public void cursor(boolean visible) {
                if (cursorListener != null) cursorListener.accept(visible);
                publishHints();
            }
            public void escape() { sink.menuRequested(); }
            public void keyboard() { keyboard.run(); }
            public void bank(boolean second) {
                chord(second ? XKeycode.KEY_CTRL_L : XKeycode.KEY_ALT_L, XKeycode.KEY_F10);
            }
            public void inventory() { hint(XKeycode.KEY_F8); }
        }, modifierLayout(context));
        touchpad = new WowControllerTouchpad(router);
    }
    public void setCursorListener(Consumer<Boolean> listener) { cursorListener = listener; }
    public boolean wantsCursor() { return router.wantsCursor(); }
    public void context(WrathRTGameState state) {
        gameState = state == null ? WrathRTGameState.UNKNOWN : state;
        boolean inWorld = state != null && state.world() && state.fresh(SystemClock.uptimeMillis());
        if (!inWorld) { sentProfile = sentMode = -1; }
        world = inWorld;
        shortcutMenu = world && state.has(WrathRTGameState.MENU);
        router.consolePort(world && state.has(WrathRTGameState.CONSOLE_PORT),
                world && state.has(WrathRTGameState.CONTROLLER_RING),
                world && state.has(WrathRTGameState.LEGACY_CONTROLLER),
                world && state.has(WrathRTTouchContract.BINDING_CAPTURE));
        consolePortCamera = world && state.has(WrathRTGameState.CONSOLE_PORT);
        router.context(world, !world || state.interfaceOpen() || state.has(WrathRTGameState.MENU));
        publishHints();
        scheduleFrame();
    }
    public void attach() {
        if (enabled && !registered && manager != null) {
            manager.registerInputDeviceListener(this, new Handler(Looper.getMainLooper()));
            registered = true;
            refreshDevice();
        }
    }
    public void detach() {
        release();
        if (registered) { manager.unregisterInputDeviceListener(this); registered = false; }
    }
    public void release() {
        releaseTouchpad();
        router.release(); active = false; keyMask = axisMask = 0;
        view.removeCallbacks(frame); frameQueued = false;
        publishHints();
    }
    public void releaseForTouch() {
        releaseTouchpad();
        // Keep only physical layer selectors while placing actions in a game
        // window. Text entry, menus, stale state and focus loss still release all.
        boolean keep = focused() && gameState.fresh(SystemClock.uptimeMillis()) &&
                gameState.has(WrathRTGameState.UI) && !gameState.layoutEditing &&
                !gameState.has(WrathRTGameState.CHAT | WrathRTGameState.TEXT_FOCUS |
                        WrathRTGameState.MENU | WrathRTGameState.MAP);
        int retained = router.releaseForTouch(keep);
        keyMask &= retained; axisMask &= retained; active = retained != 0;
        view.removeCallbacks(frame); frameQueued = false;
        publishHints();
    }
    private void activate() {
        if (active) return;
        takeTouchOwnership.run(); active = true; router.activate();
    }
    private boolean accept(InputDevice device, boolean intentionalInput) {
        if (!enabled || !focused() || !view.isShown() || !isController(device)) return false;
        if (deviceId == device.getId()) return true;
        // Discovery is only a hint, not an exclusive binding. Handheld firmware
        // can keep an idle controller node while delivering input from another
        // node after a mode change. A real press/deflection takes ownership;
        // an old device's key-up or neutral axis event must never take it back.
        if (!intentionalInput) return false;
        release();
        deviceId = device.getId();
        profile = profile(device);
        router.axes(0, 0, 0, 0);
        publishHints();
        return true;
    }
    public static boolean isController(InputDevice device) {
        // Match keyboard/XInput routing: system fingerprint/uinput nodes can
        // advertise GAMEPAD too, but must not select or activate a gamepad.
        return com.winlator.inputcontrols.ExternalController.isGameController(device);
    }
    public boolean key(KeyEvent event) {
        if (!com.winlator.inputcontrols.ExternalController.isGameControllerKey(event)) return false;
        WowGamepadRouter.Button button = map(event.getKeyCode());
        if (button == null) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN && event.getAction() != KeyEvent.ACTION_UP) return false;
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN && !event.isCanceled();
        if (!accept(event.getDevice(), down && event.getRepeatCount() == 0)) return false;
        if (event.getRepeatCount() > 0) return true;
        if (down) activate();
        int before = keyMask | axisMask, bit = 1 << button.ordinal();
        keyMask = down ? keyMask | bit : keyMask & ~bit;
        buttons(before, event.getEventTime());
        return true;
    }
    public boolean motion(MotionEvent event) {
        if (pointer(event, false)) return true;
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.getActionMasked() != MotionEvent.ACTION_MOVE ||
                !isController(event.getDevice())) return false;
        InputDevice device = event.getDevice();
        float lx = centered(event, device, MotionEvent.AXIS_X);
        float ly = centered(event, device, MotionEvent.AXIS_Y);
        boolean primary = centeredRange(device, MotionEvent.AXIS_Z, event.getSource()) &&
                centeredRange(device, MotionEvent.AXIS_RZ, event.getSource());
        float rx = centered(event, device, primary ? MotionEvent.AXIS_Z : MotionEvent.AXIS_RX);
        float ry = centered(event, device, primary ? MotionEvent.AXIS_RZ : MotionEvent.AXIS_RY);
        int next = 0;
        float hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X), hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (hatX < -.5f) next |= bit(WowGamepadRouter.Button.LEFT);
        if (hatX > .5f) next |= bit(WowGamepadRouter.Button.RIGHT);
        if (hatY < -.5f) next |= bit(WowGamepadRouter.Button.UP);
        if (hatY > .5f) next |= bit(WowGamepadRouter.Button.DOWN);
        // Native Odin uses BRAKE/GAS; Xbox mode uses LTRIGGER/RTRIGGER.
        // Some firmware advertises both pairs while updating only one pair.
        float leftTrigger = Math.max(trigger(event, MotionEvent.AXIS_LTRIGGER), trigger(event, MotionEvent.AXIS_BRAKE));
        float rightTrigger = Math.max(trigger(event, MotionEvent.AXIS_RTRIGGER), trigger(event, MotionEvent.AXIS_GAS));
        // Some Android HID/D-input layouts put unsigned triggers on Z/RZ and
        // the right stick on RX/RY. Never interpret centered stick axes as triggers.
        if (!primary && centeredRange(device, MotionEvent.AXIS_RX, event.getSource()) &&
                centeredRange(device, MotionEvent.AXIS_RY, event.getSource())) {
            leftTrigger = Math.max(leftTrigger, unsignedTrigger(event, MotionEvent.AXIS_Z));
            rightTrigger = Math.max(rightTrigger, unsignedTrigger(event, MotionEvent.AXIS_RZ));
        }
        if (!accept(device, lx != 0 || ly != 0 || rx != 0 || ry != 0 || next != 0 || leftTrigger > .55f || rightTrigger > .55f)) return false;
        if (leftTrigger > ((axisMask & bit(WowGamepadRouter.Button.LT)) != 0 ? .35f : .55f)) next |= bit(WowGamepadRouter.Button.LT);
        if (rightTrigger > ((axisMask & bit(WowGamepadRouter.Button.RT)) != 0 ? .35f : .55f)) next |= bit(WowGamepadRouter.Button.RT);
        if (((lx != 0 || ly != 0 || rx != 0 || ry != 0) && router.canTakeMotion()) || next != 0) activate();
        int before = keyMask | axisMask;
        axisMask = next;
        buttons(before, event.getEventTime());
        router.axes(lx, ly, rx, ry);
        scheduleFrame();
        return true;
    }
    public void releaseTouchpad() {
        view.removeCallbacks(endPadMotion);
        if (touchpad != null) touchpad.cancel();
    }
    private void endTouchpadMotion() { touchpad.endMotion(); }
    /** Only a connected controller's touchpad; never the screen or an ordinary mouse. */
    public boolean pointer(MotionEvent event, boolean captured) {
        boolean raw = event.isFromSource(InputDevice.SOURCE_TOUCHPAD);
        boolean relative = event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE);
        if (!raw && !relative && !event.isFromSource(InputDevice.SOURCE_MOUSE)) return false;
        InputDevice input = event.getDevice(), selected = InputDevice.getDevice(deviceId);
        if (!enabled || !focused() || !view.isShown() || input == null || selected == null) return false;
        boolean samePad = input.getId() == deviceId || (input.getVendorId() != 0 && input.getProductId() != 0 &&
                input.getVendorId() == selected.getVendorId() && input.getProductId() == selected.getProductId());
        if (!samePad || !input.supportsSource(InputDevice.SOURCE_TOUCHPAD)) return false;
        int action = event.getActionMasked();
        long now = event.getEventTime();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_HOVER_EXIT) {
            releaseTouchpad(); return true;
        }
        if (!active && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_BUTTON_RELEASE)) return true;
        activate();
        if (!view.hasPointerCapture()) view.requestPointerCapture();
        view.removeCallbacks(endPadMotion);
        if (raw && event.getPointerCount() != 1) { releaseTouchpad(); return true; }
        int count = event.getPointerCount();
        if (count == 0) { releaseTouchpad(); return true; }
        InputDevice.MotionRange range = input.getMotionRange(MotionEvent.AXIS_X, event.getSource());
        float scale = raw && range != null && range.getRange() > 0 ?
                WrathRTTouchLayout.WIDTH / (range.getRange() + 1) :
                WrathRTTouchLayout.WIDTH / Math.max(1, view.getWidth());
        float x = event.getX() * scale, y = event.getY() * scale;
        int id = event.getPointerId(0);
        if (raw) {
            if (action == MotionEvent.ACTION_DOWN) touchpad.down(id, x, y, now);
            else if (action == MotionEvent.ACTION_MOVE) touchpad.move(id, x, y, now);
            // A physical pad click and a finger tap must never produce two clicks.
            touchpad.buttons((event.getButtonState() & MotionEvent.BUTTON_PRIMARY) != 0,
                    (event.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0);
            if (action == MotionEvent.ACTION_UP) touchpad.up(id, x, y, now);
        } else {
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_HOVER_MOVE) {
                if (relative || captured) touchpad.relative(x, y, now);
                else touchpad.move(id, x, y, now);
            }
            touchpad.buttons((event.getButtonState() & MotionEvent.BUTTON_PRIMARY) != 0,
                    (event.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0);
            // Mouse-style firmware has no finger-up event. One bounded timeout
            // releases the camera; there is no recurring polling when idle.
            view.postDelayed(endPadMotion, 120);
        }
        return true;
    }
    private void buttons(int before, long now) {
        // Snapshot this event: Escape/keyboard can synchronously release all state.
        int after = keyMask | axisMask;
        // Release actions under their original modifiers before changing a
        // trigger; press new actions only after the new modifiers are applied.
        for (WowGamepadRouter.Button button : WowGamepadRouter.Button.values()) {
            if (router.isModifier(button)) continue;
            int bit = bit(button);
            if ((before & bit) != 0 && (after & bit) == 0) router.button(button, false, now);
            if (!active) return;
        }
        for (WowGamepadRouter.Button button : WowGamepadRouter.Button.values()) {
            if (!router.isModifier(button)) continue;
            int bit = bit(button);
            if (((before ^ after) & bit) != 0) router.button(button, (after & bit) != 0, now);
        }
        for (WowGamepadRouter.Button button : WowGamepadRouter.Button.values()) {
            if (router.isModifier(button)) continue;
            int bit = bit(button);
            if ((before & bit) == 0 && (after & bit) != 0) router.button(button, true, now);
            if (!active) break;
        }
    }
    private void scheduleFrame() {
        if (!frameQueued && router.needsFrames()) { frameQueued = true; view.postOnAnimation(frame); }
        else if (frameQueued && !router.needsFrames()) { view.removeCallbacks(frame); frameQueued = false; }
    }
    private static int bit(WowGamepadRouter.Button button) { return 1 << button.ordinal(); }
    private static float unsignedTrigger(MotionEvent event, int axis) {
        InputDevice.MotionRange range = event.getDevice().getMotionRange(axis, event.getSource());
        return range != null && range.getMin() >= 0 ? trigger(event, axis) : 0;
    }
    private static float trigger(MotionEvent event, int axis) {
        InputDevice.MotionRange range = event.getDevice().getMotionRange(axis, event.getSource());
        if (range == null || range.getRange() <= 0) return 0;
        float value = event.getAxisValue(axis);
        return Float.isFinite(value) ? Math.max(0, Math.min(1, (value - range.getMin()) / range.getRange())) : 0;
    }
    private static float centered(MotionEvent event, InputDevice device, int axis) {
        InputDevice.MotionRange range = device.getMotionRange(axis, event.getSource());
        if (range == null) return 0;
        float value = event.getAxisValue(axis);
        if (!Float.isFinite(value)) return 0;
        float dead = Math.max(.15f, Math.min(.8f, range.getFlat()));
        return Math.abs(value) <= dead ? 0 : Math.signum(value) * Math.min(1, (Math.abs(value) - dead) / (1 - dead));
    }
    private static boolean centeredRange(InputDevice device, int axis, int source) {
        InputDevice.MotionRange range = device.getMotionRange(axis, source);
        return range != null && range.getMin() < 0 && range.getMax() > 0;
    }
    private void chord(XKeycode modifier, XKeycode key) {
        sink.key(modifier, true); sink.key(key, true); sink.key(key, false); sink.key(modifier, false);
    }
    private void hint(XKeycode key) {
        // A dedicated chord avoids Windows ALT shortcuts (close/next window).
        // Right modifiers do not release the left modifiers held by LT/RT.
        sink.key(XKeycode.KEY_CTRL_R, true);
        sink.key(XKeycode.KEY_SHIFT_R, true);
        sink.key(XKeycode.KEY_ALT_R, true);
        sink.key(key, true); sink.key(key, false);
        sink.key(XKeycode.KEY_ALT_R, false);
        sink.key(XKeycode.KEY_SHIFT_R, false);
        sink.key(XKeycode.KEY_CTRL_R, false);
    }
    private void publishHints() {
        if (!world || router == null) return;
        if (profile != sentProfile) {
            sentProfile = profile;
            // ALT-F4 is a Windows close request before a WoW binding can handle
            // it. Generic/Odin/Kishi detection must never send that shortcut.
            hint(WowControllerStyle.statusKey(profile));
        }
        int mode = router.cursorMode() ? 1 : 0;
        if (profile != 0 && mode != sentMode) {
            sentMode = mode; hint(mode == 1 ? XKeycode.KEY_F6 : XKeycode.KEY_F7);
        }
    }
    /** One snapshot before launching WoW; hotplug events never enable an addon. */
    public static int startupProfile(Context context) {
        android.content.SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        if (!preferences.getBoolean(PREF_ENABLED, true)) return 0;
        String labels = preferences.getString(PREF_LABELS, "auto");
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (isController(device)) return profile(context, device, labels);
        }
        return 0;
    }
    private int profile(InputDevice device) { return profile(view.getContext(), device, labelStyle); }
    private static int profile(Context context, InputDevice device, String labels) {
        String host = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL + " " + Build.DEVICE).toLowerCase(Locale.ROOT);
        boolean odinHost = host.contains("ayn") || host.contains("odin");
        int flipped = -1;
        if (odinHost || device.getName().toLowerCase(Locale.ROOT).contains("odin")) {
            // Read only; never change the firmware's controller mode or ask for
            // elevated permissions. The label picker covers inaccessible/custom firmware.
            try { flipped = Settings.System.getInt(context.getContentResolver(), "flip_button_layout", -1); }
            catch (RuntimeException ignored) { }
        }
        return WowControllerStyle.choose(labels, device.getVendorId(), device.getProductId(), device.getName(), odinHost, flipped);
    }
    private void refreshDevice() {
        if (isController(InputDevice.getDevice(deviceId))) return;
        deviceId = -1; profile = 0;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (isController(device)) { deviceId = id; profile = profile(device); break; }
        }
        publishHints();
    }
    @Override public void onInputDeviceAdded(int id) { refreshDevice(); }
    @Override public void onInputDeviceChanged(int id) {
        if (id == deviceId) { release(); deviceId = -1; }
        refreshDevice();
    }
    @Override public void onInputDeviceRemoved(int id) {
        if (id == deviceId) { release(); deviceId = -1; }
        refreshDevice();
    }
    private static WowGamepadRouter.Button map(int key) {
        switch (key) {
            case KeyEvent.KEYCODE_BUTTON_A: return WowGamepadRouter.Button.A;
            case KeyEvent.KEYCODE_BUTTON_B: return WowGamepadRouter.Button.B;
            case KeyEvent.KEYCODE_BUTTON_X: return WowGamepadRouter.Button.X;
            case KeyEvent.KEYCODE_BUTTON_Y: return WowGamepadRouter.Button.Y;
            case KeyEvent.KEYCODE_BUTTON_L1: return WowGamepadRouter.Button.LB;
            case KeyEvent.KEYCODE_BUTTON_R1: return WowGamepadRouter.Button.RB;
            case KeyEvent.KEYCODE_BUTTON_L2: return WowGamepadRouter.Button.LT;
            case KeyEvent.KEYCODE_BUTTON_R2: return WowGamepadRouter.Button.RT;
            case KeyEvent.KEYCODE_DPAD_UP: return WowGamepadRouter.Button.UP;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return WowGamepadRouter.Button.RIGHT;
            case KeyEvent.KEYCODE_DPAD_DOWN: return WowGamepadRouter.Button.DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return WowGamepadRouter.Button.LEFT;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_BUTTON_START: return WowGamepadRouter.Button.START;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return WowGamepadRouter.Button.SELECT;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return WowGamepadRouter.Button.L3;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return WowGamepadRouter.Button.R3;
            default: return null;
        }
    }
}
