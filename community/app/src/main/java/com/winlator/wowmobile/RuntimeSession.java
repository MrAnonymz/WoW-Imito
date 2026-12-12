package com.winlator.wowmobile;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Serializes runtime preparation/start with teardown without blocking the Android UI.
 * A stop before preparation skips it; a stop during a native start waits on this
 * worker, then releases the process and its lease before reporting completion. */
public final class RuntimeSession {
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "RuntimeSession");
        thread.setDaemon(true);
        return thread;
    });
    private final Runnable cleanup;
    private volatile boolean stopping;
    private boolean submitted, cleanupSubmitted;

    public RuntimeSession(Runnable cleanup) { this.cleanup = cleanup; }
    public boolean isStopping() { return stopping; }
    /** Cancel startup immediately, while the caller detaches its UI/input callbacks. */
    public void requestStop() { stopping = true; }

    public synchronized void prepare(Runnable preparation) {
        if (stopping) return;
        if (submitted) throw new IllegalStateException("Runtime preparation already started.");
        submitted = true;
        worker.execute(() -> { if (!stopping) preparation.run(); });
    }

    public synchronized void stop(Runnable complete) {
        stopping = true;
        if (cleanupSubmitted) return;
        cleanupSubmitted = true;
        worker.execute(() -> {
            cleanup.run();
            if (complete != null) complete.run();
        });
        worker.shutdown();
    }
}
