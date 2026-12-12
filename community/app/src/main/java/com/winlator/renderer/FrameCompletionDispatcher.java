package com.winlator.renderer;

import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;

/** Never release a producer buffer until its copy has completed. */
final class FrameCompletionDispatcher {
    private final Executor waiter;
    private final Executor renderer;
    private final Runnable finish;

    FrameCompletionDispatcher(Executor waiter, Executor renderer, Runnable finish) {
        this.waiter = waiter;
        this.renderer = renderer;
        this.finish = finish;
    }

    void submit(BooleanSupplier awaitCopy, Runnable notifyProducer) {
        waiter.execute(() -> {
            boolean completed;
            try { completed = awaitCopy.getAsBoolean(); }
            catch (RuntimeException unsupported) { completed = false; }
            if (completed) notifyProducer.run();
            else renderer.execute(() -> {
                // A timeout/error is not permission to reuse the producer's
                // pixels. Fall back to the original GL-thread completion path.
                finish.run();
                notifyProducer.run();
            });
        });
    }
}
