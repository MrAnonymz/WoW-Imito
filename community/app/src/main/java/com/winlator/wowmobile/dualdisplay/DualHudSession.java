package com.winlator.wowmobile.dualdisplay;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.winlator.renderer.DualHudReadback;
import com.winlator.renderer.GLRenderer;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Optional bridge; one capture source and exactly one owning HUD view at a time. */
public final class DualHudSession implements AutoCloseable {
    /** Replay is synchronous and must refuse stale/not-ready/held-key input. */
    public interface DockSink {
        void request(boolean wanted);
        boolean replay(boolean wanted);
        void acknowledged();
    }
    private static final int MAX_DOCK_REPLAYS = 2;
    private static final long DOCK_REPLAY_INTERVAL_MS = 750;
    private final GLRenderer renderer;
    private final float mainFraction;
    private final Predicate<DualHudGeometry> sourceValid;
    private final DockSink dockSink;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AtomicBoolean closed = new AtomicBoolean();
    private final WeakHashMap<DualHudView,Boolean> views = new WeakHashMap<>();
    // All fields below are confined to the main handler.
    private DualHudView target;
    private boolean sourceAvailable, capturing, cropped, desiredDock, viewAcknowledged;
    private long epoch, generation = -1, sequence = -1, capturedAt = -1, minimumCaptureAt;
    private int markerState;
    private int dockReplays;
    private long lastDockReplayAt;
    private final int[] marker = new int[16];
    private final Runnable expiry = () -> invalidateBeacon();

    public DualHudSession(GLRenderer renderer, float mainFraction,
            Predicate<DualHudGeometry> sourceValid, DockSink dockSink) {
        if (renderer == null || sourceValid == null || dockSink == null || !Float.isFinite(mainFraction) ||
                mainFraction < .35f || mainFraction > .85f)
            throw new IllegalArgumentException("A renderer, valid canvas predicate and main fraction are required");
        this.renderer = renderer;
        this.mainFraction = mainFraction;
        this.sourceValid = sourceValid;
        this.dockSink = dockSink;
    }

    /** Create on the UI thread. Only views created by this session may be attached. */
    public DualHudView createView(Context context, DualHudView.Sink sink, BooleanSupplier inputReady) {
        if (Looper.myLooper() != ui.getLooper()) throw new IllegalStateException("Create the HUD view on the UI thread");
        if (closed.get()) throw new IllegalStateException("HUD session is closed");
        if (inputReady == null) throw new IllegalArgumentException("HUD input readiness is required");
        final DualHudView[] owner = new DualHudView[1];
        DualHudView view = new DualHudView(context,sink,
                () -> !closed.get() && capturing && sourceAvailable && target == owner[0] && inputReady.getAsBoolean(),
                ready -> acknowledged(owner[0],ready));
        owner[0] = view;
        views.put(view,Boolean.TRUE);
        return view;
    }

    /** May be called from another thread; never waits for a frame or the GL thread. */
    public void attach(DualHudView view) {
        if (view == null) throw new IllegalArgumentException("HUD view is required");
        dispatch(() -> {
            if (closed.get()) return;
            if (!views.containsKey(view)) throw new IllegalArgumentException("HUD view belongs to another session");
            if (target == view) { startCapture();return; }
            DualHudView previous = target;
            target = null;
            if (previous != null) previous.resetSource();
            target = view;
            viewAcknowledged = false;
            target.resetSource();
            minimumCaptureAt = SystemClock.uptimeMillis();
            dock(sourceAvailable);
            updateCrop();
            startCapture();
        });
    }

    /** Stop docking, but keep reading the base beacon until the addon restores its main HUD. */
    public void detach() {
        dispatch(() -> {
            DualHudView previous = target;
            target = null;
            viewAcknowledged = false;
            if (previous != null) previous.resetSource();
            minimumCaptureAt = SystemClock.uptimeMillis();
            dock(false);
            invalidateBeacon();
        });
    }

    /** Default false: an attached display alone cannot authorize an unprepared canvas. */
    public void setSourceAvailable(boolean available) {
        dispatch(() -> {
            if (closed.get() || sourceAvailable == available) return;
            sourceAvailable = available;
            if (available) { dock(target != null);startCapture(); }
            else {
                dock(false);
                stopCapture();
                if (target != null) target.resetSource();
            }
        });
    }

    /** Explicitly restart after the caller changes the expected canvas/geometry. */
    public void refreshSource() {
        dispatch(() -> {
            if (closed.get()) return;
            stopCapture();
            if (target != null) target.resetSource();
            startCapture();
        });
    }

    @Override public void close() {
        if (!closed.compareAndSet(false,true)) return;
        dispatch(() -> {
            sourceAvailable = false;
            dock(false);
            stopCapture();
            target = null;
            for (DualHudView view : views.keySet()) view.resetSource();
            views.clear();
        });
    }

    private void dispatch(Runnable action) {
        if (Looper.myLooper() == ui.getLooper()) action.run();
        else ui.post(action);
    }

    private void startCapture() {
        if (closed.get() || capturing || !sourceAvailable) return;
        if (target != null) target.resetSource();
        final long started = ++epoch;
        capturing = true;
        cropped = false;
        generation = sequence = -1;
        dockReplays = 0;
        lastDockReplayAt = SystemClock.uptimeMillis();
        minimumCaptureAt = SystemClock.uptimeMillis();
        renderer.setCompanionCapture(mainFraction,new GLRenderer.CompanionFrames() {
            @Override public void frame(DualHudReadback.Frame frame, DualHudGeometry geometry) {
                if (frame == null) return;
                Runnable delivery = () -> deliver(started,frame,geometry);
                if (Looper.myLooper() == ui.getLooper()) delivery.run();
                else if (!ui.post(delivery)) frame.release();
            }
            @Override public void invalidated() {
                dispatch(() -> {
                    if (!current(started)) return;
                    invalidateBeacon();
                });
            }
        });
    }

    private boolean current(long started) {
        return !closed.get() && capturing && sourceAvailable && epoch == started;
    }

    private void deliver(long started, DualHudReadback.Frame frame, DualHudGeometry geometry) {
        if (!current(started)) { frame.release();return; }
        long now = SystemClock.uptimeMillis();
        if (frame.generation() < generation || (frame.generation() == generation && frame.sequence() <= sequence) ||
                frame.capturedAtMs() < minimumCaptureAt) { frame.release();updateCrop();return; }
        if (generation != frame.generation()) dockReplays = 0;
        generation = frame.generation();sequence = frame.sequence();
        boolean valid = geometry != null && frame.isCurrent() && frame.capturedAtMs() <= now &&
                frame.capturedAtMs() >= 0 && now-frame.capturedAtMs() <= DualHudView.MAX_FRAME_AGE_MS;
        if (valid) {
            try { valid = sourceValid.test(geometry); }
            catch (RuntimeException invalidSource) { valid = false; }
        }
        Bitmap bitmap = frame.bitmap();
        valid = valid && bitmap != null && !bitmap.isRecycled() && frame.width() >= 32 && frame.height() >= 4;
        int state = 0;
        if (valid) {
            for (int i=0;i<marker.length;i++) marker[i]=bitmap.getPixel(
                    DualHudGeometry.markerX(i,frame.width()),DualHudGeometry.markerY(frame.height()));
            state = DualHudGeometry.markerState(marker);
        }
        valid = valid && state != 0 && frame.isCurrent();
        if (!valid) {
            frame.release();invalidateBeacon();return;
        }
        markerState = state;capturedAt = frame.capturedAtMs();
        reconcileDock(state,now);
        ui.removeCallbacks(expiry);
        ui.postDelayed(expiry,Math.max(1,DualHudView.MAX_FRAME_AGE_MS-(now-capturedAt)+1));
        if (state == 2 && target != null && target.isAttachedToWindow() && target.isShown()) {
            // Exactly one view owns this lease, even if it rejects the marker/age.
            target.acceptFrame(frame,geometry);
        } else {
            frame.release();
            viewAcknowledged = false;
            if (target != null) target.clearFrame();
        }
        updateCrop();
    }

    private void acknowledged(DualHudView owner, boolean ready) {
        if (owner != target || !capturing || closed.get()) return;
        viewAcknowledged = ready;
        updateCrop();
    }

    private void updateCrop() {
        long now = SystemClock.uptimeMillis();
        boolean fresh = capturedAt >= minimumCaptureAt && now >= capturedAt && now-capturedAt <= DualHudView.MAX_FRAME_AGE_MS;
        crop(!closed.get() && capturing && sourceAvailable && fresh &&
                (markerState == 1 || (markerState == 2 && target != null && target.isAttachedToWindow() &&
                        target.isShown() && viewAcknowledged)));
    }

    private void dock(boolean wanted) {
        if (desiredDock == wanted) return;
        desiredDock = wanted;
        dockReplays = 0;
        lastDockReplayAt = SystemClock.uptimeMillis();
        dockSink.request(wanted);
    }

    private void reconcileDock(int state,long now) {
        if (state == (desiredDock ? 2 : 1)) {
            // A native graphics restart can reload Lua after an injected key
            // was consumed. The visible beacon, not key submission, is the ACK.
            dockReplays = 0;
            dockSink.acknowledged();
            return;
        }
        if (desiredDock && (target == null || !target.isAttachedToWindow() || !target.isShown())) return;
        if (dockReplays >= MAX_DOCK_REPLAYS || now-lastDockReplayAt < DOCK_REPLAY_INTERVAL_MS) return;
        lastDockReplayAt = now;
        // No queued replay survives a frame/epoch invalidation. Rejected input
        // sends no key and does not consume the bounded actual-send budget.
        if (dockSink.replay(desiredDock)) dockReplays++;
    }

    private void invalidateBeacon() {
        ui.removeCallbacks(expiry);
        markerState = 0;capturedAt = -1;viewAcknowledged = false;
        if (target != null) target.clearFrame();
        crop(false);
    }

    private void crop(boolean enabled) {
        if (cropped == enabled) return;
        cropped = enabled;
        renderer.setCompanionCrop(enabled);
    }

    private void stopCapture() {
        ++epoch; // Invalidate queued callbacks before clearing a displayed lease.
        boolean wasCapturing = capturing;
        capturing = false;cropped = false;
        ui.removeCallbacks(expiry);
        markerState = 0;capturedAt = -1;viewAcknowledged = false;
        if (wasCapturing) {
            // Renderer restores fullRenderArea and retires capture asynchronously.
            renderer.setCompanionCapture(0,null);
        }
    }
}
