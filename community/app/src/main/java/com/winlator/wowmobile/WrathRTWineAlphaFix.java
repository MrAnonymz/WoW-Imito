package com.winlator.wowmobile;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Set;

/**
 * Selects Wine's existing shader alpha test for two reviewed Wine10.10 DLLs.
 * Called only before an WrathRT WineD3D session. Prepares prefix copies and the
 * dedicated application's bundled Wine modules, preserving original backups.
 * Source rationale and attribution: docs/wrathrt-wine-alpha-fix.txt.
 */
public final class WrathRTWineAlphaFix {
    public static final String BACKUP_NAME = ".wrathrt-wined3d-alpha-original.dll";

    public enum Result {
        APPLIED, ALREADY_APPLIED, MISSING, UNKNOWN_BUILD, UNSAFE_PATH,
        BACKUP_CONFLICT, SOURCE_CHANGED, IO_FAILURE
    }

    public static final class Report {
        public final Result system32;
        public final Result syswow64;
        private Report(Result system32, Result syswow64) {
            this.system32 = system32;
            this.syswow64 = syswow64;
        }
    }

    private static final byte[] ORIGINAL_BYTES = {(byte)0x0f, (byte)0x95, (byte)0xc1};
    private static final byte[] PATCHED_BYTES = {(byte)0xb1, (byte)0x00, (byte)0x90};
    private static final Spec X64 = new Spec("system32", 2969600, 0x16a151, 0x16a121,
            "fb44aedf3690bfe0a0cc2ac6643a764eb8d785040fac63a5815585918d139a55",
            "40e1fae8ee2c0a416cfa803994ead5791ec92c3c38609ffdda38f1cefa609e05",
            "448b83b806000031c98b442440448963548b942488000000448b8be00400004585c0" +
            "448b9394040000448b9bf00400000f95c183e001448ba35c050000448bab4c04000001c9");
    private static final Spec X86 = new Spec("syswow64", 3194880, 0x1772f4, 0x1772db,
            "d678bb939547d2b7f14b177f7af483ac3e7bda11656d4d4ed3bf71173876cd64",
            "f22be0975352b8f2dcd0445d4627f8ec459188ab78f5825525d2e35f03762c6b",
            "31c98b45988b55e08973548bb38806000085f68bb3b00400000f95c183e00101c909c1" +
            "89d083e00c09c831c985f6");

    private static final class Spec {
        final String directory;
        final int size, patchedSize, offset, contextOffset;
        final byte[] originalHash, patchedHash, previousHash, context;
        final boolean bufferGuard;
        Spec(String directory, int size, int offset, int contextOffset,
                String originalHash, String patchedHash, String context) {
            this.directory = directory;
            this.size = size;
            this.offset = offset;
            this.contextOffset = contextOffset;
            this.originalHash = hex(originalHash);
            this.bufferGuard = directory.equals("syswow64");
            this.previousHash = hex(patchedHash);
            this.patchedHash = hex(bufferGuard ? WrathRTWineBufferGuard.SHA256 : patchedHash);
            this.patchedSize = bufferGuard ? WrathRTWineBufferGuard.SIZE : size;
            this.context = hex(context);
        }
    }

    private WrathRTWineAlphaFix() {}

    /** Does not throw or log file paths/content; unknown Wine builds stay intact. */
    public static synchronized Report prepare(File containerRoot) {
        if (containerRoot == null) return new Report(Result.UNSAFE_PATH, Result.UNSAFE_PATH);
        return new Report(prepareOne(containerRoot, ".wine/drive_c/windows/system32", X64),
                prepareOne(containerRoot, ".wine/drive_c/windows/syswow64", X86));
    }

    /**
     * Wine10.10 redirects PE builtins in a prefix to its bundled modules even
     * when the prefix file is a full DLL. Patch the actual main-Wine targets too.
     * The caller restricts this to this app's dedicated WrathRT main-Wine runtime.
     * Full hashes, no-follow checks and atomic replacement apply to both paths.
     */
    public static synchronized Report prepareBuiltins(File rootFSRoot) {
        if (rootFSRoot == null) return new Report(Result.UNSAFE_PATH, Result.UNSAFE_PATH);
        return new Report(prepareOne(rootFSRoot, "opt/wine/lib/wine/x86_64-windows", X64),
                prepareOne(rootFSRoot, "opt/wine/lib/wine/i386-windows", X86));
    }

    private static Result prepareOne(File rootFile, String relativeDirectory, Spec spec) {
        Path temporary = null;
        try {
            Path root = rootFile.toPath().toRealPath();
            Path directory = root.resolve(relativeDirectory);
            if (!safeDirectories(root, directory)) return Result.UNSAFE_PATH;
            Path dll = directory.resolve("wined3d.dll");
            if (!Files.exists(dll, LinkOption.NOFOLLOW_LINKS)) return Result.MISSING;
            if (!plainFile(dll)) return Result.UNSAFE_PATH;
            long actualSize = Files.size(dll);
            if (actualSize != spec.size && actualSize != spec.patchedSize) return Result.UNKNOWN_BUILD;
            byte[] original = readExact(dll, (int)actualSize);
            byte[] digest = hash(original);
            if (Arrays.equals(digest, spec.patchedHash)) return Result.ALREADY_APPLIED;
            // Recover only the authenticated earlier guard. Keep digest/size
            // of the on-disk input for the final source-change check.
            if (spec.bufferGuard && Arrays.equals(digest, hex(WrathRTWineBufferGuard.PREVIOUS_SHA256)))
                original = WrathRTWineBufferGuard.removePreviousGuard(original);
            // Upgrade either earlier fix using the same original backup.
            if (spec.bufferGuard && Arrays.equals(hash(original), spec.previousHash))
                System.arraycopy(ORIGINAL_BYTES, 0, original, spec.offset, ORIGINAL_BYTES.length);
            if (!Arrays.equals(hash(original), spec.originalHash)
                    || !matches(original, spec.offset, ORIGINAL_BYTES)
                    || !matches(original, spec.contextOffset, spec.context)) return Result.UNKNOWN_BUILD;

            Path backup = directory.resolve(BACKUP_NAME);
            if (Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) {
                if (!isKnownFile(backup, spec.size, spec.originalHash)) return Result.BACKUP_CONFLICT;
            }
            else {
                // CREATE_NEW cannot overwrite a prior backup. A failed/incomplete
                // backup prevents patching; the active original remains intact.
                try (FileChannel output = FileChannel.open(backup, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE)) {
                    ByteBuffer contents = ByteBuffer.wrap(original);
                    while (contents.hasRemaining()) output.write(contents);
                    output.force(true);
                }
                if (!isKnownFile(backup, spec.size, spec.originalHash)) return Result.BACKUP_CONFLICT;
            }

            byte[] replacement = original.clone();
            System.arraycopy(PATCHED_BYTES, 0, replacement, spec.offset, PATCHED_BYTES.length);
            if (spec.bufferGuard) replacement = WrathRTWineBufferGuard.apply(replacement);
            if (!Arrays.equals(hash(replacement), spec.patchedHash)) return Result.UNKNOWN_BUILD;
            FileTime modified = Files.getLastModifiedTime(dll, LinkOption.NOFOLLOW_LINKS);
            Set<PosixFilePermission> permissions = null;
            try {
                permissions = Files.getPosixFilePermissions(dll, LinkOption.NOFOLLOW_LINKS);
            }
            catch (UnsupportedOperationException ignored) { /* Windows host tests. */ }
            temporary = Files.createTempFile(directory, ".wrathrt-alpha-", ".tmp");
            try (FileOutputStream output = new FileOutputStream(temporary.toFile())) {
                output.write(replacement);
                output.getFD().sync();
            }
            if (!isKnownFile(temporary, spec.patchedSize, spec.patchedHash)) return Result.IO_FAILURE;
            if (permissions != null) Files.setPosixFilePermissions(temporary, permissions);
            Files.setLastModifiedTime(temporary, modified);
            if (!safeDirectories(root, directory)
                    || !isKnownFile(dll, (int)actualSize, digest)) return Result.SOURCE_CHANGED;

            // Replace the directory entry, never open the original for writing.
            // Existing hardlinks to a shared Wine module retain the original inode.
            // If atomic replacement is unsupported, keep the original and report it.
            Files.move(temporary, dll, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            temporary = null;
            return Result.APPLIED;
        }
        catch (IOException | SecurityException | UnsupportedOperationException failure) {
            return Result.IO_FAILURE;
        }
        finally {
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); }
                catch (IOException | SecurityException ignored) {}
            }
        }
    }

    private static boolean safeDirectories(Path root, Path directory) {
        Path current = root;
        for (Path part : root.relativize(directory)) {
            current = current.resolve(part);
            if (!Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(current)) return false;
        }
        return true;
    }

    private static boolean plainFile(Path path) {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(path);
    }

    private static boolean isKnownFile(Path path, int size, byte[] expectedHash) throws IOException {
        return plainFile(path) && Files.size(path) == size
                && Arrays.equals(hash(readExact(path, size)), expectedHash);
    }

    private static byte[] readExact(Path path, int size) throws IOException {
        byte[] bytes = new byte[size];
        try (FileInputStream input = new FileInputStream(path.toFile())) {
            int position = 0;
            while (position < size) {
                int count = input.read(bytes, position, size - position);
                if (count < 0) throw new IOException("Module size changed");
                position += count;
            }
            if (input.read() != -1) throw new IOException("Module size changed");
        }
        return bytes;
    }

    private static boolean matches(byte[] contents, int offset, byte[] expected) {
        if (offset < 0 || offset > contents.length - expected.length) return false;
        for (int i = 0; i < expected.length; i++)
            if (contents[offset + i] != expected[i]) return false;
        return true;
    }

    private static byte[] hash(byte[] contents) {
        try { return MessageDigest.getInstance("SHA-256").digest(contents); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static byte[] hex(String value) {
        byte[] bytes = new byte[value.length() / 2];
        for (int i = 0; i < bytes.length; i++)
            bytes[i] = (byte)Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }
}
