package com.winlator.wowmobile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.util.regex.Pattern;

/** Discard only WoW's stale desktop-hardware comparison in a stopped managed prefix.
 * The 1.12/2.4/3.3 clients use the CURRENT detected value when a history key is
 * absent, then store it again. This avoids the native "reload defaults" dialog
 * without changing Config.wtf, forging GPU capabilities or patching the EXE.
 * Android's real hardware/driver probe remains mandatory before Play. */
public final class GameHardwareHistory {
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final String KEY = "[Software\\\\Blizzard Entertainment\\\\World of Warcraft\\\\Client]";
    private static final String KEY32 = "[Software\\\\Wow6432Node\\\\Blizzard Entertainment\\\\World of Warcraft\\\\Client]";
    private static final Pattern VALUE = Pattern.compile(
            "(?i)^\"HW(?:CpuIdx|MemIdx|VideoID|SoundIdx)\"=dword:[0-9a-f]{8}$");
    public enum Result { CLEARED, UNCHANGED, IO_FAILURE }
    private GameHardwareHistory() {}

    public static Result prepare(File prefix) {
        File registry = new File(prefix, "user.reg");
        if (!Files.isRegularFile(registry.toPath(), LinkOption.NOFOLLOW_LINKS)) return Result.UNCHANGED;
        if (registry.length() > MAX_BYTES) return Result.IO_FAILURE;
        File temporary = null;
        try {
            byte[] original = Files.readAllBytes(registry.toPath());
            if (original.length > MAX_BYTES) return Result.IO_FAILURE;
            // Lossless byte mapping: comments, Unicode and other registry values
            // retain their original bytes and line endings.
            String text = new String(original, StandardCharsets.ISO_8859_1);
            StringBuilder out = new StringBuilder(text.length());
            boolean inSection = false, changed = false;
            for (int start = 0; start < text.length();) {
                int newline = text.indexOf('\n', start);
                int end = newline < 0 ? text.length() : newline + 1;
                String line = text.substring(start, newline < 0 ? end : newline);
                if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                if (line.startsWith("[")) {
                    int close = line.indexOf(']');
                    String section = close < 0 ? line : line.substring(0, close + 1);
                    inSection = section.equalsIgnoreCase(KEY) || section.equalsIgnoreCase(KEY32);
                }
                if (inSection && VALUE.matcher(line).matches()) changed = true;
                else out.append(text, start, end);
                start = end;
            }
            if (!changed) return Result.UNCHANGED;
            temporary = File.createTempFile(".imito-hardware-", ".tmp", prefix);
            try (FileOutputStream stream = new FileOutputStream(temporary)) {
                stream.write(out.toString().getBytes(StandardCharsets.ISO_8859_1));
                stream.getFD().sync();
            }
            Files.move(temporary.toPath(), registry.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return Result.CLEARED;
        } catch (IOException | SecurityException ignored) {
            return Result.IO_FAILURE; // A cosmetic compatibility repair cannot block Play.
        } finally {
            if (temporary != null) try { Files.deleteIfExists(temporary.toPath()); }
            catch (IOException | SecurityException ignored) {}
        }
    }
}
