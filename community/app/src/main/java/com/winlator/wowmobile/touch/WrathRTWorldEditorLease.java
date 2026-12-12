package com.winlator.wowmobile.touch;

/** A world editor cannot stay focused indefinitely after its addon disappears. */
public final class WrathRTWorldEditorLease {
    public static final long LOST_SIGNAL_GRACE_MS = 3000;
    private boolean armed;
    private long lastSignalAt;

    /** Returns true once per lost editor. Login/name/authenticator fields never arm it. */
    public boolean expired(boolean valid, boolean focused, boolean worldEditor, long now) {
        if (valid) {
            armed = focused && worldEditor;
            lastSignalAt = now;
        } else if (!worldEditor) {
            armed = false;
        } else if (armed) {
            if (now < lastSignalAt) lastSignalAt = now;
            if (now - lastSignalAt >= LOST_SIGNAL_GRACE_MS) {
                armed = false;
                return true;
            }
        }
        return false;
    }
}
