package com.winlator.wowmobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/** Small startup heartbeat, including devices with system animations disabled. */
public final class WrathRTLoadingView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ring = new RectF();

    public WrathRTLoadingView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        float inset = size * .13f;
        ring.set((getWidth()-size)/2 + inset, (getHeight()-size)/2 + inset,
                (getWidth()+size)/2 - inset, (getHeight()+size)/2 - inset);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, size * .045f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0x403F5365);
        canvas.drawOval(ring, paint);
        paint.setColor(0xFFE2C98D);
        float angle = (SystemClock.uptimeMillis() % 1400L) * (360f / 1400f);
        canvas.drawArc(ring, angle, 95f, false, paint);
        if (isShown() && getWindowVisibility() == VISIBLE) postInvalidateDelayed(33);
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) invalidate();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
    }
}
