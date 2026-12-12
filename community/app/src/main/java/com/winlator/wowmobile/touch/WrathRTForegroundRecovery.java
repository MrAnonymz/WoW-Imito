package com.winlator.wowmobile.touch;

/** One activation retry for a sustained native-background frame cadence.
 * No timer, synthetic click, CVar change or work at normal frame rates.
 * The caller must keep native modal dialogs ahead of the game window.
 */
public final class WrathRTForegroundRecovery {
    private long first = -1, lastSample = -1, lastRetry = -10000;
    private boolean retried;
    public boolean observe(WrathRTGameState state, boolean foreground, long now) {
        if (!foreground || state == null || !state.world() || !state.fresh(now) ||
                state.has(WrathRTGameState.TEXT_FOCUS)) {
            first = lastSample = -1; retried = false; return false;
        }
        if (state.diagnosticKind != 5 || state.diagnosticValues == null ||
                state.diagnosticValues.length < 3) return false;
        int[] f = state.diagnosticValues;
        // 15 FPS / 66.7 ms, including an entire two-second slow-frame window.
        // An isolated slow frame, shader compilation or 40 FPS Eco is not this.
        boolean backgroundCadence = f[0] >= 29 && f[0] <= 31 && f[1] >= 60 &&
                f[1] <= 85 && f[2] >= 25 && f[2] <= 33;
        if (!backgroundCadence) { first = lastSample = -1; retried = false; return false; }
        if (lastSample < 0 || now - lastSample > 5000 || now < lastSample) first = now;
        lastSample = now;
        if (retried || now - first < 1500 || now - lastRetry < 8000) return false;
        retried = true; lastRetry = now; return true;
    }
}
