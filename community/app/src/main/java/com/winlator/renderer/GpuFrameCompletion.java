package com.winlator.renderer;

import android.opengl.EGL14;
import android.opengl.EGL15;
import android.opengl.EGLDisplay;
import android.opengl.EGLSync;
import android.opengl.GLES30;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Independent native-AHB path; legacy pixmap presentation does not use this. */
public final class GpuFrameCompletion {
    private final FrameCompletionDispatcher dispatcher;
    private volatile boolean disabled;
    private EGLDisplay checkedDisplay;

    public GpuFrameCompletion(Executor renderQueue) {
        ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(16), task -> {
                    Thread thread = new Thread(task, "Imito-GPU-completion");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.CallerRunsPolicy());
        // No permanent worker when the launcher/game is stopped. A full queue
        // applies backpressure on the submitting GL thread, never drops a fence.
        worker.allowCoreThreadTimeOut(true);
        dispatcher = new FrameCompletionDispatcher(worker, renderQueue, GLES30::glFinish);
    }

    /** GL thread, after the native pixmap copy has been submitted. */
    public void afterCopy(Runnable notifyProducer) {
        EGLDisplay display = EGL14.eglGetCurrentDisplay();
        if (!disabled && !display.equals(checkedDisplay)) {
            checkedDisplay = display;
            String version = EGL14.eglQueryString(display, EGL14.EGL_VERSION);
            // EGL15 entry points require EGL 1.5. Retain the existing path on
            // older drivers instead of assuming Android version implies support.
            if (version == null || !version.startsWith("1.5")) disabled = true;
        }
        EGLSync sync = null;
        if (!disabled) {
            try { sync = EGL15.eglCreateSync(display, EGL15.EGL_SYNC_FENCE,
                    new long[]{EGL14.EGL_NONE}, 0); }
            catch (RuntimeException unsupported) { disabled = true; }
        }
        if (sync == null || sync.equals(EGL15.EGL_NO_SYNC)) {
            disabled = true;
            GLES30.glFinish();
            notifyProducer.run();
            return;
        }
        EGLSync fence = sync;
        // Flush in the producing context. The worker needs no GL context and
        // sleeps in EGL while this thread continues rendering.
        GLES30.glFlush();
        dispatcher.submit(() -> {
            try {
                boolean complete = EGL15.eglClientWaitSync(display, fence, 0, 500_000_000L)
                        == EGL15.EGL_CONDITION_SATISFIED;
                if (!complete) disabled = true;
                return complete;
            } catch (RuntimeException unavailable) {
                disabled = true;
                return false;
            } finally { EGL15.eglDestroySync(display, fence); }
        }, notifyProducer);
    }
}
