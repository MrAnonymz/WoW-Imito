package com.winlator.xserver.extensions;

import com.winlator.xconnector.XOutputStream;
import java.nio.ByteBuffer;

/** MIT-SHM wire layout from X11/extensions/shmproto.h. Call with output locked. */
public final class ShmWire {
    private ShmWire() {}
    public static void version(XOutputStream output, short sequence) {
        output.writeByte((byte)1); output.writeByte((byte)0); // no shared pixmaps
        output.writeShort(sequence); output.writeInt(0);
        output.writeShort((short)1); output.writeShort((short)1);
        output.writeShort((short)0); output.writeShort((short)0);
        output.writeByte((byte)2); // ZPixmap
        output.writePad(15);
    }
    public static void completion(XOutputStream output, short sequence, byte event, byte opcode,
                                  int drawable, int segment, int offset) {
        output.writeByte(event); output.writeByte((byte)0); output.writeShort(sequence);
        output.writeInt(drawable); output.writeShort((short)3); output.writeByte(opcode);
        output.writeByte((byte)0); output.writeInt(segment); output.writeInt(offset); output.writePad(12);
    }
    /** Native readers use a buffer's address, so position() alone cannot apply offset. */
    public static ByteBuffer image(ByteBuffer data, long offset, int width, int height, int depth, int format) {
        if (data == null || format != 2 || (depth != 24 && depth != 32) ||
                width < 1 || height < 1 || width > 32767 || height > 32767 || offset < 0) return null;
        long length = (long)width * height * 4;
        if (offset > data.limit() || length > data.limit() - offset) return null;
        ByteBuffer copy = data.duplicate().order(data.order());
        copy.position((int)offset); copy.limit((int)(offset + length));
        return copy.slice().order(data.order());
    }
}
