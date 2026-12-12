package com.winlator.wowmobile.official;

/** Bounded exit checks after an X11 game window disappears; no polling during normal play. */
public final class ForeverGameExitWatch {
    private long deadline = -1;
    private long absentSince = -1;

    public synchronized void windowUnmapped(long now) {
        deadline = now + 60000;
        absentSince = -1;
    }

    public synchronized void windowMapped() {
        deadline = -1;
        absentSince = -1;
    }

    public synchronized boolean needsCheck(long now) {
        return deadline >= 0 && now <= deadline;
    }

    public synchronized boolean sample(long now, Boolean gameRunning) {
        if (!needsCheck(now)) return false;
        if (!Boolean.FALSE.equals(gameRunning)) {
            absentSince = -1;
            return false;
        }
        // A resize, renderer restart or temporary process-read failure must not
        // end the session. Require the process to remain absent across polls.
        if (absentSince < 0) absentSince = now;
        if (now - absentSince < 1500) return false;
        deadline = -1;
        return true;
    }
}
