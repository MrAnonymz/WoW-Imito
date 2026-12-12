package com.winlator.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.input.InputManager;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.winlator.core.AppUtils;
import com.winlator.math.Mathf;
import com.winlator.math.XForm;
import com.winlator.renderer.ViewTransformation;
import com.winlator.winhandler.MouseEventFlags;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XServer;
import com.winlator.wowmobile.WrathRTRenderArea;

public class TouchpadView extends View implements View.OnCapturedPointerListener, InputManager.InputDeviceListener {
    private static final byte MAX_FINGERS = 4;
    private static final short MAX_TWO_FINGERS_SCROLL_DISTANCE = 350;
    public static final byte MAX_TAP_TRAVEL_DISTANCE = 10;
    public static final short MAX_TAP_MILLISECONDS = 200;
    public static final float CURSOR_ACCELERATION = 1.5f;
    public static final byte CURSOR_ACCELERATION_THRESHOLD = 6;
    private final Finger[] fingers = new Finger[MAX_FINGERS];
    private byte numFingers = 0;
    private float sensitivity = 1.0f;
    private Finger mouseMoveFinger = null;
    private boolean pointerButtonLeftEnabled = true;
    private boolean pointerButtonRightEnabled = true;
    private boolean moveCursorToTouchpoint = false;
    private Finger fingerPointerButtonLeft;
    private Finger fingerPointerButtonRight;
    private float scrollAccumY = 0;
    private boolean scrolling = false;
    private final XServer xServer;
    private Runnable fourFingersTapCallback;
    private final float[] xform = XForm.getInstance();
    private WrathRTRenderArea wrathrtRenderArea;
    private java.util.function.Predicate<MotionEvent> controllerCapturedPointer;
    private Runnable controllerCaptureLost;
    private static final int NO_MOUSE_DEVICE = Integer.MIN_VALUE;
    private static final int FALLBACK_PRIMARY = 4;
    private final java.util.Map<Integer, Integer> externalMouseButtons = new java.util.HashMap<>();
    private int externalCursorDevice = NO_MOUSE_DEVICE;
    private final InputManager inputManager;
    private java.util.function.Consumer<Boolean> externalMouseCursor;
    private boolean externalMouseCursorVisible;

    public void setExternalMouseCursorListener(java.util.function.Consumer<Boolean> listener) {
        externalMouseCursor = listener;
    }

    public void hideExternalMouseCursor() {
        externalCursorDevice = NO_MOUSE_DEVICE;
        externalMouseCursor(false);
    }

    private void updateExternalMouseCursor(int device, boolean visible) {
        externalCursorDevice = visible ? device : NO_MOUSE_DEVICE;
        externalMouseCursor(visible);
    }

    private void externalMouseCursor(boolean visible) {
        if (externalMouseCursorVisible == visible) return;
        externalMouseCursorVisible = visible;
        if (externalMouseCursor != null) externalMouseCursor.accept(visible);
    }

    public void setControllerCapturedPointer(java.util.function.Predicate<MotionEvent> handler, Runnable lost) {
        controllerCapturedPointer = handler; controllerCaptureLost = lost;
        setOnCapturedPointerListener(this);
    }

    @Override public void onPointerCaptureChange(boolean hasCapture) {
        super.onPointerCaptureChange(hasCapture);
        if (!hasCapture) {
            releaseExternalMouseButtons();
            if (controllerCaptureLost != null) controllerCaptureLost.run();
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) releaseExternalMouseButtons();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (inputManager != null) inputManager.registerInputDeviceListener(this, null);
    }

    @Override protected void onDetachedFromWindow() {
        if (inputManager != null) inputManager.unregisterInputDeviceListener(this);
        releaseExternalMouseButtons();
        cancelTouchButtons();
        super.onDetachedFromWindow();
    }

    @Override public void onInputDeviceAdded(int deviceId) { }
    @Override public void onInputDeviceChanged(int deviceId) { }

    @Override public void onInputDeviceRemoved(int deviceId) {
        releaseExternalMouseDevice(deviceId);
    }

    private void releaseExternalMouseDevice(int deviceId) {
        if (externalMouseButtons.remove(deviceId) != null)
            xServer.releaseExternalMouseButtons(deviceId);
        if (externalCursorDevice == deviceId) hideExternalMouseCursor();
    }

    private static boolean isExternalMouse(MotionEvent event) {
        return event.isFromSource(InputDevice.SOURCE_MOUSE) ||
                event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE);
    }

    private void updateExternalMouseButtons(int device, int previous, int next) {
        int changed = previous ^ next;
        if ((changed & MotionEvent.BUTTON_PRIMARY) != 0)
            xServer.injectExternalMouseButton(device, Pointer.Button.BUTTON_LEFT,
                    (next & MotionEvent.BUTTON_PRIMARY) != 0);
        if ((changed & MotionEvent.BUTTON_SECONDARY) != 0)
            xServer.injectExternalMouseButton(device, Pointer.Button.BUTTON_RIGHT,
                    (next & MotionEvent.BUTTON_SECONDARY) != 0);
        if (next == 0) externalMouseButtons.remove(device);
        else externalMouseButtons.put(device, next);
    }

    private void releaseExternalMouseButtons() {
        for (int device : externalMouseButtons.keySet()) xServer.releaseExternalMouseButtons(device);
        externalMouseButtons.clear();
        hideExternalMouseCursor();
    }

    public void setWrathRTRenderArea(WrathRTRenderArea area) {
        wrathrtRenderArea = area;
        if (getWidth() > 0 && getHeight() > 0)
            updateXform(getWidth(), getHeight(), area.width, area.height);
    }

    public TouchpadView(Context context, XServer xServer, boolean capturePointerOnExternalMouse) {
        super(context);
        this.xServer = xServer;
        inputManager = context.getSystemService(InputManager.class);
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setBackground(createTransparentBackground());
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(false);
        updateXform(AppUtils.getScreenWidth(), AppUtils.getScreenHeight(), xServer.screenInfo.width, xServer.screenInfo.height);

        if (capturePointerOnExternalMouse) {
            setOnCapturedPointerListener(this);
            setOnClickListener(view -> requestPointerCapture());
        }
    }

    private static StateListDrawable createTransparentBackground() {
        StateListDrawable stateListDrawable = new StateListDrawable();
        ColorDrawable focusedDrawable = new ColorDrawable(Color.TRANSPARENT);
        ColorDrawable defaultDrawable = new ColorDrawable(Color.TRANSPARENT);

        stateListDrawable.addState(new int[]{android.R.attr.state_focused}, focusedDrawable);
        stateListDrawable.addState(new int[0], defaultDrawable);
        return stateListDrawable;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateXform(w, h, xServer.screenInfo.width, xServer.screenInfo.height);
    }

    private void updateXform(int outerWidth, int outerHeight, int innerWidth, int innerHeight) {
        if (wrathrtRenderArea != null) {
            innerWidth = wrathrtRenderArea.width;
            innerHeight = wrathrtRenderArea.height;
            ViewTransformation fitted = new ViewTransformation();
            fitted.update(outerWidth, outerHeight, innerWidth, innerHeight);
            boolean fullscreen = xServer.getRenderer().isFullscreen();
            float sx = fullscreen ? (float)innerWidth / outerWidth : 1f / fitted.aspect;
            float sy = fullscreen ? (float)innerHeight / outerHeight : 1f / fitted.aspect;
            int top = outerHeight - fitted.viewOffsetY - fitted.viewHeight;
            XForm.makeTransform(xform, wrathrtRenderArea.x - (fullscreen ? 0 : fitted.viewOffsetX) * sx,
                    wrathrtRenderArea.y - (fullscreen ? 0 : top) * sy, sx, sy, 0);
            return;
        }
        ViewTransformation viewTransformation = new ViewTransformation();
        viewTransformation.update(outerWidth, outerHeight, innerWidth, innerHeight);

        float invAspect = 1.0f / viewTransformation.aspect;
        if (!xServer.getRenderer().isFullscreen()) {
            XForm.makeTranslation(xform, -viewTransformation.viewOffsetX, -viewTransformation.viewOffsetY);
            XForm.scale(xform, invAspect, invAspect);
        }
        else XForm.makeScale(xform, invAspect, invAspect);
    }

    private class Finger {
        private int x;
        private int y;
        private final int startX;
        private final int startY;
        private int lastX;
        private int lastY;
        private final long touchTime;

        public Finger(float x, float y) {
            float[] transformedPoint = XForm.transformPoint(xform, x, y);
            this.x = this.startX = this.lastX = (int)transformedPoint[0];
            this.y = this.startY = this.lastY = (int)transformedPoint[1];
            touchTime = System.currentTimeMillis();
        }

        public void update(float x, float y) {
            lastX = this.x;
            lastY = this.y;
            float[] transformedPoint = XForm.transformPoint(xform, x, y);
            this.x = (int)transformedPoint[0];
            this.y = (int)transformedPoint[1];
        }

        private int deltaX() {
            float dx = (x - lastX) * sensitivity;
            if (Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD) {
                dx *= CURSOR_ACCELERATION;
            }
            return Mathf.roundPoint(dx);
        }

        private int deltaY() {
            float dy = (y - lastY) * sensitivity;
            if (Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD) {
                dy *= CURSOR_ACCELERATION;
            }
            return Mathf.roundPoint(dy);
        }

        private boolean isTap() {
            return (System.currentTimeMillis() - touchTime) < MAX_TAP_MILLISECONDS && travelDistance() < MAX_TAP_TRAVEL_DISTANCE;
        }

        private float travelDistance() {
            return (float)Math.hypot(x - startX, y - startY);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int actionMasked = event.getActionMasked();
        if (isExternalMouse(event) && (actionMasked == MotionEvent.ACTION_DOWN ||
                actionMasked == MotionEvent.ACTION_MOVE || actionMasked == MotionEvent.ACTION_UP ||
                actionMasked == MotionEvent.ACTION_CANCEL)) {
            onExternalMouseEvent(event);
            return true;
        }
        int actionIndex = event.getActionIndex();
        int pointerId = event.getPointerId(actionIndex);
        if (pointerId >= MAX_FINGERS) return true;

        switch (actionMasked) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return true;
                scrollAccumY = 0;
                scrolling = false;
                fingers[pointerId] = new Finger(event.getX(actionIndex), event.getY(actionIndex));
                numFingers++;
                break;
            case MotionEvent.ACTION_MOVE:
                for (byte i = 0; i < MAX_FINGERS; i++) {
                    if (fingers[i] != null) {
                        int pointerIndex = event.findPointerIndex(i);
                        if (pointerIndex >= 0) {
                            fingers[i].update(event.getX(pointerIndex), event.getY(pointerIndex));
                            handleFingerMove(fingers[i]);
                        }
                        else {
                            handleFingerUp(fingers[i]);
                            fingers[i] = null;
                            numFingers--;
                        }
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (fingers[pointerId] != null) {
                    fingers[pointerId].update(event.getX(actionIndex), event.getY(actionIndex));
                    handleFingerUp(fingers[pointerId]);
                    fingers[pointerId] = null;
                    numFingers--;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelTouchButtons();
                for (byte i = 0; i < MAX_FINGERS; i++) fingers[i] = null;
                numFingers = 0;
                break;
        }

        return true;
    }

    private void handleFingerUp(Finger finger1) {
        switch (numFingers) {
            case 1:
                if (finger1.isTap()) {
                    if (moveCursorToTouchpoint) xServer.injectPointerMove(finger1.x, finger1.y);
                    pressPointerButtonLeft(finger1);
                }
                break;
            case 2:
                Finger finger2 = findSecondFinger(finger1);
                if (finger2 != null && finger1.isTap()) pressPointerButtonRight(finger1);
                break;
            case 4:
                if (fourFingersTapCallback != null) {
                    for (byte i = 0; i < 4; i++) {
                        if (fingers[i] != null && !fingers[i].isTap()) return;
                    }
                    fourFingersTapCallback.run();
                }
                break;
        }

        releasePointerButtonLeft(finger1);
        releasePointerButtonRight(finger1);
    }

    private void handleFingerMove(Finger finger1) {
        if (!isEnabled()) return;
        boolean skipPointerMove = false;

        Finger finger2 = numFingers == 2 ? findSecondFinger(finger1) : null;
        if (finger2 != null) {
            final float resolutionScale = 1000.0f / Math.min(xServer.screenInfo.width, xServer.screenInfo.height);
            float currDistance = (float)Math.hypot(finger1.x - finger2.x, finger1.y - finger2.y) * resolutionScale;

            if (currDistance < MAX_TWO_FINGERS_SCROLL_DISTANCE) {
                scrollAccumY += ((finger1.y + finger2.y) * 0.5f) - (finger1.lastY + finger2.lastY) * 0.5f;

                if (scrollAccumY < -100) {
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_DOWN);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_DOWN);
                    scrollAccumY = 0;
                }
                else if (scrollAccumY > 100) {
                    xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
                    xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP);
                    scrollAccumY = 0;
                }
                scrolling = true;
            }
            else if (finger2.travelDistance() < MAX_TAP_TRAVEL_DISTANCE) {
                skipPointerMove = pressPointerButtonLeft(finger1);
            }
        }

        if (!scrolling && numFingers <= 2 && !skipPointerMove) {
            if (moveCursorToTouchpoint && numFingers == 1) {
                xServer.injectPointerMove(finger1.x, finger1.y);
            }
            else {
                int dx = finger1.deltaX();
                int dy = finger1.deltaY();

                WinHandler winHandler = xServer.getWinHandler();
                if (xServer.isRelativeMouseMovement()) {
                    winHandler.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
                }
                else xServer.injectPointerMoveDelta(dx, dy);
            }
        }
    }

    public void mouseMove(float x, float y, int action) {
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mouseMoveFinger = new Finger(x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (mouseMoveFinger != null) {
                    mouseMoveFinger.update(x, y);
                    handleFingerMove(mouseMoveFinger);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mouseMoveFinger = null;
                break;
        }
    }

    private Finger findSecondFinger(Finger finger) {
        for (byte i = 0; i < MAX_FINGERS; i++) {
            if (fingers[i] != null && fingers[i] != finger) return fingers[i];
        }
        return null;
    }

    private boolean pressPointerButtonLeft(Finger finger) {
        if (isEnabled() && pointerButtonLeftEnabled &&
                xServer.tryPressPrimaryPointerButton(Pointer.Button.BUTTON_LEFT)) {
            fingerPointerButtonLeft = finger;
            return true;
        }
        return false;
    }

    private void pressPointerButtonRight(Finger finger) {
        if (isEnabled() && pointerButtonRightEnabled &&
                xServer.tryPressPrimaryPointerButton(Pointer.Button.BUTTON_RIGHT)) {
            fingerPointerButtonRight = finger;
        }
    }

    private void releasePointerButtonLeft(final Finger finger) {
        if (finger == fingerPointerButtonLeft) {
            postDelayed(() -> {
                if (finger != fingerPointerButtonLeft) return;
                xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT);
                fingerPointerButtonLeft = null;
            }, 30);
        }
    }

    private void releasePointerButtonRight(final Finger finger) {
        if (finger == fingerPointerButtonRight) {
            postDelayed(() -> {
                if (finger != fingerPointerButtonRight) return;
                xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT);
                fingerPointerButtonRight = null;
            }, 30);
        }
    }

    private void cancelTouchButtons() {
        if (fingerPointerButtonLeft != null) {
            fingerPointerButtonLeft = null;
            xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT);
        }
        if (fingerPointerButtonRight != null) {
            fingerPointerButtonRight = null;
            xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT);
        }
    }

    public void setSensitivity(float sensitivity) {
        this.sensitivity = sensitivity;
    }

    public boolean isPointerButtonLeftEnabled() {
        return pointerButtonLeftEnabled;
    }

    public void setPointerButtonLeftEnabled(boolean pointerButtonLeftEnabled) {
        this.pointerButtonLeftEnabled = pointerButtonLeftEnabled;
    }

    public boolean isPointerButtonRightEnabled() {
        return pointerButtonRightEnabled;
    }

    public void setPointerButtonRightEnabled(boolean pointerButtonRightEnabled) {
        this.pointerButtonRightEnabled = pointerButtonRightEnabled;
    }

    public void setFourFingersTapCallback(Runnable fourFingersTapCallback) {
        this.fourFingersTapCallback = fourFingersTapCallback;
    }

    public boolean isMoveCursorToTouchpoint() {
        return moveCursorToTouchpoint;
    }

    public void setMoveCursorToTouchpoint(boolean moveCursorToTouchpoint) {
        this.moveCursorToTouchpoint = moveCursorToTouchpoint;
    }

    private void moveExternalMouse(MotionEvent event) {
        float[] point = XForm.transformPoint(xform, event.getX(), event.getY());
        xServer.injectPointerMove((int)point[0], (int)point[1]);
    }

    private void moveExternalMouseRelative(MotionEvent event) {
        float dx = event.getX() * sensitivity;
        if (Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD) dx *= CURSOR_ACCELERATION;

        float dy = event.getY() * sensitivity;
        if (Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD) dy *= CURSOR_ACCELERATION;

        xServer.injectPointerMoveDelta(Mathf.roundPoint(dx), Mathf.roundPoint(dy));
    }

    public boolean onExternalMouseEvent(MotionEvent event) {
        if (!isExternalMouse(event)) return false;
        int device = event.getDeviceId();
        int heldButtons = externalMouseButtons.getOrDefault(device, 0);
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            releaseExternalMouseDevice(device);
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP && (heldButtons & FALLBACK_PRIMARY) != 0) {
            updateExternalMouseButtons(device, heldButtons, heldButtons & ~(MotionEvent.BUTTON_PRIMARY | FALLBACK_PRIMARY));
            return true;
        }
        boolean handled = false;
        if (isEnabled()) {
            int actionButton = event.getActionButton();
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    // Some Android mouse streams only send DOWN/UP without button state.
                    // Hardware events with a button state still use BUTTON_PRESS/RELEASE.
                    if (event.getButtonState() == 0 && (heldButtons & MotionEvent.BUTTON_PRIMARY) == 0) {
                        if (!event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE))
                            moveExternalMouse(event);
                        updateExternalMouseButtons(device, heldButtons, heldButtons | MotionEvent.BUTTON_PRIMARY | FALLBACK_PRIMARY);
                        handled = true;
                    }
                    break;
                case MotionEvent.ACTION_BUTTON_PRESS:
                    if (actionButton == MotionEvent.BUTTON_PRIMARY) {
                        updateExternalMouseButtons(device, heldButtons,
                                (heldButtons | MotionEvent.BUTTON_PRIMARY) & ~FALLBACK_PRIMARY);
                    }
                    else if (actionButton == MotionEvent.BUTTON_SECONDARY) {
                        updateExternalMouseButtons(device, heldButtons, heldButtons | MotionEvent.BUTTON_SECONDARY);
                    }
                    handled = true;
                    break;
                case MotionEvent.ACTION_BUTTON_RELEASE:
                    if (actionButton == MotionEvent.BUTTON_PRIMARY) {
                        if ((heldButtons & MotionEvent.BUTTON_PRIMARY) == 0) return true;
                        updateExternalMouseButtons(device, heldButtons, heldButtons & ~(MotionEvent.BUTTON_PRIMARY | FALLBACK_PRIMARY));
                    }
                    else if (actionButton == MotionEvent.BUTTON_SECONDARY) {
                        if ((heldButtons & MotionEvent.BUTTON_SECONDARY) == 0) return true;
                        updateExternalMouseButtons(device, heldButtons, heldButtons & ~MotionEvent.BUTTON_SECONDARY);
                    }
                    handled = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_HOVER_MOVE:
                    if (event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE)) moveExternalMouseRelative(event);
                    else moveExternalMouse(event);
                    handled = true;
                    break;
                case MotionEvent.ACTION_SCROLL:
                    float scrollY = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                    if (scrollY <= -1.0f) {
                        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_DOWN);
                        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_DOWN);
                    }
                    else if (scrollY >= 1.0f) {
                        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
                        xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP);
                    }
                    handled = true;
                    break;
            }
        }
        if (handled) updateExternalMouseCursor(device, hasPointerCapture() ||
                event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE));
        return handled;
    }

    public float[] computeDeltaPoint(float lastX, float lastY, float x, float y) {
        final float[] result = {0, 0};

        XForm.transformPoint(xform, lastX, lastY, result);
        lastX = result[0];
        lastY = result[1];

        XForm.transformPoint(xform, x, y, result);
        x = result[0];
        y = result[1];

        result[0] = x - lastX;
        result[1] = y - lastY;
        return result;
    }

    @Override
    public boolean onCapturedPointer(View view, MotionEvent event) {
        if (controllerCapturedPointer != null && controllerCapturedPointer.test(event)) {
            hideExternalMouseCursor();return true;
        }
        if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (!isEnabled()) return true;
            if (isExternalMouse(event)) updateExternalMouseCursor(event.getDeviceId(), true);
            moveExternalMouseRelative(event);
            return true;
        }
        else {
            event.setSource(event.getSource() | InputDevice.SOURCE_MOUSE);
            return onExternalMouseEvent(event);
        }
    }
}
