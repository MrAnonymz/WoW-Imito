package com.winlator.wowmobile.touch;

import static com.winlator.wowmobile.touch.WrathRTTouchContract.*;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.KeyEvent;
import android.view.KeyCharacterMap;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;

import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XServer;
import com.winlator.wowmobile.WrathRTRenderArea;

import java.util.function.Consumer;
import java.util.function.BooleanSupplier;

/**
 * WrathRT-only mobile layer. Spell visuals remain entirely inside the game addon.
 * The host must release inputs when opening a drawer/dialog and when pausing.
 * Pointer coordinates are local to this view; an explicit viewport must include
 * any renderer translation/zoom. The default fits the complete game screen.
 */
public final class WrathRTTouchView extends View {
    private final MovementGlyphs movementGlyphs;
    public enum TextField { GENERIC, USERNAME, PASSWORD, AUTHENTICATOR, CHARACTER_NAME, CHAT, SCRIPT_MEMORY }
    private final XServer xServer;
    private WrathRTRenderArea renderArea;
    private final WrathRTInputRouter router;
    private final WowGamepadController controller;
    private final RectF viewport = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RadialGradient stickShader = new RadialGradient(-12f, -16f, 60f,
            new int[]{0xD783817A, 0xD9363634, 0xD9181919}, new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP);
    private boolean viewportOverride;
    private boolean playModeAvailable;
    private float viewportOffsetY;
    private float relativeRemainderX, relativeRemainderY;
    private WinHandler cameraHandler;
    private Runnable keyboardCallback, menuCallback;
    private Runnable controllerKeyboardCallback;
    private Consumer<WrathRTInputRouter.Mode> modeChangedListener;
    private long lastExplicitTapAt;
    private boolean hadTextFocus;
    private final WrathRTWorldEditorLease worldEditorLease = new WrathRTWorldEditorLease();
    private TextField textField = TextField.GENERIC;
    private BooleanSupplier imeDismissCallback;
    private int activeTouches, firstTouchId = -1, loginTouchField;
    private int[] pointerIds = new int[16];
    private float touchStartX, touchStartY;
    private boolean touchMoved, movementControlTouch, pendingTextFocus, backConsumed;
    private long loginConfirmedAt = -10000;
    private int glueScreen, tokenAbsentSamples;
    private final WrathRTLoginTap loginTap = new WrathRTLoginTap();
    private int lastLoginTapScreen, lastLoginTapField;
    private long lastTouchUiWorldAt = -10000;
    private Runnable keyboardFallbackRefresh;
    private final WrathRTGlueEditorLease glueEditorLease = new WrathRTGlueEditorLease();
    private final KeyCharacterMap characterMap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
    private final XKeycode[] unicodeKeys = XKeycode.getCustomKeys();
    private int unicodeSlot;
    private WrathRTInputConnection inputConnection;
    private long editorRevision;
    private int batteryPercent = -1;
    private boolean batteryCharging, batteryRegistered;
    private String batteryText = "";
    private final android.graphics.Typeface batteryTypeface =
            android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL);
    private static final int SHOW_STICK=1, SHOW_AUTORUN=2, SHOW_WALK=4, SHOW_NATIVE_STICK=8;
    private static final int CAMERA_HIDDEN = 0, CAMERA_READY = 1, CAMERA_HELD = 2, CAMERA_NATIVE = 4;
    private int visualMovement;
    private boolean watchdogRunning, visualStateKnown, visualAutorun, visualBattery;
    private int visualCamera;
    private float visualStickX, visualStickY;
    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int percent = level < 0 || scale <= 0 ? -1 : Math.max(0, Math.min(100, Math.round(level * 100f / scale)));
            int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
            if (percent != batteryPercent || charging != batteryCharging) {
                boolean wasVisible = batteryVisible();
                batteryPercent = percent;
                batteryCharging = charging;
                batteryText = percent < 0 ? "" : percent + "%";
                if (wasVisible || batteryVisible()) invalidate();
            }
        }
    };
    private final Runnable stateWatchdog = new Runnable() {
        @Override public void run() {
            if (!watchdogRunning) return;
            router.tick(SystemClock.uptimeMillis());
            controller.context(router.getGameState());
            invalidateControlsIfChanged();
            if (keyboardFallbackRefresh != null) keyboardFallbackRefresh.run();
            postDelayed(this, 200);
        }
    };

    public WrathRTTouchView(Context context, XServer xServer) {
        this(context, xServer, STRIP_CELLS);
    }

    /** The client's reserved strip can be wider than the first decodable sample. */
    public WrathRTTouchView(Context context, XServer xServer, int minimumStatusStripCells) {
        super(context);
        if (xServer == null) throw new IllegalArgumentException("XServer is required.");
        statusStripCells = minimumStatusStripCells;
        movementGlyphs = new MovementGlyphs(context.getResources());
        this.xServer = xServer;
        renderArea = new WrathRTRenderArea(0, 0, xServer.screenInfo.width, xServer.screenInfo.height);
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setBackgroundColor(Color.TRANSPARENT);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setContentDescription(com.winlator.wowmobile.ImitoLanguage.label(context,"WoW Imito touch controls"));
        WrathRTInputRouter.Sink sharedSink = new WrathRTInputRouter.Sink() {
            @Override public long pointerWarpSerial() {return xServer.pointer.clientWarpSerial;}
            @Override public void key(XKeycode key, boolean down) {
                if (down) xServer.injectKeyPress(key);
                else xServer.injectKeyRelease(key);
            }
            @Override public void tutorialAction(int action) {
                // The same X keyboard path as movement works with the original
                // clients' DirectInput too; synthetic VK_F13..F16 does not.
                // Temporary guide bindings never replace the native movement.
                if(action<0 || action>3)return;
                XKeycode key=action==0?XKeycode.KEY_F1:action==1?XKeycode.KEY_F2:
                        action==2?XKeycode.KEY_F3:XKeycode.KEY_F4;
                boolean shift=xServer.keyboard.getModifiersMask().isSet(1);
                boolean ctrl=xServer.keyboard.getModifiersMask().isSet(4);
                if(!ctrl)xServer.injectKeyPress(XKeycode.KEY_CTRL_L);
                if(!shift)xServer.injectKeyPress(XKeycode.KEY_SHIFT_L);
                xServer.injectKeyPress(key);
                xServer.injectKeyRelease(key);
                if(!shift)xServer.injectKeyRelease(XKeycode.KEY_SHIFT_L);
                if(!ctrl)xServer.injectKeyRelease(XKeycode.KEY_CTRL_L);
            }

            @Override public void pointer(float x, float y) {
                xServer.injectPointerMove(renderArea.pointerX(x / WrathRTTouchLayout.WIDTH),
                        renderArea.pointerY(y / WrathRTTouchLayout.HEIGHT));
            }

            private float renderDeltaX(float dx) { return dx * renderArea.width / WrathRTTouchLayout.WIDTH; }
            private float renderDeltaY(float dy) { return dy * renderArea.height / WrathRTTouchLayout.HEIGHT; }

            @Override public boolean hasCameraMotion(float dx, float dy) {
                return Math.round(renderDeltaX(dx)) != 0 || Math.round(renderDeltaY(dy)) != 0;
            }

            @Override public void relativePointer(float dx, float dy) {
                relativeRemainderX += renderDeltaX(dx);
                relativeRemainderY += renderDeltaY(dy);
                int ix = Math.round(relativeRemainderX), iy = Math.round(relativeRemainderY);
                relativeRemainderX -= ix;
                relativeRemainderY -= iy;
                if (ix == 0 && iy == 0) return;
                // Camera motion is a delta even when native UI clicks use
                // absolute coordinates. Adding it to the X cursor races WoW's
                // recenter/restore warps and can change pitch on horizontal drags.
                if (cameraHandler != null) {
                    cameraHandler.cameraMove(ix, iy);
                }
                else xServer.injectPointerMoveDelta(ix, iy);
            }

            @Override public void cameraDrag(boolean down) {
                cameraDrag(down, false);
            }

            @Override public void cameraDrag(boolean down, boolean throughUi) {
                relativeRemainderX = relativeRemainderY = 0;
                if (down) {
                    WinHandler handler = xServer.getWinHandler();
                    cameraHandler = handler != null && handler.isReady() ? handler : null;
                }
                if (cameraHandler != null) cameraHandler.cameraDrag(down, throughUi);
                else if (throughUi) key(XKeycode.KEY_KP_DIVIDE, down);
                else button(WrathRTInputRouter.MouseButton.RIGHT, down);
                if (!down) cameraHandler = null;
            }

            @Override public void button(WrathRTInputRouter.MouseButton button, boolean down) {
                Pointer.Button value = button == WrathRTInputRouter.MouseButton.LEFT ?
                        Pointer.Button.BUTTON_LEFT : Pointer.Button.BUTTON_RIGHT;
                if (down) xServer.injectPointerButtonPress(value);
                else xServer.injectPointerButtonRelease(value);
                if (button == WrathRTInputRouter.MouseButton.RIGHT && !down) {
                    relativeRemainderX = relativeRemainderY = 0;
                }
            }

            @Override public void scroll(int ticks) {
                Pointer.Button button = ticks > 0 ? Pointer.Button.BUTTON_SCROLL_UP :
                        Pointer.Button.BUTTON_SCROLL_DOWN;
                // Bound an anomalous event; ordinary touch movement emits a few ticks.
                for (int i = 0; i < Math.min(20, Math.abs(ticks)); i++) {
                    xServer.injectPointerButtonPress(button);
                    xServer.injectPointerButtonRelease(button);
                }
            }

            @Override public void modeChanged(WrathRTInputRouter.Mode mode) {
                invalidate();
                if (modeChangedListener != null) modeChangedListener.accept(mode);
            }

            @Override public void keyboardRequested() {
                requestEditor(TextField.GENERIC);
            }

            @Override public void menuRequested() {
                if (menuCallback != null) menuCallback.run();
                else {
                    xServer.injectKeyPress(XKeycode.KEY_ESC);
                    xServer.injectKeyRelease(XKeycode.KEY_ESC);
                }
            }
        };
        router = new WrathRTInputRouter(sharedSink);
        controller = new WowGamepadController(context, this, sharedSink, () -> {
            router.releaseAll();
            resetGesture();
        }, () -> {
            if (controllerKeyboardCallback != null) controllerKeyboardCallback.run();
            else requestEditor(TextField.GENERIC);
        });
        // Login remains direct-touch until a verified, live addon status arrives.
        router.setPlayModeAvailable(false);
        router.setKeyboardAvailable(false);
    }

    public WrathRTInputRouter.Mode getMode() { return router.getMode(); }
    public boolean isPlayMode() { return getMode() == WrathRTInputRouter.Mode.PLAY; }
    public boolean onControllerKey(KeyEvent event) { return controller.key(event); }
    public boolean onControllerMotion(MotionEvent event) { return controller.motion(event); }
    public boolean onControllerPointer(MotionEvent event, boolean captured) { return controller.pointer(event, captured); }
    public void onControllerCaptureLost() { controller.releaseTouchpad(); }
    @Override public boolean onCapturedPointerEvent(MotionEvent event) {
        return controller.pointer(event, true) || super.onCapturedPointerEvent(event);
    }
    @Override public void onPointerCaptureChange(boolean hasCapture) {
        super.onPointerCaptureChange(hasCapture);
        if (!hasCapture && controller != null) controller.releaseTouchpad();
    }
    public boolean isControllerCursorVisible() { return controller.wantsCursor(); }
    public void setControllerCursorListener(Consumer<Boolean> listener) { controller.setCursorListener(listener); }
    public void setControllerKeyboardCallback(Runnable callback) { controllerKeyboardCallback = callback; }

    public void setMode(WrathRTInputRouter.Mode mode) {
        router.setMode(mode);
        invalidate();
    }

    public void toggleMode() {
        setMode(isPlayMode() ? WrathRTInputRouter.Mode.INTERFACE : WrathRTInputRouter.Mode.PLAY);
    }

    public void setPlayModeAvailable(boolean available) {
        releaseAllInputs();
        playModeAvailable = available;
        router.setPlayModeAvailable(available);
        invalidate();
    }

    public void setKeyboardCallback(Runnable callback) {
        keyboardCallback = callback;
        router.setKeyboardAvailable(callback != null);
        invalidate();
    }
    public void setMenuCallback(Runnable callback) { menuCallback = callback; }
    public void setModeChangedListener(Consumer<WrathRTInputRouter.Mode> listener) {
        modeChangedListener = listener;
    }
    public void setCameraSensitivity(float sensitivity) { router.setCameraSensitivity(sensitivity); }
    public void setVirtualCameraEnabled(boolean enabled) {
        router.setVirtualCameraEnabled(enabled);
        invalidateControlsIfChanged();
    }
    private float[] remoteEditorRect;
    private float[] batteryBounds;
    private long lastEditorTapAt = -10000;
    private boolean multilineEditor;
    private float touchUiScale=1f;
    private float[][] controlPositions;
    private int statusStripCells;
    private boolean expandedSpells, fourWayMovement, walkControl;
    private Runnable editorBoundsCallback;
    public void setEditorBoundsCallback(Runnable callback) { editorBoundsCallback = callback; }
    public void setKeyboardFallbackRefresh(Runnable callback) { keyboardFallbackRefresh = callback; }
    public boolean needsKeyboardFallback() {
        return SystemClock.uptimeMillis() - lastTouchUiWorldAt > 3000;
    }
    public boolean isMultilineEditor() { return multilineEditor; }
    public void acceptGameState(WrathRTGameState state) {
        if (state != null && state.world() && state.fresh(SystemClock.uptimeMillis()))
            lastTouchUiWorldAt = SystemClock.uptimeMillis();
        float[] oldBattery = batteryBounds;
        boolean geometryChanged = false;
        if(state!=null && state.valid && state.stripCells>statusStripCells) {
            statusStripCells=state.stripCells;invalidate();
        }
        if(state!=null && state.valid && (fourWayMovement!=state.fourWayMovement || walkControl!=state.walkControl)) {
            fourWayMovement=state.fourWayMovement;walkControl=state.walkControl;invalidate();
        }
        if(state!=null && state.valid && expandedSpells!=state.expandedSpells) {
            expandedSpells=state.expandedSpells;geometryChanged=true;
        }
        if(state!=null && state.valid && controlPositions!=state.controlPositions) {
            controlPositions=state.controlPositions;geometryChanged=true;invalidate();
        }
        if(state!=null&&state.valid&&touchUiScale!=state.touchScalePercent/100f) {
            touchUiScale=state.touchScalePercent/100f;
            geometryChanged=true;invalidate();
        }
        WrathRTControlGeometry geometry = null;
        if(geometryChanged && viewport.width()>0) {
            geometry=new WrathRTControlGeometry(viewport.width(),viewport.height(),touchUiScale,controlPositions,expandedSpells);
            router.setTouchSlop(ViewConfiguration.get(getContext()).getScaledTouchSlop() *
                    WrathRTTouchLayout.WIDTH / viewport.width());
        }
        router.applyGameState(state,geometry,SystemClock.uptimeMillis());
        controller.context(state);
        batteryBounds = state == null ? null : state.retainBatteryBounds(batteryBounds);
        boolean textFocus = state != null && state.has(WrathRTGameState.TEXT_FOCUS);
        if (state != null && state.valid && !textFocus && editorGlueScreen != 0)
            dismissGlueEditor();
        boolean retappedField = false;
        if (state != null && state.valid) {
            boolean moved = !java.util.Arrays.equals(remoteEditorRect, state.editorRect);
            boolean typeChanged = multilineEditor != state.multilineEditor;
            remoteEditorRect = state.editorRect;
            multilineEditor = state.multilineEditor;
            retappedField = moved && remoteEditorRect != null && lastExplicitTapAt > lastEditorTapAt &&
                    SystemClock.uptimeMillis() - lastExplicitTapAt < 1200;
            if (moved && editorBoundsCallback != null) editorBoundsCallback.run();
            if (textFocus && hadTextFocus && typeChanged)
                requestEditor(state.has(WrathRTGameState.CHAT) ? TextField.CHAT : TextField.GENERIC);
        }
        if (textFocus && (!hadTextFocus || retappedField)) {
            requestEditor(state.has(WrathRTGameState.CHAT) ? TextField.CHAT : TextField.GENERIC);
        }
        if (state != null && state.valid && hadTextFocus && !textFocus &&
                (textField == TextField.CHAT || textField == TextField.GENERIC) &&
                imeDismissCallback != null) imeDismissCallback.getAsBoolean();
        // Brief reload/readback gaps must not dismiss a live editor. Logout can
        // remove the addon before a final unfocused frame reaches Android, so
        // expire only a previously confirmed world editor after a longer gap.
        if (state != null && state.valid) hadTextFocus = textFocus;
        if (worldEditorLease.expired(state != null && state.valid, textFocus,
                textField == TextField.CHAT || textField == TextField.GENERIC,
                SystemClock.uptimeMillis())) {
            hadTextFocus = false;
            pendingTextFocus = false;
            remoteEditorRect = null;
            multilineEditor = false;
            if (imeDismissCallback != null) imeDismissCallback.getAsBoolean();
        }
        if (!java.util.Arrays.equals(oldBattery, batteryBounds)) invalidate();
        invalidateControlsIfChanged();
    }
    public void acceptLoginScreen(int screen, long sampledAt) {
        if (screen != 0) router.clearUnavailableStickGuard();
        loginTap.screenChanged(screen);
        if (screen != lastLoginTapScreen) lastLoginTapScreen = lastLoginTapField = 0;
        glueScreen = screen;
        loginConfirmedAt = screen != 0 ? sampledAt : -10000;
        if (textField == TextField.AUTHENTICATOR) {
            // The in-game Okay/Cancel buttons and a server timeout bypass the
            // Android editor action. Allow transient border misses while typing.
            tokenAbsentSamples = screen == WrathRTLoginProfile.Screen.TOKEN.id ? 0 : tokenAbsentSamples + 1;
            if ((screen != 0 && screen != WrathRTLoginProfile.Screen.TOKEN.id) || tokenAbsentSamples >= 3)
                dismissGlueEditor();
        } else if (glueEditorLease.expired(screen, sampledAt)) {
            // Login via a native button or a hardware Enter bypasses IME DONE.
            // Character selection has no addon signal to close the old editor.
            dismissGlueEditor();
        }
    }
    private void dismissGlueEditor() {
        glueEditorLease.clear();
        pendingTextFocus = false;
        tokenAbsentSamples = 0;
        editorGlueScreen = 0;
        textField = TextField.GENERIC;
        if (imeDismissCallback != null) imeDismissCallback.getAsBoolean();
    }
    private boolean loginFresh(long now) { return now >= loginConfirmedAt && now - loginConfirmedAt <= 900; }
    public TextField getTextField() { return textField; }
    /** Explicit keyboard access before an addon exists (character creation/deletion).
     * The last real field tap supplies the position; no screen or text guessing. */
    public void prepareManualEditor() {
        TextField field = lastLoginTapScreen == glueScreen && lastLoginTapField != 0
                ? loginTextField(lastLoginTapField) : TextField.GENERIC;
        remoteEditorRect = null;
        multilineEditor = false;
        hadTextFocus = false;
        worldEditorLease.expired(false, false, false, SystemClock.uptimeMillis());
        // The caller opens the IME explicitly. Never also queue the automatic
        // callback or change its preference; preserve a verified password type.
        prepareEditor(field);
        pendingTextFocus = false;
    }
    private int editorGlueScreen, editorGlueField;
    /** The actual field in untransformed view coordinates; never reads its text. */
    public RectF getEditorBounds() {
        float left, top, right, bottom;
        if (hadTextFocus && remoteEditorRect != null &&
                (textField == TextField.CHAT || textField == TextField.GENERIC)) {
            left=remoteEditorRect[0]; top=remoteEditorRect[1];
            right=left+remoteEditorRect[2]; bottom=top+remoteEditorRect[3];
        } else if (textField == TextField.CHAT) {
            left = 156f/1672; right = 976f/1672; top = 658f/941; bottom = 720f/941;
        } else if (textField == TextField.SCRIPT_MEMORY || textField == TextField.AUTHENTICATOR ||
                textField == TextField.USERNAME || textField == TextField.PASSWORD || textField == TextField.CHARACTER_NAME) {
            int field=textField==TextField.SCRIPT_MEMORY ? WrathRTLoginProfile.SCRIPT_MEMORY :
                    textField==TextField.AUTHENTICATOR ? WrathRTLoginProfile.AUTHENTICATOR :
                    textField==TextField.USERNAME ? WrathRTLoginProfile.USERNAME :
                    textField==TextField.PASSWORD ? WrathRTLoginProfile.PASSWORD :
                    editorGlueField==WrathRTLoginProfile.SECOND_CHARACTER_NAME ? WrathRTLoginProfile.SECOND_CHARACTER_NAME : WrathRTLoginProfile.CHARACTER_NAME;
            float[] bounds=WrathRTLoginProfile.Screen.fromId(editorGlueScreen).editorBounds(field,viewport.width()/viewport.height());
            left=bounds[0];top=bounds[1];right=bounds[2];bottom=bounds[3];
        } else {
            float x = Math.max(.1f, Math.min(.9f, touchStartX/WrathRTTouchLayout.WIDTH));
            float y = Math.max(.03f, Math.min(.97f, touchStartY/WrathRTTouchLayout.HEIGHT));
            left=x-.1f; right=x+.1f; top=y-.025f; bottom=y+.025f;
        }
        return new RectF(viewport.left+left*viewport.width(), viewport.top+top*viewport.height(),
                viewport.left+right*viewport.width(), viewport.top+bottom*viewport.height());
    }
    public long getEditorRevision() { return editorRevision; }
    public void finishImeComposition() {
        if (inputConnection != null) inputConnection.finishComposingText();
    }
    public void setImeDismissCallback(BooleanSupplier callback) { imeDismissCallback = callback; }
    private void requestEditor(TextField field) {
        prepareEditor(field);
        pendingTextFocus = true;
        if (activeTouches == 0) flushEditorRequest();
    }
    private void prepareEditor(TextField field) {
        tokenAbsentSamples = 0;
        boolean glueField = field == TextField.USERNAME || field == TextField.PASSWORD ||
                field == TextField.CHARACTER_NAME || field == TextField.SCRIPT_MEMORY;
        glueEditorLease.arm(glueField ? glueScreen : 0, SystemClock.uptimeMillis());
        editorGlueScreen = glueScreen;
        editorGlueField = loginTouchField;
        finishImeComposition();
        lastEditorTapAt = lastExplicitTapAt;
        editorRevision++;
        textField = field;
    }
    private static TextField loginTextField(int field) {
        return field == WrathRTLoginProfile.USERNAME ? TextField.USERNAME :
                field == WrathRTLoginProfile.PASSWORD ? TextField.PASSWORD :
                field == WrathRTLoginProfile.AUTHENTICATOR ? TextField.AUTHENTICATOR :
                field == WrathRTLoginProfile.SCRIPT_MEMORY ? TextField.SCRIPT_MEMORY : TextField.CHARACTER_NAME;
    }
    private void flushEditorRequest() {
        if (!pendingTextFocus || keyboardCallback == null) return;
        pendingTextFocus = false;
        releaseInterfaceInputs();
        keyboardCallback.run();
    }
    @Override public boolean onCheckIsTextEditor() { return true; }
    @Override public InputConnection onCreateInputConnection(EditorInfo info) {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS |
                (textField == TextField.PASSWORD ? InputType.TYPE_TEXT_VARIATION_PASSWORD :
                        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        if (textField == TextField.AUTHENTICATOR)
            info.inputType = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        else if (textField == TextField.SCRIPT_MEMORY) info.inputType = InputType.TYPE_CLASS_NUMBER;
        if (multilineEditor && textField == TextField.GENERIC)
            info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE |
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        info.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN |
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING |
                (textField == TextField.USERNAME ? EditorInfo.IME_ACTION_NEXT : EditorInfo.IME_ACTION_DONE);
        if (multilineEditor && textField == TextField.GENERIC)
            info.imeOptions = (info.imeOptions & ~EditorInfo.IME_MASK_ACTION) | EditorInfo.IME_ACTION_NONE;
        info.initialSelStart = info.initialSelEnd = -1;
        if (inputConnection != null) inputConnection.closeConnection();
        inputConnection = new WrathRTInputConnection(this);
        return inputConnection;
    }
    WrathRTTextInput.Sink getTextInputSink() {
        return new WrathRTTextInput.Sink() {
            @Override public void codePoint(int cp) {
                if (cp == '\n' || cp == '\r') { sendImeKey(KeyEvent.KEYCODE_ENTER); return; }
                if (cp == '\t') { sendImeKey(KeyEvent.KEYCODE_TAB); return; }
                if (cp < 32 || cp == 127) return;
                KeyEvent[] events = cp < 128 ? characterMap.getEvents(Character.toChars(cp)) : null;
                if (events != null) {
                    for (KeyEvent event : events) xServer.keyboard.onKeyEvent(event);
                    return;
                }
                int keysym = WrathRTTextInput.xKeysym(cp);
                XKeycode key = null;
                for (XKeycode candidate : unicodeKeys)
                    if (xServer.keyboard.hasKeysym(candidate.id, keysym)) { key = candidate; break; }
                if (key == null) key = unicodeKeys[unicodeSlot++ % unicodeKeys.length];
                xServer.injectKeyPress(key, keysym);
                xServer.injectKeyRelease(key);
            }
            @Override public void backspace() { sendImeKey(KeyEvent.KEYCODE_DEL); }
            @Override public void deleteForward() { sendImeKey(KeyEvent.KEYCODE_FORWARD_DEL); }
        };
    }
    void sendImeKey(int code) {
        sendImeKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        sendImeKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }
    boolean sendImeKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled() && imeDismissCallback != null)
                imeDismissCallback.getAsBoolean();
            return true; // IME Back must never become guest Escape.
        }
        return xServer.keyboard.onKeyEvent(event);
    }
    void onImeEnterKey() {
        if (!(textField == TextField.GENERIC && multilineEditor)) onImeAction(EditorInfo.IME_ACTION_DONE);
    }
    void onImeAction(int action) {
        if (action == EditorInfo.IME_ACTION_NEXT && textField == TextField.USERNAME) {
            // InputConnection has explicitly sent Tab to the verified login
            // field. Reopening the manual keyboard must retain password privacy.
            loginTouchField = WrathRTLoginProfile.PASSWORD;
            lastLoginTapScreen = glueScreen;
            lastLoginTapField = WrathRTLoginProfile.PASSWORD;
            requestEditor(TextField.PASSWORD);
        }
        else if (imeDismissCallback != null) imeDismissCallback.getAsBoolean();
    }
    /** Keep ownership when hiding the IME reroutes key-up to the Activity. */
    public boolean consumeImeBack(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && imeDismissCallback != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
                backConsumed = imeDismissCallback.getAsBoolean();
            if (backConsumed) {
                if (event.getAction() == KeyEvent.ACTION_UP) backConsumed = false;
                return true;
            }
        }
        return false;
    }
    @Override public boolean onKeyPreIme(int keyCode, KeyEvent event) {
        // The Activity's overlay-priority Back callback owns the whole gesture
        // on Android 13+. Pre-IME interception is only the Android 12 fallback.
        if (android.os.Build.VERSION.SDK_INT >= 33) return super.onKeyPreIme(keyCode, event);
        return consumeImeBack(event) || super.onKeyPreIme(keyCode, event);
    }
    public boolean dismissGamePopup() { return router.dismissPopup(); }

    public void setRenderArea(WrathRTRenderArea area) {
        if (area.sameBounds(renderArea)) return;
        releaseAllInputs();
        renderArea = area;
        if (!viewportOverride) fitViewport();
    }

    /** Actual game rectangle, including letterboxing/zoom; view-local physical pixels. */
    public void setViewport(RectF rectangle) {
        if (rectangle == null || rectangle.width() <= 0 || rectangle.height() <= 0 ||
                !Float.isFinite(rectangle.left) || !Float.isFinite(rectangle.top) ||
                !Float.isFinite(rectangle.right) || !Float.isFinite(rectangle.bottom)) {
            throw new IllegalArgumentException("A finite, non-empty viewport is required.");
        }
        if (!viewport.equals(rectangle) || !viewportOverride) releaseInterfaceInputs();
        viewportOverride = true;
        viewport.set(rectangle);
        updateSlop();
        invalidate();
    }

    public void clearViewportOverride() {
        releaseInterfaceInputs();
        viewportOverride = false;
        fitViewport();
    }

    /** Optional renderer translation, in physical pixels, in addition to the base rectangle. */
    public void setViewportOffsetY(float pixels) {
        if (!Float.isFinite(pixels)) return;
        if (pixels != viewportOffsetY) releaseInterfaceInputs();
        viewportOffsetY = pixels;
        invalidate();
    }

    public RectF getViewport() {
        RectF result = new RectF(viewport);
        result.offset(0, viewportOffsetY);
        return result;
    }

    public void releaseAllInputs() {
        router.releaseAll();
        if (controller != null) controller.release();
        resetGesture();
    }
    public boolean secondaryTargetsReady() {
        WrathRTGameState state=router.getGameState();
        return state.fresh(SystemClock.uptimeMillis()) && state.world()
                && !state.has(WrathRTGameState.TEXT_FOCUS) && !state.layoutEditing;
    }
    private void releaseInterfaceInputs() {
        router.releaseForInterface();
        if(controller!=null)controller.release();
        resetGesture();
    }
    private void resetGesture() {
        loginTap.cancel();
        activeTouches = 0;
        firstTouchId = -1;
        movementControlTouch = false;
        pendingTextFocus = false;
        relativeRemainderX = relativeRemainderY = 0;
        invalidateControlsIfChanged();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        releaseAllInputs();
        if (!viewportOverride) fitViewport();
    }

    private void fitViewport() {
        if (getWidth() <= 0 || getHeight() <= 0 ||
                renderArea.width <= 0 || renderArea.height <= 0) return;
        float scale = Math.min(getWidth() / (float)renderArea.width,
                getHeight() / (float)renderArea.height);
        // Match GLRenderer.ViewTransformation's integer viewport exactly.
        float width = (float)Math.ceil(renderArea.width * scale);
        float height = (float)Math.ceil(renderArea.height * scale);
        float left = (int)((getWidth() - renderArea.width * scale) / 2f);
        float bottom = (int)((getHeight() - renderArea.height * scale) / 2f);
        float top = getHeight() - bottom - height;
        viewport.set(left, top, left + width, top + height);
        updateSlop();
        invalidate();
    }

    private void updateSlop() {
        if (viewport.width() > 0) {
            router.setControlGeometry(new WrathRTControlGeometry(viewport.width(), viewport.height(),touchUiScale,controlPositions,expandedSpells));
            router.setTouchSlop(ViewConfiguration.get(getContext()).getScaledTouchSlop() *
                    WrathRTTouchLayout.WIDTH / viewport.width());
        }
    }

    private float designX(float x) { return (x - viewport.left) * WrathRTTouchLayout.WIDTH / viewport.width(); }
    private float designY(float y) { return (y - viewport.top - viewportOffsetY) * WrathRTTouchLayout.HEIGHT / viewport.height(); }

    @Override public boolean onTouchEvent(MotionEvent event) {
        // Keep the host's physical-mouse and IME paths intact.
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return false;
        if (viewport.width() <= 0 || viewport.height() <= 0) return false;
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        long time = event.getEventTime();
        int pointerCount=event.getPointerCount();
        if(pointerIds.length<pointerCount)pointerIds=new int[pointerCount];
        for(int i=0;i<pointerCount;i++)pointerIds[i]=event.getPointerId(i);
        if(action!=MotionEvent.ACTION_DOWN && action!=MotionEvent.ACTION_CANCEL)
            router.synchronizePointers(pointerIds,pointerCount);
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (action == MotionEvent.ACTION_DOWN) {
                controller.releaseForTouch();
                // A direct game click can move the remote caret. Do not replace
                // an earlier composing range at that new caret position.
                finishImeComposition();
                router.cancelTouches();
                resetGesture();
            }
            activeTouches=pointerCount;
            if (action == MotionEvent.ACTION_DOWN) {
                firstTouchId = event.getPointerId(index);
                touchStartX = designX(event.getX(index));
                touchStartY = designY(event.getY(index));
                touchMoved = false;
                lastLoginTapScreen = lastLoginTapField = 0;
                loginTouchField = loginFresh(time) ? WrathRTLoginDetector.fieldAt(glueScreen, touchStartX, touchStartY,viewport.width()/viewport.height()) : 0;
                loginTap.begin(glueScreen, loginTouchField, loginConfirmedAt, time);
            }
            else { touchMoved = true; loginTap.cancel(); }
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            router.down(event.getPointerId(index), designX(event.getX(index)),
                    designY(event.getY(index)), time);
            if (action == MotionEvent.ACTION_DOWN && (router.ownsVirtualCamera(firstTouchId) || router.ownsNativeStick(firstTouchId))) {
                movementControlTouch = true;
                loginTap.cancel();
            }
        }
        else if (action == MotionEvent.ACTION_MOVE) {
            activeTouches=pointerCount;
            // Process the event once; controls never forward it to the generic touchpad.
            for (int i = 0; i < event.getPointerCount(); i++) {
                if (event.getPointerId(i) == firstTouchId &&
                        Math.hypot(designX(event.getX(i)) - touchStartX,
                                designY(event.getY(i)) - touchStartY) > 16) touchMoved = true;
                router.moveContact(event.getPointerId(i), designX(event.getX(i)), designY(event.getY(i)), time);
            }
            // Android delivers all contacts at one timestamp. Measure the pinch
            // once both positions are current, even when their indices change.
            router.finishPointerMoves();
        }
        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            boolean canceled=(event.getFlags() & MotionEvent.FLAG_CANCELED)!=0;
            boolean tap = !canceled && !movementControlTouch && event.getPointerId(index) == firstTouchId && !touchMoved;
            if (tap) lastExplicitTapAt = time;
            if(canceled)router.cancelPointer(event.getPointerId(index));
            else router.up(event.getPointerId(index), designX(event.getX(index)),
                    designY(event.getY(index)), time);
            activeTouches=action==MotionEvent.ACTION_UP?0:Math.max(0,pointerCount-1);
            if(action==MotionEvent.ACTION_UP)router.cancelTouches();
            int completedLoginField = loginTap.finish(glueScreen,
                    WrathRTLoginDetector.fieldAt(glueScreen, designX(event.getX(index)), designY(event.getY(index)),viewport.width()/viewport.height()), time, tap);
            if (completedLoginField != 0) {
                lastLoginTapScreen = glueScreen;
                lastLoginTapField = completedLoginField;
                requestEditor(loginTextField(completedLoginField));
            }
            else if (tap && hadTextFocus && router.getGameState().has(WrathRTGameState.CHAT) &&
                    touchStartX >= 156 && touchStartX <= 976 && touchStartY >= 658 && touchStartY <= 720)
                requestEditor(TextField.CHAT); // Reopen the same focused input after Android Back.
            else if (tap && hadTextFocus && remoteEditorRect != null &&
                    getEditorBounds().contains(event.getX(index), event.getY(index)))
                requestEditor(router.getGameState().has(WrathRTGameState.CHAT) ? TextField.CHAT : TextField.GENERIC);
            if (activeTouches == 0) flushEditorRequest();
            if (action == MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                if (!canceled && !movementControlTouch) performClick();
            }
        }
        else if (action == MotionEvent.ACTION_CANCEL) {
            releaseAllInputs();
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        }
        invalidateControlsIfChanged();
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    public void setControllerSessionFocus(java.util.function.BooleanSupplier focus) { controller.setSessionFocus(focus); }
    public void controllerSessionFocusChanged() { controller.sessionFocusChanged(); }
    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) releaseAllInputs();
    }

    @Override protected void onDetachedFromWindow() {
        controller.detach();
        if (batteryRegistered) { getContext().unregisterReceiver(batteryReceiver); batteryRegistered = false; }
        removeCallbacks(stateWatchdog);
        watchdogRunning = false;
        releaseAllInputs();
        super.onDetachedFromWindow();
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        controller.attach();
        if (!batteryRegistered) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            if (android.os.Build.VERSION.SDK_INT >= 33)
                getContext().registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else getContext().registerReceiver(batteryReceiver, filter);
            batteryRegistered = true;
        }
        updateStateWatchdog();
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        // View construction can invoke this before our router is initialized.
        if (router != null) {
            if (!isShown()) releaseAllInputs();
            updateStateWatchdog();
        }
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (router != null) {
            if (visibility != VISIBLE) releaseAllInputs();
            updateStateWatchdog();
        }
    }

    private void updateStateWatchdog() {
        boolean running = isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE;
        if (running == watchdogRunning) return;
        watchdogRunning = running;
        removeCallbacks(stateWatchdog);
        if (running) postDelayed(stateWatchdog, 200);
    }

    private boolean batteryVisible() {
        if (router == null || batteryBounds == null || batteryPercent < 0) return false;
        WrathRTGameState state = router.getGameState();
        return state.fresh(SystemClock.uptimeMillis()) && state.world() && !state.has(WrathRTGameState.MAP);
    }

    private void invalidateControlsIfChanged() {
        int movement = visibleMovementControls();
        int camera = virtualCameraVisualState();
        boolean stick = (movement & (SHOW_STICK | SHOW_NATIVE_STICK)) != 0;
        boolean autorun = (movement & SHOW_AUTORUN) != 0 && router.isAutoRunning(), battery = batteryVisible();
        float x = stick ? router.getStickX() : 0, y = stick ? router.getStickY() : 0;
        // Repaint local gesture feedback only when its visible state changes.
        if (!visualStateKnown || movement != visualMovement || camera != visualCamera || autorun != visualAutorun ||
                battery != visualBattery || x != visualStickX || y != visualStickY) {
            invalidate();
        }
    }

    private int virtualCameraVisualState() {
        long now = SystemClock.uptimeMillis();
        boolean nativeCamera = router.isNativeCameraVisible(now);
        if (!nativeCamera && !router.isVirtualCameraVisible(now)) return CAMERA_HIDDEN;
        return (nativeCamera ? CAMERA_NATIVE : 0) | (router.isVirtualCameraHeld() ? CAMERA_HELD : CAMERA_READY);
    }

    private int visibleMovementControls() {
        WrathRTGameState state = router.getGameState();
        long now = SystemClock.uptimeMillis();
        if (state.nativeMovementMode) return router.isNativeStickVisible(now) ? SHOW_NATIVE_STICK : 0;
        if (state.layoutEditing || !state.world() || !state.fresh(now)) return 0;
        if (!isPlayMode() && !state.touchPreview && !state.movementControls()) return 0;
        int visible = state.touchPreview || state.hasControlPosition(ID_STICK) ? SHOW_STICK : 0;
        if (state.touchPreview || state.hasControlPosition(ID_AUTORUN)) visible |= SHOW_AUTORUN;
        if (state.walkControl && state.hasControlPosition(ID_WALK)) visible |= SHOW_WALK;
        return visible;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (viewport.width() <= 0 || viewport.height() <= 0) {
            visualStateKnown = false;
            return;
        }
        int movement = visibleMovementControls();
        int camera = virtualCameraVisualState();
        boolean stick = (movement & (SHOW_STICK | SHOW_NATIVE_STICK)) != 0;
        boolean autorun = (movement & SHOW_AUTORUN) != 0 && router.isAutoRunning(), battery = batteryVisible();
        float stickX = stick ? router.getStickX() : 0, stickY = stick ? router.getStickY() : 0;
        canvas.save();
        canvas.translate(viewport.left, viewport.top + viewportOffsetY);
        canvas.scale(viewport.width() / WrathRTTouchLayout.WIDTH,
                viewport.height() / WrathRTTouchLayout.HEIGHT);
        // The renderer reads the addon state before Android composition. Cover
        // its reserved edge pixels so no protocol/debug colours are visible.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.BLACK);
        canvas.drawRect(0, WrathRTTouchLayout.STRIP_TOP - 1,
                statusStripCells * WrathRTTouchLayout.STRIP_CELL_SIZE + 1,
                WrathRTTouchLayout.HEIGHT, paint);
        if (battery) drawBattery(canvas);
        if (stick) drawStick(canvas, (movement & SHOW_NATIVE_STICK) != 0);
        if ((movement & SHOW_AUTORUN) != 0) drawAutorun(canvas);
        if ((movement & SHOW_WALK) != 0) drawWalk(canvas);
        if (camera != CAMERA_HIDDEN) drawVirtualCamera(canvas, (camera & CAMERA_HELD) != 0, (camera & CAMERA_NATIVE) != 0);
        canvas.restore();
        // Cache the state actually drawn, not the earlier invalidation request.
        // A heartbeat may expire while a draw is queued. Otherwise a fresh
        // movement-only packet can match the cached "visible" state forever
        // even though the intervening draw removed the joystick.
        visualStateKnown = true;
        visualMovement = movement; visualCamera = camera; visualAutorun = autorun; visualBattery = battery;
        visualStickX = stickX; visualStickY = stickY;
    }

    private void drawVirtualCamera(Canvas canvas, boolean held, boolean nativeCamera) {
        canvas.save();
        canvas.translate(nativeCamera ? NATIVE_CAMERA_X : WrathRTTouchLayout.VIRTUAL_CAMERA_X,
                nativeCamera ? NATIVE_CAMERA_Y : WrathRTTouchLayout.VIRTUAL_CAMERA_Y);
        if (!nativeCamera) {
            WrathRTControlGeometry controls = router.geometry();
            canvas.scale(WrathRTTouchLayout.virtualCameraScaleX(controls), WrathRTTouchLayout.virtualCameraScaleY(controls));
        }
        float radius = nativeCamera ? NATIVE_CAMERA_RADIUS : WrathRTTouchLayout.VIRTUAL_CAMERA_RADIUS;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(held ? 0xEC332B16 : 0xAD101212);
        canvas.drawCircle(0, 0, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(held ? 0xFFF0CF74 : 0xD9A28D58);
        canvas.drawCircle(0, 0, radius - 1f, paint);
        paint.setStrokeWidth(2.5f);
        canvas.drawRoundRect(-20f, -12f, 19f, 15f, 4f, 4f, paint);
        canvas.drawLine(-10f, -12f, -5f, -17f, paint);
        canvas.drawLine(-5f, -17f, 5f, -17f, paint);
        canvas.drawLine(5f, -17f, 10f, -12f, paint);
        canvas.drawCircle(0, 1.5f, 7f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    private void drawBattery(Canvas canvas) {
        float[] rect = batteryBounds;
        float left = rect[0] * WrathRTTouchLayout.WIDTH, top = rect[1] * WrathRTTouchLayout.HEIGHT;
        float width = rect[2] * WrathRTTouchLayout.WIDTH, height = rect[3] * WrathRTTouchLayout.HEIGHT;
        float size = Math.min(height * .68f, width / 3.8f);
        float y = top + height / 2, x = left + 2;
        int color = batteryPercent <= 15 ? 0xFFFF6F64 : batteryCharging ? 0xFF7BDF8A : 0xFFEDD7A8;
        paint.setColor(color); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(1, size / 12));
        canvas.drawRoundRect(x, y-size*.33f, x+size, y+size*.33f, 2, 2, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(x+size, y-size*.12f, x+size*1.12f, y+size*.12f, paint);
        canvas.drawRect(x+size*.1f, y-size*.23f, x+size*(.1f+.8f*batteryPercent/100f), y+size*.23f, paint);
        paint.setTypeface(batteryTypeface);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(batteryText, x + size * 1.35f,
                y - (paint.ascent() + paint.descent()) / 2, paint);
        paint.setTypeface(null);
    }

    private void drawAutorun(Canvas canvas) {
        float x = WrathRTTouchLayout.AUTORUN_X, y = WrathRTTouchLayout.AUTORUN_Y;
        canvas.save();
        scaleControl(canvas, x, y);
        boolean active = router.isAutoRunning();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(active ? 0xEC332B16 : 0xD9101212);
        canvas.drawCircle(x, y, WrathRTTouchLayout.AUTORUN_RADIUS, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(active ? 0xFFF0CF74 : 0xD9A28D58);
        canvas.drawCircle(x, y, WrathRTTouchLayout.AUTORUN_RADIUS, paint);
        movementGlyphs.draw(canvas, x, y, true);
        paint.setStyle(Paint.Style.FILL);
        if (active) canvas.drawCircle(x, y+19f, 2f, paint);
        canvas.restore();
    }

    private void scaleControl(Canvas canvas, float x, float y) {
        float sx = viewport.width() / WrathRTTouchLayout.WIDTH, sy = viewport.height() / WrathRTTouchLayout.HEIGHT;
        float scale = Math.min(sx, sy);
        WrathRTControlGeometry geometry=router.geometry();
        canvas.translate(geometry.centerX(x,y)-x,geometry.centerY(x,y)-y);
        float factor=geometry.controlScale(x,y);
        canvas.scale(scale / sx * touchUiScale*factor, scale / sy * touchUiScale*factor, x, y);
    }

    private void drawStick(Canvas canvas, boolean nativeStick) {
        float x = nativeStick ? NATIVE_STICK_X : WrathRTTouchLayout.STICK_X;
        float y = nativeStick ? NATIVE_STICK_Y : WrathRTTouchLayout.STICK_Y;
        float radius = nativeStick ? NATIVE_STICK_RADIUS : WrathRTTouchLayout.STICK_RADIUS;
        canvas.save();
        if (!nativeStick) {
            canvas.translate(router.geometry().stickCenterX()-x,router.geometry().stickCenterY()-y);
            canvas.scale(router.geometry().stickScaleX(),router.geometry().stickScaleY(),x,y);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55201D19);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(0xB8958255);
        canvas.drawCircle(x, y, radius - 2f, paint);
        paint.setColor(0x554D4536);
        canvas.drawCircle(x, y, radius * 0.72f, paint);
        paint.setStyle(Paint.Style.FILL);
        float knobX=router.getStickX(),knobY=router.getStickY();
        if(fourWayMovement) {
            // The full-size stick remains the touch target. Only the knob and
            // movement snap to an axis; no small arrow buttons to aim for.
            if(Math.abs(knobX-x)>Math.abs(knobY-y)) knobY=y;
            else knobX=x;
        }
        float knobRadius = nativeStick ? radius * .42f : 43f;
        if (nativeStick) {
            // Keep the knob within the footprint checked against the native HUD.
            float travel = (radius - knobRadius - 2f) / radius;
            knobX = x + (knobX - x) * travel;
            knobY = y + (knobY - y) * travel;
        }
        canvas.translate(knobX, knobY);
        paint.setShader(stickShader);
        canvas.drawCircle(0, 0, knobRadius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0xD6BCAD8C);
        canvas.drawCircle(0, 0, knobRadius, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    private void drawWalk(Canvas canvas) {
        float x=WrathRTTouchLayout.WALK_X,y=WrathRTTouchLayout.WALK_Y;
        canvas.save();scaleControl(canvas,x,y);
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xD9101212);
        canvas.drawCircle(x,y,WrathRTTouchLayout.WALK_RADIUS,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);paint.setColor(0xD9A28D58);
        canvas.drawCircle(x,y,WrathRTTouchLayout.WALK_RADIUS,paint);
        movementGlyphs.draw(canvas, x, y, false);
        canvas.restore();
    }

    private void drawUtility(Canvas canvas, float x, float y, String label) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x77202C38);
        canvas.drawCircle(x, y, WrathRTTouchLayout.UTILITY_RADIUS, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(0x909CBAC7);
        canvas.drawCircle(x, y, WrathRTTouchLayout.UTILITY_RADIUS, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xEAF0F5F8);
        paint.setTextSize(17f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
    }

    private void drawToolbar(Canvas canvas, float x, String text, boolean mode) {
        float y = WrathRTTouchLayout.TOOLBAR_Y;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(mode ? 0xAD1D3445 : 0x78202C38);
        canvas.drawRoundRect(x - WrathRTTouchLayout.TOOLBAR_HALF_WIDTH,
                y - WrathRTTouchLayout.TOOLBAR_HALF_HEIGHT,
                x + WrathRTTouchLayout.TOOLBAR_HALF_WIDTH,
                y + WrathRTTouchLayout.TOOLBAR_HALF_HEIGHT, 18f, 18f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f);
        paint.setColor(mode ? 0xB6C5B98F : 0x709CBAC7);
        canvas.drawRoundRect(x - WrathRTTouchLayout.TOOLBAR_HALF_WIDTH,
                y - WrathRTTouchLayout.TOOLBAR_HALF_HEIGHT,
                x + WrathRTTouchLayout.TOOLBAR_HALF_WIDTH,
                y + WrathRTTouchLayout.TOOLBAR_HALF_HEIGHT, 18f, 18f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xF0E8F0F5);
        paint.setTextSize(18f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
    }
}
