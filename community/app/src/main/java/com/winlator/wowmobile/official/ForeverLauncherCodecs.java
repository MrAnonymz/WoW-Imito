package com.winlator.wowmobile.official;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Temporary Wine-only startup tuning. The game receives the original codec list. */
public final class ForeverLauncherCodecs {
    private static final String MARK = ";imito-launcher-codec ";
    private static final Set<String> STOCK = new HashSet<>(Arrays.asList(
            "msacm.imaadpcm=imaadp32.acm", "msacm.msadpcm=msadp32.acm",
            "msacm.msg711=msg711.acm", "msacm.l3acm=l3codeca.acm", "msacm.msgsm610=msgsm32.acm"));
    private final File ini;

    public ForeverLauncherCodecs(File prefix) {
        ini = new File(prefix, "drive_c/windows/system.ini");
    }

    public synchronized void prepare() throws IOException { apply(true); }
    public synchronized void restore() throws IOException { apply(false); }

    private void apply(boolean suspend) throws IOException {
        if (!ini.isFile()) return;
        byte[] bytes = Files.readAllBytes(ini.toPath());
        String before = new String(bytes, StandardCharsets.ISO_8859_1);
        String after = transform(before, suspend);
        if (after.equals(before)) return;
        File pending = new File(ini.getParentFile(), "system.ini.imito-pending");
        try {
            Files.write(pending.toPath(), after.getBytes(StandardCharsets.ISO_8859_1));
            try {
                Files.move(pending.toPath(), ini.toPath(), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(pending.toPath(), ini.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(pending.toPath()); }
    }

    static String transform(String text, boolean suspend) {
        StringBuilder out = new StringBuilder(text.length() + 128);
        String section = "";
        // Retain every byte outside the five stock driver entries, including line endings.
        for (String line : text.split("(?<=\\n)", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("[") && trimmed.indexOf(']') > 0)
                section = trimmed.substring(1, trimmed.indexOf(']')).trim().toLowerCase(Locale.ROOT);
            if (section.equals("drivers32")) {
                if (suspend && STOCK.contains(trimmed.toLowerCase(Locale.ROOT))) line = MARK + line;
                else if (!suspend && line.startsWith(MARK) &&
                        STOCK.contains(line.substring(MARK.length()).trim().toLowerCase(Locale.ROOT)))
                    line = line.substring(MARK.length());
            }
            out.append(line);
        }
        return out.toString();
    }
}
