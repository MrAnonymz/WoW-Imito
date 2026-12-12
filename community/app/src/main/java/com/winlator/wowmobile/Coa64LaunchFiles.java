package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;

/** Validates the small set of PE files required by the CoA64 launch path. */
final class Coa64LaunchFiles {
    private static final int AMD64 = 0x8664;
    private static final int PE32_PLUS = 0x20b;
    private static final int IMAGE_FILE_EXECUTABLE_IMAGE = 0x0002;
    private static final int IMAGE_FILE_DLL = 0x2000;
    private static final int SECTION_HEADER_SIZE = 40;

    private Coa64LaunchFiles() {}

    /** Returns the fixed component name that failed, or an empty string for an unavailable folder. */
    static String invalidComponent(File root) {
        if (root == null) return "";
        try {
            File canonicalRoot = root.getCanonicalFile();
            if (!canonicalRoot.isDirectory()) return "";

            Resolution executable = resolve(canonicalRoot, canonicalRoot, "CoA64.exe");
            if (executable.unavailable) return "";
            if (executable.outside || executable.file == null || !validImage(executable.file, false))
                return "CoA64.exe";

            for (String name : new String[]{"xvidcore.dll", "XvidDecoder.dll"}) {
                Resolution library = resolve(canonicalRoot, canonicalRoot, name);
                if (library.unavailable) return "";
                if (library.outside || library.file == null || !validImage(library.file, true)) return name;
            }

            Resolution x64 = resolve(canonicalRoot, canonicalRoot, "x64");
            if (x64.unavailable) return "";
            if (x64.outside) return "";
            if (x64.file == null) return "x64/d3d9.dll";
            if (!x64.file.isDirectory()) return "";
            Resolution d3d9 = resolve(canonicalRoot, x64.file, "d3d9.dll");
            if (d3d9.unavailable) return "";
            if (d3d9.outside || d3d9.file == null || !validImage(d3d9.file, true)) return "x64/d3d9.dll";
            return null;
        } catch (IOException | SecurityException unavailable) {
            return "";
        }
    }

    /** Returns the existing case-safe executable path; this does not validate or authorize launch. */
    static File executable(File root) {
        if (root == null) return null;
        try {
            File canonicalRoot = root.getCanonicalFile();
            if (!canonicalRoot.isDirectory()) return null;
            Resolution executable = resolve(canonicalRoot, canonicalRoot, "CoA64.exe");
            return executable.unavailable || executable.outside ? null : executable.file;
        } catch (IOException | SecurityException unavailable) {
            return null;
        }
    }

    /** A failed lookup or an invalid image is not evidence that the player removed the mod. */
    static boolean executableMissing(File root) {
        if (root == null) return false;
        try {
            File canonicalRoot = root.getCanonicalFile();
            Resolution item = resolve(canonicalRoot, canonicalRoot, "CoA64.exe");
            return !item.unavailable && !item.outside && item.file == null;
        } catch (IOException | SecurityException unavailable) {
            return false;
        }
    }

    private static boolean validImage(File file, boolean dll) {
        try {
            if (!file.isFile()) return false;
            long length = file.length();
            if (length <= 0) return false;
            try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
                if (length < 64 || u16(input, 0) != 0x5a4d)
                    return false;
                long peOffset = u32(input, 60);
                if (!fits(peOffset, 24, length))
                    return false;
                if (u32(input, peOffset) != 0x00004550L)
                    return false;

                long coff = peOffset + 4;
                int machine = u16(input, coff);
                int sectionCount = u16(input, coff + 2);
                int optionalSize = u16(input, coff + 16);
                int characteristics = u16(input, coff + 18);
                if (machine != AMD64)
                    return false;
                if ((characteristics & IMAGE_FILE_EXECUTABLE_IMAGE) == 0 ||
                        ((characteristics & IMAGE_FILE_DLL) != 0) != dll)
                    return false;
                if (sectionCount == 0)
                    return false;

                long optional = coff + 20;
                if (optionalSize < 112 || !fits(optional, optionalSize, length))
                    return false;
                if (u16(input, optional) != PE32_PLUS)
                    return false;

                long sectionTable = optional + optionalSize;
                long sectionBytes = (long) sectionCount * SECTION_HEADER_SIZE;
                long sectionEnd = sectionTable + sectionBytes;
                if (sectionEnd < sectionTable || !fits(sectionTable, sectionBytes, length))
                    return false;
                long sizeOfHeaders = u32(input, optional + 60);
                if (sizeOfHeaders < sectionEnd || sizeOfHeaders > length)
                    return false;

                boolean hasRawSection = false;
                for (int i = 0; i < sectionCount; i++) {
                    long section = sectionTable + (long) i * SECTION_HEADER_SIZE;
                    long rawSize = u32(input, section + 16);
                    long rawOffset = u32(input, section + 20);
                    if (rawSize == 0) continue;
                    hasRawSection = true;
                    if (rawOffset < sizeOfHeaders || !fits(rawOffset, rawSize, length))
                        return false;
                }
                if (!hasRawSection)
                    return false;
            }
            return true;
        } catch (IOException | SecurityException invalid) {
            return false;
        }
    }

    /** Find a component case-insensitively while rejecting ambiguous names and escapes. */
    private static Resolution resolve(File root, File parent, String name) throws IOException {
        if (!inside(root, parent)) return Resolution.unavailable();
        File[] entries = parent.listFiles();
        if (entries == null) return Resolution.unavailable();
        File match = null;
        for (File entry : entries) {
            if (!entry.getName().equalsIgnoreCase(name)) continue;
            if (match != null) return Resolution.unavailable();
            match = entry;
        }
        if (match == null) return Resolution.missing();
        if (!inside(root, match)) return Resolution.outside();
        return Resolution.found(match);
    }

    private static final class Resolution {
        final File file;
        final boolean unavailable;
        final boolean outside;

        private Resolution(File file, boolean unavailable, boolean outside) {
            this.file = file;
            this.unavailable = unavailable;
            this.outside = outside;
        }

        static Resolution found(File file) { return new Resolution(file, false, false); }
        static Resolution missing() { return new Resolution(null, false, false); }
        static Resolution unavailable() { return new Resolution(null, true, false); }
        static Resolution outside() { return new Resolution(null, false, true); }
    }

    private static boolean inside(File root, File child) throws IOException {
        Path rootPath = root.getCanonicalFile().toPath();
        Path childPath = child.getCanonicalFile().toPath();
        return childPath.startsWith(rootPath);
    }

    private static int u16(RandomAccessFile input, long offset) throws IOException {
        input.seek(offset);
        return input.readUnsignedByte() | (input.readUnsignedByte() << 8);
    }

    private static long u32(RandomAccessFile input, long offset) throws IOException {
        input.seek(offset);
        return (long) input.readUnsignedByte() |
                ((long) input.readUnsignedByte() << 8) |
                ((long) input.readUnsignedByte() << 16) |
                ((long) input.readUnsignedByte() << 24);
    }

    private static boolean fits(long offset, long size, long length) {
        return offset >= 0 && size >= 0 && offset <= length && size <= length - offset;
    }

}
