package com.winlator.wowmobile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/** Pre-launch removal of one unused, unmodified Wine desktop-integration entry. */
public final class WrathRTStartupRegistry {
    public static final String BACKUP_NAME = ".wrathrt-winemenubuilder-original.txt";
    public static final String KEEP_MARKER = ".wrathrt-keep-winemenubuilder";
    private static final String SECTION = "[Software\\\\Microsoft\\\\Windows\\\\CurrentVersion\\\\RunServices]";
    private static final String VALUE_PREFIX = "\"winemenubuilder\"=";
    private static final String STOCK_LINE =
            "\"winemenubuilder\"=\"C:\\\\windows\\\\system32\\\\winemenubuilder.exe -a -r\"";
    private static final long MAX_REGISTRY_BYTES = 16 * 1024 * 1024;

    public enum Result { REMOVED, UNCHANGED, PRESERVED_OVERRIDE, PRESERVED_CUSTOM, BACKUP_CONFLICT, IO_FAILURE }

    private WrathRTStartupRegistry() {}

    public static Result prepare(File containerRoot, String configuredOverrides) {
        if (new File(containerRoot, KEEP_MARKER).exists()
                || WrathRTLaunchOptions.hasExplicitMenuBuilderOverride(configuredOverrides))
            return Result.PRESERVED_OVERRIDE;
        File registry = new File(containerRoot, ".wine/system.reg");
        if (!registry.isFile()) return Result.UNCHANGED;
        if (registry.length() > MAX_REGISTRY_BYTES) return Result.IO_FAILURE;
        try {
            // Latin-1 is used as a lossless byte mapping. Unrelated UTF-8 registry
            // content, line endings and comments remain exactly as they were.
            byte[] original = Files.readAllBytes(registry.toPath());
            String text = new String(original, StandardCharsets.ISO_8859_1);
            boolean inSection = false;
            int removeStart = -1, removeEnd = -1;
            for (int start = 0; start < text.length();) {
                int newline = text.indexOf('\n', start);
                int end = newline < 0 ? text.length() : newline + 1;
                String line = text.substring(start, newline < 0 ? end : newline);
                if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                if (line.startsWith("[")) inSection = line.equals(SECTION) || line.startsWith(SECTION + " ");
                else if (inSection && line.startsWith(VALUE_PREFIX)) {
                    // Ambiguous duplicate keys and any customized command are preserved.
                    if (!line.equals(STOCK_LINE) || removeStart >= 0) return Result.PRESERVED_CUSTOM;
                    removeStart = start;
                    removeEnd = end;
                }
                start = end;
            }
            if (removeStart < 0) return Result.UNCHANGED;
            byte[] backupBytes = (STOCK_LINE + "\n").getBytes(StandardCharsets.ISO_8859_1);
            File backup = new File(containerRoot, BACKUP_NAME);
            if (backup.exists()) {
                if (!backup.isFile() || backup.length() != backupBytes.length
                        || !Arrays.equals(Files.readAllBytes(backup.toPath()), backupBytes))
                    return Result.BACKUP_CONFLICT;
            }
            else {
                // CREATE_NEW never overwrites a backup, even if another caller raced us.
                try (FileChannel output = FileChannel.open(backup.toPath(), StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE)) {
                    ByteBuffer bytes = ByteBuffer.wrap(backupBytes);
                    while (bytes.hasRemaining()) output.write(bytes);
                    output.force(true);
                }
            }

            byte[] replacement = (text.substring(0, removeStart) + text.substring(removeEnd))
                    .getBytes(StandardCharsets.ISO_8859_1);
            writeAtomic(registry, replacement);
            return Result.REMOVED;
        }
        catch (IOException | SecurityException failure) {
            return Result.IO_FAILURE; // Preparation must never prevent the game from starting.
        }
    }

    private static void writeAtomic(File destination, byte[] contents) throws IOException {
        File temporary = File.createTempFile(".wrathrt-startup-", ".tmp", destination.getParentFile());
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write(contents);
                output.getFD().sync();
            }
            Files.move(temporary.toPath(), destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
        finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }
}
