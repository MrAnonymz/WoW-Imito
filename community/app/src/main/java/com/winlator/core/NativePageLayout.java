package com.winlator.core;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Checks the selected ARM64 ELF against the running kernel, not the CPU's potential modes. */
public final class NativePageLayout {
    private NativePageLayout() {}

    public static boolean supported(long pageBytes) {
        return pageBytes == 4096 || pageBytes == 16384;
    }

    /** Wine's unchanged native ARM64/ARM64EC PE modules also require APK-owned
     * executable storage. They are loaded by Wine, never by Android dlopen. */
    public static void verifyPackaged(File binary, long pageBytes) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(binary, "r")) {
            if (input.length() >= 64 && input.readUnsignedShort() == 0x4d5a) {
                if (pageBytes != 4096) throw new IOException("This Wine PE runtime requires 4 KB pages.");
                input.seek(60);
                long pe = Integer.toUnsignedLong(Integer.reverseBytes(input.readInt()));
                if (pe < 64 || pe > input.length() - 24) throw new IOException("Invalid Wine PE header.");
                input.seek(pe);
                if (input.readInt() != 0x50450000) throw new IOException("Invalid Wine PE signature.");
                int machine = Short.toUnsignedInt(Short.reverseBytes(input.readShort()));
                if (machine != 0x14c && machine != 0x8664 && machine != 0xaa64 && machine != 0xa641 && machine != 0xa64e)
                    throw new IOException("Unsupported Wine PE architecture.");
                return;
            }
        }
        verify(binary, pageBytes);
    }

    public static void verify(File binary, long pageBytes) throws IOException {
        if (!supported(pageBytes)) throw new IOException("Unsupported Android memory page size.");
        try (RandomAccessFile input = new RandomAccessFile(binary, "r")) {
            long length = input.length();
            if (length < 64) throw new IOException("Incomplete native runtime header.");
            byte[] bytes = new byte[64];
            input.readFully(bytes);
            ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            int type = header.getShort(16) & 65535;
            if (header.getInt(0) != 0x464c457f || bytes[4] != 2 || bytes[5] != 1 || bytes[6] != 1 ||
                    (header.getShort(18) & 65535) != 183 || (type != 2 && type != 3))
                throw new IOException("The runtime requires an ARM64 ELF executable or library.");
            long table = header.getLong(32);
            int entryBytes = header.getShort(54) & 65535, count = header.getShort(56) & 65535;
            if (entryBytes < 56 || count == 0 || count > 4096 || table < 64 ||
                    table > length || (long)entryBytes * count > length - table)
                throw new IOException("Invalid native runtime segment table.");
            boolean loadable = false;
            byte[] programBytes = new byte[56];
            ByteBuffer program = ByteBuffer.wrap(programBytes).order(ByteOrder.LITTLE_ENDIAN);
            for (int index = 0; index < count; index++) {
                input.seek(table + (long)index * entryBytes);
                input.readFully(programBytes);
                if (program.getInt(0) != 1) continue; // PT_LOAD only; guest PE/x86 files use their own loader.
                loadable = true;
                long offset = program.getLong(8), address = program.getLong(16);
                long fileBytes = program.getLong(32), memoryBytes = program.getLong(40);
                long alignment = program.getLong(48);
                if (offset < 0 || address < 0 || fileBytes < 0 || memoryBytes < fileBytes ||
                        offset > length || fileBytes > length - offset || memoryBytes > Long.MAX_VALUE - address)
                    throw new IOException("Invalid native runtime segment bounds.");
                if (alignment < pageBytes || (alignment & (alignment - 1)) != 0 ||
                        offset % pageBytes != address % pageBytes || offset % alignment != address % alignment)
                    throw new IOException("The selected runtime is not compatible with this Android memory page size.");
            }
            if (!loadable) throw new IOException("Native runtime has no loadable segments.");
        }
    }
}
