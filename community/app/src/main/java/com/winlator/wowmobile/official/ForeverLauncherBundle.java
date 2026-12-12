package com.winlator.wowmobile.official;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Installs only clean launcher software. Never imports a Wine prefix or account data. */
public final class ForeverLauncherBundle {
    public interface Source { InputStream open(String name) throws IOException; }
    private static final long MAX_BYTES = 1024L * 1024 * 1024;
    private static final int MAX_FILES = 4096;
    private static final String APP = "drive_c/Program Files (x86)/Battle.net";
    private static final String AGENT = "drive_c/ProgramData/Battle.net/Agent";
    private ForeverLauncherBundle() { }

    /** Caller holds ForeverStorage and has stopped any setup process before recovery. */
    public static File prepare(File directory, Source source, BooleanSupplier cancelled) throws IOException {
        // This check deliberately precedes even opening the bundled manifest. A working
        // installation (including a newer version) never participates in initial setup.
        File installed = ForeverInstallation.installedLauncher(directory);
        if (installed != null) return installed;
        Path prefix = directory.getCanonicalFile().toPath();
        if (!Files.isDirectory(prefix)) throw new IOException("The Forever environment is unavailable.");
        checkCancelled(cancelled);
        Map<String, Entry> manifest = manifest(source);
        Path app = contained(prefix, APP), agent = contained(prefix, AGENT);
        Path stage = Files.createTempDirectory(prefix, ".imito-bnet-stage-");
        Path backup = null;
        try {
            extract(source, manifest, stage, cancelled);
            if (!ForeverInstallation.completeExecutable(stage.resolve("Battle.net/Battle.net.exe").toFile()) ||
                    !ForeverInstallation.completeExecutable(stage.resolve("Agent/Agent.exe").toFile()))
                throw new IOException("The prepared Battle.net launcher is incomplete.");
            checkCancelled(cancelled);
            installed = ForeverInstallation.installedLauncher(directory);
            if (installed != null) return installed;
            // Agent is shared with running downloads. Add only absent software files;
            // never overwrite its current version selector, product database or binaries.
            mergeMissing(stage.resolve("Agent"), agent, prefix, cancelled);
            checkCancelled(cancelled);
            contained(prefix, APP);
            Files.createDirectories(app.getParent());
            if (Files.exists(app, LinkOption.NOFOLLOW_LINKS)) {
                backup = prefix.resolve(".imito-bnet-before-" + UUID.randomUUID());
                Files.move(app, backup);
            }
            try {
                // Publish the whole validated launcher at once. No executable can be
                // mistaken for a completed install while its resources are still copying.
                Files.move(stage.resolve("Battle.net"), app);
            } catch (IOException failure) {
                if (backup != null && !Files.exists(app, LinkOption.NOFOLLOW_LINKS)) {
                    try { Files.move(backup, app); } catch (IOException recovery) { failure.addSuppressed(recovery); }
                }
                throw failure;
            }
            installed = ForeverInstallation.installedLauncher(directory);
            if (installed == null) throw new IOException("The prepared Battle.net launcher could not be verified.");
            return installed;
        } finally {
            // Only the unique staging directory created above is removed. Any original
            // incomplete launcher is retained at .imito-bnet-before-* for recovery.
            Files.walkFileTree(stage, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                    Files.delete(path); return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path path, IOException error) throws IOException {
                    if (error != null) throw error;
                    Files.delete(path); return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    private static final class Entry {
        final long size; final String sha;
        Entry(long size, String sha) { this.size = size; this.sha = sha; }
    }

    private static Map<String, Entry> manifest(Source source) throws IOException {
        byte[] raw;
        try (InputStream in = source.open("launcher-files.sha256"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > 1024 * 1024) throw new IOException("Oversized launcher manifest.");
                out.write(buffer, 0, n);
            }
            raw = out.toByteArray();
        }
        Map<String, Entry> result = new LinkedHashMap<>(); Set<String> folded = new HashSet<>(); long total = 0;
        for (String line : new String(raw, StandardCharsets.UTF_8).split("\n")) {
            line = line.trim(); if (line.isEmpty() || line.startsWith("#")) continue;
            String[] fields = line.split(" ", 3);
            if (fields.length != 3 || !fields[0].matches("[0-9a-f]{64}") || !fields[1].matches("[0-9]{1,10}"))
                throw new IOException("Invalid launcher manifest.");
            String name = fields[2]; validateName(name);
            long size = Long.parseLong(fields[1]);
            if (size <= 0 || size > MAX_BYTES || total > MAX_BYTES - size || result.size() >= MAX_FILES ||
                    !folded.add(name.toLowerCase(Locale.ROOT))) throw new IOException("Invalid launcher manifest extent.");
            total += size; result.put(name, new Entry(size, fields[0]));
        }
        if (!result.containsKey("Battle.net/Battle.net.exe") || !result.containsKey("Agent/Agent.exe") ||
                !result.containsKey("Battle.net/Launcher.db") || !result.containsKey("Agent/Agent.dat"))
            throw new IOException("Missing launcher components.");
        return result;
    }

    private static void validateName(String name) throws IOException {
        if (!(name.startsWith("Battle.net/") || name.startsWith("Agent/")) || name.contains("\\") ||
                name.contains(":") || name.contains("\u0000") || name.endsWith("/") || name.length() > 240)
            throw new IOException("Invalid launcher resource path.");
        for (String part : name.split("/", -1)) if (part.isEmpty() || part.equals(".") || part.equals("..") ||
                part.startsWith(".") || part.endsWith(" ") || part.endsWith("."))
            throw new IOException("Invalid launcher resource path.");
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("/logs/") || lower.contains("/errors/") || lower.contains("/cache/") ||
                lower.endsWith(".config") || lower.endsWith(".reg") || lower.endsWith(".log") ||
                (lower.endsWith(".db") && !name.equals("Battle.net/Launcher.db")))
            throw new IOException("User data is not a launcher resource.");
    }

    private static void extract(Source source, Map<String, Entry> manifest, Path stage, BooleanSupplier cancelled) throws IOException {
        Set<String> seen = new HashSet<>(); byte[] buffer = new byte[128 * 1024];
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(source.open("launcher.zip")))) {
            ZipEntry item;
            while ((item = zip.getNextEntry()) != null) {
                checkCancelled(cancelled); String name = item.getName();
                Entry expected = manifest.get(name);
                if (item.isDirectory() || expected == null || !seen.add(name)) throw new IOException("Unexpected launcher archive entry.");
                Path target = stage.resolve(name); Files.createDirectories(target.getParent());
                MessageDigest hash = sha256(); long size = 0;
                try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(target, StandardOpenOption.CREATE_NEW))) {
                    int n;
                    while ((n = zip.read(buffer)) != -1) {
                        checkCancelled(cancelled);
                        if (size > expected.size - n) throw new IOException("Oversized launcher resource.");
                        out.write(buffer, 0, n); hash.update(buffer, 0, n); size += n;
                    }
                }
                if (size != expected.size || !hex(hash.digest()).equals(expected.sha)) throw new IOException("Launcher resource verification failed.");
                zip.closeEntry();
            }
        }
        if (seen.size() != manifest.size()) throw new IOException("Incomplete launcher archive.");
    }

    private static void mergeMissing(Path source, Path target, Path prefix, BooleanSupplier cancelled) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attrs) throws IOException {
                checkCancelled(cancelled);
                Path out = contained(prefix, prefix.relativize(target.resolve(source.relativize(path))).toString());
                Files.createDirectories(out); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                checkCancelled(cancelled);
                Path out = contained(prefix, prefix.relativize(target.resolve(source.relativize(path))).toString());
                if (Files.exists(out, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(out, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid updater resource path.");
                    return FileVisitResult.CONTINUE;
                }
                // Source and destination are inside the same private filesystem.
                Files.move(path, out); return FileVisitResult.CONTINUE;
            }
        });
    }

    private static Path contained(Path prefix, String relative) throws IOException {
        Path target = prefix.resolve(relative).normalize();
        if (target.equals(prefix) || !target.startsWith(prefix)) throw new IOException("Unsafe launcher path.");
        Path current = prefix;
        for (Path part : prefix.relativize(target)) {
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) throw new IOException("Redirected launcher path.");
        }
        return target;
    }
    private static void checkCancelled(BooleanSupplier cancelled) throws IOException {
        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new IOException("Launcher preparation cancelled.");
    }
    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(); for (byte b : bytes) result.append(String.format(Locale.ROOT, "%02x", b & 255)); return result.toString();
    }
}
