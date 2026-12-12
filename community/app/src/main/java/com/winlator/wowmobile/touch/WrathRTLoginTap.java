package com.winlator.wowmobile.touch;

/** Keeps a fresh login-field hit valid for the duration of one short tap. */
public final class WrathRTLoginTap {
    private static final long SAMPLE_MAX_AGE_MS = 900;
    private static final long TAP_MAX_DURATION_MS = 500;
    private int screen, field;
    private long downAt;

    public synchronized void begin(int screen, int field, long confirmedAt, long eventTime) {
        cancel();
        if (screen == 0 || field == 0 || confirmedAt < 0 || eventTime < confirmedAt
                || eventTime - confirmedAt > SAMPLE_MAX_AGE_MS) return;
        this.screen = screen;
        this.field = field;
        downAt = eventTime;
    }

    /** A changed or unrecognized screen invalidates the pending hit immediately. */
    public synchronized void screenChanged(int newScreen) {
        if (newScreen == 0 || newScreen != screen) cancel();
    }

    public synchronized int finish(int screen, int field, long eventTime, boolean tapEligible) {
        int result = tapEligible && this.screen != 0 && this.field != 0
                && this.screen == screen && this.field == field
                && eventTime >= downAt && eventTime - downAt <= TAP_MAX_DURATION_MS
                ? this.field : 0;
        cancel();
        return result;
    }

    public synchronized void cancel() {
        screen = 0;
        field = 0;
        downAt = 0;
    }
}
