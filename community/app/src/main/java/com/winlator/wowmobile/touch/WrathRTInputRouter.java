package com.winlator.wowmobile.touch;

import static com.winlator.wowmobile.touch.WrathRTTouchContract.*;

import com.winlator.xserver.XKeycode;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Single-threaded pointer ownership. Coordinates are V7 reference units, never screen pixels. */
public final class WrathRTInputRouter {
    public enum Mode { INTERFACE, PLAY }
    public enum MouseButton { LEFT, RIGHT }
    private enum Owner { IGNORE, STICK, CAMERA, VIRTUAL_CAMERA, INTERFACE, TRACKER, POPUP, ACTION, JUMP, TARGET,
        KEYBOARD, SYSTEM_MENU, MENU, CHAT, BANK, DISMISS, MAP_TOUCH, MAP_BUTTON, PINCH, AUTORUN, WALK, SHEATH,
        WAIT_STICK, WAIT_CAMERA, SUSPENDED_STICK }
    public interface Sink {
        void key(XKeycode key, boolean down);
        void pointer(float x, float y);
        void relativePointer(float dx, float dy);
        void button(MouseButton button, boolean down);
        default void cameraDrag(boolean down) { button(MouseButton.RIGHT, down); }
        default void cameraDrag(boolean down, boolean throughUi) { cameraDrag(down); }
        default boolean hasCameraMotion(float dx, float dy) { return dx != 0 || dy != 0; }
        default long pointerWarpSerial() { return 0; }
        void scroll(int ticks);
        void modeChanged(Mode mode);
        void keyboardRequested();
        void menuRequested();
        /** Tutorial feedback only, after the normal native control was released. */
        default void tutorialAction(int action) {}
    }
    private static final XKeycode[] ACTION_KEYS = {
        XKeycode.KEY_F1, XKeycode.KEY_F2, XKeycode.KEY_F3, XKeycode.KEY_F4,
        XKeycode.KEY_F5, XKeycode.KEY_F6, XKeycode.KEY_F7, XKeycode.KEY_F8, XKeycode.KEY_F9
    };
    private final Sink sink;
    private final Map<Integer, Finger> fingers = new HashMap<>();
    private final EnumMap<XKeycode, Integer> keyOwners = new EnumMap<>(XKeycode.class);
    private final EnumSet<MouseButton> heldButtons = EnumSet.noneOf(MouseButton.class);
    private Mode mode = Mode.INTERFACE;
    private WrathRTGameState state = WrathRTGameState.UNKNOWN;
    private boolean playModeAvailable, keyboardAvailable = true;
    private boolean virtualCameraEnabled;
    private float slop = 12f, sensitivity = 1f;
    private WrathRTControlGeometry controls = new WrathRTControlGeometry(WrathRTTouchLayout.WIDTH, WrathRTTouchLayout.HEIGHT);
    private WrathRTControlGeometry lastWorldStick;
    private long lastWorldStickAt;
    private int mouseOwner = -1;
    private boolean cameraHeld, cameraThroughUi;
    private boolean cursorOnNativeAction;
    private float stickX = WrathRTTouchLayout.STICK_X, stickY = WrathRTTouchLayout.STICK_Y;
    private long pendingUiUntil;
    private int pendingUiFlags;
    private boolean pendingUiAllowsCameraDrag;
    private int solePointerInSnapshot = -1;
    private int pinchFirst = -1, pinchSecond = -1;
    private float pinchDistance, pinchRemainder;
    private final Finger autorun = new Finger(-2, 0, 0, 0);
    private boolean autoRunning;
    private static final long DOUBLE_TAP_MS = 300;
    private static final long STICK_RECOVERY_MS = 2 * WrathRTGameState.MAX_HEARTBEAT_AGE_MS;
    private long lastTapAt = -10000;
    private float lastTapX, lastTapY;
    private Owner lastTapOwner;
    private boolean lastTapOnNativeBar;

    private static final class Finger {
        final int id;
        final float startX, startY;
        final long startTime;
        final EnumSet<XKeycode> keys = EnumSet.noneOf(XKeycode.class);
        Owner owner = Owner.IGNORE;
        float x, y, scrollRemainder;
        int action = -1;
        boolean dragging, doubleTap, followsNativeBarTap, recoveryFourWay, virtualCameraArmed;
        boolean nativeBarFallback;
        long warpSerial, recoveryUntil;
        Finger(int id, float x, float y, long time) {
            this.id = id; this.x = startX = x; this.y = startY = y;
            startTime = time;
        }
    }
    public WrathRTInputRouter(Sink sink) {
        if (sink == null) throw new IllegalArgumentException("Input sink is required.");
        this.sink = sink;
    }
    public Mode getMode() { return mode; }
    public WrathRTGameState getGameState() { return state; }
    public float getStickX() { return stickX; }
    public float getStickY() { return stickY; }
    public boolean isAutoRunning() { return autoRunning; }
    public WrathRTControlGeometry geometry() {return controls;}
    public boolean isCameraDragging() {
        Finger finger = fingers.get(mouseOwner);
        return finger != null && isCameraOwner(finger.owner) && finger.dragging;
    }
    private static boolean isCameraOwner(Owner owner) {
        return owner == Owner.CAMERA || owner == Owner.VIRTUAL_CAMERA;
    }
    public void setVirtualCameraEnabled(boolean enabled) {
        virtualCameraEnabled = enabled;
        if (!enabled && !state.nativeMovementMode && isVirtualCameraHeld()) cancelPointer(mouseOwner);
    }
    boolean isVirtualCameraHeld() { return ownsVirtualCamera(mouseOwner); }
    boolean ownsVirtualCamera(int id) {
        Finger finger = fingers.get(id);
        return finger != null && finger.owner == Owner.VIRTUAL_CAMERA;
    }
    boolean ownsNativeStick(int id) {
        Finger finger = fingers.get(id);
        return state.nativeMovementMode && finger != null && finger.owner == Owner.STICK;
    }
    boolean isNativeStickVisible(long now) { return playModeAvailable && state.nativeStickControls(now); }
    boolean isNativeCameraVisible(long now) { return playModeAvailable && state.nativeCameraControls(now); }
    boolean isVirtualCameraVisible(long now) {
        if (!virtualCameraEnabled || mode != Mode.PLAY || !state.fresh(now) || !state.world() || now < pendingUiUntil ||
                state.interfaceOpen() || state.layoutEditing ||
                state.has(WrathRTGameState.MENU | WrathRTGameState.MAP | WrathRTGameState.CONSOLE_PORT)) return false;
        float margin = 1f / RECT_DENOMINATOR;
        if ((state.tutorialActive && (state.tutorialRect == null || virtualCameraOverlaps(state.tutorialRect, .004f))) ||
                (state.lootWindow && (state.lootRect == null || virtualCameraOverlaps(state.lootRect, margin))) ||
                virtualCameraOverlaps(state.craftingRect, margin) ||
                (state.nativeActionBar != null && state.nativeActionBar.overlapsVirtualCamera(controls, now))) return false;
        if (state.has(WrathRTGameState.TRACKER) && WrathRTTouchLayout.virtualCameraOverlaps(controls,
                WrathRTTouchLayout.TRACKER_LEFT, WrathRTTouchLayout.TRACKER_TOP,
                WrathRTTouchLayout.TRACKER_RIGHT, WrathRTTouchLayout.TRACKER_BOTTOM)) return false;
        return !controls.virtualCameraOverlapsCoreControls() &&
                !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.MENU_X, WrathRTTouchLayout.MENU_Y, WrathRTTouchLayout.MENU_RADIUS) &&
                !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.CHAT_X, WrathRTTouchLayout.CHAT_Y, WrathRTTouchLayout.CHAT_RADIUS) &&
                !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.AUTORUN_X, WrathRTTouchLayout.AUTORUN_Y, WrathRTTouchLayout.AUTORUN_HIT_RADIUS) &&
                !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.JUMP_X, WrathRTTouchLayout.JUMP_Y, WrathRTTouchLayout.UTILITY_RADIUS) &&
                !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.TARGET_X, WrathRTTouchLayout.TARGET_Y, WrathRTTouchLayout.UTILITY_RADIUS) &&
                (!state.walkControl || !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.WALK_X, WrathRTTouchLayout.WALK_Y, WrathRTTouchLayout.WALK_RADIUS)) &&
                (!state.mapControl || !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.MAP_X, WrathRTTouchLayout.MAP_Y, WrathRTTouchLayout.MAP_RADIUS)) &&
                (!state.sheathControl || !controls.virtualCameraOverlapsCircle(WrathRTTouchLayout.SHEATH_X, WrathRTTouchLayout.SHEATH_Y, WrathRTTouchLayout.SHEATH_RADIUS));
    }
    private boolean virtualCameraOverlaps(float[] rect, float margin) {
        return rect != null && rect.length >= 4 && WrathRTTouchLayout.virtualCameraOverlaps(controls,
                (rect[0] - margin) * WrathRTTouchLayout.WIDTH, (rect[1] - margin) * WrathRTTouchLayout.HEIGHT,
                (rect[0] + rect[2] + margin) * WrathRTTouchLayout.WIDTH,
                (rect[1] + rect[3] + margin) * WrathRTTouchLayout.HEIGHT);
    }
    private void releaseInvalidVirtualCamera(long now) {
        if (isVirtualCameraHeld() && !(state.nativeMovementMode ? isNativeCameraVisible(now) : isVirtualCameraVisible(now)))
            cancelPointer(mouseOwner);
    }
    public void setTouchSlop(float value) { if (Float.isFinite(value) && value > 0) slop = value; }
    public void setControlGeometry(WrathRTControlGeometry value) {
        setControlGeometry(value, false, false);
    }
    private void setControlGeometry(WrathRTControlGeometry value, boolean keepJump, boolean keepTarget) {
        if (state.nativeMovementMode) {
            controls = value;
            return;
        }
        // In the layout editor the game owns a regular mouse drag. Its updated
        // coordinates must not release that drag as they arrive over the bridge.
        // Stale state, leaving the editor and view cancellation still release it.
        if (!state.layoutEditing && (controls.x != value.x || controls.y != value.y ||
                controls.stickScaleX()!=value.stickScaleX() || controls.stickScaleY()!=value.stickScaleY() ||
                controls.stickCenterX()!=value.stickCenterX() || controls.stickCenterY()!=value.stickCenterY())) {
            if (keepJump || keepTarget || (hasOwner(Owner.WALK) && sameMovementButton(Owner.WALK,value)) ||
                    (hasOwner(Owner.AUTORUN) && sameMovementButton(Owner.AUTORUN,value)))
                releaseExcept(false, keepJump, keepTarget, value, false);
            else releaseForInterface();
        }
        else if (!state.layoutEditing && controls.positions != value.positions) {
            // A published button position can invalidate a pending control tap.
            // An established world camera drag only uses relative movement.
            Finger suspended = fingerOwnedBy(Owner.SUSPENDED_STICK);
            releaseExcept(true, keepJump, keepTarget, value, mode == Mode.PLAY);
            if (suspended != null) fingers.put(suspended.id, suspended);
        }
        if (isVirtualCameraHeld() && (controls.uiScale != value.uiScale || !controls.sameActionCount(value)))
            cancelPointer(mouseOwner);
        controls = value;
    }
    public void setCameraSensitivity(float value) {
        if (Float.isFinite(value)) sensitivity = Math.max(0.1f, Math.min(4f, value));
    }
    public void setKeyboardAvailable(boolean available) { keyboardAvailable = available; }
    public void clearUnavailableStickGuard() {
        lastWorldStick = null;
        releaseOwner(Owner.SUSPENDED_STICK);
    }
    public void setPlayModeAvailable(boolean available) {
        if(playModeAvailable && !available) releaseForInterface();
        playModeAvailable = available;
        updateMode();
    }
    /** Compatibility setter: callers cannot enable PLAY without verified addon state. */
    public void setMode(Mode value) {
        if (value == Mode.INTERFACE) changeMode(Mode.INTERFACE);
        else updateMode();
    }
    public void applyGameState(WrathRTGameState next) {
        applyGameState(next, false, false, state.heartbeatAt);
    }
    /** Accept geometry without cancelling a confirmed utility while other controls arrive. */
    public void applyGameState(WrathRTGameState next, WrathRTControlGeometry geometry, long now) {
        boolean keepJump = keepsConfirmedJump(next, geometry == null ? controls : geometry, now);
        boolean keepTarget = keepsConfirmedTarget(next, geometry == null ? controls : geometry, now);
        if(!state.controlsReady && !keepJump) releaseJump();
        if(!state.controlsReady && !keepTarget) releaseTarget();
        if(geometry != null) setControlGeometry(geometry, keepJump, keepTarget);
        applyGameState(next, keepJump, keepTarget, now);
    }
    private boolean keepsConfirmedJump(WrathRTGameState next, WrathRTControlGeometry geometry, long now) {
        if(next == null || !playModeAvailable || state.controlsReady || now < pendingUiUntil || !hasOwner(Owner.JUMP) ||
                !state.fresh(now) || !next.fresh(now) || !state.jumpControls() || !next.jumpControls() ||
                state.flags != next.flags || state.fourWayMovement != next.fourWayMovement ||
                state.tutorialActive != next.tutorialActive ||
                !java.util.Arrays.equals(state.tutorialRect, next.tutorialRect)) return false;
        float[][] old = state.controlPositions, added = next.controlPositions;
        // The decoder shares this immutable record only while completing one staging
        // layout. New epoch/generation, recovery or changed coordinates create a new
        // record, even when its numbers happen to match the previous layout.
        return old != null && added != null && old.length > 10 && added.length > 10 &&
                controls.positions == old && geometry.positions == added &&
                old[10] != null && old[10] == added[10] &&
                controls.x == geometry.x && controls.y == geometry.y && controls.uiScale == geometry.uiScale;
    }
    private boolean keepsConfirmedTarget(WrathRTGameState next, WrathRTControlGeometry geometry, long now) {
        if(next == null || !playModeAvailable || state.controlsReady || now < pendingUiUntil || !hasOwner(Owner.TARGET) ||
                !state.fresh(now) || !next.fresh(now) || !state.targetControls() || !next.targetControls() ||
                state.flags != next.flags || state.fourWayMovement != next.fourWayMovement ||
                state.tutorialActive != next.tutorialActive ||
                !java.util.Arrays.equals(state.tutorialRect, next.tutorialRect)) return false;
        float[][] old = state.controlPositions, added = next.controlPositions;
        return old != null && added != null && old.length > 9 && added.length > 9 &&
                controls.positions == old && geometry.positions == added &&
                old[9] != null && old[9] == added[9] &&
                controls.x == geometry.x && controls.y == geometry.y && controls.uiScale == geometry.uiScale;
    }
    private void applyGameState(WrathRTGameState next, boolean keepJump, boolean keepTarget, long now) {
        if (next == null) next = WrathRTGameState.UNKNOWN;
        boolean nativeModeChanged = state.nativeMovementMode != next.nativeMovementMode;
        if (nativeModeChanged) {
            releaseAll();
            lastWorldStick = null;
            pendingUiUntil = 0;
        } else if (state.nativeMovementMode && !state.fresh(Math.max(now, next.heartbeatAt))) {
            releaseOwner(Owner.STICK);
            releaseOwner(Owner.VIRTUAL_CAMERA);
        }
        Finger suspended = fingerOwnedBy(Owner.SUSPENDED_STICK);
        // The unknown state clears the UI guard, so decide before processing it.
        boolean pendingUiOnLoss = !next.valid && now < pendingUiUntil;
        if (!next.valid && !pendingUiOnLoss && playModeAvailable && permitsStickRecovery(state) &&
                state.movementControls() && state.hasControlPosition(ID_STICK)) {
            Finger active = fingerOwnedBy(Owner.STICK);
            if (active != null) {
                suspended = active;
                suspended.recoveryUntil = state.heartbeatAt + STICK_RECOVERY_MS;
                suspended.recoveryFourWay = state.fourWayMovement;
            }
        }
        if (suspended != null && (pendingUiOnLoss || (next.valid &&
                (!permitsStickRecovery(next) || next.fourWayMovement != suspended.recoveryFourWay)))) {
            fingers.remove(suspended.id);
            suspended = null;
        }
        int oldFlags = state.flags;
        int oldBank = state.actionBank;
        if (state.fourWayMovement != next.fourWayMovement) {
            if (next.nativeMovementMode) releaseOwner(Owner.STICK);
            else releaseForInterface();
        }
        boolean wasWorld = state.world();
        boolean wasValid = state.valid;
        boolean wasInterface = state.interfaceOpen();
        boolean wasInventory = state.inventoryControls();
        if (!next.nativeMovementMode && state.hasControlPosition(ID_STICK) && !next.hasControlPosition(ID_STICK))
            releaseOwner(Owner.STICK);
        if (next.lootWindow && next.lootRect == null) {
            // Loot owns new taps until its bounds arrive. Release movement
            // already held through the same inventory mode as well.
            releaseOwner(Owner.STICK);
            releaseOwner(Owner.WAIT_STICK);
        }
        if (!next.movementControls()) {
            releaseOwner(Owner.WALK);
            releaseOwner(Owner.AUTORUN);
        }
        boolean wasJump = state.jumpControls();
        boolean wasTarget = state.targetControls();
        state = next;
        if (nativeModeChanged) resetStick();
        if(next.valid) {
            if(next.movementControls() && next.hasControlPosition(ID_STICK) && !next.interfaceOpen()) {
                lastWorldStick=controls;
                lastWorldStickAt=next.heartbeatAt;
            } else if(!next.world() || next.interfaceOpen() || next.layoutEditing ||
                    next.has(WrathRTGameState.MENU | WrathRTGameState.MAP | WrathRTGameState.CONSOLE_PORT)) {
                lastWorldStick=null;
            }
        }
        if(wasJump && !next.jumpControls()) releaseJump();
        if(wasTarget && !next.targetControls()) releaseTarget();
        if (!next.valid) pendingUiUntil = 0;
        boolean inventoryClosed = wasInventory && !next.inventoryControls();
        if ((inventoryClosed && !next.movementControls()) || ((oldFlags ^ next.flags) & WrathRTGameState.MAP) != 0 ||
                (!next.world() && (wasWorld || (wasValid && !next.valid))) ||
                (next.world() && next.interfaceOpen() && (!wasWorld || !wasInterface))) {
            releaseForInterface();
        }
        else if (inventoryClosed && next.movementControls()) {
            // Autoloot can close the loot panel during an already-owned stick
            // drag outside it. Releasing that finger here drops all later MOVE
            // events until the player taps again (#363). Preserve only movement
            // whose geometry survived the update; cancel the native loot click.
            releaseExceptStick();
        }
        else if (next.world() && (!wasWorld ||
                ((oldFlags ^ next.flags) & (WrathRTGameState.MENU | WrathRTGameState.BANK_B)) != 0)) {
            // A menu may open during movement. Preserve only that already-owned stick.
            releaseExceptStick();
        }
        if ((next.flags & (WrathRTGameState.UI | WrathRTGameState.MENU | WrathRTGameState.CHAT)) != pendingUiFlags ||
                ((oldFlags ^ next.flags) & WrathRTGameState.BANK_B) != 0 || next.actionBank!=oldBank)
            pendingUiUntil = 0;
        updateMode(keepJump, keepTarget);
        long stateTime = Math.max(now, next.heartbeatAt);
        if (state.nativeMovementMode && !isNativeStickVisible(stateTime)) releaseOwner(Owner.STICK);
        releaseInvalidVirtualCamera(stateTime);
        if (suspended != null) {
            // A bridge loss still releases every key. Retain only the physical
            // stick contact, so a later verified MOVE can own movement again.
            suspended.keys.clear();
            suspended.owner = Owner.SUSPENDED_STICK;
            fingers.put(suspended.id, suspended);
        }
    }
    private static boolean permitsStickRecovery(WrathRTGameState state) {
        return state.world() && !state.interfaceOpen() && !state.layoutEditing && !state.tutorialActive &&
                !state.lootWindow && state.craftingRect == null &&
                !state.has(WrathRTGameState.MENU | WrathRTGameState.MAP | WrathRTGameState.CONSOLE_PORT);
    }
    private void updateMode() {
        updateMode(false, false);
    }
    private void updateMode(boolean keepJump, boolean keepTarget) {
        changeMode(playModeAvailable && !state.nativeMovementMode && state.world() && state.controlsReady && !state.layoutEditing && !state.interfaceOpen() &&
                !state.has(WrathRTGameState.CONSOLE_PORT) ? Mode.PLAY : Mode.INTERFACE, keepJump, keepTarget);
    }
    private void changeMode(Mode next) {
        changeMode(next, false, false);
    }
    private void changeMode(Mode next, boolean keepJump, boolean keepTarget) {
        if (mode == next) return;
        if(next==Mode.PLAY && state.movementControls()) releaseExcept(true, keepJump, keepTarget, controls, false);
        else releaseForInterface();
        mode = next;
        sink.modeChanged(mode);
    }
    public void expireState(long now) {
        // Android may deliver an input event timestamp older than a queued GL sample.
        if (state.valid && now - state.heartbeatAt > WrathRTGameState.MAX_HEARTBEAT_AGE_MS)
            applyGameState(WrathRTGameState.UNKNOWN, false, false, now);
    }
    /** Resolve a held control after the short native-window guard, even without another MOVE. */
    public void tick(long now) {
        expireState(now);
        releaseInvalidVirtualCamera(now);
        if(mode!=Mode.PLAY || now<pendingUiUntil)return;
        for (Finger finger : fingers.values()) resumeDeferred(finger, now, false);
    }
    public void down(int id, float x, float y, long time) {
        solePointerInSnapshot = -1;
        if (id < 0 || !Float.isFinite(x) || !Float.isFinite(y)) return;
        expireState(time);
        Finger previous = fingers.remove(id);
        if (previous != null) finish(previous, false, time);
        Finger finger = new Finger(id, x, y, time);
        fingers.put(id, finger);
        if (fingers.size() > 1 || !nearLastTap(x, y, time)) clearTap();
        if (!WrathRTTouchLayout.inside(x, y)) return;
        if (state.nativeMovementMode) {
            long stateTime = Math.max(time, state.heartbeatAt);
            if (isNativeStickVisible(stateTime) && WrathRTTouchLayout.circle(x, y, NATIVE_STICK_X, NATIVE_STICK_Y, NATIVE_STICK_RADIUS)) {
                clearTap();
                if (!hasOwner(Owner.STICK)) { finger.owner = Owner.STICK; updateStick(finger); }
            } else if (isNativeCameraVisible(stateTime) && WrathRTTouchLayout.circle(x, y, NATIVE_CAMERA_X, NATIVE_CAMERA_Y, NATIVE_CAMERA_RADIUS)) {
                beginVirtualCamera(finger);
            } else if (state.has(WrathRTGameState.MAP)) {
                beginMapTouch(finger);
            } else beginInterface(finger);
            return;
        }
        // Tutorial buttons must reach Lua even over menu shields or spell hitboxes.
        // Until its first rectangle arrives, prefer an ordinary click to a cast.
        if(state.world() && state.tutorialActive) {
            float[] r=state.tutorialRect;
            float nx=x/WrathRTTouchLayout.WIDTH,ny=y/WrathRTTouchLayout.HEIGHT;
            if(r==null || (nx>=r[0]-.004f && nx<=r[0]+r[2]+.004f && ny>=r[1]-.004f && ny<=r[1]+r[3]+.004f)) {
                clearTap();beginInterface(finger);return;
            }
        }
        // Each tap on a native quantity or creation control is a left click.
        // A rapid second tap must neither become a right click nor reach a
        // movement control underneath a repositioned profession window.
        if (state.craftingRect != null && insideRect(state.craftingRect,x,y)) {
            clearTap();beginInterface(finger);return;
        }
        // Loot can open over the joystick. Route the loot rows to the native
        // window while preserving movement outside its actual bounds.
        if (state.world() && state.lootWindow && (state.lootRect == null || insideRect(state.lootRect,x,y))) {
            clearTap();beginInterface(finger);return;
        }
        // The popup also owns touches when opened over an existing native window.
        // Its transparent Lua dismissal shield sits above the Menu/Chat circles.
        if (state.world() && state.has(WrathRTGameState.MENU) && !state.has(WrathRTGameState.CONSOLE_PORT)) {
            if (state.menuRectSupported && insideRect(state.menuRect,x,y)) {
                if (mouseOwner == -1) { finger.owner = Owner.POPUP; mouseOwner = id; }
            }
            else if (circle(x, y, WrathRTTouchLayout.MENU_X, WrathRTTouchLayout.MENU_Y, WrathRTTouchLayout.MENU_RADIUS))
                finger.owner = Owner.MENU;
            else if (circle(x, y, WrathRTTouchLayout.CHAT_X, WrathRTTouchLayout.CHAT_Y, WrathRTTouchLayout.CHAT_RADIUS))
                finger.owner = Owner.CHAT;
            else if (!state.menuRectSupported && controls.popup(x, y)) {
                if (mouseOwner == -1) { finger.owner = Owner.POPUP; mouseOwner = id; }
            }
            else finger.owner = Owner.DISMISS;
            return;
        }

        // A moved Lua utility must win over Android action/joystick hotspots.
        // Require its actual rectangle; old addons never create an invisible hitbox.
        if (state.world() && state.mapControl && !state.layoutEditing && !state.interfaceOpen() &&
                !state.has(WrathRTGameState.CONSOLE_PORT) && state.controlPositions!=null &&
                state.controlPositions.length>=WrathRTTouchContract.ID_MAP &&
                state.controlPositions[WrathRTTouchContract.ID_MAP-1]!=null &&
                circle(x,y,WrathRTTouchLayout.MAP_X,WrathRTTouchLayout.MAP_Y,WrathRTTouchLayout.MAP_RADIUS)) {
            clearTap();finger.owner=Owner.MAP_BUTTON;return;
        }
        if (state.world() && state.sheathControl && !state.layoutEditing && !state.interfaceOpen() &&
                !state.has(WrathRTGameState.CONSOLE_PORT) && state.controlPositions!=null &&
                state.controlPositions.length>=WrathRTTouchContract.ID_SHEATH &&
                state.controlPositions[WrathRTTouchContract.ID_SHEATH-1]!=null &&
                circle(x,y,WrathRTTouchLayout.SHEATH_X,WrathRTTouchLayout.SHEATH_Y,WrathRTTouchLayout.SHEATH_RADIUS)) {
            clearTap();finger.owner=Owner.SHEATH;return;
        }
        if (state.walkControl && state.hasControlPosition(ID_WALK) && state.movementControls() &&
                circle(x,y,WrathRTTouchLayout.WALK_X,WrathRTTouchLayout.WALK_Y,WrathRTTouchLayout.WALK_RADIUS)) {
            finger.owner=Owner.WALK;return;
        }
        // Login and native windows receive direct touch. There are no invisible
        // Keys/Menu hotspots where the removed host toolbar used to be.
        if (mode == Mode.INTERFACE) {
            // The visible Lua Jump has no mouse handler. Use SPACE as soon as
            // its own custom position is confirmed, without enabling spell hitboxes.
            // Native windows, tutorial bounds and pending UI guards still win.
            if(playModeAvailable && state.jumpControls() && time>=pendingUiUntil &&
                    circle(x,y,WrathRTTouchLayout.JUMP_X,WrathRTTouchLayout.JUMP_Y,WrathRTTouchLayout.UTILITY_RADIUS)) {
                finger.owner=Owner.JUMP;setKey(finger,XKeycode.KEY_SPACE,true);return;
            }
            if(targetAllowed(x,y,time) &&
                    circle(x,y,WrathRTTouchLayout.TARGET_X,WrathRTTouchLayout.TARGET_Y,WrathRTTouchLayout.UTILITY_RADIUS)) {
                finger.owner=Owner.TARGET;return;
            }
            if (state.movementControls()) {
                if (state.hasControlPosition(ID_STICK) && circle(x,y,WrathRTTouchLayout.STICK_X,WrathRTTouchLayout.STICK_Y,WrathRTTouchLayout.STICK_RADIUS)) {
                    releaseOwner(Owner.SUSPENDED_STICK);
                    stopAutorun();
                    if (!hasOwner(Owner.STICK)) {finger.owner=Owner.STICK;updateStick(finger);}
                    return;
                }
                if (state.hasControlPosition(ID_AUTORUN) && circle(x,y,WrathRTTouchLayout.AUTORUN_X,WrathRTTouchLayout.AUTORUN_Y,
                        WrathRTTouchLayout.AUTORUN_HIT_RADIUS)) {finger.owner=Owner.AUTORUN;return;}
                // Spell/item buttons receive native clicks here, so an inventory
                // window covering a button wins hit testing instead of casting
                // through it via F-keys. World/UI camera handling stays native.
            }
            if (state.has(WrathRTGameState.MAP)) {
                beginMapTouch(finger);
                return;
            }
            // A short bridge interruption revokes movement immediately. Only
            // suppress the fallback mouse drag over the last verified stick.
            if(playModeAvailable && lastWorldStick!=null &&
                    !(state.movementControls() && state.hasControlPosition(ID_STICK)) &&
                    time-lastWorldStickAt<=STICK_RECOVERY_MS && lastWorldStick.stick(x,y)) return;
            beginInterface(finger);
            return;
        }
        if (circle(x, y, WrathRTTouchLayout.MENU_X, WrathRTTouchLayout.MENU_Y, WrathRTTouchLayout.MENU_RADIUS)) {
            finger.owner = Owner.MENU; return;
        }
        if (circle(x, y, WrathRTTouchLayout.CHAT_X, WrathRTTouchLayout.CHAT_Y, WrathRTTouchLayout.CHAT_RADIUS)) {
            finger.owner = Owner.CHAT; return;
        }
        if (time < pendingUiUntil && !nearLastTap(x, y, time)) {
            // Keep held movement intent, not action taps. A confirmed native window
            // still cancels it through applyGameState before it can type into UI.
            if(circle(x,y,WrathRTTouchLayout.STICK_X,WrathRTTouchLayout.STICK_Y,WrathRTTouchLayout.STICK_RADIUS)) {
                releaseOwner(Owner.SUSPENDED_STICK);
                stopAutorun();finger.owner=Owner.WAIT_STICK;
            }
            else if(WrathRTTouchLayout.camera(x,y) &&
                    !(state.has(WrathRTGameState.TRACKER) && WrathRTTouchLayout.tracker(x,y)) &&
                    controls.actionAt(x,y)<0 && !controls.bank(x,y) &&
                    !circle(x,y,WrathRTTouchLayout.JUMP_X,WrathRTTouchLayout.JUMP_Y,WrathRTTouchLayout.UTILITY_RADIUS) &&
                    !circle(x,y,WrathRTTouchLayout.TARGET_X,WrathRTTouchLayout.TARGET_Y,WrathRTTouchLayout.UTILITY_RADIUS))
                finger.owner=Owner.WAIT_CAMERA;
            return;
        }
        if (circle(x, y, WrathRTTouchLayout.AUTORUN_X, WrathRTTouchLayout.AUTORUN_Y,
                WrathRTTouchLayout.AUTORUN_HIT_RADIUS)) {
            finger.owner = Owner.AUTORUN; return;
        }
        if (circle(x, y, WrathRTTouchLayout.STICK_X, WrathRTTouchLayout.STICK_Y, WrathRTTouchLayout.STICK_RADIUS)) {
            releaseOwner(Owner.SUSPENDED_STICK);
            stopAutorun();
            if (!hasOwner(Owner.STICK)) { finger.owner = Owner.STICK; updateStick(finger); }
            return;
        }
        int action = controls.actionAt(x, y);
        if (action >= 0) {
            finger.owner = Owner.ACTION;
            finger.action = action;
            // Give WoW a hover update during the physical tap. Moving to the
            // button only on release can leave the first click on the old hover.
            if (action >= 6 && mouseOwner == -1) pointAtAction(action);
            return;
        }
        if (circle(x, y, WrathRTTouchLayout.JUMP_X, WrathRTTouchLayout.JUMP_Y, WrathRTTouchLayout.UTILITY_RADIUS)) {
            finger.owner = Owner.JUMP; setKey(finger, XKeycode.KEY_SPACE, true); return;
        }
        if (circle(x, y, WrathRTTouchLayout.TARGET_X, WrathRTTouchLayout.TARGET_Y, WrathRTTouchLayout.UTILITY_RADIUS)) {
            finger.owner = Owner.TARGET; return;
        }
        if (controls.bank(x, y)) {
            // The complete pill toggles through the native secure handler.
            // Android never keeps a second copy of the selected bank.
            finger.owner = Owner.BANK; return;
        }
        if (controls.experience(x,y)) { beginInterface(finger); return; }
        // The tracker is behind visible touch controls. A resized or moved
        // spell, Jump, Target or page button must keep its own input instead
        // of clicking a quest beneath it. Native blocking windows were already
        // handled above, before PLAY-mode controls.
        if (state.has(WrathRTGameState.TRACKER) && WrathRTTouchLayout.tracker(x, y)) {
            if (x >= WrathRTTouchLayout.TRACKER_RIGHT - 24f) beginInterface(finger);
            else if (mouseOwner == -1) { finger.owner = Owner.TRACKER; mouseOwner = id; }
            return;
        }
        if (virtualCameraEnabled && WrathRTTouchLayout.virtualCamera(controls, x, y) &&
                isVirtualCameraVisible(Math.max(time, state.heartbeatAt))) {
            beginVirtualCamera(finger);
            return;
        }
        if (WrathRTTouchLayout.camera(x, y)) {
            if (tryPinch(finger, Owner.CAMERA)) return;
            if (mouseOwner == -1) { finger.owner = Owner.CAMERA; mouseOwner = id; prepareTap(finger); }
            return;
        }
        // A moved Bar 4 can land outside the camera area. Higher-priority routes have already returned.
        finger.nativeBarFallback = state.hitsNativeActionBar(x, y, time);
        beginInterface(finger);
    }
    private void beginMapTouch(Finger finger) {
        if (!tryPinch(finger, Owner.MAP_TOUCH) && mouseOwner == -1) {
            finger.owner = Owner.MAP_TOUCH;
            mouseOwner = finger.id;
            prepareTap(finger);
        }
    }
    private void beginVirtualCamera(Finger finger) {
        clearTap();
        if (mouseOwner == -1 && pinchFirst == -1) {
            finger.owner = Owner.VIRTUAL_CAMERA;
            mouseOwner = finger.id;
        }
    }
    private boolean tryPinch(Finger second, Owner expected) {
        Finger first = fingers.get(mouseOwner);
        if (pinchFirst != -1 || first == null || first == second || first.owner != expected) return false;
        float distance = (float)Math.hypot(first.x - second.x, first.y - second.y);
        if (distance < 24f) return false;
        clearTap();
        boolean releasingCamera = cameraHeld;
        setButton(MouseButton.RIGHT, false);
        setButton(MouseButton.LEFT, false);
        first.owner = second.owner = Owner.PINCH;
        pinchFirst = first.id; pinchSecond = second.id;
        pinchDistance = distance; pinchRemainder = 0;
        mouseOwner = -1;
        // The game handles camera release over a separate transport. An X cursor
        // warp can arrive while mouselook is still held and become a large turn.
        if (!releasingCamera)
            sink.pointer(clampX((first.x + second.x)/2), clampY((first.y + second.y)/2));
        return true;
    }
    private void movePinch() {
        Finger first = fingers.get(pinchFirst), second = fingers.get(pinchSecond);
        if (first == null || second == null) return;
        float distance = (float)Math.hypot(first.x-second.x, first.y-second.y);
        pinchRemainder += distance - pinchDistance;
        pinchDistance = distance;
        int ticks = (int)(pinchRemainder / 42f);
        if (ticks != 0) {
            sink.scroll(Math.max(-8, Math.min(8, ticks)));
            pinchRemainder -= ticks * 42f;
        }
    }
    private void endPinch() {
        Finger first = fingers.get(pinchFirst), second = fingers.get(pinchSecond);
        if (first != null) first.owner = Owner.IGNORE;
        if (second != null) second.owner = Owner.IGNORE;
        pinchFirst = pinchSecond = -1;
        pinchRemainder = 0;
    }
    private void beginInterface(Finger finger) {
        if (mouseOwner != -1) return;
        finger.owner = Owner.INTERFACE;
        mouseOwner = finger.id;
        prepareTap(finger);
        // Direct touch presses on DOWN. Camera-area taps make this decision on UP.
        if (state.layoutEditing || (finger.nativeBarFallback && finger.followsNativeBarTap)) finger.doubleTap = false;
        cursorOnNativeAction=true;
        sink.pointer(clampX(finger.x), clampY(finger.y));
        finger.warpSerial=sink.pointerWarpSerial();
        if (!finger.doubleTap) setButton(MouseButton.LEFT, true);
        // A press already positions the cursor. WoW can warp it while a mouse
        // button is held; re-sending the tap position on UP becomes camera motion.
        // Only a deliberate drag may emit another absolute position.
    }
    public void move(int id, float x, float y, long time) {
        moveContact(id, x, y, time);
        finishPointerMoves();
    }
    public void finishPointerMoves() {
        solePointerInSnapshot = -1;
        if (pinchFirst != -1) movePinch();
    }
    public void moveContact(int id, float x, float y, long time) {
        boolean solePointer = solePointerInSnapshot == id;
        solePointerInSnapshot = -1;
        expireState(time);
        Finger finger = fingers.get(id);
        if (finger == null || !Float.isFinite(x) || !Float.isFinite(y)) return;
        if (finger.owner == Owner.VIRTUAL_CAMERA && !finger.dragging) {
            moveVirtualCamera(finger, x, y);
            return;
        }
        float previousX = finger.x, previousY = finger.y;
        finger.x = x; finger.y = y;
        if (distance(finger) > slop) { clearTap(); finger.doubleTap = false; }
        if (finger.owner == Owner.SUSPENDED_STICK) {
            if (time > finger.recoveryUntil || autoRunning) { cancelPointer(id); return; }
            // A MOVE from a sole contact still confirms the stick when Android repeats its
            // coordinates. With multiple contacts, require movement of the stick itself.
            if ((!solePointer && x == previousX && y == previousY) || time < pendingUiUntil || !state.fresh(time) ||
                    !permitsStickRecovery(state) || !state.movementControls() || !state.hasControlPosition(ID_STICK) ||
                    hasOwner(Owner.STICK)) return;
            finger.owner = Owner.STICK;
        }
        if (resumeDeferred(finger, time, solePointer)) { previousX = x; previousY = y; }
        if (finger.owner == Owner.PINCH) return;
        else if (finger.owner == Owner.STICK) updateStick(finger);
        else if (finger.owner == Owner.DISMISS && distance(finger) > slop &&
                mouseOwner == -1 && !state.has(WrathRTGameState.TEXT_FOCUS | WrathRTGameState.CHAT | WrathRTGameState.MAP)) {
            // Outside the popup a tap dismisses, but a drag steers the running
            // character. Do not replay threshold travel or click through UI.
            finger.owner = Owner.CAMERA; finger.dragging = true; mouseOwner = id;
            startCamera();
        }
        else if (isCameraOwner(finger.owner)) {
            if (!finger.dragging && distance(finger) > slop) {
                startCamera();
                finger.dragging = true;
                previousX = x; previousY = y;
            }
            if (finger.dragging) sink.relativePointer((x - previousX) * sensitivity, (y - previousY) * sensitivity);
        }
        else if (finger.owner == Owner.INTERFACE || finger.owner == Owner.MAP_TOUCH) {
            // A native window can leave the world underneath mouse-sensitive.
            // WoW then recentres a held left-click for camera control. Sending
            // absolute finger coordinates after that warp creates huge deltas.
            // Hand that gesture to the existing relative camera path once only.
            if(finger.owner==Owner.INTERFACE && state.world() && !state.layoutEditing && !state.has(WrathRTGameState.TEXT_FOCUS) &&
                    distance(finger)>slop && heldButtons.contains(MouseButton.LEFT) &&
                    sink.pointerWarpSerial()!=finger.warpSerial) {
                setButton(MouseButton.LEFT,false);
                finger.owner=Owner.CAMERA;finger.dragging=true;finger.doubleTap=false;
                startCamera();return;
            }
            if (!finger.dragging && distance(finger) > slop) {
                finger.dragging = true;
                if (finger.owner == Owner.MAP_TOUCH || !heldButtons.contains(MouseButton.LEFT)) {
                    sink.pointer(finger.startX, finger.startY);
                    setButton(MouseButton.LEFT, true);
                }
            }
            if (finger.dragging && (x != previousX || y != previousY))
                sink.pointer(clampX(x), clampY(y));
        }
        else if (finger.owner == Owner.TRACKER || finger.owner == Owner.POPUP) {
            if (!finger.dragging && distance(finger) > slop) {
                finger.dragging = true;
                cursorOnNativeAction=true;
                sink.pointer(finger.startX, finger.startY);
            }
            if (finger.dragging) {
                finger.scrollRemainder += y - previousY;
                int ticks = (int)(finger.scrollRemainder / 28f);
                if (ticks != 0) { sink.scroll(ticks); finger.scrollRemainder -= ticks * 28f; }
            }
        }
    }

    private void moveVirtualCamera(Finger finger, float x, float y) {
        if (!finger.virtualCameraArmed) {
            if (Math.hypot(x - finger.startX, y - finger.startY) > slop) {
                finger.virtualCameraArmed = true;
                finger.x = x;
                finger.y = y;
            }
            return;
        }
        // Keep the slop-crossing point until there is a delta the guest can receive.
        // Pressing and releasing right before any motion can click a world object.
        float dx = (x - finger.x) * sensitivity, dy = (y - finger.y) * sensitivity;
        if (!sink.hasCameraMotion(dx, dy)) return;
        finger.x = x;
        finger.y = y;
        startCamera(state.nativeMovementMode);
        finger.dragging = true;
        sink.relativePointer(dx, dy);
    }

    public void up(int id, float x, float y, long time) {
        solePointerInSnapshot = -1;
        Finger waiting=fingers.get(id);
        if(waiting!=null && (waiting.owner==Owner.WAIT_STICK || waiting.owner==Owner.WAIT_CAMERA ||
                waiting.owner==Owner.SUSPENDED_STICK || (waiting.owner==Owner.VIRTUAL_CAMERA && !waiting.dragging))) {
            cancelPointer(id);return; // Never activate a deferred gesture on its release alone.
        }
        move(id, x, y, time);
        Finger finger = fingers.remove(id);
        if (finger != null) finish(finger, true, time);
    }
    private boolean resumeDeferred(Finger finger, long time, boolean solePointer) {
        if (mode != Mode.PLAY || state.has(WrathRTGameState.MENU)) return false;
        if (time < pendingUiUntil && !canDragDuringBarGuard(finger, time, solePointer)) return false;
        if(finger.owner==Owner.WAIT_STICK && !hasOwner(Owner.STICK)) {
            finger.owner=Owner.STICK;updateStick(finger);
        }
        else if(finger.owner==Owner.WAIT_CAMERA && pinchFirst==-1) {
            if(mouseOwner!=-1)return tryPinch(finger,Owner.CAMERA);
            if(distance(finger)>slop) {
                finger.owner=Owner.CAMERA;finger.dragging=true;mouseOwner=finger.id;
                startCamera();
                return true; // Do not replay the accumulated movement while input was guarded.
            }
        }
        return false;
    }
    private boolean canDragDuringBarGuard(Finger finger, long time, boolean solePointer) {
        // A released router entry can still be a physical contact on the screen.
        return pendingUiAllowsCameraDrag && finger.owner == Owner.WAIT_CAMERA && solePointer &&
                cursorOnNativeAction && state.fresh(time) && !state.tutorialActive &&
                state.craftingRect == null && !state.lootWindow && !controls.experience(finger.startX, finger.startY) &&
                !state.hitsNativeActionBar(finger.startX, finger.startY, time);
    }
    public void cancelPointer(int id) {
        if (solePointerInSnapshot == id) solePointerInSnapshot = -1;
        Finger finger=fingers.remove(id);
        if(finger!=null)finish(finger,false,0);
    }
    /** Reconcile by pointer ID, never array position; cancel missing contacts without activating them. */
    public void synchronizePointers(int[] ids,int count) {
        if(ids==null || count<0 || count>ids.length)throw new IllegalArgumentException("Invalid pointer snapshot");
        solePointerInSnapshot = count == 1 ? ids[0] : -1;
        Iterator<Finger> iterator=fingers.values().iterator();
        while(iterator.hasNext()) {
            Finger finger=iterator.next();boolean present=false;
            for(int i=0;i<count;i++)if(ids[i]==finger.id){present=true;break;}
            if(!present){finish(finger,false,0);iterator.remove();}
        }
    }
    /** DOWN/UP end physical gestures; explicit autorun has its own lifetime. */
    public void cancelTouches() {
        solePointerInSnapshot = -1;
        for(Finger finger:fingers.values())finish(finger,false,0);
        fingers.clear();endPinch();mouseOwner=-1;resetStick();
    }
    /** No action key is held for a pending tap, so CANCEL cannot accidentally cast on key-up. */
    public void releaseAll() {
        releaseAll(false);
    }
    public void releaseForInterface() {releaseAll(state.world());}
    private void releaseAll(boolean preserveAutorun) {
        solePointerInSnapshot = -1;
        if(!preserveAutorun)stopAutorun();
        clearTap();
        for (XKeycode key : keyOwners.keySet()) sink.key(key, false);
        keyOwners.clear();
        autorun.keys.clear();
        for (MouseButton button : heldButtons) {
            if (button == MouseButton.RIGHT && cameraHeld) sink.cameraDrag(false, cameraThroughUi);
            else sink.button(button, false);
        }
        cameraHeld = false;
        heldButtons.clear();
        fingers.clear();
        endPinch();
        mouseOwner = -1;
        resetStick();
    }
    private void releaseExceptStick() {
        releaseExcept(true, false, false);
    }
    private void releaseJump() {
        releaseOwner(Owner.JUMP);
    }
    private void releaseTarget() {
        releaseOwner(Owner.TARGET);
    }
    private void releaseOwner(Owner owner) {
        Iterator<Finger> it=fingers.values().iterator();
        while(it.hasNext()) {
            Finger f=it.next();if(f.owner==owner){finish(f,false,0);it.remove();}
        }
    }
    private void releaseExcept(boolean keepStick, boolean keepJump, boolean keepTarget) {
        releaseExcept(keepStick, keepJump, keepTarget, null, false);
    }
    private boolean sameMovementButton(Owner owner, WrathRTControlGeometry next) {
        if (next == null || next.positions == null || controls.positions == null ||
                controls.x != next.x || controls.y != next.y || controls.uiScale != next.uiScale) return false;
        int id = owner == Owner.WALK ? ID_WALK : owner == Owner.AUTORUN ? ID_AUTORUN : 0;
        return id > 0 && id <= controls.positions.length && id <= next.positions.length &&
                controls.positions[id - 1] != null && controls.positions[id - 1] == next.positions[id - 1];
    }
    private void releaseExcept(boolean keepStick, boolean keepJump, boolean keepTarget, WrathRTControlGeometry next,
                               boolean keepCamera) {
        clearTap();
        Iterator<Finger> iterator = fingers.values().iterator();
        while (iterator.hasNext()) {
            Finger finger = iterator.next();
            if ((keepStick && finger.owner == Owner.STICK) || (keepCamera && finger.owner == Owner.CAMERA && finger.dragging) ||
                    (keepJump && finger.owner == Owner.JUMP) ||
                    (keepTarget && finger.owner == Owner.TARGET) || sameMovementButton(finger.owner, next)) continue;
            finish(finger, false, 0);
            iterator.remove();
        }
    }
    private void finish(Finger finger, boolean activate, long time) {
        if (finger.owner == Owner.PINCH) { endPinch(); return; }
        for (XKeycode key : EnumSet.copyOf(finger.keys)) setKey(finger, key, false);
        if (finger.owner == Owner.STICK) resetStick();
        boolean nativeBarTap = false;
        if (finger.id == mouseOwner) {
            boolean tap = activate && !finger.dragging && distance(finger) <= slop &&
                    WrathRTTouchLayout.inside(finger.x, finger.y);
            nativeBarTap = tap && (finger.owner == Owner.CAMERA || finger.nativeBarFallback) &&
                    state.hitsNativeActionBar(finger.x, finger.y, time);
            if ((finger.owner == Owner.INTERFACE && heldButtons.contains(MouseButton.LEFT)) ||
                    (finger.owner == Owner.MAP_TOUCH && finger.dragging))
                setButton(MouseButton.LEFT, false);
            else if (isCameraOwner(finger.owner) && finger.dragging) setButton(MouseButton.RIGHT, false);
            else if (finger.owner != Owner.VIRTUAL_CAMERA && tap) {
                if (finger.owner == Owner.CAMERA) {
                    if (finger.followsNativeBarTap && nativeBarTap) finger.doubleTap = false;
                    cursorOnNativeAction = !finger.doubleTap && nativeBarTap;
                }
                else if(finger.owner==Owner.TRACKER || finger.owner==Owner.POPUP || finger.owner==Owner.INTERFACE)cursorOnNativeAction=true;
                sink.pointer(clampX(finger.x), clampY(finger.y));
                // First tap selects immediately. A second nearby tap interacts;
                // never emit a second left click before that right click.
                MouseButton click = finger.doubleTap ? MouseButton.RIGHT : MouseButton.LEFT;
                setButton(click, true); setButton(click, false);
                if (mode == Mode.PLAY && click == MouseButton.RIGHT) awaitNativeWindow(time, false);
            }
            mouseOwner = -1;
            if (tap && fingers.isEmpty() &&
                    (finger.owner == Owner.CAMERA || finger.owner == Owner.INTERFACE || finger.owner == Owner.MAP_TOUCH)) {
                if (finger.doubleTap || time - finger.startTime > DOUBLE_TAP_MS) clearTap();
                else {
                    lastTapAt = time; lastTapX = finger.x; lastTapY = finger.y; lastTapOwner = finger.owner;
                    lastTapOnNativeBar = nativeBarTap;
                }
            } else clearTap();
        }
        if (activate && mode == Mode.PLAY && (finger.owner == Owner.INTERFACE ||
                ((finger.owner == Owner.TRACKER || finger.owner == Owner.POPUP) &&
                        !finger.dragging))) awaitNativeWindow(time, nativeBarTap && !finger.doubleTap);
        if (!activate || distance(finger) > slop) return;
        if (finger.owner == Owner.JUMP && state.tutorialActive) sink.tutorialAction(0);
        if (finger.owner == Owner.WALK && circle(finger.x,finger.y,
                WrathRTTouchLayout.WALK_X,WrathRTTouchLayout.WALK_Y,WrathRTTouchLayout.WALK_RADIUS)) {
            pulse(XKeycode.KEY_KP_SUBTRACT);
            if(state.tutorialActive)sink.tutorialAction(2);
            return;
        }
        if (finger.owner == Owner.AUTORUN && circle(finger.x, finger.y,
                WrathRTTouchLayout.AUTORUN_X, WrathRTTouchLayout.AUTORUN_Y,
                WrathRTTouchLayout.AUTORUN_HIT_RADIUS)) {
            if (autoRunning) {
                stopAutorun();
                if(state.tutorialActive)sink.tutorialAction(3);
            }
            else if (!hasOwner(Owner.STICK)) {
                autoRunning = true;
                pulse(XKeycode.KEY_KP_MULTIPLY);
                if(state.tutorialActive)sink.tutorialAction(1);
            }
        }
        else if (finger.owner == Owner.ACTION && controls.actionAt(finger.x, finger.y) == finger.action) {
            // Item keys F7-F9 can be consumed by a modified client's Help UI.
            // Items and the additional spell arc use their real native button.
            // Keep F1-F6 and controller bindings unchanged.
            if(finger.action>=6) {
                if(mouseOwner!=-1)return; // Never release another finger's camera/drag.
                pointAtAction(finger.action);
                setButton(MouseButton.LEFT,true);setButton(MouseButton.LEFT,false);
            } else pulse(ACTION_KEYS[finger.action]);
        }
        else if (finger.owner == Owner.TARGET && targetAllowed(finger.x,finger.y,time)) pulse(XKeycode.KEY_TAB);
        else if (finger.owner == Owner.MAP_BUTTON && mouseOwner==-1 &&
                circle(finger.x,finger.y,WrathRTTouchLayout.MAP_X,WrathRTTouchLayout.MAP_Y,WrathRTTouchLayout.MAP_RADIUS)) {
            sink.pointer(clampX(finger.x),clampY(finger.y));cursorOnNativeAction=true;
            setButton(MouseButton.LEFT,true);setButton(MouseButton.LEFT,false);
            awaitNativeWindow(time, false);
        }
        else if (finger.owner == Owner.SHEATH && mouseOwner==-1 &&
                circle(finger.x,finger.y,WrathRTTouchLayout.SHEATH_X,WrathRTTouchLayout.SHEATH_Y,WrathRTTouchLayout.SHEATH_RADIUS)) {
            sink.pointer(clampX(finger.x),clampY(finger.y));cursorOnNativeAction=true;
            setButton(MouseButton.LEFT,true);setButton(MouseButton.LEFT,false);
        }
        else if (finger.owner == Owner.BANK && controls.bank(finger.x, finger.y))
            pulse(XKeycode.KEY_F10);
        else if (finger.owner == Owner.MENU || finger.owner == Owner.DISMISS) {
            requestUi(XKeycode.KEY_F11, time);
        }
        else if (finger.owner == Owner.CHAT) requestUi(XKeycode.KEY_F12, time);
        else if (finger.owner == Owner.KEYBOARD) { releaseAll(); sink.keyboardRequested(); }
        else if (finger.owner == Owner.SYSTEM_MENU) { releaseAll(); sink.menuRequested(); }
    }
    private boolean targetAllowed(float x,float y,long now) {
        if(!playModeAvailable || !state.fresh(now) || !state.targetControls() || now<pendingUiUntil)return false;
        if(!state.tutorialActive)return true;
        float[] r=state.tutorialRect;
        float nx=x/WrathRTTouchLayout.WIDTH,ny=y/WrathRTTouchLayout.HEIGHT;
        return r!=null && !(nx>=r[0]-.004f && nx<=r[0]+r[2]+.004f && ny>=r[1]-.004f && ny<=r[1]+r[3]+.004f);
    }
    private static boolean insideRect(float[] r,float x,float y) {
        if(r==null || r.length<4)return false;
        float nx=x/WrathRTTouchLayout.WIDTH,ny=y/WrathRTTouchLayout.HEIGHT;
        float margin=1f/WrathRTTouchContract.RECT_DENOMINATOR;
        return nx>=r[0]-margin && nx<=r[0]+r[2]+margin && ny>=r[1]-margin && ny<=r[1]+r[3]+margin;
    }
    private void clearTap() { lastTapOwner = null; lastTapAt = -10000; lastTapOnNativeBar = false; }
    private boolean nearLastTap(float x, float y, long time) {
        return lastTapOwner != null && time >= lastTapAt && time - lastTapAt <= DOUBLE_TAP_MS &&
                Math.hypot(x - lastTapX, y - lastTapY) <= Math.max(24f, slop * 2);
    }
    private void prepareTap(Finger finger) {
        finger.doubleTap = fingers.size() == 1 && lastTapOwner == finger.owner &&
                nearLastTap(finger.x, finger.y, finger.startTime);
        // Keep both taps on confirmed buttons and recheck the second on release.
        finger.followsNativeBarTap = finger.doubleTap && lastTapOnNativeBar &&
                state.hitsNativeActionBar(lastTapX, lastTapY, finger.startTime) &&
                state.hitsNativeActionBar(finger.x, finger.y, finger.startTime);
        clearTap();
    }
    private void requestUi(XKeycode key, long time) {
        releaseExceptStick();
        pendingUiAllowsCameraDrag = false;
        pendingUiFlags = state.flags & (WrathRTGameState.UI | WrathRTGameState.MENU | WrathRTGameState.CHAT);
        pendingUiUntil = time + 1500;
        pulse(key);
    }
    private void awaitNativeWindow(long time, boolean allowCameraDrag) {
        // A native click can open a window before the next 5Hz addon observation.
        // Consume the next world gesture until UI state arrives or this short gap ends.
        pendingUiAllowsCameraDrag = allowCameraDrag && (time >= pendingUiUntil || pendingUiAllowsCameraDrag);
        pendingUiFlags = state.flags & (WrathRTGameState.UI | WrathRTGameState.MENU | WrathRTGameState.CHAT);
        pendingUiUntil = Math.max(pendingUiUntil, time + 450);
    }
    /** Android Back closes the native touch popup first; it never also opens the app drawer. */
    public boolean dismissPopup() {
        if (state.nativeMovementMode || !state.has(WrathRTGameState.MENU) || state.has(WrathRTGameState.CONSOLE_PORT)) return false;
        releaseForInterface();
        pulse(XKeycode.KEY_F11);
        return true;
    }
    private void pointAtAction(int action) {
        float x = WrathRTTouchLayout.actionX(action), y = WrathRTTouchLayout.actionY(action);
        sink.pointer(controls.centerX(x, y), controls.centerY(x, y));
        cursorOnNativeAction = true;
    }
    private void pulse(XKeycode key) { sink.key(key, true); sink.key(key, false); }
    private void stopAutorun() {
        if (!autoRunning) return;
        autoRunning = false;
        // Native autorun owns movement, so menus/edit boxes never receive held W.
        // Use a fully mapped, non-lock key. The X server latches NumLock and
        // ignores its release, so it cannot represent one complete toggle tap.
        pulse(XKeycode.KEY_KP_MULTIPLY);
    }
    private void updateStick(Finger finger) {
        boolean nativeMovement = state.nativeMovementMode;
        float radius = nativeMovement ? NATIVE_STICK_RADIUS : WrathRTTouchLayout.STICK_RADIUS;
        float centerX = nativeMovement ? NATIVE_STICK_X : controls.stickCenterX();
        float centerY = nativeMovement ? NATIVE_STICK_Y : controls.stickCenterY();
        float scaleX = nativeMovement ? 1f : controls.stickScaleX();
        float scaleY = nativeMovement ? 1f : controls.stickScaleY();
        float dx = (finger.x - centerX) / (radius * scaleX);
        float dy = (finger.y - centerY) / (radius * scaleY);
        float length = (float)Math.sqrt(dx * dx + dy * dy);
        if (length > 1f) { dx /= length; dy /= length; }
        if(state.fourWayMovement) {
            // A simple four-way pad: one direction at a time, with a centre dead zone.
            if(Math.abs(dx)>Math.abs(dy))dy=0;else dx=0;
        }
        stickX = (nativeMovement ? NATIVE_STICK_X : WrathRTTouchLayout.STICK_X) + dx * radius;
        stickY = (nativeMovement ? NATIVE_STICK_Y : WrathRTTouchLayout.STICK_Y) + dy * radius;
        axisKey(finger, XKeycode.KEY_W, -dy); axisKey(finger, XKeycode.KEY_S, dy);
        axisKey(finger, state.fourWayMovement?XKeycode.KEY_A:XKeycode.KEY_Q, -dx);
        axisKey(finger, state.fourWayMovement?XKeycode.KEY_D:XKeycode.KEY_E, dx);
    }
    private void resetStick() {
        stickX = state.nativeMovementMode ? NATIVE_STICK_X : WrathRTTouchLayout.STICK_X;
        stickY = state.nativeMovementMode ? NATIVE_STICK_Y : WrathRTTouchLayout.STICK_Y;
    }
    private void axisKey(Finger finger, XKeycode key, float value) {
        setKey(finger, key, value >= (finger.keys.contains(key) ? 0.16f : 0.24f));
    }
    private void setKey(Finger finger, XKeycode key, boolean down) {
        if (down) {
            if (!finger.keys.add(key)) return;
            int owners = keyOwners.containsKey(key) ? keyOwners.get(key) : 0;
            keyOwners.put(key, owners + 1);
            if (owners == 0) sink.key(key, true);
        }
        else {
            if (!finger.keys.remove(key)) return;
            int owners = keyOwners.get(key);
            if (owners == 1) { keyOwners.remove(key); sink.key(key, false); }
            else keyOwners.put(key, owners - 1);
        }
    }
    private void setButton(MouseButton button, boolean down) {
        if (down ? heldButtons.add(button) : heldButtons.remove(button)) {
            if (button == MouseButton.RIGHT && cameraHeld) {
                sink.cameraDrag(down, cameraThroughUi);
                if (!down) cameraHeld = false;
            } else sink.button(button, down);
        }
    }
    private void startCamera() {
        startCamera(false);
    }
    private void startCamera(boolean nativeMovement) {
        cameraHeld = true;
        // The previous click may leave the native cursor over a control or guide even
        // when this finger starts in the world. A right press at that stale
        // cursor is swallowed by the bubble. Use the native camera binding;
        // down() still routes touches inside the guide to its own buttons.
        // Keep the action hint across drags: WoW restores the cursor after mouselook.
        // Only an explicit world tap clears it; camera recovery injects no extra click.
        // Native HUD look is bound to MouselookStart/Stop, so it cannot click the cursor target.
        cameraThroughUi = nativeMovement || cursorOnNativeAction || state.interfaceOpen() || state.has(WrathRTGameState.MENU) || state.tutorialActive;
        setButton(MouseButton.RIGHT, true);
    }
    private boolean hasOwner(Owner owner) {
        return fingerOwnedBy(owner) != null;
    }
    private Finger fingerOwnedBy(Owner owner) {
        for (Finger finger : fingers.values()) if (finger.owner == owner) return finger;
        return null;
    }
    private boolean circle(float x, float y, float cx, float cy, float r) {
        if(cx==WrathRTTouchLayout.STICK_X&&cy==WrathRTTouchLayout.STICK_Y)return controls.stick(x,y);
        return controls.circle(x, y, cx, cy, r);
    }
    private static float distance(Finger f) { return (float)Math.hypot(f.x - f.startX, f.y - f.startY); }
    private static float clampX(float x) { return Math.max(0, Math.min(WrathRTTouchLayout.WIDTH - 1, x)); }
    private static float clampY(float y) { return Math.max(0, Math.min(WrathRTTouchLayout.HEIGHT - 1, y)); }
}
