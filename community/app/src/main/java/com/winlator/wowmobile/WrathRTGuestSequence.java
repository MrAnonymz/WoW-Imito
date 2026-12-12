package com.winlator.wowmobile;

import java.util.function.IntConsumer;

/** One optional short preparation process, followed by the tracked game runtime.
 * Completion and cancellation race safely even when spawn has not returned yet. */
public final class WrathRTGuestSequence {
    public interface Spawner { int spawn(String command, IntConsumer completion); }
    private final Spawner spawner;
    private final IntConsumer killer, completion;
    private Ticket current;
    private boolean closed;
    private static final class Ticket {
        int pid = -1;
        boolean exited, cancelled;
    }

    public WrathRTGuestSequence(Spawner spawner, IntConsumer killer, IntConsumer completion) {
        this.spawner = spawner; this.killer = killer; this.completion = completion;
    }
    public void start(String preparation, String game) {
        synchronized (this) {
            if (current != null || closed) throw new IllegalStateException("Session already started");
        }
        launch(preparation == null ? game : preparation, preparation == null ? null : game);
    }
    private void launch(String command, String next) {
        Ticket ticket = new Ticket();
        synchronized (this) {
            if (closed) return;
            current = ticket;
        }
        int launched;
        try { launched = spawner.spawn(command, status -> ended(ticket, status, next)); }
        catch (RuntimeException failure) { launched = -1; }
        synchronized (this) {
            ticket.pid = launched;
            if (ticket.cancelled && !ticket.exited && launched > 0) killer.accept(launched);
        }
        if (launched <= 0) ended(ticket, 127, next);
    }
    private void ended(Ticket ticket, int status, String next) {
        boolean finished;
        synchronized (this) {
            if (ticket.exited) return;
            ticket.exited = true;
            if (closed || ticket.cancelled || current != ticket) return;
            finished = status != 0 || next == null;
            if (finished) closed = true;
        }
        if (finished) completion.accept(status);
        else launch(next, null);
    }
    public synchronized int pid() {
        return current == null || current.exited || current.cancelled ? -1 : current.pid;
    }
    public synchronized void stop() {
        closed = true;
        if (current != null && !current.exited && !current.cancelled) {
            current.cancelled = true;
            if (current.pid > 0) killer.accept(current.pid);
        }
    }
}
