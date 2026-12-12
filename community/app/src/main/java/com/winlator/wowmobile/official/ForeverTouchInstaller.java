package com.winlator.wowmobile.official;

import android.content.res.AssetManager;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.HashSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Installs only Imito's ordinary addons in the isolated official client. */
final class ForeverTouchInstaller {
    private static final String ASSET = "wrathrt/forever/";
    static void install(AssetManager assets, File game) throws IOException {
        File addons = new File(game, "Interface/AddOns").getCanonicalFile();
        if (!addons.toPath().startsWith(game.getCanonicalFile().toPath()))
            throw new IOException("Forever addon folder points outside the game.");
        String version;
        try (InputStream in = assets.open(ASSET + "touch.sha256")) {
            version = new String(read(in, 128), StandardCharsets.US_ASCII).trim();
        }
        if (!version.matches("[a-f0-9]{64}")) throw new IOException("Invalid Forever touch package.");
        File marker = new File(addons, ".imito-forever-touch");
        boolean current = marker.isFile() && marker.length() == 64 &&
                version.equals(new String(Files.readAllBytes(marker.toPath()), StandardCharsets.US_ASCII));
        Set<String> damaged = current ? missingOrTruncated(assets, addons) : null;
        if (current && damaged.isEmpty()) return;
        if (!addons.isDirectory() && !addons.mkdirs()) throw new IOException("Cannot create Forever addon folder.");
        int total = 0, count = 0;
        try (ZipInputStream zip = new ZipInputStream(assets.open(ASSET + "touch.zip"))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                String name = entry.getName();
                if (entry.isDirectory() || !(name.startsWith("WoWImito/") || name.startsWith("ImitoTouchUI/")) ||
                        name.contains("..") || name.contains("\\") || name.contains(":"))
                    throw new IOException("Invalid Forever addon entry.");
                if (current && !damaged.remove(name)) continue;
                File file = new File(addons, name).getCanonicalFile();
                if (!file.toPath().startsWith(addons.toPath())) throw new IOException("Unsafe Forever addon path.");
                byte[] data = read(zip, 4 * 1024 * 1024);
                total += data.length;
                if (++count > 512 || total > 16 * 1024 * 1024) throw new IOException("Forever addon package is too large.");
                write(file, data);
            }
        }
        if (current ? !damaged.isEmpty() : count < 10) throw new IOException("Incomplete Forever addon package.");
        write(marker, version.getBytes(StandardCharsets.US_ASCII));
    }
    private static Set<String> missingOrTruncated(AssetManager assets, File addons) throws IOException {
        Set<String> damaged = new HashSet<>();
        // Read sizes from the signed APK. The two per-launch scripts are generated separately.
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                assets.open(ASSET + "touch-load-files.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int separator = line.indexOf(' ');
                int size = Integer.parseInt(line.substring(0, separator));
                String name = line.substring(separator + 1);
                File file = new File(addons, name);
                if (!file.isFile() || file.length() != size) damaged.add(name);
            }
        }
        return damaged;
    }
    private static byte[] read(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = input.read(buffer)) != -1;) {
            if (out.size() > limit - n) throw new IOException("Forever addon file is too large.");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
    private static void write(File file, byte[] data) throws IOException {
        File parent = file.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot prepare Forever addon.");
        File temporary = File.createTempFile(".imito-touch-", ".tmp", parent);
        try {
            Files.write(temporary.toPath(), data);
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary.toPath()); }
    }
}
