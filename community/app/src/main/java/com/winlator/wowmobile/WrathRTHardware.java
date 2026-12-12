package com.winlator.wowmobile;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.Consumer;

/** Hardware facts are measured in a disposable process, never inferred from a brand. */
public final class WrathRTHardware {
    private static final String PREFS = "wrathrt_hardware";
    private static volatile JSONObject facts;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final java.util.ArrayList<Consumer<String>> waiting = new java.util.ArrayList<>();
    private static boolean modernProbeRequested;
    private static boolean foreverPanvkR10Requested;
    private WrathRTHardware() {}

    public static void inspect(Context context, Consumer<String> complete) {
        inspect(context, false, false, complete);
    }
    public static void inspectForForever(Context context, boolean panvkR10, Consumer<String> complete) {
        inspect(context, true, panvkR10, complete);
    }
    private static void inspect(Context context, boolean modern, boolean panvkR10, Consumer<String> complete) {
        Context app = context.getApplicationContext();
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> inspect(app, modern, panvkR10, complete));
            return;
        }
        // Activity recreation / Play / Defaults can overlap. Share this live
        // measurement instead of starting competing native driver probes and
        // letting one caller terminate the other's probe process.
        modernProbeRequested |= modern;
        foreverPanvkR10Requested |= panvkR10;
        waiting.add(complete);
        if (waiting.size() > 1) return;
        WrathRTProbeDiagnostics diagnostics = new WrathRTProbeDiagnostics();
        final String[] reprobeFingerprint = {null};
        final WrathRTVulkanDriver[] reprobeCandidate = {null};
        Consumer<JSONObject> finish = result -> {
            // A one-time migration may measure an old exhausted PanVK path,
            // but only a fresh PASS for this exact bundled library restores it.
            WrathRTVulkanDriver candidate = reprobeCandidate[0];
            if (result != null && candidate != null && reprobeFingerprint[0].equals(fingerprint(result)) &&
                    candidate.id.equals(result.optString("alternativeId")) &&
                    candidate.sha256.equals(result.optString("alternativeHash")) &&
                    "passed".equals(result.optString("alternativeProbeState")) &&
                    WrathRTVulkanDriver.usableVortek(result.optInt("alternativeApi"), result.optInt("alternativeFlags")) &&
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .remove("fallback_level_" + reprobeFingerprint[0]).commit()) diagnostics.recovered();
            if (!modernProbeRequested && diagnostics.systemComplete() && retryMeasuredXclipseProfile(app, result))
                diagnostics.recovered();
            if (!modernProbeRequested && diagnostics.systemComplete() && result != null
                    && result.optBoolean("alternativePresentationRetested"))
                finishPanvkPresentationRetry(app, result, diagnostics);
            diagnostics.append(result);
            // A failed first-stage probe has no capability result. Keep its
            // failure separately so a report cannot silently show only the
            // last successful inspection. These observations never select a driver.
            JSONObject observation = new JSONObject();
            diagnostics.append(observation);
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("probe_observation", observation.toString()).apply();
            facts = result;
            String error = result == null ? "Unable to check graphics. Close other apps and try again." :
                    !result.optBoolean("arm64") ? "This game requires a 64-bit ARM Android system." :
                    !result.optBoolean("gles3") ? "This device could not initialise OpenGL ES 3.0." :
                    !com.winlator.core.NativePageLayout.supported(result.optLong("pageSize")) ?
                            "Unable to detect a supported Android memory page size." : null;
            if (error == null) {
                // The optional ICD proof belongs to this launch and is never read back from disk.
                Object panvkProof = result.remove("foreverPanvkR10");
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("facts", result.toString()).apply();
                if (panvkProof != null) try { result.put("foreverPanvkR10", panvkProof); }
                catch (org.json.JSONException ignored) { /* Run the baseline if proof is unavailable. */ }
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(app).edit()
                        .putString("gpu_renderer", result.optString("renderer"))
                        .putString("gpu_vendor", result.optString("glVendor"))
                        .putString("gpu_version", result.optString("glVersion")).apply();
            }
            java.util.ArrayList<Consumer<String>> callbacks = new java.util.ArrayList<>(waiting);
            waiting.clear();
            modernProbeRequested = false;
            foreverPanvkR10Requested = false;
            for (Consumer<String> callback : callbacks) callback.accept(error);
        };
        WrathRTProbeSequence.Backend<JSONObject> backend = new WrathRTProbeSequence.Backend<JSONObject>() {
            final java.util.Map<WrathRTProbeSequence.Stage, ProbeLifetime> processes = new java.util.EnumMap<>(WrathRTProbeSequence.Stage.class);
            final java.util.Map<Runnable, Runnable> deadlines = new java.util.HashMap<>();
            final class ProbeLifetime {
                WrathRTProbeSequence.Stage stage;
                android.os.IBinder binder;
                android.content.ServiceConnection connection;
                boolean dead;
                Runnable stopped;
                Runnable stopDeadline;
                JSONObject r10Proof;
                WrathRTProbeSequence.Result<JSONObject> callback;
                void died() {
                    if (dead) return;
                    dead = true;
                    if (stopDeadline != null) MAIN.removeCallbacks(stopDeadline);
                    if (stage != WrathRTProbeSequence.Stage.FOREVER_PANVK_R10) diagnostics.processDied(stage);
                    callback.receive(true, null);
                    if (stopped != null) { Runnable ready = stopped; stopped = null; ready.run(); }
                }
            }
            private Class<?> service(WrathRTProbeSequence.Stage stage) {
                if (stage == WrathRTProbeSequence.Stage.FOREVER_PANVK_R10)
                    return WrathRTAlternativeProbeService.ForeverR10.class;
                return stage == WrathRTProbeSequence.Stage.SYSTEM ? WrathRTHardwareProbeService.class :
                        WrathRTAlternativeProbeService.class;
            }
            @Override public void start(WrathRTProbeSequence.Stage stage, JSONObject measured,
                    WrathRTProbeSequence.Result<JSONObject> callback) {
                boolean r10 = stage == WrathRTProbeSequence.Stage.FOREVER_PANVK_R10;
                if (!r10) diagnostics.started(stage);
                ProbeLifetime process = new ProbeLifetime(); process.stage = stage; process.callback = callback; processes.put(stage, process);
                ResultReceiver receiver = new ResultReceiver(MAIN) {
                    @Override protected void onReceiveResult(int code, Bundle data) {
                        if (code == 0) {
                            process.binder = data == null ? null : data.getBinder("lifetime");
                            if (process.binder != null) try {
                                process.binder.linkToDeath(() -> MAIN.post(process::died), 0);
                            } catch (android.os.RemoteException dead) { MAIN.post(process::died); }
                            return;
                        }
                        if (r10) {
                            if (code != 2 || process.stopped != null || process.dead) return;
                            long[] vk = data == null || !ForeverPanvkR10.SHA256.equals(data.getString("identity"))
                                    ? null : data.getLongArray("vulkan");
                            if (ForeverPanvkR10.probePassed(vk)) try {
                                JSONObject proof = new JSONObject(measured.toString());
                                proof.put("foreverPanvkR10", new org.json.JSONArray(vk));
                                process.r10Proof = proof;
                            } catch (org.json.JSONException ignored) { /* Run the baseline. */ }
                            callback.receive(true, process.r10Proof);
                            return;
                        }
                        JSONObject value = null;
                        try {
                            String text = data == null ? null : data.getString("facts");
                            if (text != null) value = new JSONObject(text);
                        } catch (Exception ignored) { /* Keep the last completed measurement. */ }
                        diagnostics.received(stage, code != 1, value);
                        callback.receive(code != 1, value);
                    }
                };
                Intent intent = new Intent(app, service(stage)).putExtra("result", receiver);
                if (measured != null) {
                    intent.putExtra("facts", measured.toString());
                    if (!r10) {
                        boolean knownClassicLoss = !modernProbeRequested && WrathRTVulkanDriver.probeClassicPanvkLinear(
                                measured.optLong("vkDevice"), measured.optInt("vkDriver"));
                        intent.putExtra("retryLinearPanvk", knownClassicLoss || preferLinearPanvk(app, measured));
                    }
                }
                try { app.startService(intent); }
                catch (IllegalStateException backgroundStartDenied) {
                    if (!r10) diagnostics.startRejected(stage, backgroundStartDenied);
                    // Android can still consider the launcher background during its
                    // first activity transition. A client-bound probe has the same
                    // isolated process and lives only as long as this inspection.
                    android.content.ServiceConnection connection = new android.content.ServiceConnection() {
                        @Override public void onServiceConnected(android.content.ComponentName name, android.os.IBinder binder) { }
                        @Override public void onServiceDisconnected(android.content.ComponentName name) { process.died(); }
                        @Override public void onBindingDied(android.content.ComponentName name) { process.died(); }
                        @Override public void onNullBinding(android.content.ComponentName name) { process.died(); }
                    };
                    process.connection = connection;
                    try {
                        if (app.bindService(intent, connection, Context.BIND_AUTO_CREATE)) return;
                        if (!r10) diagnostics.bindingRejected(stage, null);
                    } catch (RuntimeException unavailable) {
                        // Security and platform errors remain bounded by the sequence.
                        if (!r10) diagnostics.bindingRejected(stage, unavailable);
                    }
                    if (!r10) diagnostics.startFailed(stage);
                    throw backgroundStartDenied;
                } catch (RuntimeException unavailable) {
                    if (!r10) {
                        diagnostics.startRejected(stage, unavailable);
                        diagnostics.startFailed(stage);
                    }
                    throw unavailable;
                }
            }
            @Override public void stop(WrathRTProbeSequence.Stage stage, Runnable stopped) {
                ProbeLifetime process = processes.get(stage);
                process.stopped = stopped;
                boolean r10 = stage == WrathRTProbeSequence.Stage.FOREVER_PANVK_R10;
                if (process.connection != null) {
                    try { app.unbindService(process.connection); }
                    catch (IllegalArgumentException notRegistered) { /* Binding failed before registration. */ }
                } else try { app.stopService(new Intent(app, service(stage))); }
                catch (RuntimeException unavailable) { if (!r10) throw unavailable; }
                // stopService is asynchronous. Starting the next check before
                // this process dies lets its pending onDestroy kill that check.
                if (process.dead || process.binder == null) {
                    process.stopped = null; stopped.run();
                } else if (r10) {
                    // Bound shutdown acknowledgement as well as native work. Only a terminated
                    // probe can grant r10; 122i never loads either probe's Vulkan namespace.
                    process.stopDeadline = () -> {
                        if (process.stopped == null) return;
                        if (process.r10Proof != null) process.r10Proof.remove("foreverPanvkR10");
                        process.stopped = null;
                        stopped.run();
                    };
                    MAIN.postDelayed(process.stopDeadline, 2500);
                }
            }
            @Override public void deadline(Runnable task) {
                Runnable tracked = () -> {
                    if (deadlines.containsKey(task)) { diagnostics.timedOut(); task.run(); }
                };
                deadlines.put(task, tracked); MAIN.postDelayed(tracked, 15000);
            }
            @Override public void cancelDeadline(Runnable task) {
                Runnable tracked = deadlines.remove(task);
                if (tracked != null) MAIN.removeCallbacks(tracked);
            }
        };
        new WrathRTProbeSequence<>(backend, result -> {
            int level = fallbackLevel(app, result);
            WrathRTVulkanDriver candidate = WrathRTVulkanDriver.eligible(result.optString("renderer"),
                    Build.VERSION.SDK_INT, result.optLong("pageSize"), result.optString("primaryAbi"));
            if (!result.optBoolean("arm64") || !result.optBoolean("gles3")) {
                diagnostics.decision(candidate, level, false, false);
                return false;
            }
            boolean geometryException = result.optLong("pageSize") == 4096 &&
                    FexGraphicsPolicy.systemGeometryBroken(result.optLong("vkVendor"),
                            result.optLong("vkDevice"), result.optLong("vkDriver"));
            boolean probeAdrenoWorkaround = !modernProbeRequested && level == 0 && classicAdrenoSystemArtifacts(result);
            boolean reprobe = !modernProbeRequested && claimPanvkRecoveryProbe(app, result, candidate, level);
            if (reprobe) { reprobeFingerprint[0] = fingerprint(result); reprobeCandidate[0] = candidate; }
            boolean requested = WrathRTVulkanDriver.shouldProbeAlternative(result.optString("renderer"),
                    Build.VERSION.SDK_INT, result.optLong("pageSize"), result.optString("primaryAbi"),
                    result.optInt("vkApi"), result.optInt("vkFlags"), reprobe ? 0 : level,
                    geometryException || probeAdrenoWorkaround) ||
                    (modernProbeRequested && WrathRTVulkanDriver.shouldProbeModernAlternative(
                            result.optString("renderer"), Build.VERSION.SDK_INT, result.optLong("pageSize"),
                            result.optString("primaryAbi"), result.optInt("vkApi"), result.optInt("vkFlags")));
            diagnostics.decision(candidate, level, requested, true);
            return requested;
        }, result -> ForeverPanvkR10.canProbe(foreverPanvkR10Requested, diagnostics.systemComplete(), result, Build.SOC_MODEL),
                finish).start();
    }

    public static JSONObject facts(Context context) {
        JSONObject value = facts;
        if (value != null) return value;
        try { return new JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("facts", "{}")); }
        catch (Exception ignored) { return new JSONObject(); }
    }

    static JSONObject probeObservations(Context context) {
        String saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("probe_observation", null);
        if (saved != null) try { return new JSONObject(saved); }
        catch (Exception ignored) { /* Older capability snapshots remain readable. */ }
        return facts(context);
    }

    public static String fingerprint(Context context) {
        return fingerprint(facts(context));
    }

    private static String fingerprint(JSONObject value) {
        String key = Build.FINGERPRINT + "|" + value.optString("renderer") + "|" +
                value.optString("glVersion") + "|" + value.optLong("vkDriver") + "|" +
                com.winlator.core.NativeRuntime.pageSize() + "|" + value.optInt("vkApi") + "|" +
                value.optInt("vkFlags") + "|profile-6|bridge-queues-futex-3|pipeline-cancel-1|" + WrathRTVulkanDriver.revision(value.optString("renderer"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < 12; i++) text.append(String.format(Locale.ROOT, "%02x", digest[i] & 255));
            return text.toString();
        } catch (Exception impossible) { throw new IllegalStateException(impossible); }
    }

    public static WrathRTGraphicsProfile profile(Context context) {
        return profile(context, null);
    }

    public static WrathRTGraphicsProfile profile(Context context, File client) {
        JSONObject value = facts(context);
        int fallback = graphicsFallbackLevel(context, client);
        boolean alternative = usesAlternative(context);
        int api = value.optInt(alternative ? "alternativeApi" : "vkApi");
        int flags = value.optInt(alternative ? "alternativeFlags" : "vkFlags");
        int wrapperFallback = fallback>=4 || (fallback>=2 && !alternative) ? 2 :
                alternative ? (fallback>=3 ? 1 : 0) : fallback;
        // Change just the probed Vulkan driver on the first attempt for #440/#444.
        if (alternative && (prefersClassicAdrenoTurnip(value, fallback) || classicLegacyDxvkOnA06(value)))
            wrapperFallback = 1;
        WrathRTGraphicsProfile selected=WrathRTGraphicsProfile.selectCapabilities(Build.SUPPORTED_ABIS, value.optString("renderer"), budgetRamBytes(context),
                api, flags, wrapperFallback);
        return alternative && !selected.legacyGlsl ? selected.withDriverIdentity(value.optString("alternativeId")) : selected;
    }

    private static int fallbackLevel(Context context) {
        return fallbackLevel(context, facts(context));
    }
    static int graphicsFallbackLevel(Context context, File client) {
        return Math.max(fallbackLevel(context), classicStartupFallbackLevel(context, client));
    }
    static int graphicsFallbackLevel(Context context) { return fallbackLevel(context); }

    private static String classicStartupFallbackKey(Context context, File client) {
        if (client == null || (!classicPanvkStartupExitMatches(context) && !classicStartupCompatibilityMatches(context)))
            return "";
        try {
            return classicStartupFallbackKey(context, ClassicVulkanDrivers.key(client));
        } catch (IOException | SecurityException unavailable) {
            return "";
        }
    }

    private static String classicStartupFallbackKey(Context context, String clientKey) {
        return "classic_panvk_startup_" + fingerprint(context) + "_" + clientKey;
    }

    private static String classicStartupExecutable(Context context, File client) {
        try {
            File chosen = new GameFolder(client).getLaunchExe(WrathRTRealmSettings.selected(context)).getCanonicalFile();
            if (!client.getCanonicalFile().equals(chosen.getParentFile()) || !chosen.isFile()) return "";
            return ClassicVulkanDrivers.hash(chosen.getName() + "|" + chosen.length() + "|" + chosen.lastModified());
        } catch (IOException | SecurityException unavailable) {
            return "";
        }
    }

    static int classicStartupFallbackLevel(Context context, File client) {
        String key = classicStartupFallbackKey(context, client);
        if (key.isEmpty()) return 0;
        SharedPreferences store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int level = store.getInt(key, 0);
        if (level != 3 && level != 4) return 0;
        String executable = classicStartupExecutable(context, client);
        return !executable.isEmpty() && executable.equals(store.getString(key + "_executable", "")) ? level : 0;
    }

    static synchronized boolean retryClassicStartupVulkan(Context context, String clientKey) {
        String key = classicStartupFallbackKey(context, clientKey);
        SharedPreferences store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return store.contains(key) && store.edit().remove(key).remove(key + "_executable").commit();
    }

    static boolean hasClassicStartupFallback(Context context, String clientPath) {
        return !clientPath.isEmpty() && classicStartupFallbackLevel(context, new File(clientPath)) != 0;
    }

    public static boolean classicStartupCompatibilityMatches(Context context) {
        JSONObject measured = facts(context);
        return ClassicStartupCompatibility.matches(Build.MANUFACTURER, Build.MODEL, Build.SOC_MODEL,
                Build.VERSION.SDK_INT, measured.optLong("vkVendor"), measured.optLong("vkDevice"),
                measured.optLong("vkDriver"), measured.optInt("vkApi"), measured.optInt("vkFlags"));
    }

    static synchronized boolean useClassicStartupCompatibility(Context context, String clientPath) {
        if (clientPath.isEmpty() || !classicStartupCompatibilityMatches(context) || usesAlternative(context)) return false;
        File client = new File(clientPath);
        String key = classicStartupFallbackKey(context, client);
        String executable = classicStartupExecutable(context, client);
        if (key.isEmpty() || executable.isEmpty() || classicStartupFallbackLevel(context, client) != 0) return false;
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(key, 4).putString(key + "_executable", executable).commit();
    }

    static synchronized boolean resetClassicStartupCompatibility(Context context, File client) {
        if (!classicStartupCompatibilityMatches(context)) return true;
        String key = classicStartupFallbackKey(context, client);
        if (key.isEmpty()) return false;
        SharedPreferences store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return !store.contains(key) || store.edit().remove(key).remove(key + "_executable").commit();
    }

    static synchronized boolean useClassicStartupFallback(Context context, String clientPath) {
        if (clientPath.isEmpty()) return false;
        File client = new File(clientPath);
        String key = classicStartupFallbackKey(context, client);
        if (key.isEmpty() || !usesAlternative(context)) return false;
        String executable = classicStartupExecutable(context, client);
        if (executable.isEmpty()) return false;
        WrathRTGraphicsProfile current = profile(context, client);
        if (current.legacyGlsl) return false;
        int level = current.wrapperConfig.contains("version=2.4.1") ? 3 : 4;
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(key, level).putString(key + "_executable", executable).commit();
    }

    /** Older releases kept a DXVK downgrade across app upgrades. Retry once on the
     * verified system driver. A new failure must keep its fallback on subsequent launches. */
    private static boolean retryMeasuredXclipseProfile(Context app, JSONObject measured) {
        if (measured == null || !measured.optBoolean("arm64") || !measured.optBoolean("gles3") ||
                measured.optLong("pageSize") != 4096 || measured.optInt("vkVendor") != 0x144d ||
                measured.optInt("vkDevice") != 0x04600200 || measured.optInt("vkDriver") != 0x06402027 ||
                measured.optInt("vkApi") < ((1 << 22) | (3 << 12))) return false;
        int flags = measured.optInt("vkFlags");
        if (!WrathRTVulkanDriver.usableVortek(measured.optInt("vkApi"), flags) || (flags & 8) == 0) return false;
        String fingerprint = fingerprint(measured);
        SharedPreferences store = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String marker = "dxvk_system_retry_156_" + fingerprint;
        if (store.getBoolean(marker, false)) return false;
        String fallback = "fallback_level_" + fingerprint;
        boolean retry = store.getInt(fallback, 0) == 1;
        SharedPreferences.Editor change = store.edit().putBoolean(marker, true);
        if (retry) change.remove(fallback);
        return change.commit() && retry;
    }

    private static boolean claimPanvkRecoveryProbe(Context context, JSONObject measured,
            WrathRTVulkanDriver candidate, int level) {
        if (candidate == null || !"libimito_panvk.so".equals(candidate.file)) return false;
        SharedPreferences store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // Keep the existing driver/shader fingerprint. Mark the migration even
        // at level0 so a new failure in this version cannot trigger another try.
        String key = "panvk_reprobe_after169_" + fingerprint(measured);
        if (store.getBoolean(key, false)) return false;
        // Persist BEFORE starting native code. A failed commit grants no retry.
        return store.edit().putBoolean(key, true).commit() && level >= 4 &&
                !WrathRTVulkanDriver.usableVortek(measured.optInt("vkApi"), measured.optInt("vkFlags"));
    }
    private static int fallbackLevel(Context context, JSONObject measured) {
        // A fresh probe has not replaced the saved facts yet. Looking up the
        // previous device/driver here can suppress a newly working Vulkan path
        // or load a bundled driver unnecessarily after an OS/driver update.
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt("fallback_level_" + fingerprint(measured), 0);
    }

    private static boolean classicAdrenoSystemArtifacts(JSONObject value) {
        return WrathRTVulkanDriver.classicAdrenoSystemArtifacts(value.optLong("vkVendor"),
                value.optLong("vkDevice"), value.optLong("vkDriver"), value.optInt("vkApi"), value.optInt("vkFlags"));
    }

    private static boolean prefersClassicAdrenoTurnip(JSONObject value, int level) {
        return level == 0 && classicAdrenoSystemArtifacts(value) &&
                "passed".equals(value.optString("alternativeProbeState")) &&
                WrathRTVulkanDriver.classicAdrenoTurnipReady(value.optString("alternativeId"),
                        value.optString("alternativeHash"), value.optInt("alternativeApi"), value.optInt("alternativeFlags"));
    }

    public static boolean usesAlternative(Context context) {
        return usesAlternative(context, true);
    }

    private static boolean classicLegacyDxvkOnA06(JSONObject measured) {
        return measured.optLong("pageSize") == 4096 && "arm64-v8a".equals(measured.optString("primaryAbi")) &&
                "passed".equals(measured.optString("alternativeProbeState")) &&
                WrathRTVulkanDriver.classicLegacyDxvkOnA06(Build.MODEL, Build.VERSION.SDK_INT,
                        measured.optLong("vkVendor"), measured.optLong("vkDevice"), measured.optInt("vkDriver"),
                        measured.optString("alternativeId"), measured.optString("alternativeHash"),
                        measured.optInt("alternativeApi"), measured.optInt("alternativeFlags"));
    }

    private static boolean usesAlternative(Context context, boolean classicWorkaround) {
        JSONObject value=facts(context);
        int level=fallbackLevel(context);
        // The pinned PanVK driver passes the linear readback probe on G52 r1,
        // but both DXVK versions reject every D3D9 output format on this GPU.
        // Keep a usable system driver eligible and leave explicit imports alone.
        if (classicPanvkNativePresentLoss(value) && !WrathRTVulkanDriver.testedLinearDma(
                value.optInt("alternativeApi"), value.optInt("alternativeFlags"))) return false;
        if (WrathRTVulkanDriver.classicPanvkCorruptTiles(value.optLong("vkDevice"),
                value.optInt("vkDriver"), value.optString("alternativeId"),
                value.optInt("alternativeApi"), value.optInt("alternativeFlags")) &&
                !(classicWorkaround && classicLegacyDxvkOnA06(value))) return false;
        if (WrathRTVulkanDriver.classicDmaOutputFails(value.optLong("vkDevice"),
                value.optString("alternativeId"), value.optInt("alternativeApi"),
                value.optInt("alternativeFlags"))) return false;
        return level<4 && (level>=2 || (classicWorkaround && prefersClassicAdrenoTurnip(value, level)) ||
                !WrathRTVulkanDriver.usableVortek(value.optInt("vkApi"),value.optInt("vkFlags"))) &&
                !value.optString("alternativeId").isEmpty() &&
                WrathRTVulkanDriver.usableVortek(value.optInt("alternativeApi"),value.optInt("alternativeFlags"));
    }
    public static int selectedVulkanFlags(Context context) {
        return facts(context).optInt(usesAlternative(context)?"alternativeFlags":"vkFlags");
    }
    public static int selectedVulkanApi(Context context) {
        return facts(context).optInt(usesAlternative(context)?"alternativeApi":"vkApi");
    }

    public static boolean classicPanvkStartupExitMatches(Context context) {
        JSONObject value = facts(context);
        return !WrathRTVulkanDriver.usableVortek(value.optInt("vkApi"), value.optInt("vkFlags")) &&
                WrathRTVulkanDriver.classicPanvkStartupExitMatches(value.optLong("vkDevice"),
                value.optInt("vkDriver"), value.optString("alternativeHash"),
                value.optInt("alternativeApi"), value.optInt("alternativeFlags"));
    }

    public static String selectedVulkanPath(Context context) {
        if(!usesAlternative(context)) return null;
        return verifiedAlternativePath(context);
    }

    private static boolean classicPanvkNativePresentLoss(JSONObject measured) {
        return WrathRTVulkanDriver.classicPanvkNativePresentLoss(measured.optLong("vkDevice"),
                measured.optInt("vkDriver"), measured.optString("alternativeId"), measured.optInt("alternativeApi"));
    }

    private static String panvkPresentationKey(JSONObject measured) {
        return "panvk_linear_after_present_loss_" + fingerprint(measured);
    }

    private static boolean preferLinearPanvk(Context context, JSONObject measured) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(panvkPresentationKey(measured), false);
    }

    static boolean retryPanvkPresentation(Context context) {
        JSONObject measured = facts(context);
        if (!GameRuntimeEvidence.lostRgbaPresentWait() || !usesAlternative(context) || useLinearPanvkAfterLoss(context)
                || classicLegacyDxvkOnA06(measured) || (measured.optInt("alternativeFlags") & 16) == 0) return false;
        WrathRTVulkanDriver driver = WrathRTVulkanDriver.eligible(measured.optString("renderer"),
                Build.VERSION.SDK_INT, com.winlator.core.NativeRuntime.pageSize(), Build.SUPPORTED_ABIS[0]);
        if (driver == null || !"libimito_panvk.so".equals(driver.file)
                || !driver.sha256.equals(measured.optString("alternativeHash"))) return false;
        SharedPreferences store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = panvkPresentationKey(measured);
        int next = profile(context).wrapperConfig.contains("version=2.4.1") ? 3 : 4;
        return !store.getBoolean(key, false) && store.edit().putBoolean(key, true)
                .putInt(key + "_fallback", next).commit();
    }

    // A native-only pass in the short probe can still lose the device in game.
    // Retry the same DXVK version only if the independent linear import passed.
    private static void finishPanvkPresentationRetry(Context context, JSONObject measured,
            WrathRTProbeDiagnostics diagnostics) {
        String key = panvkPresentationKey(measured) + "_fallback";
        SharedPreferences store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int next = store.getInt(key, 0);
        if (next != 3 && next != 4) return;
        WrathRTVulkanDriver driver = WrathRTVulkanDriver.eligible(measured.optString("renderer"),
                Build.VERSION.SDK_INT, measured.optLong("pageSize"), measured.optString("primaryAbi"));
        if (driver == null || !"libimito_panvk.so".equals(driver.file)
                || !driver.sha256.equals(measured.optString("alternativeHash"))
                || !"passed".equals(measured.optString("alternativeProbeState"))) return;
        int api = measured.optInt("alternativeApi"), flags = measured.optInt("alternativeFlags");
        if (!WrathRTVulkanDriver.usableVortek(api, flags)) return;
        int level = fallbackLevel(context, measured);
        SharedPreferences.Editor change = store.edit().remove(key);
        if (!WrathRTVulkanDriver.testedLinearDma(api, flags) && level < next) {
            level = next;
            change.putInt("fallback_level_" + fingerprint(measured), level);
        }
        if (change.commit()) diagnostics.usedFallback(level);
    }

    /** The actual linear swapchain also lost the device after the native layout failed.
     * Record GLES before the renderer exits so neither layout is retried next launch. */
    static boolean rejectFailedLinearPanvk(Context context) {
        if (!useLinearPanvkAfterLoss(context)) return false;
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("fallback_level_" + fingerprint(context), 4).commit();
    }

    public static boolean useLinearPanvkAfterLoss(Context context) {
        JSONObject measured = facts(context);
        return usesAlternative(context) && (classicPanvkNativePresentLoss(measured) || preferLinearPanvk(context, measured))
                && WrathRTVulkanDriver.testedLinearDma(measured.optInt("alternativeApi"),
                        measured.optInt("alternativeFlags"));
    }

    /** Forever has separate requirements; legacy recovery/preferences stay authoritative for legacy clients. */
    public static boolean usesAlternativeForForever(Context context) {
        return usesAlternativeForForever(facts(context));
    }

    public static boolean usesAlternativeForForever(JSONObject value) {
        if (WrathRTVulkanDriver.usableModern(value.optInt("vkApi"), value.optInt("vkFlags"))) return false;
        WrathRTVulkanDriver driver = WrathRTVulkanDriver.eligible(value.optString("renderer"),
                Build.VERSION.SDK_INT, com.winlator.core.NativeRuntime.pageSize(), Build.SUPPORTED_ABIS[0]);
        return driver != null && driver.sha256.equals(value.optString("alternativeHash")) &&
                WrathRTVulkanDriver.usableModern(value.optInt("alternativeApi"), value.optInt("alternativeFlags"));
    }
    public static String foreverVulkanPath(Context context, JSONObject measured) {
        return usesAlternativeForForever(measured) ? verifiedAlternativePath(context, measured) : null;
    }

    private static String verifiedAlternativePath(Context context) {
        return verifiedAlternativePath(context, facts(context));
    }

    private static String verifiedAlternativePath(Context context, JSONObject value) {
        WrathRTVulkanDriver driver=WrathRTVulkanDriver.eligible(value.optString("renderer"),Build.VERSION.SDK_INT,
                com.winlator.core.NativeRuntime.pageSize(),Build.SUPPORTED_ABIS[0]);
        if(driver==null || !driver.sha256.equals(value.optString("alternativeHash")))
            throw new IllegalStateException("Graphics driver identity changed. Please restart the app.");
        java.io.File file=driver.verifiedFile(context.getApplicationInfo().nativeLibraryDir);
        if(file==null) throw new IllegalStateException("The selected graphics driver could not be verified.");
        return file.getAbsolutePath();
    }

    public static boolean useFex(Context context) {
        JSONObject value = facts(context);
        if (classicLegacyDxvkOnA06(value)) return false;
        WrathRTVulkanDriver driver = WrathRTVulkanDriver.eligible(value.optString("renderer"),
                Build.VERSION.SDK_INT, com.winlator.core.NativeRuntime.pageSize(), Build.SUPPORTED_ABIS[0]);
        return fallbackLevel(context) < 4 && FexGraphicsPolicy.automatic(Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS[0],
                com.winlator.core.NativeRuntime.pageSize(), value.optLong("vkVendor"), value.optLong("vkDevice"),
                value.optLong("vkDriver"), value.optInt("alternativeApi"), value.optInt("alternativeFlags"),
                driver != null && driver.sha256.equals(value.optString("alternativeHash")),
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .getBoolean(fexFailureKey(context), false));
    }

    public static String fexVulkanPath(Context context) {
        JSONObject value=facts(context);
        boolean alternative=FexGraphicsPolicy.systemGeometryBroken(value.optLong("vkVendor"),value.optLong("vkDevice"),
                value.optLong("vkDriver")) || usesAlternative(context, false);
        int api=value.optInt(alternative?"alternativeApi":"vkApi");
        int flags=value.optInt(alternative?"alternativeFlags":"vkFlags");
        if(!WrathRTVulkanDriver.usable(api,flags))
            throw new IllegalStateException("No validated graphics path for this native runtime. Please restart from Play.");
        return alternative?verifiedAlternativePath(context):null;
    }

    public static boolean disableFailedFex(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(fexFailureKey(context), true).commit();
    }
    /** A completed client update can remove the code that crashed Vulkan.
     * Re-run the existing capability selector; never name/force a driver here. */
    public static synchronized boolean retrySupportedVulkan(Context context) {
        JSONObject value=facts(context);
        if(fallbackLevel(context)==0 ||
                !(WrathRTVulkanDriver.usableVortek(value.optInt("vkApi"),value.optInt("vkFlags")) ||
                  WrathRTVulkanDriver.usableVortek(value.optInt("alternativeApi"),value.optInt("alternativeFlags"))))return false;
        return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit()
                .remove("fallback_level_"+fingerprint(context)).commit();
    }
    private static String fexFailureKey(Context context) {
        // Recovery changes may retry a previously unavailable native runtime,
        // without discarding the unchanged renderer's compiled shader caches.
        return "fex_failed_recovery2_" + fingerprint(context);
    }

    public static WrathRTPerformanceProfile performance(Context context) {
        return new WrathRTPerformanceProfile(budgetRamBytes(context), profile(context));
    }
    private static long budgetRamBytes(Context context) {
        JSONObject value = facts(context);
        long actual = value.optLong("ramBytes");
        // Android's low-memory device classification bounds caches/workers;
        // virtual RAM / storage expansion must never be counted as physical RAM.
        return WrathRTPerformanceProfile.memoryBudgetBytes(actual, value.optBoolean("lowRamDevice"));
    }
    public static int compilerThreads(Context context) {
        JSONObject value=facts(context);
        return performance(context).compilerThreads(WrathRTCompilerBudget.threads(
                value.optInt("cpuCount",Runtime.getRuntime().availableProcessors()),
                value.optInt("performanceCores"),budgetRamBytes(context)));
    }

    public static WrathRTDisplayPolicy display(Context context) {
        android.hardware.display.DisplayManager manager = context.getSystemService(android.hardware.display.DisplayManager.class);
        android.view.Display display = manager == null ? null : manager.getDisplay(android.view.Display.DEFAULT_DISPLAY);
        int width = 1280, height = 720;
        if (display != null) {
            android.view.Display.Mode mode = display.getMode();
            width = mode.getPhysicalWidth(); height = mode.getPhysicalHeight();
        }
        JSONObject measured = facts(context);
        return new WrathRTDisplayPolicy(width, height, measured.optInt("maxTextureSize"),
                measured.optInt("maxRenderbufferSize"), measured.optInt("maxViewportWidth"),
                measured.optInt("maxViewportHeight"));
    }

    /** Called only for a failed graphics startup, never for logout/network failure. */
    public static synchronized boolean useFallback(Context context) {
        WrathRTGraphicsProfile current = profile(context);
        if (current.legacyGlsl) return false;
        boolean modern=current.wrapperConfig.contains("version=2.4.1");
        JSONObject measured = facts(context);
        int previous = fallbackLevel(context, measured);
        int level;
        if (prefersClassicAdrenoTurnip(measured, previous)) {
            // Retry the previously usable system path once before GLES.
            level = 1;
        } else if (previous == 1 && classicAdrenoSystemArtifacts(measured)) {
            level = 4;
        } else {
            level = usesAlternative(context) ? (modern ? 3 : 4) : (modern ? 1 : 2);
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("fallback_level_" + fingerprint(context), level).commit();
    }
}
