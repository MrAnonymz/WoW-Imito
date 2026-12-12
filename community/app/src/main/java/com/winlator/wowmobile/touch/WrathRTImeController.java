package com.winlator.wowmobile.touch;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowInsetsAnimation;
import android.view.inputmethod.InputMethodManager;
import android.util.Log;
import java.util.List;

/** One remote editor; image and input move together, preserving readable chat text. */
public final class WrathRTImeController {
    public static final String PREF_AUTO_ZOOM = "imito_auto_text_zoom";
    public static final String PREF_AUTO_KEYBOARD = "imito_auto_keyboard";
    private final boolean automaticKeyboard, automaticZoom;
    private final Activity activity;
    private final View container, parent, decor;
    private final WrathRTTouchView editor;
    private final InputMethodManager manager;
    private boolean requested, visible, disposed;
    private WrathRTTouchView.TextField field;
    private long editorRevision = -1;
    private WindowInsets lastInsets;
    private int resizeLogs;
    private final Runnable applyInsets = this::updateInsets;
    private final Rect visibleFrame = new Rect();
    private final int[] location = new int[2];
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = this::updateInsets;

    public WrathRTImeController(Activity activity, View container, View parent, WrathRTTouchView editor,
            boolean automaticKeyboard, boolean automaticZoom) {
        this.automaticKeyboard = automaticKeyboard;
        this.automaticZoom = automaticZoom;
        this.activity = activity;
        this.container = container;
        this.parent = parent;
        decor = activity.getWindow().getDecorView();
        this.editor = editor;
        manager = (InputMethodManager)activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
        activity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING |
                (automaticKeyboard ? 0 : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN));
        parent.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
        // The fullscreen game root replaces system insets with zero. Observe
        // the original window insets before that listener, not its child result.
        decor.setOnApplyWindowInsetsListener((view, insets) -> {
            receiveInsets(insets);
            return view.onApplyWindowInsets(insets);
        });
        if (Build.VERSION.SDK_INT >= 30) {
            decor.setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(
                    WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                @Override public WindowInsets onProgress(WindowInsets insets,
                        List<WindowInsetsAnimation> animations) {
                    // Keep one stable GL surface size during the IME animation.
                    // The target bounds arrive through onApplyWindowInsets.
                    return insets;
                }
                @Override public void onEnd(WindowInsetsAnimation animation) {
                    if ((animation.getTypeMask() & WindowInsets.Type.ime()) != 0)
                        receiveInsets(decor.getRootWindowInsets());
                }
            });
        }
        decor.requestApplyInsets();
        editor.setImeDismissCallback(this::hide);
        editor.setEditorBoundsCallback(() -> {
            if (visible && !disposed) { parent.removeCallbacks(applyInsets); parent.post(applyInsets); }
        });
    }

    private void receiveInsets(WindowInsets insets) {
        if (disposed || insets == null) return;
        lastInsets = insets;
        parent.removeCallbacks(applyInsets);
        parent.post(applyInsets);
    }

    /** Focusing a guest field must still accept a hardware keyboard when auto IME is off. */
    public void showAutomatically() {
        if (automaticKeyboard) show();
        else if (!disposed && editor.isAttachedToWindow()) editor.requestFocus();
    }

    public void show() {
        if (disposed || !editor.isAttachedToWindow()) return;
        editor.releaseAllInputs();
        editor.requestFocus();
        boolean changed = field != editor.getTextField();
        boolean retapped = editorRevision != editor.getEditorRevision();
        field = editor.getTextField();
        editorRevision = editor.getEditorRevision();
        if (requested && !changed && !retapped) return;
        requested = true;
        parent.post(applyInsets);
        if ((changed || retapped) && manager != null) manager.restartInput(editor);
        editor.post(() -> {
            if (requested && !disposed && manager != null)
                manager.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    /** Returns true when Back belongs to the keyboard, without sending guest Escape. */
    public boolean hide() {
        boolean consumed = requested || visible;
        editor.finishImeComposition();
        requested = false;
        if (manager != null) manager.hideSoftInputFromWindow(editor.getWindowToken(), 0);
        if (Build.VERSION.SDK_INT >= 30 && decor.getWindowInsetsController() != null)
            decor.getWindowInsetsController().hide(WindowInsets.Type.ime());
        decor.requestApplyInsets();
        editor.releaseAllInputs();
        return consumed;
    }

    private void updateInsets() {
        if (disposed || parent.getHeight() <= 0) return;
        int obstruction = 0;
        boolean showing = false;
        WindowInsets insets = lastInsets != null ? lastInsets : decor.getRootWindowInsets();
        if (Build.VERSION.SDK_INT >= 30 && insets != null) {
            showing = insets.isVisible(WindowInsets.Type.ime());
            if (showing) obstruction = insets.getInsets(WindowInsets.Type.ime()).bottom;
        }
        else {
            parent.getWindowVisibleDisplayFrame(visibleFrame);
            parent.getLocationOnScreen(location);
            int missing = location[1] + parent.getHeight() - visibleFrame.bottom;
            showing = missing > parent.getHeight() * 0.15f;
            if (showing) obstruction = missing;
        }
        if (visible && !showing) requested = false; // Includes the IME's own dismiss control.
        visible = showing;
        parent.getLocationInWindow(location);
        int height = Build.VERSION.SDK_INT >= 30
                ? WrathRTImeBounds.contentHeight(parent.getHeight(), location[1],
                        decor.getHeight(), obstruction, showing)
                : (obstruction > 0 ? Math.max(1, parent.getHeight() - obstruction)
                        : ViewGroup.LayoutParams.MATCH_PARENT);
        ViewGroup.LayoutParams parameters = container.getLayoutParams();
        // Preserve the full-resolution surface. Android transforms the surface
        // and its input view together, including inverse hit testing. No second
        // render target, GPU readback or guest resolution change is needed.
        boolean focus = showing && obstruction > 0;
        int bottom = 0;
        ViewGroup.MarginLayoutParams margins = parameters instanceof ViewGroup.MarginLayoutParams
                ? (ViewGroup.MarginLayoutParams)parameters : null;
        // A camera cutout must not crop the entire game surface to a rectangle.
        // The immersive window draws edge to edge, including around the hole.
        int safeLeft = 0, safeRight = 0, safeTop = 0;
        boolean changed = margins != null ? margins.bottomMargin != bottom || margins.leftMargin != safeLeft ||
                margins.rightMargin != safeRight || margins.topMargin != safeTop :
                parameters.height != ViewGroup.LayoutParams.MATCH_PARENT;
        if (changed) {
            editor.releaseAllInputs();
            if (margins != null) {
                margins.bottomMargin = bottom;
                margins.leftMargin = safeLeft;
                margins.rightMargin = safeRight;
                margins.topMargin = safeTop;
                parameters.height = ViewGroup.LayoutParams.MATCH_PARENT;
            }
            else parameters.height = ViewGroup.LayoutParams.MATCH_PARENT;
            container.setLayoutParams(parameters);
            if (resizeLogs++ < 12) Log.i("WrathRTIme", "visible=" + showing +
                    " imeBottom=" + obstruction + " contentHeight=" + height +
                    " windowHeight=" + decor.getHeight());
        }
        float[] transform = {1,0,0};
        if (focus) {
            RectF bounds = editor.getEditorBounds();
            transform = WrathRTImeBounds.focusTransform(container.getWidth(),
                    height > 0 ? height : parent.getHeight(), bounds.left, bounds.top, bounds.right, bounds.bottom,
                    16 * activity.getResources().getDisplayMetrics().density, automaticZoom);
        }
        if (container.getScaleX() != transform[0] || container.getTranslationX() != transform[1] ||
                container.getTranslationY() != transform[2]) {
            editor.releaseAllInputs();
            container.setPivotX(0); container.setPivotY(0);
            container.setScaleX(transform[0]); container.setScaleY(transform[0]);
            container.setTranslationX(transform[1]); container.setTranslationY(transform[2]);
        }
    }

    public void dispose() {
        hide();
        container.setScaleX(1); container.setScaleY(1);
        container.setTranslationX(0); container.setTranslationY(0);
        disposed = true;
        editor.setEditorBoundsCallback(null);
        parent.removeCallbacks(applyInsets);
        decor.setOnApplyWindowInsetsListener(null);
        if (Build.VERSION.SDK_INT >= 30) decor.setWindowInsetsAnimationCallback(null);
        if (parent.getViewTreeObserver().isAlive())
            parent.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
    }
}
