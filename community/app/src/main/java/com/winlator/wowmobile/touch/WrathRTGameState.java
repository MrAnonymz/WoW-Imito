package com.winlator.wowmobile.touch;

/** Only addon-authored state may activate gameplay touch. Contains no account data. */
public final class WrathRTGameState {
    public static final int WORLD = WrathRTTouchContract.WORLD, UI = WrathRTTouchContract.UI, MENU = WrathRTTouchContract.MENU, CHAT = WrathRTTouchContract.CHAT, TRACKER = WrathRTTouchContract.TRACKER,
            TEXT_FOCUS = WrathRTTouchContract.TEXT_FOCUS, COMBAT = WrathRTTouchContract.COMBAT, BANK_B = WrathRTTouchContract.BANK_B, MAP = WrathRTTouchContract.MAP,
            CONSOLE_PORT = WrathRTTouchContract.CONSOLE_PORT, CONTROLLER_RING = WrathRTTouchContract.CONTROLLER_RING, INVENTORY = WrathRTTouchContract.INVENTORY,
            LEGACY_CONTROLLER = WrathRTTouchContract.LEGACY_CONTROLLER;
    public static final long MAX_HEARTBEAT_AGE_MS = 1200;
    public static final WrathRTGameState UNKNOWN = new WrathRTGameState(false, 0, -1, 0);
    public final boolean valid;
    public final int flags, heartbeat;
    public final long heartbeatAt;
    final boolean nativeMovementMode;
    private final boolean nativeStick, nativeCamera;
    /** Normalized bounds of the live Titan battery plugin, or null when hidden. */
    public final float[] batteryRect;
    public final float[] editorRect;
    public final boolean multilineEditor;
    public int diagnosticKind;
    public int touchScalePercent=100, actionBank=1;
    public boolean layoutPacket;
    public int stripCells=WrathRTTouchContract.STRIP_CELLS;
    /** Visual preview only; native dialog input remains in interface mode. */
    public boolean touchPreview;
    public boolean fourWayMovement, walkControl, sheathControl, mapControl;
    public boolean tutorialActive;
    /** Normalized x/y/width/height; bubble alone owns clicks, not the world. */
    public float[] tutorialRect;
    /** Version-2 menus publish actual normalized bounds, independent of grid/font scale. */
    public boolean menuRectSupported;
    public float[] menuRect, lootRect, craftingRect;
    NativeActionBar nativeActionBar;
    public boolean lootWindow;
    public boolean layoutEditing, controlsReady=true, movementReady=true, expandedSpells;
    /** Confirmed coordinates only; movement, Jump and Target can arrive before other controls. */
    public float[][] controlPositions;
    public int[] diagnosticValues;
    public WrathRTGameState(boolean valid, int flags, int heartbeat, long heartbeatAt) {
        this(valid, flags, heartbeat, heartbeatAt, null);
    }
    public WrathRTGameState(boolean valid, int flags, int heartbeat, long heartbeatAt, float[] batteryRect) {
        this(valid, flags, heartbeat, heartbeatAt, batteryRect, null, false);
    }
    public WrathRTGameState(boolean valid, int flags, int heartbeat, long heartbeatAt,
            float[] batteryRect, float[] editorRect, boolean multilineEditor) {
        this(valid, flags, heartbeat, heartbeatAt, batteryRect, editorRect, multilineEditor, false, false, false);
    }
    WrathRTGameState(boolean valid, int flags, int heartbeat, long heartbeatAt,
            float[] batteryRect, float[] editorRect, boolean multilineEditor,
            boolean nativeMovementMode, boolean nativeStick, boolean nativeCamera) {
        this.valid = valid;
        this.flags = flags;
        this.heartbeat = heartbeat;
        this.heartbeatAt = heartbeatAt;
        this.batteryRect = batteryRect;
        this.editorRect = editorRect;
        this.multilineEditor = multilineEditor;
        this.nativeMovementMode = nativeMovementMode;
        this.nativeStick = nativeStick;
        this.nativeCamera = nativeCamera;
    }
    public boolean has(int mask) { return valid && (flags & mask) != 0; }
    public boolean world() { return has(WORLD); }
    /** Editor geometry shares the extension channel with the battery bounds. */
    public float[] retainBatteryBounds(float[] previous) {
        if (!world() || has(MAP)) return null;
        if (batteryRect != null) return batteryRect;
        return (editorRect != null && has(TEXT_FOCUS)) || diagnosticKind != 0 || layoutPacket || controlPositions!=null || tutorialActive ? previous : null;
    }
    public boolean interfaceOpen() { return has(UI | CHAT | TEXT_FOCUS); }
    public boolean inventoryControls() {
        return controlsReady && !layoutEditing && world() && has(INVENTORY) && !has(CHAT | TEXT_FOCUS | MENU | MAP | CONSOLE_PORT);
    }
    public boolean hasControlPosition(int id) {
        return controlsReady || (controlPositions != null && id > 0 && id <= controlPositions.length && controlPositions[id - 1] != null);
    }
    public boolean movementControls() {
        return !nativeMovementMode && movementReady && (!lootWindow || lootRect != null) && !layoutEditing && world() && !has(CONSOLE_PORT | CHAT | TEXT_FOCUS | MENU | MAP) &&
                (!interfaceOpen() || has(INVENTORY));
    }
    /** Jump is Android-owned: its confirmed position need not wait for every spell slot. */
    public boolean jumpControls() {
        return !nativeMovementMode && world() && !layoutEditing && !interfaceOpen() && !has(CONSOLE_PORT | MENU | MAP) &&
                (controlsReady || (controlPositions!=null && controlPositions.length>10 && controlPositions[10]!=null));
    }
    /** Target may use its normal TAB route once its own actual position is confirmed. */
    public boolean targetControls() {
        return !nativeMovementMode && world() && !layoutEditing && !interfaceOpen() && !has(CONSOLE_PORT | MENU | MAP) &&
                (controlsReady || (controlPositions!=null && controlPositions.length>9 && controlPositions[9]!=null));
    }
    public boolean fresh(long now) {
        return valid && now >= heartbeatAt && now - heartbeatAt <= MAX_HEARTBEAT_AGE_MS;
    }

    boolean nativeStickControls(long now) {
        return nativeStick && nativeMovementControls(now);
    }

    boolean nativeCameraControls(long now) {
        return nativeCamera && nativeMovementControls(now);
    }

    private boolean nativeMovementControls(long now) {
        return nativeMovementMode && fresh(now) && world() && !interfaceOpen() && !has(MENU | MAP | CONSOLE_PORT) &&
                !layoutEditing && !tutorialActive && editorRect == null && craftingRect == null && !lootWindow;
    }

    boolean hitsNativeActionBar(float x, float y, long now) {
        return fresh(now) && nativeActionBar != null && nativeActionBar.hits(x, y, now);
    }

    static final class NativeActionBar {
        private final int firstX, centerY, lastX, width, height, visible;
        private final long expiresAt;

        NativeActionBar(int firstX, int centerY, int lastX, int width, int height, int visible, long expiresAt) {
            this.firstX = firstX;
            this.centerY = centerY;
            this.lastX = lastX;
            this.width = width;
            this.height = height;
            this.visible = visible;
            this.expiresAt = expiresAt;
        }

        boolean hits(float x, float y, long now) {
            if (now > expiresAt) return false;
            float pointX = x * WrathRTTouchContract.RECT_DENOMINATOR / WrathRTTouchContract.WIDTH;
            float pointY = y * WrathRTTouchContract.RECT_DENOMINATOR / WrathRTTouchContract.HEIGHT;
            float step = (lastX - firstX) / 11f;
            int button = Math.round((pointX - firstX) / step);
            // Leave room for endpoint rounding and small differences between
            // the actual button bounds and the fitted row.
            return button >= 0 && button < 12 && (visible & (1 << button)) != 0 &&
                    Math.abs(pointX - (firstX + step * button)) < width / 2f - 2f &&
                    Math.abs(pointY - centerY) < height / 2f - 2f;
        }

        boolean overlapsVirtualCamera(WrathRTControlGeometry controls, long now) {
            if (now > expiresAt) return false;
            float step = (lastX - firstX) / 11f;
            // Reserve the entire published icon footprint when drawing over it.
            float halfWidth = width / 2f;
            float halfHeight = height / 2f;
            float sx = WrathRTTouchLayout.WIDTH / WrathRTTouchContract.RECT_DENOMINATOR;
            float sy = WrathRTTouchLayout.HEIGHT / WrathRTTouchContract.RECT_DENOMINATOR;
            for (int button = 0; button < 12; button++) {
                if ((visible & (1 << button)) == 0) continue;
                float x = firstX + step * button;
                if (WrathRTTouchLayout.virtualCameraOverlaps(controls, (x - halfWidth) * sx,
                        (centerY - halfHeight) * sy, (x + halfWidth) * sx, (centerY + halfHeight) * sy)) return true;
            }
            return false;
        }
    }
}
