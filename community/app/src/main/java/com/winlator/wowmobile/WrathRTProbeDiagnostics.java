package com.winlator.wowmobile;

import org.json.JSONObject;

/** Bounded observations only; these fields never authorize a graphics path. */
final class WrathRTProbeDiagnostics {
    private String system = "not_started", alternative = "not_requested", candidate;
    private int fallback = -1;
    private WrathRTProbeSequence.Stage active;
    private final java.util.Map<WrathRTProbeSequence.Stage, String> startFailures =
            new java.util.EnumMap<>(WrathRTProbeSequence.Stage.class);
    private final java.util.Map<WrathRTProbeSequence.Stage, String> bindFailures =
            new java.util.EnumMap<>(WrathRTProbeSequence.Stage.class);

    void started(WrathRTProbeSequence.Stage stage) {
        active = stage;
        state(stage, "running");
    }
    void received(WrathRTProbeSequence.Stage stage, boolean complete, JSONObject value) {
        if (!pending(stage)) return;
        if (!complete) { if (value != null) state(stage, "partial"); return; }
        String result = value == null ? "no_result" : "complete";
        if (stage == WrathRTProbeSequence.Stage.ALTERNATIVE && value != null) {
            String reported = value.optString("alternativeProbeState");
            if (reported.matches("passed|rejected|no_result|ineligible|prerequisites_failed|library_unavailable|java_error|native_link_error"))
                result = reported;
        }
        state(stage, result);
    }
    void processDied(WrathRTProbeSequence.Stage stage) {
        if (pending(stage)) state(stage, "process_died");
    }
    void startFailed(WrathRTProbeSequence.Stage stage) {
        if (pending(stage)) state(stage, "start_failed");
    }
    void startRejected(WrathRTProbeSequence.Stage stage, RuntimeException error) {
        if (pending(stage)) startFailures.put(stage, failureKind(error));
    }
    void bindingRejected(WrathRTProbeSequence.Stage stage, RuntimeException error) {
        if (pending(stage)) bindFailures.put(stage, error == null ? "returned_false" : failureKind(error));
    }
    // Never retain exception messages, stack traces, paths or platform-supplied text.
    private static String failureKind(RuntimeException error) {
        if (error instanceof SecurityException) return "security_denied";
        if (error instanceof IllegalStateException) return "illegal_state";
        if (error instanceof IllegalArgumentException) return "illegal_argument";
        if (error instanceof UnsupportedOperationException) return "unsupported";
        return "runtime_exception";
    }
    void timedOut() {
        if (active != null && pending(active)) state(active, "timed_out");
    }
    void decision(WrathRTVulkanDriver driver, int level, boolean requested, boolean prerequisites) {
        candidate = driver == null ? null : driver.id;
        fallback = Math.max(0, Math.min(4, level));
        alternative = requested ? "pending" : !prerequisites ? "prerequisites_failed" :
                driver == null ? "ineligible" : level >= 4 ? "recovery_exhausted" : "system_usable";
    }
    boolean systemComplete() { return "complete".equals(system); }
    void recovered() { fallback = 0; }
    void usedFallback(int level) { fallback = level; }
    void append(JSONObject facts) {
        if (facts == null) return;
        put(facts, "systemProbeState", system);
        put(facts, "alternativeProbeState", alternative);
        for (WrathRTProbeSequence.Stage stage : new WrathRTProbeSequence.Stage[]{
                WrathRTProbeSequence.Stage.SYSTEM, WrathRTProbeSequence.Stage.ALTERNATIVE}) {
            String prefix = stage == WrathRTProbeSequence.Stage.SYSTEM ? "systemProbe" : "alternativeProbe";
            facts.remove(prefix + "StartFailure"); facts.remove(prefix + "BindFailure");
            if (startFailures.containsKey(stage)) put(facts, prefix + "StartFailure", startFailures.get(stage));
            if (bindFailures.containsKey(stage)) put(facts, prefix + "BindFailure", bindFailures.get(stage));
        }
        if (candidate != null) put(facts, "alternativeCandidate", candidate);
        if (fallback >= 0) put(facts, "graphicsFallbackLevel", fallback);
    }
    private boolean pending(WrathRTProbeSequence.Stage stage) {
        String value = stage == WrathRTProbeSequence.Stage.SYSTEM ? system : alternative;
        return value.equals("running") || value.equals("partial");
    }
    private void state(WrathRTProbeSequence.Stage stage, String value) {
        if (stage == WrathRTProbeSequence.Stage.SYSTEM) system = value;
        else alternative = value;
    }
    private static void put(JSONObject value, String key, Object item) {
        try { value.put(key, item); } catch (Exception ignored) { /* Diagnostics cannot block launch. */ }
    }
    static void resetAlternative(JSONObject facts) {
        for (String key : new String[]{"alternativeId", "alternativeHash", "alternativeApi",
                "alternativeDriver", "alternativeFlags", "alternativeProbeState", "alternativePresentationRetested"}) facts.remove(key);
    }
    static void alternativeResult(JSONObject facts, WrathRTVulkanDriver driver, long[] vk) {
        if (vk == null || vk.length != 5) {
            put(facts, "alternativeProbeState", "no_result");
            return;
        }
        put(facts, "alternativeApi", vk[0]);
        put(facts, "alternativeDriver", vk[1]);
        put(facts, "alternativeFlags", vk[4]);
        boolean passed = WrathRTVulkanDriver.usableVortek((int)vk[0], (int)vk[4]);
        put(facts, "alternativeProbeState", passed ? "passed" : "rejected");
        // Failure facts are retained without granting the activation identity.
        if (passed) {
            put(facts, "alternativeId", driver.id);
            put(facts, "alternativeHash", driver.sha256);
        }
    }
}
