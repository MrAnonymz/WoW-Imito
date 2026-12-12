package com.winlator.wowmobile;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import org.json.JSONObject;

/** Runs only after a measured system-driver failure or a verified exception.
 * A separate process prevents either driver's crash from discarding the other. */
public class WrathRTAlternativeProbeService extends Service {
    public static final class ForeverR10 extends WrathRTAlternativeProbeService { }

    private final IBinder lifetime = new Binder();
    private boolean startedR10;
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
        if (this instanceof ForeverR10) {
            if (startedR10) return;
            startedR10 = true;
            new Handler(Looper.getMainLooper()).postDelayed(
                    () -> android.os.Process.killProcess(android.os.Process.myPid()), 16000);
        }
        Bundle started = new Bundle(); started.putBinder("lifetime", lifetime); receiver.send(0, started);
        if (startedR10) {
            new Thread(() -> probeForeverR10(intent, receiver), "ForeverPanvkR10Probe").start();
            return;
        }
        new Thread(() -> {
            JSONObject result = null;
            try {
                result = new JSONObject(intent.getStringExtra("facts"));
                WrathRTProbeDiagnostics.resetAlternative(result);
                String abi = Build.SUPPORTED_ABIS.length == 0 ? "" : Build.SUPPORTED_ABIS[0];
                long pages = android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE);
                WrathRTVulkanDriver driver = WrathRTVulkanDriver.eligible(result.optString("renderer"),
                        Build.VERSION.SDK_INT, pages, abi);
                String nativeDir = getApplicationInfo().nativeLibraryDir;
                java.io.File file = driver == null ? null : driver.verifiedFile(nativeDir);
                if (driver == null) result.put("alternativeProbeState", "ineligible");
                else if (!result.optBoolean("gles3") || !android.os.Process.is64Bit())
                    result.put("alternativeProbeState", "prerequisites_failed");
                else if (file == null) result.put("alternativeProbeState", "library_unavailable");
                else {
                    System.loadLibrary("winlator");
                    boolean testBoth = intent.getBooleanExtra("retryLinearPanvk", false)
                            && "libimito_panvk.so".equals(driver.file);
                    long[] vk;
                    try (ImitoDriverEnvironment settings = ImitoDriverEnvironment.open(
                            result.optString("renderer"), Build.MANUFACTURER, file.getAbsolutePath())) {
                        vk = testBoth
                                ? WrathRTHardwareProbeService.probePanvkPresentationRetry(nativeDir, file.getAbsolutePath())
                                : WrathRTHardwareProbeService.probeVulkan(nativeDir, file.getAbsolutePath());
                    }
                    WrathRTProbeDiagnostics.alternativeResult(result, driver, vk);
                    if (testBoth && vk != null && vk.length == 5)
                        result.put("alternativePresentationRetested", true);
                }
            } catch (LinkageError ignored) {
                try { if (result != null) result.put("alternativeProbeState", "native_link_error"); } catch (Exception unavailable) {}
            } catch (Exception ignored) {
                try { if (result != null) result.put("alternativeProbeState", "java_error"); } catch (Exception unavailable) {}
            }
            Bundle data = new Bundle();
            if (result != null) data.putString("facts", result.toString());
            receiver.send(2, data);
            // Wait for the owner's acknowledgement/stop, bounded by its deadline.
        }, "WrathRTAlternativeProbe").start();
    }

    private void probeForeverR10(Intent intent, ResultReceiver receiver) {
        Bundle reply = new Bundle();
        try {
            JSONObject measured = new JSONObject(intent.getStringExtra("facts"));
            if (com.winlator.BuildConfig.IMITO_FOREVER && android.os.Process.is64Bit()
                    && ForeverPanvkR10.hardware(measured, Build.SOC_MODEL)) {
                String nativeDir = getApplicationInfo().nativeLibraryDir;
                java.io.File file = ForeverPanvkR10.DRIVER.verifiedFile(nativeDir);
                if (file != null) {
                    System.loadLibrary("winlator");
                    long[] vk = WrathRTHardwareProbeService.probeForeverPanvkR10(nativeDir, file.getAbsolutePath());
                    if (ForeverPanvkR10.probePassed(vk)) {
                        reply.putString("identity", ForeverPanvkR10.SHA256);
                        reply.putLongArray("vulkan", vk);
                    }
                }
            }
        } catch (Exception | LinkageError unavailable) { /* Keep the verified baseline. */ }
        receiver.send(2, reply);
    }
    @Override public void onDestroy() {
        super.onDestroy();
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
