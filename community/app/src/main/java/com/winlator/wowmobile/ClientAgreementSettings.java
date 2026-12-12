package com.winlator.wowmobile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Applies the user's explicit request to accept this client's EULA and TOS. */
final class ClientAgreementSettings {
    private static final Pattern AGREEMENT_LINE = Pattern.compile(
            "(?im)^[\\t ]*SET[\\t ]+(readEULA|readTOS)[\\t ]+[^\\r\\n]*(?:\\r\\n|\\r|\\n|$)");

    private ClientAgreementSettings() {}

    static void apply(File clientRoot) throws IOException {
        File root = clientRoot.getCanonicalFile();
        File settingsDir = PublicClientValidator.child(root, "WTF");
        File config = PublicClientValidator.child(settingsDir, "Config.wtf");
        if (!settingsDir.getCanonicalFile().equals(settingsDir)
                || !config.getCanonicalFile().equals(config)) {
            throw new IOException("Game settings path is redirected.");
        }
        Files.createDirectories(settingsDir.toPath());
        String previous = config.isFile()
                ? new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8) : "";
        String updated = accept(previous);
        if (config.isFile() && previous.equals(updated)) return;
        Path temporary = Files.createTempFile(settingsDir.toPath(), ".wrathrt-agreements-", ".tmp");
        try {
            try (FileOutputStream output = new FileOutputStream(temporary.toFile())) {
                output.write(updated.getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            // Replace the directory entry, never write through a possibly shared hardlink.
            Files.move(temporary, config.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        }
        finally {
            Files.deleteIfExists(temporary);
        }
    }

    static String accept(String original) {
        if (original.startsWith("\uFEFF")) return "\uFEFF" + accept(original.substring(1));
        String newline = original.contains("\r\n") ? "\r\n" : "\n";
        StringBuilder result = new StringBuilder(original.length() + 40);
        boolean eula = false, tos = false;
        Matcher lines = AGREEMENT_LINE.matcher(original);
        int cursor = 0;
        while (lines.find()) {
            result.append(original, cursor, lines.start());
            boolean isEula = "readEULA".equalsIgnoreCase(lines.group(1));
            if (isEula ? !eula : !tos) {
                result.append("SET ").append(isEula ? "readEULA" : "readTOS")
                        .append(" \"1\"").append(newline);
            }
            if (isEula) eula = true; else tos = true;
            cursor = lines.end();
        }
        result.append(original, cursor, original.length());
        if (!eula || !tos) {
            if (result.length() > 0 && result.charAt(result.length() - 1) != '\n'
                    && result.charAt(result.length() - 1) != '\r') result.append(newline);
            if (!eula) result.append("SET readEULA \"1\"").append(newline);
            if (!tos) result.append("SET readTOS \"1\"").append(newline);
        }
        return result.toString();
    }
}
