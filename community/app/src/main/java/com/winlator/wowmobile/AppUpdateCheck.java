package com.winlator.wowmobile;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Process-owned startup check. Activities observe it without owning its result. */
public final class AppUpdateCheck<T> {
    private final List<Subscription> observers = new ArrayList<>();
    private boolean started;
    private long retryAt = -1;
    private long nextBackoff = 30_000;
    private T offer;

    public synchronized boolean begin(long now) {
        if (started || now < retryAt) return false;
        started = true;
        retryAt = -1;
        return true;
    }

    public Subscription observe(Consumer<T> listener) {
        return observe(listener, () -> { });
    }

    public Subscription observe(Consumer<T> listener, Runnable onFailure) {
        Subscription subscription = new Subscription(listener, onFailure);
        T current;
        synchronized (this) {
            observers.add(subscription);
            current = offer;
        }
        if (current != null) subscription.deliver(current);
        return subscription;
    }

    public void complete(T result) {
        List<Subscription> listeners;
        synchronized (this) {
            offer = result;
            listeners = new ArrayList<>(observers);
        }
        if (result != null) for (Subscription listener : listeners) listener.deliver(result);
    }

    public void failed(long now, long minimumDelay) {
        List<Subscription> listeners;
        synchronized (this) {
            started = false;
            retryAt = now + Math.max(nextBackoff, minimumDelay);
            nextBackoff = Math.min(300_000, nextBackoff * 2);
            listeners = new ArrayList<>(observers);
        }
        for (Subscription listener : listeners) listener.retry();
    }

    public synchronized long retryDelay(long now) {
        return retryAt < 0 ? -1 : Math.max(0, retryAt - now);
    }

    /** Only an explicit player choice consumes an offer, never Activity destruction. */
    public synchronized void acknowledge(T result) {
        if (offer == result) offer = null;
    }

    public synchronized boolean isPending(T result) { return result != null && offer == result; }

    public final class Subscription implements AutoCloseable {
        private Consumer<T> listener;
        private Runnable onFailure;

        private Subscription(Consumer<T> listener, Runnable onFailure) {
            this.listener = listener;
            this.onFailure = onFailure;
        }

        private void deliver(T result) {
            Consumer<T> target;
            synchronized (AppUpdateCheck.this) { target = offer == result ? listener : null; }
            if (target != null) target.accept(result);
        }

        private void retry() {
            Runnable target;
            synchronized (AppUpdateCheck.this) { target = onFailure; }
            if (target != null) target.run();
        }

        @Override public void close() {
            synchronized (AppUpdateCheck.this) {
                listener = null;
                onFailure = null;
                observers.remove(this);
            }
        }
    }
}
