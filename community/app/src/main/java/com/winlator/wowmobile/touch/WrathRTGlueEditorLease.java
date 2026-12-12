package com.winlator.wowmobile.touch;

/** Ends a login/name editor when its native screen has actually disappeared. */
public final class WrathRTGlueEditorLease {
    public static final long ABSENT_GRACE_MS = 1800;
    private int expectedScreen, absentSamples;
    private long lastSampleAt, absentSince = -1;

    public void arm(int screen, long now) {
        expectedScreen = screen;
        lastSampleAt = now;
        absentSamples = 0;
        absentSince = -1;
    }

    public void clear() { arm(0, 0); }

    public boolean expired(int screen, long sampledAt) {
        if (expectedScreen == 0 || sampledAt <= lastSampleAt) return false;
        lastSampleAt = sampledAt;
        if (screen == expectedScreen) {
            absentSamples = 0;
            absentSince = -1;
            return false;
        }
        if (screen != 0) { clear(); return true; }
        if (absentSince < 0) absentSince = sampledAt;
        absentSamples++;
        if (absentSamples >= 3 && sampledAt - absentSince >= ABSENT_GRACE_MS) {
            clear(); return true;
        }
        return false;
    }
}
