package com.winlator.wowmobile.touch;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import com.winlator.R;

/** Shared movement artwork; the touch view draws the surrounding state ring. */
final class MovementGlyphs {
    private final Bitmap walk;
    private final Bitmap autorun;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds = new RectF();

    MovementGlyphs(Resources resources) {
        walk = BitmapFactory.decodeResource(resources, R.drawable.imito_walk);
        autorun = BitmapFactory.decodeResource(resources, R.drawable.imito_autorun);
    }

    void draw(Canvas canvas, float x, float y, boolean automatic) {
        bounds.set(x - 24f, y - 24f, x + 24f, y + 24f);
        canvas.drawBitmap(automatic ? autorun : walk, null, bounds, paint);
    }
}
