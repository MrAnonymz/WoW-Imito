package com.winlator.renderer;

import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.os.Handler;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Optional, bounded HUD capture. All methods except Frame accessors/release run
 * on the renderer's GL thread, with its GLES3 context current. This class never
 * waits for a fence and never falls back to synchronous client-memory readback.
 * A failed/stalled capture disables only this helper until reconfiguration.
 */
public final class DualHudReadback {
    public static final int MAX_WIDTH = 1024, MAX_HEIGHT = 768;
    public static final long MIN_INTERVAL_MS = 125, FENCE_TIMEOUT_MS = 2000;

    public interface Drawer {
        /** Draw the complete crop into the bound FBO; restore shader/vertex/blend and any other texture-unit state. */
        void draw(int outputWidth, int outputHeight);
    }

    public interface Listener {
        /** Runs on deliveryHandler. Keep the lease until the UI stops using its bitmap. */
        void onFrame(Frame frame);
        /** Clear and release any displayed lease from an earlier generation. */
        default void onInvalidated(long generation) {}
    }

    /** Reused lease: release exactly once and do not access or retain it afterwards. */
    public static final class Frame implements Runnable {
        private final DualHudReadback owner;
        private final AtomicBoolean leased = new AtomicBoolean();
        private Bitmap bitmap;
        private long generation, sequence, capturedAtMs;
        private Frame(DualHudReadback owner) { this.owner = owner; }
        public Bitmap bitmap() { return bitmap; }
        public int width() { return bitmap == null ? 0 : bitmap.getWidth(); }
        public int height() { return bitmap == null ? 0 : bitmap.getHeight(); }
        public long generation() { return generation; }
        public long sequence() { return sequence; }
        public long capturedAtMs() { return capturedAtMs; }
        public boolean isCurrent() { return leased.get() && generation == owner.generation; }
        public void release() { leased.set(false); }
        @Override public void run() {
            if (!isCurrent()) { release(); return; }
            try { owner.listener.onFrame(this); }
            catch (RuntimeException ignored) { release(); }
        }
    }

    private static final class Pending {
        final int[] buffer = new int[1];
        long fence, requestedAt, sequence;
    }

    private final Handler deliveryHandler;
    private final Listener listener;
    private final Pending[] pending = {new Pending(), new Pending()};
    private final Frame[] frames = {new Frame(this), new Frame(this), new Frame(this)};
    private final int[] framebuffer = new int[1], texture = new int[1];
    // read/draw FBO, viewport[4], pack/unpack PBO, pack layout, active texture, texture binding.
    private final int[] saved = new int[14];
    private final float[] clearColor = new float[4];
    private final boolean[] colorMask = new boolean[4];
    private final int[] pollBinding = new int[1];
    private final Runnable invalidate = new Runnable() {
        @Override public void run() { listener.onInvalidated(generation); }
    };
    private ByteBuffer flipped;
    private int sourceWidth, sourceHeight, width, height, bytes;
    private long lastCaptureAt = Long.MIN_VALUE, sequence;
    private volatile long generation;
    private boolean disabled, scissorEnabled;

    public DualHudReadback(Handler deliveryHandler, Listener listener) {
        if (deliveryHandler == null || listener == null) throw new IllegalArgumentException("HUD delivery is required");
        this.deliveryHandler = deliveryHandler;
        this.listener = listener;
    }

    /** Source dimensions are the reserved crop, not the whole guest framebuffer. */
    public void configure(int cropWidth, int cropHeight) {
        if (cropWidth == sourceWidth && cropHeight == sourceHeight && !disabled) return;
        releaseGl();
        sourceWidth = Math.max(0, cropWidth); sourceHeight = Math.max(0, cropHeight);
        if (sourceWidth == 0 || sourceHeight == 0) return;
        double scale = Math.min(1.0, Math.min((double) MAX_WIDTH / sourceWidth, (double) MAX_HEIGHT / sourceHeight));
        width = Math.max(1, (int) Math.floor(sourceWidth * scale));
        height = Math.max(1, (int) Math.floor(sourceHeight * scale));
        bytes = width * height * 4;
        disabled = false;
    }

    public int width() { return width; }
    public int height() { return height; }
    public boolean isEnabled() { return !disabled && width > 0 && height > 0; }
    public boolean hasPending() { return pending[0].fence != 0 || pending[1].fence != 0; }

    /**
     * Returns false without drawing when disabled, throttled or backpressured.
     * Caller must keep requesting rendering while hasPending() is true so poll
     * can deliver the final frame even when the guest stops repainting.
     */
    public boolean capture(long nowMs, Drawer drawer) {
        if (!isEnabled() || drawer == null || nowMs < 0 || !hasFreeFrame()) return false;
        if (lastCaptureAt != Long.MIN_VALUE && (nowMs < lastCaptureAt || nowMs - lastCaptureAt < MIN_INTERVAL_MS)) return false;
        Pending slot = pending[0].fence == 0 ? pending[0] : pending[1].fence == 0 ? pending[1] : null;
        if (slot == null) return false;
        saveState();
        boolean failed = false;
        try {
            if (!allocateTarget()) { failed = true; return false; }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0]);
            GLES30.glViewport(0, 0, width, height);
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST);
            GLES30.glColorMask(true, true, true, true);
            GLES30.glClearColor(0, 0, 0, 1);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
            drawer.draw(width, height);
            // The drawer may have used a temporary framebuffer while composing.
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, framebuffer[0]);
            if (slot.buffer[0] == 0) {
                GLES30.glGenBuffers(1, slot.buffer, 0);
                if (slot.buffer[0] == 0) { failed = true; return false; }
                GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, slot.buffer[0]);
                GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, bytes, null, GLES30.GL_STREAM_READ);
            } else GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, slot.buffer[0]);
            GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, 1);
            GLES30.glPixelStorei(GLES30.GL_PACK_ROW_LENGTH, 0);
            GLES30.glPixelStorei(GLES30.GL_PACK_SKIP_PIXELS, 0);
            GLES30.glPixelStorei(GLES30.GL_PACK_SKIP_ROWS, 0);
            GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, 0);
            slot.fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            if (slot.fence == 0) { failed = true; return false; }
            slot.requestedAt = nowMs; slot.sequence = ++sequence; lastCaptureAt = nowMs;
            GLES30.glFlush();
            return true;
        } catch (RuntimeException | OutOfMemoryError ignored) {
            failed = true;
            return false;
        } finally {
            restoreState();
            if (failed) fail();
        }
    }

    /** Poll at most one completed frame, using only zero-timeout fence checks. */
    public void poll(long nowMs) {
        if (disabled) return;
        Pending slot = oldestPending();
        if (slot == null) return;
        if (nowMs < slot.requestedAt || nowMs - slot.requestedAt >= FENCE_TIMEOUT_MS) { fail(); return; }
        int status = GLES30.glClientWaitSync(slot.fence, 0, 0);
        if (status == GLES30.GL_TIMEOUT_EXPIRED) {
            return;
        }
        if (status != GLES30.GL_ALREADY_SIGNALED && status != GLES30.GL_CONDITION_SATISFIED) { fail(); return; }
        Frame frame = acquireFrame();
        if (frame == null) { retire(slot); return; }
        GLES30.glGetIntegerv(GLES30.GL_PIXEL_PACK_BUFFER_BINDING, pollBinding, 0);
        boolean copied = false, mapped = false;
        try {
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, slot.buffer[0]);
            Buffer storage = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, bytes, GLES30.GL_MAP_READ_BIT);
            mapped = storage != null;
            if (storage instanceof ByteBuffer) {
                if (flipped == null) flipped = ByteBuffer.allocateDirect(MAX_WIDTH * MAX_HEIGHT * 4).order(ByteOrder.nativeOrder());
                ByteBuffer input = (ByteBuffer) storage;
                flipped.clear(); flipped.limit(bytes);
                int rowBytes = width * 4;
                for (int row = height - 1; row >= 0; row--) {
                    input.limit(bytes); input.position(row * rowBytes); input.limit((row + 1) * rowBytes);
                    flipped.put(input);
                }
                flipped.flip();
                copied = GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER); mapped = false;
                if (copied) {
                    if (frame.bitmap == null || frame.width() != width || frame.height() != height) {
                        if (frame.bitmap != null) frame.bitmap.recycle();
                        frame.bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                    }
                    frame.bitmap.copyPixelsFromBuffer(flipped);
                    frame.generation = generation; frame.sequence = slot.sequence; frame.capturedAtMs = slot.requestedAt;
                }
            }
        } catch (RuntimeException | OutOfMemoryError ignored) {
            copied = false;
        } finally {
            if (mapped) GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER);
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pollBinding[0]);
            retire(slot);
        }
        if (!copied) { frame.release(); fail(); }
        else if (!deliveryHandler.post(frame)) frame.release();
    }

    /** Delete only with the owning context current; displayed leases remain valid until released. */
    public void releaseGl() {
        invalidateFrames();
        for (Pending slot : pending) {
            retire(slot);
            if (slot.buffer[0] != 0) GLES30.glDeleteBuffers(1, slot.buffer, 0);
            slot.buffer[0] = 0;
        }
        if (framebuffer[0] != 0) GLES30.glDeleteFramebuffers(1, framebuffer, 0);
        if (texture[0] != 0) GLES30.glDeleteTextures(1, texture, 0);
        resetGlNames();
        recycleFreeBitmaps();
    }

    /** No GL calls: old names must never be deleted in a different/new context. */
    public void onContextLost() {
        invalidateFrames();
        resetGlNames();
        recycleFreeBitmaps();
    }

    private void resetGlNames() {
        framebuffer[0] = texture[0] = 0;
        for (Pending slot : pending) { slot.buffer[0] = 0; slot.fence = 0; }
        sourceWidth = sourceHeight = width = height = bytes = 0;
        lastCaptureAt = Long.MIN_VALUE; disabled = false;
    }

    private void fail() {
        // Deleting busy objects lets GL retire them; it does not wait for their fence.
        int oldSourceWidth = sourceWidth, oldSourceHeight = sourceHeight;
        releaseGl();
        sourceWidth = oldSourceWidth; sourceHeight = oldSourceHeight;
        disabled = true;
    }

    private void invalidateFrames() { generation++; deliveryHandler.post(invalidate); }
    private boolean hasFreeFrame() {
        for (Frame frame : frames) if (!frame.leased.get()) return true;
        return false;
    }
    private Frame acquireFrame() {
        for (Frame frame : frames) if (frame.leased.compareAndSet(false, true)) return frame;
        return null;
    }
    private void recycleFreeBitmaps() {
        for (Frame frame : frames) if (frame.leased.compareAndSet(false, true)) {
            if (frame.bitmap != null) { frame.bitmap.recycle(); frame.bitmap = null; }
            frame.release();
        }
    }
    private Pending oldestPending() {
        if (pending[0].fence == 0) return pending[1].fence == 0 ? null : pending[1];
        if (pending[1].fence == 0) return pending[0];
        return pending[0].sequence < pending[1].sequence ? pending[0] : pending[1];
    }
    private void retire(Pending slot) {
        if (slot.fence != 0) GLES30.glDeleteSync(slot.fence);
        slot.fence = 0;
    }

    private boolean allocateTarget() {
        if (framebuffer[0] != 0) return true;
        GLES30.glGenTextures(1, texture, 0);
        GLES30.glGenFramebuffers(1, framebuffer, 0);
        if (texture[0] == 0 || framebuffer[0] == 0) return false;
        GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0]);
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture[0], 0);
        return GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE;
    }

    private void saveState() {
        GLES30.glGetIntegerv(GLES30.GL_READ_FRAMEBUFFER_BINDING, saved, 0);
        GLES30.glGetIntegerv(GLES30.GL_DRAW_FRAMEBUFFER_BINDING, saved, 1);
        GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, saved, 2);
        GLES30.glGetIntegerv(GLES30.GL_PIXEL_PACK_BUFFER_BINDING, saved, 6);
        GLES30.glGetIntegerv(GLES30.GL_PIXEL_UNPACK_BUFFER_BINDING, saved, 7);
        GLES30.glGetIntegerv(GLES30.GL_PACK_ALIGNMENT, saved, 8);
        GLES30.glGetIntegerv(GLES30.GL_PACK_ROW_LENGTH, saved, 9);
        GLES30.glGetIntegerv(GLES30.GL_PACK_SKIP_PIXELS, saved, 10);
        GLES30.glGetIntegerv(GLES30.GL_PACK_SKIP_ROWS, saved, 11);
        GLES30.glGetIntegerv(GLES30.GL_ACTIVE_TEXTURE, saved, 12);
        GLES30.glGetIntegerv(GLES30.GL_TEXTURE_BINDING_2D, saved, 13);
        GLES30.glGetFloatv(GLES30.GL_COLOR_CLEAR_VALUE, clearColor, 0);
        GLES30.glGetBooleanv(GLES30.GL_COLOR_WRITEMASK, colorMask, 0);
        scissorEnabled = GLES30.glIsEnabled(GLES30.GL_SCISSOR_TEST);
    }
    private void restoreState() {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, saved[0]);
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, saved[1]);
        GLES30.glViewport(saved[2], saved[3], saved[4], saved[5]);
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, saved[6]);
        GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, saved[7]);
        GLES30.glPixelStorei(GLES30.GL_PACK_ALIGNMENT, saved[8]);
        GLES30.glPixelStorei(GLES30.GL_PACK_ROW_LENGTH, saved[9]);
        GLES30.glPixelStorei(GLES30.GL_PACK_SKIP_PIXELS, saved[10]);
        GLES30.glPixelStorei(GLES30.GL_PACK_SKIP_ROWS, saved[11]);
        GLES30.glActiveTexture(saved[12]);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, saved[13]);
        GLES30.glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
        GLES30.glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
        if (scissorEnabled) GLES30.glEnable(GLES30.GL_SCISSOR_TEST); else GLES30.glDisable(GLES30.GL_SCISSOR_TEST);
    }
}
