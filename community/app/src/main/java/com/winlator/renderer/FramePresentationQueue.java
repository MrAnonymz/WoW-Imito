package com.winlator.renderer;

import java.util.ArrayDeque;

/** GL-thread callbacks released only after composition, not while draining GL events. */
final class FramePresentationQueue {
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    void add(Runnable completion) { pending.addLast(completion); }
    void composed() {
        // A completion added by a callback belongs to the following frame.
        int count = pending.size();
        for (int i = 0; i < count; i++) pending.removeFirst().run();
    }
}
