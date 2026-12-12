package com.winlator.wowmobile.touch;
import java.nio.ByteBuffer;
public interface WrathRTReadback {
    int PENDING=0,READY=1,FAILED=-1;
    boolean pending();
    boolean enabled();
    boolean request(int x,int y,int width);
    int poll(ByteBuffer destination);
    void cancel();
    default void timeout() { cancel(); }
    void contextCreated();
    default void diagnostics(WrathRTBridgeDiagnostics value) {}
    /** Feedback for a completed row, after the normal protocol/CRC checks. */
    default void decoded(int reason, boolean world) {}
    default void close() {}
}
