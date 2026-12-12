package com.winlator.wowmobile;

/** One activity's startup, using monotonic time. A slow startup is not a failure. */
public final class StartupProgress {
    public static final long NOTICE_AFTER_MS = 60_000;
    public static final int PREPARING_RUNTIME = 1, RUNTIME_SPAWNED = 2,
            GAME_WINDOW_MAPPED = 3, GAME_CONTENT_SEEN = 4;
    /** Ordinals are stored in the startup snapshot. */
    public enum NoticeChoice { NONE, WAIT, CANCEL }
    private final long started;
    private long stageAt, ended = -1;
    private int stage = PREPARING_RUNTIME;
    private boolean noticeShown, compatibilityNoticeShown;
    private NoticeChoice noticeChoice = NoticeChoice.NONE;

    public StartupProgress(long now) { started = stageAt = now; }

    public synchronized void advance(int value, long now) {
        if (ended >= 0 || value <= stage || value > GAME_CONTENT_SEEN) return;
        stage = value;
        stageAt = Math.max(started, now);
        if (value == GAME_CONTENT_SEEN) ended = stageAt;
    }

    public synchronized void finish(long now) {
        if (ended < 0) ended = Math.max(started, now);
    }

    public synchronized long remaining(long now) {
        return Math.max(0, NOTICE_AFTER_MS - Math.max(0, now - started));
    }

    /** Claim only when the owning activity can actually present its preloader. */
    public synchronized boolean claimNotice(long now, boolean eligible) {
        return claimNotice(now, eligible, false);
    }

    public synchronized boolean claimNotice(long now, boolean eligible, boolean compatibilityAvailable) {
        if (!eligible || ended >= 0 || noticeChoice == NoticeChoice.CANCEL) return false;
        if (compatibilityAvailable ? compatibilityNoticeShown : noticeShown || remaining(now) != 0) return false;
        compatibilityNoticeShown |= compatibilityAvailable;
        noticeShown = true;
        return true;
    }

    public synchronized void choose(NoticeChoice choice) {
        if (noticeShown && ended < 0 && noticeChoice != NoticeChoice.CANCEL) noticeChoice = choice;
    }

    public synchronized String stageLabel() {
        switch (stage) {
            case RUNTIME_SPAWNED: return "Starting the game";
            case GAME_WINDOW_MAPPED: return "Waiting for the first game frame";
            case GAME_CONTENT_SEEN: return "Game frame received";
            default: return "Preparing the game runtime";
        }
    }

    /** Schema, stage, elapsed ms, stage age ms, notice shown and last notice choice. */
    public synchronized long[] snapshot(long now) {
        long at = ended < 0 ? now : ended;
        return new long[]{2, stage, bounded(at - started), bounded(at - stageAt), noticeShown ? 1 : 0,
                noticeChoice.ordinal()};
    }

    private static long bounded(long value) { return Math.max(0, Math.min(86_400_000, value)); }
}
