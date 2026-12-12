package com.winlator.wowmobile.touch;

import static com.winlator.wowmobile.touch.WrathRTTouchContract.*;

/** V8 contract shared with the WoW addon. Top-left origin in the complete game viewport. */
public final class WrathRTTouchLayout {
    public static final float WIDTH = WrathRTTouchContract.WIDTH, HEIGHT = WrathRTTouchContract.HEIGHT;
    public static final float STICK_X = CONTROL_17_X, STICK_Y = CONTROL_17_Y, STICK_RADIUS = WrathRTTouchContract.STICK_RADIUS;
    public static final float AUTORUN_X = CONTROL_18_X, AUTORUN_Y = CONTROL_18_Y, AUTORUN_RADIUS = WrathRTTouchContract.AUTORUN_RADIUS;
    public static final float AUTORUN_HIT_RADIUS = 34f;
    public static final float WALK_X = CONTROL_31_X, WALK_Y = CONTROL_31_Y, WALK_RADIUS = WrathRTTouchContract.WALK_RADIUS;
    public static final float TARGET_X = CONTROL_10_X, TARGET_Y = CONTROL_10_Y;
    public static final float JUMP_X = CONTROL_11_X, JUMP_Y = CONTROL_11_Y, UTILITY_RADIUS = 50f;
    public static final float MENU_X = CONTROL_14_X, MENU_Y = CONTROL_14_Y, MENU_RADIUS = 36f;
    public static final float CHAT_X = CONTROL_16_X, CHAT_Y = CONTROL_16_Y, CHAT_RADIUS = 36f;
    public static final float SHEATH_X = CONTROL_33_X, SHEATH_Y = CONTROL_33_Y, SHEATH_RADIUS = WrathRTTouchContract.SHEATH_RADIUS;
    public static final float MAP_X = CONTROL_34_X, MAP_Y = CONTROL_34_Y, MAP_RADIUS = WrathRTTouchContract.MAP_RADIUS;
    public static final float BANK_A_X = CONTROL_12_X-40f, BANK_B_X = CONTROL_12_X+40f, BANK_Y = CONTROL_12_Y;
    public static final float KEYBOARD_X = 1484f, SYSTEM_MENU_X = 1610f;
    public static final float TOOLBAR_Y = 40f, TOOLBAR_HALF_WIDTH = 54f, TOOLBAR_HALF_HEIGHT = 28f;
    public static final float TRACKER_LEFT = 1352f, TRACKER_TOP = 250f;
    public static final float TRACKER_RIGHT = WIDTH, TRACKER_BOTTOM = 450f;
    static final float VIRTUAL_CAMERA_X = 1502f, VIRTUAL_CAMERA_Y = 500f;
    static final float VIRTUAL_CAMERA_RADIUS = 46f;
    public static final float MENU_LEFT = 112f, MENU_TOP = 260f, MENU_RIGHT = 472f, MENU_BOTTOM = 800f;
    public static final float STRIP_LEFT = WrathRTTouchContract.STRIP_LEFT, STRIP_TOP = WrathRTTouchContract.STRIP_TOP, STRIP_CELL_SIZE = WrathRTTouchContract.STRIP_CELL_SIZE;
    public static final int STRIP_CELLS = WrathRTTouchContract.STRIP_CELLS, ACTION_COUNT = WrathRTTouchContract.ACTION_COUNT, BASE_ACTION_COUNT = WrathRTTouchContract.BASE_ACTION_COUNT;
    public static final int CONTROL_SLOTS = WrathRTTouchContract.CONTROL_SLOTS, EXPANDED_CONTROL_COUNT = WrathRTTouchContract.EXPANDED_CONTROL_COUNT;
    // F1 is the central spell. F2..F6 follow the fan from bottom left upwards.
    private static final float[][] ACTIONS = {
        {CONTROL_1_X, CONTROL_1_Y, WrathRTTouchContract.actionRadius(0)},
        {0f, 0f, WrathRTTouchContract.actionRadius(1)},
        {0f, 0f, WrathRTTouchContract.actionRadius(2)},
        {0f, 0f, WrathRTTouchContract.actionRadius(3)},
        {0f, 0f, WrathRTTouchContract.actionRadius(4)},
        {0f, 0f, WrathRTTouchContract.actionRadius(5)},
        {CONTROL_7_X, CONTROL_7_Y, WrathRTTouchContract.actionRadius(6)},
        {CONTROL_8_X, CONTROL_8_Y, WrathRTTouchContract.actionRadius(7)},
        {CONTROL_9_X, CONTROL_9_Y, WrathRTTouchContract.actionRadius(8)},
        {0f, 0f, WrathRTTouchContract.actionRadius(9)},
        {0f, 0f, WrathRTTouchContract.actionRadius(10)},
        {0f, 0f, WrathRTTouchContract.actionRadius(11)},
        {0f, 0f, WrathRTTouchContract.actionRadius(12)},
        {0f, 0f, WrathRTTouchContract.actionRadius(13)}
    };
    static {
        for(int i=1;i<=5;i++) {
            double angle=Math.toRadians(FAN_ANGLE+(i-1)*FAN_STEP);
            ACTIONS[i][0]=FAN_X+(float)(FAN_RADIUS*Math.cos(angle));
            ACTIONS[i][1]=FAN_Y+(float)(FAN_RADIUS*Math.sin(angle));
        }
        for(int i=9;i<ACTION_COUNT;i++) {
            double angle=Math.toRadians(FAN_ANGLE+(i-9)*EXTRA_FAN_STEP);
            ACTIONS[i][0]=FAN_X+(float)(EXTRA_FAN_RADIUS*Math.cos(angle));
            ACTIONS[i][1]=FAN_Y+(float)(EXTRA_FAN_RADIUS*Math.sin(angle));
        }
    }

    private WrathRTTouchLayout() {}
    public static float actionX(int index) { return ACTIONS[index][0]; }
    public static float actionY(int index) { return ACTIONS[index][1]; }
    public static float actionRadius(int index) { return ACTIONS[index][2]; }
    public static int actionControlIndex(int index) { return index<9?index:index+16; }

    public static boolean inside(float x, float y) {
        return x >= 0 && x < WIDTH && y >= 0 && y < HEIGHT;
    }
    public static boolean rect(float x, float y, float l, float t, float r, float b) {
        return x >= l && x < r && y >= t && y < b;
    }

    public static boolean circle(float x, float y, float cx, float cy, float radius) {
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy <= radius * radius;
    }

    public static boolean toolbar(float x, float y, float centreX) {
        return Math.abs(x - centreX) <= TOOLBAR_HALF_WIDTH &&
                Math.abs(y - TOOLBAR_Y) <= TOOLBAR_HALF_HEIGHT;
    }

    public static boolean camera(float x, float y) {
        // HUD portraits, left utility column and minimap keep native touch.
        // Joystick/actions/tracker are resolved before the remaining world.
        return rect(x, y, 110f, 155f, WIDTH, HEIGHT) &&
                !rect(x, y, 0f, 405f, 112f, 505f) &&
                !rect(x, y, 1360f, 155f, WIDTH, 250f);
    }
    public static boolean tracker(float x, float y) {
        return rect(x, y, TRACKER_LEFT, TRACKER_TOP, TRACKER_RIGHT, TRACKER_BOTTOM);
    }

    static float virtualCameraScaleX(WrathRTControlGeometry controls) { return controls.x / controls.uiScale; }
    static float virtualCameraScaleY(WrathRTControlGeometry controls) { return controls.y / controls.uiScale; }

    static boolean virtualCamera(WrathRTControlGeometry controls, float x, float y) {
        return virtualCameraOverlapsCircle(controls, x, y, 0);
    }

    static boolean virtualCameraOverlapsCircle(WrathRTControlGeometry controls, float x, float y, float radius) {
        return circle((x - VIRTUAL_CAMERA_X) / virtualCameraScaleX(controls),
                (y - VIRTUAL_CAMERA_Y) / virtualCameraScaleY(controls), 0, 0, VIRTUAL_CAMERA_RADIUS + radius);
    }

    static boolean virtualCameraOverlaps(WrathRTControlGeometry controls, float left, float top, float right, float bottom) {
        float x = Math.max(left, Math.min(VIRTUAL_CAMERA_X, right));
        float y = Math.max(top, Math.min(VIRTUAL_CAMERA_Y, bottom));
        return virtualCamera(controls, x, y);
    }
    public static boolean popup(float x, float y) {
        return rect(x, y, MENU_LEFT, MENU_TOP, MENU_RIGHT, MENU_BOTTOM);
    }
    public static boolean bank(float x, float y) {
        return rect(x, y, CONTROL_12_X-80f, CONTROL_12_Y-36f, CONTROL_12_X+80f, CONTROL_12_Y+36f);
    }
    public static int actionAt(float x, float y) {
        for (int i = 0; i < ACTIONS.length; i++)
            if (circle(x, y, ACTIONS[i][0], ACTIONS[i][1], ACTIONS[i][2])) return i;
        return -1;
    }
}
