package com.winlator.wowmobile;

import java.io.*;
import java.nio.channels.*;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One filesystem lease shared by both app editions. No polling or game-loop work. */
public final class ClientUpdateLease implements AutoCloseable {
    private final RandomAccessFile file;
    private final FileLock lock;
    private boolean restoredGame;
    private static final Map<String, Preparation> handoffs = new HashMap<>();

    private ClientUpdateLease(File root) throws IOException {
        File directory = ClientUpdateManifest.resolve(root, ".imito-update");
        ClientUpdateEngine.mkdir(directory);
        File path = ClientUpdateManifest.resolve(root, ".imito-update/client.lock");
        file = new RandomAccessFile(path, "rw");
        FileLock acquired = null;
        try {
            acquired = file.getChannel().tryLock();
            if (acquired == null) throw new IOException("Close the game in both app editions before updating this client.");
        } catch (IOException | OverlappingFileLockException e) {
            file.close();
            throw new IOException("This client is already in use. Close the game or wait for its update.", e);
        }
        lock = acquired;
    }

    public static ClientUpdateLease update(File root) throws IOException { return new ClientUpdateLease(root); }

    private static ClientUpdateLease forGame(File root) throws IOException {
        ClientUpdateLease next = new ClientUpdateLease(root);
        try {
            if (!ClientUpdateEngine.incomplete(root)) return next;
            throw new IOException("Finish the interrupted client update before pressing PLAY.");
        } catch (IOException | RuntimeException failure) {
            next.close();
            throw failure;
        }
    }

    public static Preparation prepare(File root) throws IOException {
        return new Preparation(root.getCanonicalPath(), forGame(root));
    }

    /** The intent token transfers exactly one operation's lease, never another launch's. */
    public static ClientUpdateLease claimGame(File root, String token) throws IOException {
        Preparation preparation;
        synchronized (handoffs) { preparation = token == null ? null : handoffs.remove(token); }
        // Android may recreate the game after the old process (and its locks) died.
        if (preparation == null) {
            ClientUpdateLease restored=forGame(root);
            restored.restoredGame=true;
            return restored;
        }
        synchronized (preparation) {
            try {
                if (root.getCanonicalPath().equals(preparation.path)) return preparation.lease;
                throw new IOException("The game client changed during launch.");
            } catch (IOException | RuntimeException failure) {
                preparation.lease.close();
                throw failure;
            }
        }
    }

    public boolean isRestoredGame() { return restoredGame; }

    public static void cancelHandoff(String token) {
        Preparation preparation;
        synchronized (handoffs) { preparation = handoffs.remove(token); }
        if (preparation != null) preparation.lease.close();
    }

    /** Closing a launcher cancels callbacks, but an in-flight writer retains its lock. */
    public static final class Preparation implements AutoCloseable {
        private final String path;
        private final ClientUpdateLease lease;
        private int writers;
        private boolean closed, handedOff;

        private Preparation(String path, ClientUpdateLease lease) { this.path = path; this.lease = lease; }
        public synchronized boolean isCancelled() { return closed; }
        public synchronized Work beginWrite() {
            if (closed || handedOff) return null;
            writers++;
            return new Work(this);
        }
        public synchronized String handoff() {
            if (closed || handedOff || writers != 0) throw new IllegalStateException("Client preparation is not ready.");
            String token = UUID.randomUUID().toString();
            synchronized (handoffs) { handoffs.put(token, this); }
            handedOff = true;
            return token;
        }
        public String path() { return path; }
        private synchronized void finishedWrite() {
            writers--;
            if (closed && writers == 0 && !handedOff) lease.close();
        }
        @Override public synchronized void close() {
            closed = true;
            if (writers == 0 && !handedOff) lease.close();
        }
    }

    public static final class Work implements AutoCloseable {
        private Preparation preparation;
        private Work(Preparation preparation) { this.preparation = preparation; }
        @Override public synchronized void close() {
            if (preparation != null) { preparation.finishedWrite(); preparation = null; }
        }
    }

    @Override public synchronized void close() {
        try { lock.release(); } catch (IOException ignored) {}
        try { file.close(); } catch (IOException ignored) {}
    }
}
