package com.winlator.wowmobile;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Bounded, isolated driver checks. All callbacks run on the owner thread. */
final class WrathRTProbeSequence<T> {
    enum Stage { SYSTEM, ALTERNATIVE, FOREVER_PANVK_R10 }
    interface Result<T> { void receive(boolean complete, T value); }
    interface Backend<T> {
        void start(Stage stage, T measured, Result<T> result);
        void stop(Stage stage, Runnable stopped);
        void deadline(Runnable task);
        void cancelDeadline(Runnable task);
    }
    private final Backend<T> backend;
    private final Predicate<T> alternative;
    private final Predicate<T> foreverPanvkR10;
    private final Consumer<T> complete;
    private Stage stage;
    private T measured;
    private Runnable deadline;
    private boolean finished;
    private boolean stopping;

    WrathRTProbeSequence(Backend<T> backend, Predicate<T> alternative, Consumer<T> complete) {
        this(backend, alternative, ignored -> false, complete);
    }
    WrathRTProbeSequence(Backend<T> backend, Predicate<T> alternative, Predicate<T> foreverPanvkR10,
                         Consumer<T> complete) {
        this.backend = backend;
        this.alternative = alternative;
        this.foreverPanvkR10 = foreverPanvkR10;
        this.complete = complete;
    }
    void start() {
        if (stage != null || finished) return;
        run(Stage.SYSTEM);
    }
    private void run(Stage next) {
        stage = next;
        stopping = false;
        deadline = () -> receive(next, true, null);
        backend.deadline(deadline);
        try { backend.start(next, measured, (done, value) -> receive(next, done, value)); }
        catch (RuntimeException unavailable) { receive(next, true, null); }
    }
    private void receive(Stage from, boolean done, T value) {
        // A timed-out service can still send an already queued Binder result.
        // It must never replace the newer result or complete Play twice.
        if (finished || stopping || from != stage) return;
        if (value != null) measured = value;
        if (!done) return;
        stopping = true;
        backend.cancelDeadline(deadline);
        backend.stop(from, () -> stopped(from));
    }
    private void stopped(Stage from) {
        if (finished || from != stage || !stopping) return;
        if (from == Stage.SYSTEM && measured != null && alternative.test(measured)) {
            run(Stage.ALTERNATIVE);
            return;
        }
        if (from != Stage.FOREVER_PANVK_R10 && measured != null && foreverPanvkR10.test(measured)) {
            run(Stage.FOREVER_PANVK_R10);
            return;
        }
        finished = true;
        complete.accept(measured);
    }
}
