package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Original Windows client generations. Recognition is not a compatibility claim. */
public final class WowClientVersion {
    public enum Family { VANILLA, TBC, WOTLK, UNKNOWN }
    public final int major, minor, patch, build;
    public final Family family;

    private WowClientVersion(int ms, int ls) {
        major = ms >>> 16; minor = ms & 65535;
        patch = ls >>> 16; build = ls & 65535;
        family = major == 1 && minor == 12 && ((patch == 1 && build == 5875) || (patch == 2 && build == 6005)) ? Family.VANILLA :
                major == 2 && minor == 4 && patch == 3 && build == 8606 ? Family.TBC :
                major == 3 && minor == 3 && patch == 5 && build == 12340 ? Family.WOTLK : Family.UNKNOWN;
    }

    public String toString() { return major + "." + minor + "." + patch + "." + build; }

    public static WowClientVersion read(File exe) throws IOException {
        if (!exe.isFile()) throw invalid();
        try (RandomAccessFile file = new RandomAccessFile(exe, "r")) {
            return new Reader(new byte[4096], file, file.length()).read();
        }
    }

    /** Read RT_VERSION, not a version-like byte sequence in code, padding or an overlay. */
    public static WowClientVersion read(byte[] exe) throws IOException {
        if (exe == null) throw invalid();
        return new Reader(exe, null, exe.length).read();
    }

    private static IOException invalid() { return new IOException("The client has missing or invalid executable version information."); }

    static final class Reader {
        private final byte[] bytes;
        private final RandomAccessFile file;
        final int length;
        private int pageStart, pageEnd;
        private int sections, sectionTable, resourceFile, resourceSize, visits;
        private WowClientVersion result;

        Reader(byte[] bytes, RandomAccessFile file, long length) throws IOException {
            if (length < 1024 || length > 64L * 1024 * 1024) throw invalid();
            this.bytes = bytes;
            this.file = file;
            this.length = (int)length;
            pageEnd = file == null ? this.length : 0;
        }

        private void range(long offset, long count) throws IOException {
            if (offset < 0 || count < 0 || offset > length - count) throw invalid();
        }
        int byteAt(int at) throws IOException {
            if (at < pageStart || at >= pageEnd) {
                pageStart = at - at % bytes.length;
                pageEnd = Math.min(length, pageStart + bytes.length);
                file.seek(pageStart);
                file.readFully(bytes, 0, pageEnd - pageStart);
            }
            return bytes[at - pageStart] & 255;
        }
        int u16(int at) throws IOException {
            range(at, 2); return byteAt(at) | (byteAt(at + 1) << 8);
        }
        int i32(int at) throws IOException {
            range(at, 4); return u16(at) | (u16(at + 2) << 16);
        }
        long u32(int at) throws IOException { return Integer.toUnsignedLong(i32(at)); }

        private int mapped(long rva, long length) throws IOException {
            int found = -1;
            for (int i = 0; i < sections; i++) {
                int at = sectionTable + 40 * i;
                long address = u32(at + 12), rawSize = u32(at + 16), file = u32(at + 20);
                long relative = rva - address;
                // Resource bytes must physically exist, not merely lie in virtual zero padding.
                if (relative < 0 || relative > rawSize || length > rawSize - relative) continue;
                range(file + relative, length);
                if (found != -1) throw invalid();
                found = (int)(file + relative);
            }
            if (found == -1) throw invalid();
            return found;
        }

        private int resource(long relative, int length) throws IOException {
            if (relative < 0 || relative > (long)resourceSize - length) throw invalid();
            return resourceFile + (int)relative;
        }

        WowClientVersion read() throws IOException {
            if (u16(0) != 0x5a4d) throw invalid();
            long peLong = u32(60); range(peLong, 24);
            int pe = (int)peLong;
            if (pe < 64 || i32(pe) != 0x4550 || u16(pe + 4) != 0x14c ||
                    (u16(pe + 22) & 0x2000) != 0) throw invalid();
            sections = u16(pe + 6);
            int optional = pe + 24, optionalSize = u16(pe + 20);
            if (sections < 1 || sections > 96 || optionalSize < 120) throw invalid();
            range(optional, optionalSize);
            if (u16(optional) != 0x10b || u32(optional + 92) < 3) throw invalid();
            sectionTable = optional + optionalSize; range(sectionTable, 40L * sections);
            long resourceRva = u32(optional + 112), size = u32(optional + 116);
            if (resourceRva == 0 || size < 16 || size > length) throw invalid();
            resourceSize = (int)size; resourceFile = mapped(resourceRva, size);
            directory(0, 0);
            if (result == null) throw invalid();
            return result;
        }

        private void directory(long relative, int depth) throws IOException {
            if (++visits > 256) throw invalid();
            int at = resource(relative, 16);
            int count = u16(at + 12) + u16(at + 14);
            if (count > 1024) throw invalid();
            resource(relative + 16, count * 8);
            for (int i = 0; i < count; i++) {
                int entry = at + 16 + 8 * i;
                if (depth == 0 && u32(entry) != 16) continue; // RT_VERSION only
                long next = u32(entry + 4);
                boolean directory = (next & 0x80000000L) != 0;
                next &= 0x7fffffffL;
                if (depth < 2) {
                    if (!directory) throw invalid();
                    directory(next, depth + 1);
                } else {
                    if (++visits > 256) throw invalid();
                    if (directory) throw invalid(); // bounded depth; cycles cannot recurse forever
                    int data = resource(next, 16);
                    long size = u32(data + 4);
                    if (size < 92 || size > 65535) throw invalid();
                    version(mapped(u32(data), size), (int)size);
                }
            }
        }

        private void version(int at, int size) throws IOException {
            int length = u16(at), valueSize = u16(at + 2);
            if (length > size || length < 92 || valueSize != 52 || u16(at + 4) != 0) throw invalid();
            String key = "VS_VERSION_INFO\0";
            for (int i = 0; i < key.length(); i++) if (u16(at + 6 + 2 * i) != key.charAt(i)) throw invalid();
            int value = at + ((6 + 2 * key.length() + 3) & ~3);
            if (value + 52 > at + length || i32(value) != 0xfeef04bd || i32(value + 4) != 0x00010000) throw invalid();
            WowClientVersion candidate = new WowClientVersion(i32(value + 8), i32(value + 12));
            if (result != null && !result.toString().equals(candidate.toString())) throw invalid();
            result = candidate;
        }
    }
}
