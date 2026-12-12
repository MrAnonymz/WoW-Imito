package com.winlator.wowmobile.touch;

import android.opengl.GLES20;
import android.opengl.GLES30;
import java.nio.Buffer;
import java.nio.ByteBuffer;

/** One small asynchronous readback, owned exclusively by the renderer GL thread. */
public final class WrathRTPixelReadback implements WrathRTReadback {
    public static final int PENDING = 0, READY = 1, FAILED = -1;
    private final int[] buffer = new int[1], previousBinding = new int[1];
    private long fence;
    private int bytes;
    private boolean disabled;

    public boolean pending() { return fence != 0; }
    public boolean enabled() { return !disabled; }

    // Old context objects are already gone; never delete their names in a new context.
    public void contextCreated() { buffer[0] = 0; fence = 0; disabled = false; }

    public boolean request(int x, int y, int width) {
        if (disabled || pending() || width <= 0 || width > WrathRTTouchContract.READBACK_MAX_PIXELS) return false;
        GLES20.glGetIntegerv(GLES30.GL_PIXEL_PACK_BUFFER_BINDING, previousBinding, 0);
        try {
            if (buffer[0] == 0) {
                GLES30.glGenBuffers(1, buffer, 0);
                if (buffer[0] == 0) { disabled = true; return false; }
                GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, buffer[0]);
                GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, WrathRTTouchContract.READBACK_BUFFER_BYTES, null, GLES30.GL_STREAM_READ);
            }
            else GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, buffer[0]);
            bytes = width * 4;
            GLES30.glReadPixels(x, y, width, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, 0);
            fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            if (fence == 0) { disabled = true; cancel(); return false; }
            // Submit the copy, without waiting for it or the rest of the frame.
            GLES20.glFlush();
            return true;
        }
        finally { GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, previousBinding[0]); }
    }

    public int poll(ByteBuffer destination) {
        if (!pending()) return FAILED;
        // ES3 guarantees a zero timeout returns immediately. Never map an unfinished copy.
        int status = GLES30.glClientWaitSync(fence, 0, 0);
        if (status == GLES30.GL_TIMEOUT_EXPIRED) return PENDING;
        if (status != GLES30.GL_ALREADY_SIGNALED && status != GLES30.GL_CONDITION_SATISFIED) {
            disabled = true;
            cancel();
            return FAILED;
        }
        GLES20.glGetIntegerv(GLES30.GL_PIXEL_PACK_BUFFER_BINDING, previousBinding, 0);
        boolean copied = false;
        try {
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, buffer[0]);
            Buffer mapped = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, bytes, GLES30.GL_MAP_READ_BIT);
            if (mapped instanceof ByteBuffer) {
                ByteBuffer data = (ByteBuffer)mapped;
                data.position(0); data.limit(bytes);
                destination.clear(); destination.put(data); destination.flip();
                copied = GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER);
            }
        }
        finally {
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, previousBinding[0]);
            GLES30.glDeleteSync(fence);
            fence = 0;
        }
        if (!copied) { disabled = true; cancel(); }
        return copied ? READY : FAILED;
    }

    public void timeout() {
        // A stuck fence must reach the same synchronous fallback as a driver error.
        if (pending()) {
            int status = GLES30.glClientWaitSync(fence, 0, 0);
            // Rendering may have paused after the GPU already finished. Discard
            // that stale row without disabling a healthy asynchronous path.
            if (status != GLES30.GL_ALREADY_SIGNALED && status != GLES30.GL_CONDITION_SATISFIED)
                disabled = true;
        }
        cancel();
    }

    public void cancel() {
        if (fence != 0) GLES30.glDeleteSync(fence);
        fence = 0;
        // Deleting an in-flight buffer retires its storage after the GPU is finished.
        if (buffer[0] != 0) GLES30.glDeleteBuffers(1, buffer, 0);
        buffer[0] = 0;
    }
}
