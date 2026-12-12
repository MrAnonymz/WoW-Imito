package com.winlator.xserver.events;

import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import java.io.IOException;

/** Normal focus transfer between launcher top-level windows. */
public final class FocusNotify extends Event {
    private final int window;
    public FocusNotify(boolean entered, int window) { super(entered ? 9 : 10); this.window = window; }
    @Override public void send(short sequenceNumber, XOutputStream output) throws IOException {
        try (XStreamLock lock = output.lock()) {
            output.writeByte(code);
            output.writeByte((byte)3); // NotifyNonlinear
            output.writeShort(sequenceNumber);
            output.writeInt(window);
            output.writeByte((byte)0); // NotifyNormal
            output.writePad(23);
        }
    }
}
