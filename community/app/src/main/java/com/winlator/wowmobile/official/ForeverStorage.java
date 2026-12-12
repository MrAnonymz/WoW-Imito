package com.winlator.wowmobile.official;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

/** Exclusive ownership of the private Forever installation, across app processes. */
public final class ForeverStorage implements AutoCloseable {
    private final RandomAccessFile file;
    private final FileLock lock;
    private ForeverStorage(RandomAccessFile file, FileLock lock) { this.file=file; this.lock=lock; }

    /** Ignore empty scaffolding and the session lock outside the installation. */
    public static boolean hasContent(File files) {
        Path root = files.toPath().resolve("forever");
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return false;
        final boolean[] found = {false};
        try {
            // Stop at the first file, without following Wine's external drive links.
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) {
                    found[0] = true;
                    return FileVisitResult.TERMINATE;
                }
            });
        } catch (IOException | SecurityException unavailable) { return false; }
        return found[0];
    }

    /** UI naming only; the official launcher still checks download completion. */
    public static boolean hasGameFiles(File files) {
        File game;
        try{game=gameFolder(files);}catch(IOException|SecurityException unavailable){return false;}
        // Windows names are case-insensitive; Android private storage is not.
        // Match the installer's recognition without requiring a particular case.
        File[] children = game.listFiles();
        if (children != null) for (File child : children)
            if ("Wow-arm64.exe".equalsIgnoreCase(child.getName()) && child.isFile()) return true;
        return false;
    }

    public static File gameFolder(File files) throws IOException {
        return ForeverExternalStorage.gameFolder(files,true);
    }

    public static ForeverStorage acquire(File files) throws IOException {
        RandomAccessFile handle = new RandomAccessFile(new File(files, "forever-session.lock"), "rw");
        try {
            FileLock lock = handle.getChannel().tryLock();
            if (lock == null) throw new IOException("Close WoW Forever and Battle.net before continuing.");
            return new ForeverStorage(handle, lock);
        } catch (IOException | RuntimeException failure) {
            handle.close();
            if (failure instanceof OverlappingFileLockException)
                throw new IOException("Close WoW Forever and Battle.net before continuing.", failure);
            throw failure;
        }
    }

    public static void remove(File files) throws IOException {
        Path parent = files.getCanonicalFile().toPath();
        Path root = parent.resolve("forever");
        try (ForeverStorage ignored = acquire(files)) {
            if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
            if (Files.isSymbolicLink(root) || !root.toRealPath().getParent().equals(parent))
                throw new IOException("The Forever storage location is invalid.");
            // No FOLLOW_LINKS: Wine's z: and any external links are unlinked,
            // never traversed. All legacy clients live outside this private root.
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                    if(path.equals(root.resolve(ForeverExternalStorage.RECORD)))return FileVisitResult.CONTINUE;
                    Files.delete(path);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path path, IOException error) throws IOException {
                    if (error != null) throw error;
                    if(path.equals(root))Files.deleteIfExists(root.resolve(ForeverExternalStorage.RECORD));
                    Files.delete(path);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    @Override public void close() throws IOException {
        try { lock.release(); } finally { file.close(); }
    }
}
