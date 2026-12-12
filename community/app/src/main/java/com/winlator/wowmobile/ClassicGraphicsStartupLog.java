package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Recognizes the stock client's final Direct3D initialization failure on normal guest exit. */
public final class ClassicGraphicsStartupLog {
    private static final int TAIL_BYTES = 8192;
    private static final Pattern FAILED = Pattern.compile(
            "(?m)^\\d\\d/\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3}\\s+CGxDeviceD3d::DeviceSetFormat\\(\\): unable to set format!\\s*$");
    private static final Pattern TERMINAL = Pattern.compile(
            "(?m)^\\d\\d/\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3}\\s+ConsoleDeviceInitialize\\(\\): no output device available!\\s*\\z");
    private final File root;
    private final String previousTail;

    public ClassicGraphicsStartupLog(File validatedClient) {
        root = validatedClient;
        previousTail = tail();
    }

    public boolean outputDeviceFailed() {
        String current = tail();
        return !current.equals(previousTail) && TERMINAL.matcher(current).find() && FAILED.matcher(current).find();
    }

    public boolean isWrathClient(String executable) {
        if (executable == null || executable.isEmpty()) return false;
        try {
            File client = root.getCanonicalFile();
            File image = PublicClientValidator.child(client, executable).getCanonicalFile();
            return client.equals(image.getParentFile()) &&
                    PublicClientValidator.clientFamily(image) == WowClientVersion.Family.WOTLK;
        } catch (IOException | SecurityException unavailable) {
            return false;
        }
    }

    private String tail() {
        try {
            File client = root.getCanonicalFile();
            File logs = PublicClientValidator.child(client, "Logs");
            File file = PublicClientValidator.child(logs, "gx.log");
            if (!logs.getCanonicalFile().getParentFile().equals(client) ||
                    !file.getCanonicalFile().getParentFile().equals(logs.getCanonicalFile()) || !file.isFile()) return "";
            try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
                long length = input.length();
                int count = (int)Math.min(length, TAIL_BYTES);
                input.seek(length - count);
                byte[] buffer = new byte[count];
                input.readFully(buffer);
                return new String(buffer, StandardCharsets.US_ASCII);
            }
        } catch (IOException | SecurityException unavailable) {
            return "";
        }
    }
}
