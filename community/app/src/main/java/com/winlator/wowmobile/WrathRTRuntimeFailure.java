package com.winlator.wowmobile;

import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Classifies fixed startup errors. Raw runtime output and command arguments are never retained. */
public final class WrathRTRuntimeFailure {
    private static volatile String category = "";
    private static volatile String preparation = "";
    private static String expectedGameExecutable = "";
    private static boolean terminalGameLoadFailure;
    private static boolean classicGraphicsDialog;
    private static long generation;
    private WrathRTRuntimeFailure() {}
    public static synchronized void reset() {
        generation++; category = ""; preparation = "";
        expectedGameExecutable = ""; terminalGameLoadFailure = false; classicGraphicsDialog = false;
        GameRuntimeEvidence.reset();
    }
    /** Set from the validated launch selection, never a title or a guessed PID. */
    public static synchronized void watchGameExecutable(String executable) {
        expectedGameExecutable=executable!=null && executable.matches("(?i)[a-z0-9_.+\\-]{1,64}\\.exe")
                ? executable.toLowerCase(java.util.Locale.ROOT) : "";
        terminalGameLoadFailure=false;
    }
    public static synchronized boolean terminalGameLoadFailure() {
        // DLL initialization can fail after a proven renderer failure. Keep
        // that existing graphics recovery authoritative over the final loader
        // message; a missing dependency alone must still never downgrade GPU.
        return terminalGameLoadFailure && !graphics();
    }
    /** A new child pipe must exclude old children without discarding a fatal
     * graphics error already raised by the renderer in this launch. */
    public static synchronized void nextProcess() {
        generation++;
        classicGraphicsDialog = false;
        GameRuntimeEvidence.clearRuntimePipe();
    }
    public static synchronized boolean classicGraphicsDialog() { return classicGraphicsDialog; }
    public static String category() { return category; }
    public static boolean graphics() { return "graphics_initialisation".equals(category); }
    public static synchronized void graphicsContextFailed() { category = "graphics_initialisation"; }
    /** Only the watched classic game can trigger this recovery. -1 means its
     * process was reaped before we could read the wait status. */
    public static synchronized void classicGameExitedBeforePresent(int status, long gameWindowId) {
        if (status == -1 && category.isEmpty() && GameRuntimeEvidence.recordClassicReadyWithoutPresentExit(gameWindowId))
            graphicsContextFailed();
    }
    /** Only terminal render operations, not recoverable swapchain resize or
     * DXVK's optional-feature device-creation retries. Exclude old callbacks. */
    public static synchronized void vulkanRenderFailure(long evidenceGeneration, int stage, int result) {
        if (evidenceGeneration == GameRuntimeEvidence.generation() && result == -4 &&
                (stage == 12 || stage == 13 || stage == 14 || stage == 16 || stage == 17 || stage == 19 || stage == 20))
            graphicsContextFailed();
    }
    public static synchronized void nativePreparationFailed() {
        if (!graphics()) category = "native_preparation";
    }
    public static synchronized void nativePreparationFailed(String stage, Throwable failure) {
        if (graphics()) return;
        nativePreparationFailed();
        preparation=RuntimePreparationFailure.encode(stage,failure);
    }
    public static String preparation() { return "native_preparation".equals(category) ? preparation : ""; }
    public static boolean canRetry(boolean nativeRuntime) {
        return graphics() || nativeRuntime &&
                ("native_loader".equals(category) || "native_preparation".equals(category));
    }
    private static void accept(String line, long sourceGeneration, boolean box64) {
        synchronized (WrathRTRuntimeFailure.class) {
            if (sourceGeneration != generation) return;
            if (box64) {
                // Only complete lines reach the exact-format classifiers. A
                // loader path can contain words recognized by the legacy scanner.
                String complete = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
                if (GameRuntimeEvidence.acceptBox64(complete) || GameRuntimeEvidence.acceptClassicWineLoader(complete)) return;
            }
            // Wine emits this before waiting for OK. gx.log can stay buffered
            // until the game exits. Discard all message-box text at this point.
            int dialog = line.indexOf(":trace:msgbox:MSGBOX_OnInit ");
            if (dialog >= 0) {
                int message = dialog + ":trace:msgbox:MSGBOX_OnInit ".length();
                if (line.startsWith("L\"World of Warcraft was unable to start up 3D acceleration.", message)
                        || line.startsWith("L\"World of Warcraft no ha podido iniciar la aceleración 3D.", message)
                        || line.startsWith("L\"World of Warcraft no ha podido iniciar la aceleraci\\00f3n 3D.", message))
                    classicGraphicsDialog = true;
                return;
            }
            GameRuntimeEvidence.accept(line);
        }
        String value = "";
        if (GameRuntimeEvidence.fatalModuleLoad(line)) value = "guest_module_load";
        else if (line.contains("error while loading shared libraries") ||
                line.contains("failed to load ntdll.so") || line.contains("failed to load l_intl.nls")) value = "native_loader";
        else if (line.contains("Permission denied") || line.contains("Operation not permitted")) value = "runtime_permission";
        else if (line.contains("VK_ERROR_DEVICE_LOST") || line.contains("VK_ERROR_INCOMPATIBLE_DRIVER") || line.contains("VK_ERROR_FEATURE_NOT_PRESENT") ||
                line.contains("Failed to create Vulkan instance") || line.contains("DXVK: No adapters found") ||
                line.contains("DxvkInstance: Failed to create instance") ||
                line.contains("DxvkInstance::createInstance: Failed to create Vulkan") ||
                line.contains("DxvkInstance::enumAdapters: Failed to enumerate adapters") ||
                // DXVK also emits an error with this prefix while retrying
                // device creation without CUDA interop. Only the terminal
                // message proves failure; do not abort its internal retry.
                line.trim().endsWith("DxvkAdapter: Failed to create device") ||
                line.contains("Required Vulkan extension") && line.contains("not supported"))
            value = "graphics_initialisation";
        if (!value.isEmpty()) {
            synchronized (WrathRTRuntimeFailure.class) {
                // A surviving Wine child can retain an old output pipe after
                // Process.waitFor and its bounded reader join have completed.
                // Never let that old process downgrade a subsequent launch.
                if (sourceGeneration != generation) return;
                // A generic follow-up error must not erase the graphics root cause.
                if (!graphics() && (!"guest_module_load".equals(category) || "graphics_initialisation".equals(value))) category = value;
                // Publish the terminal decision together with its classification;
                // the UI can consume it immediately from another thread.
                if (!expectedGameExecutable.isEmpty() &&
                        expectedGameExecutable.equals(GameRuntimeEvidence.fatalExecutableLoad(line)))
                    terminalGameLoadFailure=true;
                android.util.Log.e("WrathRTRuntime", "Runtime start failure: " + value);
            }
        }
    }
    private static synchronized void reportPipe(long sourceGeneration, int status) {
        if (sourceGeneration == generation) GameRuntimeEvidence.runtimePipe(status);
    }

    public static Thread consume(InputStream stream) {
        return consume(stream, false);
    }
    public static Thread consume(InputStream stream, boolean box64) {
        final long sourceGeneration;
        synchronized (WrathRTRuntimeFailure.class) {
            sourceGeneration = generation;
            GameRuntimeEvidence.runtimePipe(0);
        }
        Thread reader = new Thread(() -> {
            boolean received = false;
            int end = 2; // EOF or read failure, with a separate bit for observed output.
            try (InputStream input = stream) {
                byte[] bytes = new byte[512]; int length = 0, next;
                while ((next = input.read()) != -1) {
                    if (!received) {
                        received = true;
                        reportPipe(sourceGeneration, 1);
                    }
                    if (next == '\n') {
                        accept(new String(bytes,0,length,StandardCharsets.UTF_8),sourceGeneration,box64 && length < bytes.length);
                        length=0;
                    }
                    else if (length < bytes.length) bytes[length++]=(byte)next;
                }
                if (length>0) accept(new String(bytes,0,length,StandardCharsets.UTF_8),sourceGeneration,box64 && length < bytes.length);
            } catch (IOException unavailable) { end = 4; }
            finally { reportPipe(sourceGeneration, end + (received ? 1 : 0)); }
        }, "WrathRTStartupErrors");
        reader.setDaemon(true); reader.start(); return reader;
    }
}
