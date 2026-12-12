/* X11 window graphics adapted from ashmerra/wehavephones (MIT).
 * Copyright (c) 2023 BrunoSX; Copyright (c) 2026 ashmerra.
 * License: assets/wrathrt/forever/THIRD-PARTY.txt. */
package com.winlator.xserver;

import android.graphics.Bitmap;

import androidx.annotation.Nullable;

import com.winlator.core.Callback;
import com.winlator.math.Mathf;
import com.winlator.renderer.GPUImage;
import com.winlator.renderer.Texture;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Consumer;

public class Drawable extends XResource {
    public final short width;
    public final short height;
    public final Visual visual;
    private volatile Texture texture = new Texture(this);
    private volatile Window textureSource;
    private volatile Consumer<Runnable> nativeUploadQueue;
    private ByteBuffer data;
    private boolean useSharedData;
    private Runnable onDrawListener;
    private boolean offscreenStorage = false;
    private Callback<Drawable> onDestroyListener;
    public final Object renderLock = new Object();

    static {
        System.loadLibrary("winlator");
    }

    public Drawable(int id, int width, int height, Visual visual) {
        this(id, width, height, visual, true);
    }

    Drawable(int id, int width, int height, Visual visual, boolean allocatePixels) {
        super(id);
        this.width = (short)width;
        this.height = (short)height;
        this.visual = visual;
        if (allocatePixels) this.data = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.LITTLE_ENDIAN);
    }

    public static Drawable fromBitmap(Bitmap bitmap) {
        Drawable drawable = new Drawable(0, bitmap.getWidth(), bitmap.getHeight(), null);
        fromBitmap(bitmap, drawable.data);
        return drawable;
    }

    public boolean isOffscreenStorage() {
        return offscreenStorage;
    }

    public void setOffscreenStorage(boolean offscreenStorage) {
        this.offscreenStorage = offscreenStorage;
    }

    public Texture getTexture() {
        Window source = textureSource;
        return source == null ? texture : source.getContent().getTexture();
    }

    /** XComposite borrows a live window, not a texture retired by its next Present. */
    public boolean setTextureSource(Window source) {
        for (Drawable candidate = source.getContent(); candidate != null;
                candidate = candidate.textureSource == null ? null : candidate.textureSource.getContent()) {
            if (candidate == this) return false;
        }
        textureSource = source;
        return true;
    }

    public boolean hasTextureSource(Window source) {
        return textureSource == source;
    }

    public void copyTextureSourceFrom(Drawable previous) {
        textureSource = previous.textureSource;
    }

    /** Borrowed pixels must share the producer's CPU lock as well as its GPU fence. */
    public Object getRenderLock() {
        Texture current = getTexture();
        Drawable owner = current == null ? null : current.getOwner();
        return owner == null ? renderLock : owner.renderLock;
    }

    public void setTexture(Texture texture) {
        textureSource = null;
        nativeUploadQueue = null;
        if (texture instanceof GPUImage) data = ((GPUImage)texture).getVirtualData();
        this.texture = texture;
    }

    public void beginNativePresentation(Consumer<Runnable> queue) {
        nativeUploadQueue = queue;
    }

    public boolean hasNativePresentation() {
        return nativeUploadQueue != null;
    }

    /** Run on the compositor thread. Publish the first hardware texture only
     * after EGL has imported and copied a real frame into it. */
    public boolean presentHardwareImage(XServer server, GPUImage source, short w, short h, short x, short y) {
        Texture previous = texture;
        boolean bgra = source.matchesHardwareBufferFormat(true);
        int left = Math.max(0, x), top = Math.max(0, y);
        int right = Math.min(width, x + w), bottom = Math.min(height, y + h);
        if (right <= left || bottom <= top) return false;
        boolean full = left == 0 && top == 0 && right == width && bottom == height;
        if (previous instanceof GPUImage && previous.getOwner() == this && data == null) {
            GPUImage target = (GPUImage) previous;
            if (target.matchesHardwareBufferFormat(bgra) && (full || source.samePresentChannels(target)))
                return source.copyTo(target, w, h, x, y);
        }
        // A new texture has no pixels outside this rectangle. Update the existing
        // backing instead, including when its channels differ from the producer.
        if (!full) {
            if (previous != null && previous.getOwner() != this) return false;
            return source.copyPresentRegion(this, left - x, top - y, right - left, bottom - top, left, top);
        }
        GPUImage destination = new GPUImage(this, false, bgra);
        boolean installed = false;
        try {
            if (!source.copyTo(destination, w, h, x, y)) return false;
            installed = installFrameTexture(server, previous, destination, null);
            if (!installed) return false;
        } finally {
            if (!installed) destination.destroy();
        }
        if (previous != null && previous.getOwner() == this) previous.destroy();
        return true;
    }

    /** VirGL and Gladio copy from a framebuffer bound in their shared producer context. */
    public boolean presentSharedFramebuffer(XServer server, boolean flipY) {
        Texture previous;
        synchronized (renderLock) {
            previous = texture;
            if (data == null && previous != null && previous.getOwner() == this &&
                    previous.isSharedFramebufferCopy() && !(previous instanceof GPUImage)) {
                if (!previous.copyFromReadBuffer(width, height)) return false;
                previous.setFlipY(flipY);
                return true;
            }
        }

        Texture target = new Texture(this);
        boolean installed = false;
        try {
            if (!target.copyFromReadBuffer(width, height)) return false;
            target.setFlipY(flipY);
            installed = installFrameTexture(server, previous, target,
                    () -> server.drawableManager.getDrawable(id) == this);
            if (installed) {
                try (XLock lock = server.lock(XServer.Lockable.WINDOW_MANAGER)) {
                    Window window = server.windowManager.getWindow(id);
                    if (window != null) window.markNativeFramePresented(this);
                }
            }
            if (installed && previous != null && previous.getOwner() == this) {
                // GPUImage can own an FBO local to the compositor context.
                server.getRenderer().xServerView.queueEvent(previous::destroy);
            }
            return installed;
        } finally {
            if (!installed) target.destroy();
        }
    }

    /** XGetImage and SHM may still use the software buffer until the copy succeeds. */
    public boolean installFrameTexture(XServer server, Texture expected, Texture next, java.util.function.BooleanSupplier stillCurrent) {
        try (XLock lock = server.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
            synchronized (renderLock) {
                if (texture != expected || (stillCurrent != null && !stillCurrent.getAsBoolean())) return false;
                if (!(next instanceof GPUImage)) nativeUploadQueue = null;
                data = null;
                textureSource = null;
                texture = next;
                return true;
            }
        }
    }

    /** A preceding hardware frame may have failed. Apply the queued X pixels
     * to the backing store that actually reached the screen. */
    public boolean uploadPresentPixels(ByteBuffer pixels, int w, int h, int x, int y) {
        synchronized (renderLock) {
            if (data == null) return texture instanceof GPUImage &&
                    ((GPUImage)texture).uploadPixmap(pixels, w, h, x, y);
            copyArea((short)0, (short)0, (short)x, (short)y, (short)w, (short)h,
                    (short)w, getStride(), pixels, data);
            return true;
        }
    }

    @Nullable
    public ByteBuffer getData() {
        return data;
    }

    public void setData(ByteBuffer data) {
        this.data = data;
    }

    private short getStride() {
        return texture instanceof GPUImage ? ((GPUImage)texture).getStride() : width;
    }

    public Runnable getOnDrawListener() {
        return onDrawListener;
    }

    public void setOnDrawListener(Runnable onDrawListener) {
        this.onDrawListener = onDrawListener;
    }

    public Callback<Drawable> getOnDestroyListener() {
        return onDestroyListener;
    }

    public void setOnDestroyListener(Callback<Drawable> onDestroyListener) {
        this.onDestroyListener = onDestroyListener;
    }

    public void drawImage(short srcX, short srcY, short dstX, short dstY, short width, short height, byte depth, ByteBuffer data, short totalWidth, short totalHeight) {
        Consumer<Runnable> queue = nativeUploadQueue;
        if (queue != null && (depth == 24 || depth == 32)) {
            queueImageRegion(queue, srcX, srcY, dstX, dstY, width, height, totalWidth, totalHeight, data);
            return;
        }
        if (this.data == null) return;

        if (depth == 1) {
            drawBitmap(width, height, data, this.data);
        }
        else if (depth == 24 || depth == 32) {
            dstX = (short)Mathf.clamp(dstX, 0, this.width-1);
            dstY = (short)Mathf.clamp(dstY, 0, this.height-1);
            if ((dstX + width) > this.width) width = (short)((this.width - dstX));
            if ((dstY + height) > this.height) height = (short)((this.height - dstY));

            copyArea(srcX, srcY, dstX, dstY, width, height, totalWidth, this.getStride(), data, this.data);
        }

        this.data.rewind();
        data.rewind();

        forceUpdate();
    }

    private void queueImageRegion(Consumer<Runnable> queue, int srcX, int srcY, int dstX, int dstY, int width, int height,
                                  short stride, short rows, ByteBuffer source) {
        int left = Math.max(0, Math.max(-srcX, -dstX));
        int top = Math.max(0, Math.max(-srcY, -dstY));
        int w = Math.min(width, Math.min(stride - srcX, this.width - dstX)) - left;
        int h = Math.min(height, Math.min(rows - srcY, this.height - dstY)) - top;
        if (w <= 0 || h <= 0 || 4L * ((srcY + top + h - 1L) * stride + srcX + left + w) > source.limit()) return;
        // XPutImage reuses its input buffer and MIT-SHM can reuse its segment
        // as soon as the completion event arrives. Only retain the affected pixels.
        ByteBuffer pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN);
        copyArea((short)(srcX + left), (short)(srcY + top), (short)0, (short)0,
                (short)w, (short)h, stride, (short)w, source, pixels);
        queue.accept(() -> {
            try {
                if (uploadPresentPixels(pixels, w, h, dstX + left, dstY + top)) forceUpdate();
            } catch (IllegalStateException unavailable) {
                android.util.Log.w("ImitoPresent", "Could not upload window pixels", unavailable);
            }
        });
    }

    public void drawImage(short srcX, short srcY, short dstX, short dstY, short width,
                          short height, byte depth, ByteBuffer source, short totalWidth,
                          short totalHeight, GraphicsContext gc) {
        if (depth == 1) {
            drawImage(srcX, srcY, dstX, dstY, width, height, depth, source, totalWidth, totalHeight);
            return;
        }
        int left = Math.max(dstX, dstX - srcX);
        int top = Math.max(dstY, dstY - srcY);
        int right = Math.min(dstX + width, dstX + totalWidth - srcX);
        int bottom = Math.min(dstY + height, dstY + totalHeight - srcY);
        gc.clip.forEach(left, top, right - left, bottom - top, this.width, this.height,
                (x, y, w, h) -> drawImage((short)(srcX + x - dstX),
                        (short)(srcY + y - dstY), (short)x, (short)y, (short)w, (short)h,
                        depth, source, totalWidth, totalHeight));
    }

    public ByteBuffer getImage(short x, short y, short width, short height) {
        ByteBuffer dstData = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.LITTLE_ENDIAN);
        if (this.data == null) return dstData;

        x = (short)Mathf.clamp(x, 0, this.width-1);
        y = (short)Mathf.clamp(y, 0, this.height-1);
        if ((x + width) > this.width) width = (short)(this.width - x);
        if ((y + height) > this.height) height = (short)(this.height - y);

        copyArea(x, y, (short)0, (short)0, width, height, this.getStride(), width, this.data, dstData);

        this.data.rewind();
        dstData.rewind();
        return dstData;
    }

    public void copyArea(short srcX, short srcY, short dstX, short dstY, short width, short height, Drawable drawable) {
        copyArea(srcX, srcY, dstX, dstY, width, height, drawable, GraphicsContext.Function.COPY);
    }

    public void copyArea(short srcX, short srcY, short dstX, short dstY, short width, short height, Drawable drawable, GraphicsContext.Function gcFunction) {
        if (this.data == null || drawable.data == null) return;

        dstX = (short)Mathf.clamp(dstX, 0, this.width-1);
        dstY = (short)Mathf.clamp(dstY, 0, this.height-1);
        if ((dstX + width) > this.width) width = (short)(this.width - dstX);
        if ((dstY + height) > this.height) height = (short)(this.height - dstY);

        if (gcFunction == GraphicsContext.Function.COPY) {
            copyArea(srcX, srcY, dstX, dstY, width, height, drawable.getStride(), this.getStride(), drawable.data, this.data);
        }
        else copyAreaOp(srcX, srcY, dstX, dstY, width, height, drawable.getStride(), this.getStride(), drawable.data, this.data, gcFunction.ordinal());

        this.data.rewind();
        drawable.data.rewind();

        forceUpdate();
    }

    public void copyArea(short srcX, short srcY, short dstX, short dstY, short width,
                         short height, Drawable source, GraphicsContext gc) {
        if (data == null || source.data == null) return;
        int left = Math.max(0, Math.max(dstX, dstX - srcX));
        int top = Math.max(0, Math.max(dstY, dstY - srcY));
        int right = Math.min(this.width, Math.min(dstX + width, dstX + source.width - srcX));
        int bottom = Math.min(this.height, Math.min(dstY + height, dstY + source.height - srcY));
        if (right <= left || bottom <= top) return;

        // XCopyArea must read the original pixels even when regions overlap.
        final int sourceLeft = srcX + left - dstX;
        final int sourceTop = srcY + top - dstY;
        final ByteBuffer sourceData = source == this
                ? source.getImage((short)sourceLeft, (short)sourceTop,
                        (short)(right - left), (short)(bottom - top)) : source.data;
        final short sourceStride = source == this ? (short)(right - left) : source.getStride();
        final int baseX = source == this ? sourceLeft : 0;
        final int baseY = source == this ? sourceTop : 0;
        gc.clip.forEach(left, top, right - left, bottom - top, this.width, this.height,
                (x, y, w, h) -> {
                    short sx = (short)(srcX + x - dstX - baseX);
                    short sy = (short)(srcY + y - dstY - baseY);
                    if (gc.getFunction() == GraphicsContext.Function.COPY) {
                        copyArea(sx, sy, (short)x, (short)y, (short)w, (short)h,
                                sourceStride, getStride(), sourceData, data);
                    }
                    else {
                        copyAreaOp(sx, sy, (short)x, (short)y, (short)w, (short)h,
                                sourceStride, getStride(), sourceData, data, gc.getFunction().ordinal());
                    }
                });
        sourceData.rewind();
        data.rewind();
        forceUpdate();
    }

    public void fillColor(int color) {
        fillRect(0, 0, width, height, color);
    }

    public void fillRect(int x, int y, int width, int height, int color) {
        if (this.data == null) return;
        x = (short)Mathf.clamp(x, 0, this.width-1);
        y = (short)Mathf.clamp(y, 0, this.height-1);
        if ((x + width) > this.width) width = (short)((this.width - x));
        if ((y + height) > this.height) height = (short)((this.height - y));

        fillRect((short)x, (short)y, (short)width, (short)height, color, this.getStride(), this.data);
        this.data.rewind();
        forceUpdate();
    }

    public void drawLines(int color, int lineWidth, short... points) {
        for (int i = 2; i < points.length; i += 2) {
            drawLine(points[i-2], points[i-1], points[i+0], points[i+1], color, (short)lineWidth);
        }
    }

    public void drawLine(int x0, int y0, int x1, int y1, int color, int lineWidth) {
        if (this.data == null) return;
        x0 = Mathf.clamp(x0, 0, width-lineWidth);
        y0 = Mathf.clamp(y0, 0, height-lineWidth);
        x1 = Mathf.clamp(x1, 0, width-lineWidth);
        y1 = Mathf.clamp(y1, 0, height-lineWidth);

        drawLine((short)x0, (short)y0, (short)x1, (short)y1, color, (short)lineWidth, this.getStride(), this.data);

        this.data.rewind();
        forceUpdate();
    }

    public void drawAlphaMaskedBitmap(byte foreRed, byte foreGreen, byte foreBlue, byte backRed, byte backGreen, byte backBlue, Drawable srcDrawable, Drawable maskDrawable) {
        if (this.data == null || srcDrawable.data == null || maskDrawable.data == null) return;
        drawAlphaMaskedBitmap(foreRed, foreGreen, foreBlue, backRed, backGreen, backBlue, srcDrawable.data, maskDrawable.data, this.data);
        this.data.rewind();

        forceUpdate();
    }

    public void forceUpdate() {
        if (!offscreenStorage) {
            texture.setNeedsUpdate(true);
            if (onDrawListener != null) onDrawListener.run();
        }
    }

    public boolean isUseSharedData() {
        return useSharedData;
    }

    public void setUseSharedData(boolean useSharedData) {
        this.useSharedData = useSharedData;
    }

    private static native void drawBitmap(short width, short height, ByteBuffer srcData, ByteBuffer dstData);

    private static native void drawAlphaMaskedBitmap(byte foreRed, byte foreGreen, byte foreBlue, byte backRed, byte backGreen, byte backBlue, ByteBuffer srcData, ByteBuffer maskData, ByteBuffer dstData);

    private static native void copyArea(short srcX, short srcY, short dstX, short dstY, short width, short height, short srcStride, short dstStride, ByteBuffer srcData, ByteBuffer dstData);

    private static native void copyAreaOp(short srcX, short srcY, short dstX, short dstY, short width, short height, short srcStride, short dstStride, ByteBuffer srcData, ByteBuffer dstData, int gcFunction);

    private static native void fillRect(short x, short y, short width, short height, int color, short stride, ByteBuffer data);

    private static native void drawLine(short x0, short y0, short x1, short y1, int color, short lineWidth, short stride, ByteBuffer data);

    private static native void fromBitmap(Bitmap bitmap, ByteBuffer data);
}
