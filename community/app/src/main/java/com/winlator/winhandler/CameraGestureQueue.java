package com.winlator.winhandler;

import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Accessed under WinHandler's action lock. Never replay a stale camera gesture. */
public final class CameraGestureQueue {
    public interface Sender { void send(int flags, int dx, int dy); }
    private final Consumer<Runnable> enqueue;
    private final Sender sender;
    private final LongSupplier clock;
    private long generation, oldestMoveAt;
    private int dx, dy;
    private boolean active, pending;
    private Runnable release;
    public CameraGestureQueue(Consumer<Runnable> enqueue, Sender sender, LongSupplier clock) {
        this.enqueue = enqueue; this.sender = sender; this.clock = clock;
    }
    public void begin() {
        begin(() -> sender.send(MouseEventFlags.RIGHTDOWN, 0, 0),
                () -> sender.send(MouseEventFlags.RIGHTUP, 0, 0));
    }
    /** Key-bound native camera and mouse camera share one ordered transport. */
    public void begin(Runnable press, Runnable release) {
        if (active) end();
        active = true;
        generation++;
        this.release = release;
        enqueue.accept(press);
    }
    public void move(int x, int y) {
        if (!active || (x == 0 && y == 0)) return;
        long now = clock.getAsLong();
        // A continuous stream must not refresh the age of already queued
        // deltas. Otherwise a slow sender replays an old swipe as a sharp turn
        // as soon as it catches up, even though the newest move is only 1 px.
        if (!pending || now - oldestMoveAt > 100 || now < oldestMoveAt) {
            dx = dy = 0;
            oldestMoveAt = now;
        }
        // A stalled receiver must not turn a stream of swipes into a large burst.
        dx = bounded((long)dx + x); dy = bounded((long)dy + y);
        if (pending) return;
        pending = true;
        final long gesture = generation;
        enqueue.accept(() -> {
            if (gesture != generation) return;
            int xDelta = dx, yDelta = dy;
            pending = false; dx = dy = 0;
            long age = clock.getAsLong() - oldestMoveAt;
            if (active && age >= 0 && age <= 100 && (xDelta != 0 || yDelta != 0))
                sender.send(MouseEventFlags.MOVE, xDelta, yDelta);
        });
    }
    public void end() {
        if (!active) return;
        active = false; pending = false; dx = dy = 0; generation++;
        // Down, motion and up share the same ordered transport.
        enqueue.accept(release);
        release = null;
    }
    private static int bounded(long value) { return (int)Math.max(-128, Math.min(128, value)); }
}
