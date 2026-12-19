package com.winlator.xserver.extensions;

import com.winlator.xserver.Window;

/** Counts native Present work queued for the selected game window while in the foreground. */
public final class NativePresentTrace {
    public static final class Snapshot {
        public final long[] window, signals, prior;

        private Snapshot(long[] window, long[] signals, long[] prior) {
            this.prior = prior;
            this.window = window;
            this.signals = signals;
        }
    }

    static final class Interval {
        final long beganAt;
        long endedAt, queued, started, copied, skipped;
        long lastQueued, lastStarted, lastFinished, maxQueueMs, maxHandleMs;

        Interval(long now) {
            beganAt = now;
        }
    }

    private Window selected;
    private boolean resumed;
    private Interval active, latest;
    // A replacement or resume can leave a zero-frame interval in the final report.
    // Keep counters only, never a reference to the old window or its contents.
    private long[] lastWithFrames;
    private long selectionChanges, selectedQueuedTotal, otherQueuedTotal;
    private long selectedStartedTotal, selectedCopiedTotal, selectedSkippedTotal;
    private long noSelectionQueued, idleUnsubscribed, completeUnsubscribed;

    public synchronized void select(Window window, long now) {
        if (selected == window) return;
        // Count replacements and clears of a foreground selection, including a transient loss.
        if (active != null) selectionChanges++;
        selected = window;
        beginInterval(now);
    }

    public synchronized void setResumed(boolean resumed, long now) {
        if (this.resumed == resumed) return;
        this.resumed = resumed;
        beginInterval(now);
    }

    private void beginInterval(long now) {
        if (active != null) {
            active.endedAt = now;
            if (active.queued > 0) {
                int reason = !resumed ? 1 : selected == null ? 2 : 3;
                long finished = active.copied + active.skipped;
                lastWithFrames = new long[]{1, reason, active.queued, active.started,
                        active.copied, active.skipped, finished == 0 ? -1 : age(now, active.lastFinished)};
            }
        }
        active = resumed && selected != null ? new Interval(now) : null;
        if (active != null) latest = active;
    }

    synchronized Interval queued(Window window, long now) {
        if (resumed && selected == null) noSelectionQueued++;
        if (active == null || now < active.beganAt) return null;
        if (selected != window) {
            otherQueuedTotal++;
            return null;
        }
        selectedQueuedTotal++;
        active.queued++;
        active.lastQueued = now;
        return active;
    }

    synchronized boolean started(Interval interval, long queuedAt, long now) {
        selectedStartedTotal++;
        if (active != interval) return false;
        interval.started++;
        interval.lastStarted = now;
        interval.maxQueueMs = Math.max(interval.maxQueueMs, now - queuedAt);
        return true;
    }

    synchronized void finished(Interval interval, long startedAt, long now, boolean displayed,
                               boolean idleSubscribed, boolean completeSubscribed) {
        if (displayed) selectedCopiedTotal++;
        else selectedSkippedTotal++;
        if (active != interval) return;
        if (displayed) interval.copied++;
        else interval.skipped++;
        if (!idleSubscribed) idleUnsubscribed++;
        if (!completeSubscribed) completeUnsubscribed++;
        interval.lastFinished = now;
        interval.maxHandleMs = Math.max(interval.maxHandleMs, now - startedAt);
    }

    /** Subscription matches only. X11 clients do not acknowledge receipt of these events. */
    public synchronized long[] signals() {
        return new long[]{1, noSelectionQueued, idleUnsubscribed, completeUnsubscribed};
    }

    public synchronized Snapshot capture(long now) {
        long[] prior = latest != null && latest.queued == 0 && lastWithFrames != null
                ? lastWithFrames.clone() : null;
        return new Snapshot(snapshot(now), signals(), prior);
    }

    public synchronized long[] snapshot(long now) {
        Interval interval = latest;
        if (interval == null) return null;
        boolean observing = interval == active;
        long end = observing ? now : interval.endedAt;
        return new long[]{3, age(end, interval.beganAt), observing ? 1 : 0,
                interval.queued, interval.started, interval.copied, interval.skipped,
                interval.queued == 0 ? 0 : age(end, interval.lastQueued),
                interval.started == 0 ? 0 : age(end, interval.lastStarted),
                interval.copied + interval.skipped == 0 ? 0 : age(end, interval.lastFinished),
                interval.maxQueueMs, interval.maxHandleMs,
                selectionChanges, selectedQueuedTotal, otherQueuedTotal,
                selectedStartedTotal, selectedCopiedTotal, selectedSkippedTotal};
    }

    private static long age(long end, long observedAt) {
        return Math.max(0, end - observedAt);
    }
}
