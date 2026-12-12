package com.winlator.wowmobile;

import android.app.ActivityManager;
import android.app.Service;
import android.content.Intent;
import android.opengl.*;
import android.os.*;
import android.system.Os;
import android.system.OsConstants;
import org.json.JSONObject;
import java.nio.ByteBuffer;

/** A defective vendor driver must not crash the launcher or lose download progress. */
public final class WrathRTHardwareProbeService extends Service {
    private final IBinder lifetime = new Binder();
    @Override public IBinder onBind(Intent intent) {
        inspect(intent);
        return lifetime;
    }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || !intent.hasExtra("result")) stopSelf(id);
        else inspect(intent);
        return START_NOT_STICKY;
    }
    private void inspect(Intent intent) {
        ResultReceiver receiver = intent == null ? null : intent.getParcelableExtra("result");
        if (receiver == null) return;
        Bundle started = new Bundle(); started.putBinder("lifetime", lifetime); receiver.send(0, started);
        new Thread(() -> {
            JSONObject result = new JSONObject();
            try {
                ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
                ActivityManager manager = getSystemService(ActivityManager.class);
                manager.getMemoryInfo(memory);
                result.put("ramBytes", memory.totalMem);
                result.put("lowRamDevice", manager.isLowRamDevice());
                result.put("androidApi", Build.VERSION.SDK_INT).put("manufacturer", Build.MANUFACTURER)
                        .put("model", Build.MODEL).put("socModel", Build.SOC_MODEL)
                        .put("socManufacturer", Build.SOC_MANUFACTURER);
                int cpus=Runtime.getRuntime().availableProcessors();
                result.put("cpuCount",cpus);
                long configured = Os.sysconf(OsConstants._SC_NPROCESSORS_CONF);
                result.put("configuredCores", configured);
                result.put("performanceCores", WrathRTCpuTopology.readPerformanceCores(
                        configured > 0 && configured <= 64 ? (int)configured : 0));
                result.put("pageSize", Os.sysconf(OsConstants._SC_PAGESIZE));
                String primaryAbi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "";
                result.put("primaryAbi", primaryAbi);
                result.put("arm64", "arm64-v8a".equals(primaryAbi) && android.os.Process.is64Bit());
                probeGl(result);
                send(receiver, 1, result); // A Vulkan crash still leaves a measured GLES fallback.
                if (result.optBoolean("gles3")) {
                    System.loadLibrary("winlator");
                    String nativeDir = getApplicationInfo().nativeLibraryDir;
                    long[] vk = probeVulkan(nativeDir, null);
                    if (vk != null && vk.length == 5) {
                        result.put("vkApi", vk[0]).put("vkDriver", vk[1]).put("vkVendor", vk[2])
                                .put("vkDevice", vk[3]).put("vkFlags", vk[4]);
                    }
                }
            } catch (Exception | LinkageError ignored) { /* GL result remains usable. */ }
            send(receiver, 2, result);
            // The owner stops us after receiving this result. Killing this
            // process here could race the final Binder message with its death.
        }, "WrathRTHardwareProbe").start();
    }

    private static void send(ResultReceiver receiver, int code, JSONObject result) {
        Bundle data = new Bundle(); data.putString("facts", result.toString()); receiver.send(code, data);
    }

    private static void probeGl(JSONObject result) throws Exception {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == EGL14.EGL_NO_DISPLAY) return;
        EGLContext context = EGL14.EGL_NO_CONTEXT;
        EGLSurface surface = EGL14.EGL_NO_SURFACE;
        try {
            int[] version = new int[2], count = new int[1];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return;
            EGLConfig[] config = new EGLConfig[1];
            int[] attributes = {EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE};
            if (!EGL14.eglChooseConfig(display, attributes, 0, config, 0, 1, count, 0) || count[0] == 0) return;
            context = EGL14.eglCreateContext(display, config[0], EGL14.EGL_NO_CONTEXT,
                    new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE}, 0);
            surface = EGL14.eglCreatePbufferSurface(display, config[0],
                    new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (context == EGL14.EGL_NO_CONTEXT || surface == EGL14.EGL_NO_SURFACE ||
                    !EGL14.eglMakeCurrent(display, surface, surface, context)) return;
            result.put("renderer", GLES30.glGetString(GLES30.GL_RENDERER));
            result.put("glVersion", GLES30.glGetString(GLES30.GL_VERSION));
            result.put("glVendor", GLES30.glGetString(GLES30.GL_VENDOR));
            int[] dimensions = new int[2];
            GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, dimensions, 0);
            result.put("maxTextureSize", dimensions[0]);
            GLES30.glGetIntegerv(GLES30.GL_MAX_RENDERBUFFER_SIZE, dimensions, 0);
            result.put("maxRenderbufferSize", dimensions[0]);
            GLES30.glGetIntegerv(GLES30.GL_MAX_VIEWPORT_DIMS, dimensions, 0);
            result.put("maxViewportWidth", dimensions[0]).put("maxViewportHeight", dimensions[1]);
            GLES30.glClearColor(16f/255f, 32f/255f, 48f/255f, 1);
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
            ByteBuffer pixel = ByteBuffer.allocateDirect(4);
            GLES30.glReadPixels(0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel);
            result.put("gles3", GLES30.glGetError() == GLES30.GL_NO_ERROR &&
                    Math.abs((pixel.get(0) & 255) - 16) <= 1 &&
                    Math.abs((pixel.get(1) & 255) - 32) <= 1 &&
                    Math.abs((pixel.get(2) & 255) - 48) <= 1);
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface);
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
            EGL14.eglTerminate(display);
            EGL14.eglReleaseThread();
        }
    }

    static native long[] probeVulkan(String nativeLibraryDir, String customPath);
    static native long[] probePanvkPresentationRetry(String nativeLibraryDir, String customPath);
    static native long[] probeForeverPanvkR10(String nativeLibraryDir, String customPath);
    @Override public void onDestroy() {
        super.onDestroy();
        // This process owns only this short probe. Termination also bounds a wedged driver call.
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
