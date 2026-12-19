package com.winlator.wowmobile.touch;

/** Bounded numeric bridge telemetry. No pixels, entered text or extra readbacks. */
public final class WrathRTBridgeDiagnostics {
    public static final int FIELD_COUNT = 27;
    private static volatile WrathRTBridgeDiagnostics active;
    volatile long frames, lastFrameAt, frameGapMax, requests, ready, pollFailed, timeouts;
    volatile long geometryReject, framebufferReject, syncReads, decodeCount, invalidDecode;
    volatile long reason, reasonAt, surfaceRequests, surfaceCompletions, surfaceErrors;
    volatile long surfaceStatus, surfaceMaxMs, surfaceStartedAt, surfaceInFlight, contextResets;
    volatile long lastDecodeReason;
    private volatile long uiDeliveryCount, uiDelayMax, uiDelayLast;

    public WrathRTBridgeDiagnostics() { active = this; }
    public static void clear() { active = null; }
    public void frame(long now) {
        if (lastFrameAt != 0) frameGapMax = Math.max(frameGapMax, now - lastFrameAt);
        lastFrameAt = now; frames++;
    }
    public void failure(int code, long now) { reason = code; reasonAt = now; }
    public void surfaceStarted(long now) {
        surfaceRequests++; surfaceStartedAt = now; surfaceInFlight = 1;
    }
    public void surfaceCompleted(int status, long now) {
        surfaceCompletions++; surfaceStatus = Math.max(0, status);
        if (status != 0) surfaceErrors++;
        surfaceMaxMs = Math.max(surfaceMaxMs, now - surfaceStartedAt);
        surfaceInFlight = 0;
    }
    public static void delivered(long queuedAt, long now) {
        WrathRTBridgeDiagnostics d = active;
        if (d == null) return;
        d.uiDeliveryCount++; d.uiDelayLast = Math.max(0, now - queuedAt);
        d.uiDelayMax = Math.max(d.uiDelayMax, d.uiDelayLast);
    }
    public static long[] current(long now) {
        WrathRTBridgeDiagnostics d = active;
        return d == null ? null : d.snapshot(now);
    }
    public static long lastFrameUptime() {
        WrathRTBridgeDiagnostics d = active;
        return d == null ? 0 : d.lastFrameAt;
    }
    public long[] snapshot(long now) {
        long[] values = {1, frames, age(now,lastFrameAt), frameGapMax, requests, ready,
            pollFailed, timeouts, geometryReject, framebufferReject, syncReads, decodeCount,
            invalidDecode, reason, age(now,reasonAt), surfaceRequests, surfaceCompletions,
            surfaceErrors, surfaceStatus, surfaceMaxMs, age(now,surfaceStartedAt),
            uiDeliveryCount, uiDelayMax, uiDelayLast, surfaceInFlight, contextResets, lastDecodeReason};
        for (int i=0;i<values.length;i++) values[i]=Math.max(0,Math.min(1000000000000L,values[i]));
        return values;
    }
    private static long age(long now,long at) { return at==0 ? 0 : Math.max(0,now-at); }
}
