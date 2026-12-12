package com.winlator.wowmobile.official;

import org.json.JSONArray;
import org.json.JSONObject;

/** Reuse the last bounded session before it is replaced; no new gameplay polling. */
final class ForeverMemoryEvidence {
    private static final long MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000;
    private static final long MAX_SESSION_MS = 24L * 60 * 60 * 1000;
    private static final long PRESSURE_SPAN_MS = 15000;
    private ForeverMemoryEvidence() { }

    static boolean sustainedPressure(JSONObject previous, JSONObject session, String scope, long now) {
        if (previous == null || session == null || scope == null || scope.isEmpty()) return false;
        long started = previous.optLong("started");
        if (started <= 0 || started > now || now - started > MAX_AGE_MS ||
                session.optLong("started") != started || !scope.equals(session.optString("scope")) ||
                previous.optInt("versionCode") <= 0 ||
                previous.optInt("versionCode") != session.optInt("versionCode")) return false;
        JSONArray samples = session.optJSONArray("samples");
        if (samples == null || samples.length() > 24) return false;
        long firstLow = -1, lastResource = -1;
        boolean sustained = false;
        for (int i = 0; i < samples.length(); i++) {
            JSONObject sample = samples.optJSONObject(i);
            if (sample == null) continue;
            // Resource observations can be copied into several bridge samples.
            // Count their own clock, not the later frame/write timestamp.
            long resource = sample.optLong("resourceAtMs", -1);
            long available = sample.optLong("availableRamMiB", -1);
            if (resource < 0 || resource <= lastResource || resource > MAX_SESSION_MS ||
                    resource > now - started || available <= 0) continue;
            lastResource = resource;
            if (available >= 1024) {
                firstLow = -1;
                sustained = false;
            } else if (available <= 512 || sample.optBoolean("memoryPressure")) {
                if (firstLow < 0) firstLow = resource;
                if (resource - firstLow >= PRESSURE_SPAN_MS) sustained = true;
            }
        }
        return sustained;
    }
}
