package com.winlator.wowmobile.touch;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageButton;

import java.util.function.BooleanSupplier;

/** Explicit touch keyboard access when no live in-game Touch UI is available. */
public final class WrathRTKeyboardButton extends ImageButton {
    private final FrameLayout overlay;
    private final BooleanSupplier available;
    private final WrathRTKeyboardPlacement placement = new WrathRTKeyboardPlacement();
    private final int size, margin, slop;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = this::refresh;
    private int pointer = -1;
    private float downX, downY, startX, startY;
    private boolean dragging, canceled;

    public WrathRTKeyboardButton(Context context, FrameLayout overlay,
            BooleanSupplier available, Runnable open) {
        super(context);
        this.overlay = overlay;
        this.available = available;
        float density = context.getResources().getDisplayMetrics().density;
        size = Math.round(48 * density);
        margin = Math.round(8 * density);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setImageResource(com.winlator.R.drawable.icon_keyboard);
        setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        setImageTintList(ColorStateList.valueOf(0xffe7c77e));
        setContentDescription(com.winlator.wowmobile.ImitoLanguage.label(context,"Keyboard"));
        setTooltipText("Tap a text field, then Keyboard. Drag to move.");
        int padding = Math.round(10 * density);
        setPadding(padding, padding, padding, padding);
        setFocusable(false); // The actual guest editor keeps focus.
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xe618202c);
        background.setCornerRadius(10 * density);
        background.setStroke(Math.max(1, Math.round(density)), 0xffb29a65);
        setBackground(background);
        setVisibility(GONE);
        setOnClickListener(view -> {
            if (available.getAsBoolean() && !imeVisible()) open.run();
        });
        overlay.addView(this, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT));
    }

    public void refresh() {
        boolean visible = isAttachedToWindow() && overlay.getWidth() >= size &&
                overlay.getHeight() >= size && available.getAsBoolean() && !imeVisible();
        int visibility = visible ? VISIBLE : GONE;
        if (getVisibility() != visibility) {
            if (!visible) { pointer = -1; canceled = true; setPressed(false); }
            setVisibility(visibility);
        }
        if (!visible) return;
        WindowInsets window = getRootWindowInsets();
        Insets safe = window == null ? Insets.NONE : window.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        placement.bounds(safe.left + margin, safe.top + margin,
                overlay.getWidth() - safe.right - margin,
                overlay.getHeight() - safe.bottom - margin, size);
        place();
    }

    private boolean imeVisible() {
        WindowInsets window = getRootWindowInsets();
        return window != null && window.isVisible(WindowInsets.Type.ime());
    }

    private void place() {
        if (getX() != placement.x()) setX(placement.x());
        if (getY() != placement.y()) setY(placement.y());
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        // This host button never forwards taps, drags or focus changes to the game.
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            pointer = event.getPointerId(0);
            downX = event.getRawX(); downY = event.getRawY();
            startX = getX(); startY = getY();
            dragging = canceled = false;
            setPressed(true);
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) { canceled = true; setPressed(false); }
        int index = event.findPointerIndex(pointer);
        if (action == MotionEvent.ACTION_MOVE && index >= 0 && !canceled) {
            float dx = event.getRawX(index) - downX, dy = event.getRawY(index) - downY;
            if (Math.hypot(dx, dy) > slop) dragging = true;
            if (dragging) {
                setPressed(false);
                placement.move(startX + dx, startY + dy);
                place();
            }
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean click = action == MotionEvent.ACTION_UP && pointer >= 0 && index >= 0 &&
                    !dragging && !canceled && (event.getFlags() & MotionEvent.FLAG_CANCELED) == 0;
            pointer = -1;
            setPressed(false);
            if (click) performClick();
        }
        return true;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        overlay.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        if (overlay.getViewTreeObserver().isAlive())
            overlay.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
        pointer = -1;
        super.onDetachedFromWindow();
    }
}
