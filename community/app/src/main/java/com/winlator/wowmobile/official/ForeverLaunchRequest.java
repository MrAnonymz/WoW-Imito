package com.winlator.wowmobile.official;

import java.io.IOException;

/** One user Play request, delegated to the official launcher after its update check. */
public final class ForeverLaunchRequest {
    public static final String COMMAND = "--exec=launch WoWF";
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 10000;
    private static final long VIEWPORT_WAIT_MS = 60000;

    @FunctionalInterface
    public interface Dispatch { boolean send() throws IOException; }

    private boolean dispatched, gameSeen, downloadPaused;
    private long sentAt;
    private long initialRequestAt = -1;
    private long waitingSince = -1, runningSince = -1, absentSince = -1;
    private boolean earlyExit;
    private int failedAttempts;
    private long retryAt;
    private final boolean automatic;
    private boolean accountReady;
    private boolean manualPlayRequired;

    public ForeverLaunchRequest() { this(true); }
    public ForeverLaunchRequest(boolean automatic) { this.automatic = automatic; }

    /** The official launcher may queue this request across login/update checks. */
    public synchronized void initialRequest(long now) { initialRequestAt = now; }

    /** A failed preparation or process start can be retried. Once started, the launcher owns Play. */
    public synchronized boolean dispatch(ForeverProgress state, boolean gameRunning, long now, Dispatch action)
            throws IOException {
        if (gameRunning) gameSeen = true;
        if (!readyForDispatch(state, now)) return false;
        try {
            if (!action.send()) return false;
        } catch (IOException error) {
            failedAttempts++;
            retryAt = now + RETRY_DELAY_MS;
            throw error;
        }
        dispatched = true;
        sentAt = now;
        return true;
    }

    public synchronized boolean readyForDispatch(ForeverProgress state, long now) {
        return automatic && !manualPlayRequired && accountReady && state != null && state.mainWindowReady &&
                !dispatched && !gameSeen && !downloadPaused && canRequest(state) &&
                failedAttempts < MAX_ATTEMPTS && now >= retryAt &&
                (initialRequestAt < 0 || now - initialRequestAt >= 90000);
    }

    public synchronized boolean dispatchFailed() {
        return failedAttempts >= MAX_ATTEMPTS && !manualPlayRequired && accountReady && !gameSeen;
    }

    // Agent responses can briefly go stale between polls. Preserve an explicit
    // pause until the Agent reports a resume or completion.
    public synchronized void setDownloadPaused(boolean paused) { downloadPaused = paused; }
    public synchronized void setAccountReady(boolean ready) { accountReady = ready; }
    /** Let the official Play button finish an explicit account-selection visit. */
    public synchronized void requireManualPlay() { manualPlayRequired = true; }
    public synchronized boolean dispatched() { return dispatched; }

    public synchronized void gameSeen() { gameSeen = true; }

    enum GameStart { NONE, WAITING, LATE, UNKNOWN, EXITED }

    synchronized GameStart observeGame(Boolean running, boolean visible, boolean wasVisible, boolean foreground, long now) {
        if (visible) {
            gameSeen = true;
            earlyExit = false;
            waitingSince = runningSince = absentSince = -1;
            return GameStart.NONE;
        }
        if (Boolean.TRUE.equals(running)) {
            gameSeen = true;
            earlyExit = false;
        }
        if (!foreground) {
            waitingSince = runningSince = absentSince = -1;
            return GameStart.NONE;
        }
        if (!Boolean.TRUE.equals(running)) runningSince = -1;
        if (Boolean.FALSE.equals(running)) {
            if (gameSeen && !wasVisible) {
                if (absentSince < 0) absentSince = now;
                if (now - absentSince < 1500) return GameStart.WAITING;
                earlyExit = true;
                gameSeen = dispatched = false;
                // A failed attempt can be retried by the user through the
                // official launcher. Do not silently dispatch a second Play.
                manualPlayRequired = true;
            }
            waitingSince = -1;
            return earlyExit ? GameStart.EXITED : GameStart.NONE;
        }
        absentSince = -1;
        if (!gameSeen && !dispatched) return earlyExit ? GameStart.EXITED : GameStart.NONE;
        if (waitingSince < 0) waitingSince = now;
        if (Boolean.TRUE.equals(running) && runningSince < 0) runningSince = now;
        if (runningSince >= 0 && now - runningSince >= VIEWPORT_WAIT_MS) return GameStart.LATE;
        if (now - waitingSince >= VIEWPORT_WAIT_MS || running == null && unanswered(now)) return GameStart.UNKNOWN;
        return GameStart.WAITING;
    }

    /** Delegate playable installs to Battle.net; this does not mark an update complete. */
    public static boolean canRequest(ForeverProgress state) {
        if (state == null || !state.signedIn || state.loginForm || state.failed || !state.playable)
            return false;
        return state.operation.equals("UpToDate") ||
                (state.operation.equals("Update") &&
                        (state.stage.isEmpty() || state.stage.equals("Complete")));
    }

    public synchronized boolean awaitingGame(long now) {
        return dispatched && !gameSeen && now >= sentAt && now - sentAt < VIEWPORT_WAIT_MS;
    }

    public synchronized boolean unanswered(long now) {
        return dispatched && !gameSeen && now >= sentAt && !awaitingGame(now);
    }
}
