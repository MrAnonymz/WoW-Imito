package com.winlator.wowmobile;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Called only after WrathRTWineAlphaFix authenticates the bundled PE32 DLL.
 * Wine10.10 buffer_resource_sub_resource_map adds the offset to a null backing
 * pointer and returns S_OK if both the GL map and system-memory copy are absent.
 * Return E_OUTOFMEMORY with NULL data and undo map_count in that case. The
 * original successful path and all graphics capability choices are retained.
 * A separate Wine upload path also passed failed GL mappings straight to memcpy.
 * That path now uses Wine's existing glBufferSubData upload on map failure,
 * retaining range offsets and command-fence tracking; successful maps stay intact.
 * Source-level patch and binary fault-injection tests live outside APK assets.
 */
final class WrathRTWineBufferGuard {
    static final int SIZE = 3198976;
    static final String PREVIOUS_SHA256 = "89fe49b8ae1f6f2953d5b461c6b77443e8c5fe71266a2568ec19a424b1c74f06";
    static final String SHA256 = "67aa1f16a90d278b29b2be65ab018c778b2a1f7f04e1b30d16adc7e17956160e";
    private WrathRTWineBufferGuard() {}

    static byte[] apply(byte[] alphaPatched) {
        if (alphaPatched.length != 3194880) throw new IllegalArgumentException("Unexpected Wine image");
        byte[] result = Arrays.copyOf(alphaPatched, SIZE);
        ByteBuffer pe = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        // Extra executable/read-only section; no new imports or relocations.
        pe.putShort(0x86, (short)11);
        pe.putInt(0x9c, pe.getInt(0x9c) + 4096); // SizeOfCode
        pe.putInt(0xd0, 0x316000);               // SizeOfImage
        pe.putInt(0xd8, 0);                     // CheckSum
        pe.position(0x308);
        pe.put(new byte[]{'.','i','m','m','a','p',0,0});
        pe.putInt(83).putInt(0x315000).putInt(4096).putInt(3194880);
        pe.putInt(0).putInt(0).putShort((short)0).putShort((short)0).putInt(0x60000020);
        putHex(result, 0x1aa9e, "e95da52f0090");
        putHex(result, 3194880,
                "85c075178b5510c70200000000836b0801b80e000780e99a5ad0ff8b5d108d1430e97e5ad0ff");
        // After wined3d_context_gl_map_bo_address: EAX is the map, EDI is
        // dst_bo, EBX is ranges. NULL branches to the original upload block.
        // A valid map replays all five overwritten bytes, then resumes memcpy.
        putHex(result, 0x188d2d, "e90ec31800");
        putHex(result, 3194880 + 64, "85c07505e94d39e7ff8b4df089c2e9df3ce7ff");
        return result;
    }

    /** Caller first authenticates PREVIOUS_SHA256. Recover the alpha-only
     * image so the normal original-hash/backup checks also govern migration. */
    static byte[] removePreviousGuard(byte[] previous) {
        if (previous.length != SIZE) throw new IllegalArgumentException("Unexpected Wine image");
        byte[] result = Arrays.copyOf(previous, 3194880);
        ByteBuffer pe = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        pe.putShort(0x86, (short)10);
        pe.putInt(0x9c, 0x1f9000);
        pe.putInt(0xd0, 0x315000);
        pe.putInt(0xd8, 0x31b8f9);
        Arrays.fill(result, 0x308, 0x330, (byte)0);
        putHex(result, 0x1aa9e, "8b5d108d1430");
        return result;
    }

    private static void putHex(byte[] target, int offset, String value) {
        for (int i=0; i<value.length(); i+=2)
            target[offset+i/2]=(byte)Integer.parseInt(value.substring(i,i+2),16);
    }
}
