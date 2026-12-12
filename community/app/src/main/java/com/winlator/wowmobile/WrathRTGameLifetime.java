package com.winlator.wowmobile;

import android.os.Process;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Watch the actual game, not Wine's persistent desktop. No window or FPS heuristics. */
public final class WrathRTGameLifetime implements AutoCloseable {
    private static final int SEARCHING=1, RUNNING=2, UNREADABLE=3, EXIT_KNOWN=4, EXIT_UNKNOWN=5;
    private volatile boolean closed;
    private Thread worker;

    static final class Identity {
        final int pid;
        final String name;
        final long started;
        final boolean alive;
        final int exitStatus;
        final long cpuTicks;
        final long residentPages;
        Identity(String stat) {
            int first = stat.indexOf('('), last = stat.lastIndexOf(')');
            pid = Integer.parseInt(stat.substring(0, first).trim());
            name = stat.substring(first + 1, last);
            String[] fields = stat.substring(last + 2).trim().split(" +");
            started = Long.parseLong(fields[19]);
            alive = !fields[0].equals("Z") && !fields[0].equals("X") && !fields[0].equals("x");
            // Linux /proc/PID/stat field 52 is waitpid's raw status. Never infer
            // a successful exit when Android reaps the process before this read.
            exitStatus = !alive && fields.length>49 ? Integer.parseInt(fields[49]) : -1;
            long cpu=-1;
            try {
                long user=Long.parseLong(fields[11]),system=Long.parseLong(fields[12]);
                if(user>=0 && system>=0 && user<=Long.MAX_VALUE-system)cpu=user+system;
            } catch(RuntimeException unavailable) { /* Optional diagnostics cannot change process lifetime. */ }
            cpuTicks=cpu;
            long resident = -1;
            try { resident = Long.parseLong(fields[21]); }
            catch (RuntimeException unavailable) { /* Older or incomplete proc data. */ }
            residentPages = resident;
        }
    }

    private static Identity read(File folder) throws IOException {
        return new Identity(new String(Files.readAllBytes(new File(folder, "stat").toPath()), StandardCharsets.US_ASCII));
    }

    static final class Poll {
        static final Poll UNKNOWN_OR_ALIVE = new Poll(false, -1);
        final boolean gone;
        final int status;
        Poll(boolean gone, int status) { this.gone=gone; this.status=status; }
    }
    interface Probe { Identity discover(); Poll inspect(Identity game); }
    interface Sleeper { void sleep(long ms) throws InterruptedException; }

    /** Keep discovery alive for late process naming/visibility. Absence before
     * identifying a process never means exit; keep its PID/start while alive. */
    static void watch(Probe probe, BooleanSupplier closed, Sleeper sleeper, IntConsumer ended)
            throws InterruptedException {
        Identity game=null;
        int attempts=0;
        while (!closed.getAsBoolean() && game==null) {
            game=probe.discover();
            if(game==null) sleeper.sleep(++attempts<10 ? 1000 : 5000);
        }
        while (!closed.getAsBoolean()) {
            sleeper.sleep(1000);
            if(closed.getAsBoolean())return;
            Poll poll=probe.inspect(game);
            if(poll.gone) {
                // A Wine fork can briefly inherit the game's process name,
                // or the client can hand off to a replacement process. The
                // first discovered PID is not necessarily the last live game.
                // Discovery retains the same UID/name/session-start checks;
                // never use a surviving Wine desktop as proof of a live game.
                Identity replacement=probe.discover();
                if(replacement==null && poll.status==-1) {
                    // A reaped process has no wait status. Give Wine one poll
                    // interval to publish a successor before closing its desktop.
                    sleeper.sleep(1000);
                    if(closed.getAsBoolean())return;
                    replacement=probe.discover();
                }
                if(replacement!=null && replacement.alive &&
                        (replacement.pid!=game.pid || replacement.started!=game.started)) {
                    game=replacement;
                    continue;
                }
                if(!closed.getAsBoolean())ended.accept(poll.status);
                return;
            }
        }
    }

    /** Both /proc starttime and elapsedRealtime count from boot, including sleep.
     * Round the launch boundary down to a clock tick so a new process created
     * in that same tick remains discoverable. Unknown clocks cannot identify
     * a current-session process and must never select an old one instead. */
    static long minimumStartTicks(long sessionStartedAtMs, long ticksPerSecond) {
        if (sessionStartedAtMs < 0 || ticksPerSecond <= 0) return -1;
        try {
            return Math.addExact(Math.multiplyExact(sessionStartedAtMs / 1000, ticksPerSecond),
                    Math.multiplyExact(sessionStartedAtMs % 1000, ticksPerSecond) / 1000);
        } catch (ArithmeticException invalid) { return -1; }
    }

    public synchronized void start(String executable, long sessionStartedAtMs, IntConsumer ended) {
        if (worker != null || closed || !GameFolder.isGameExecutable(executable)) return;
        final Object cpuSession=GameSessionRecord.cpuSource();
        worker = new Thread(() -> {
            try {
                long ticksPerSecond;
                try { ticksPerSecond=Os.sysconf(OsConstants._SC_CLK_TCK); }
                catch(RuntimeException unavailable) { ticksPerSecond=-1; }
                final long cpuHz=ticksPerSecond;
                long pageSize;
                try { pageSize = Os.sysconf(OsConstants._SC_PAGESIZE); }
                catch (RuntimeException unavailable) { pageSize = -1; }
                final long pageBytes = pageSize;
                final long earliestStart=minimumStartTicks(sessionStartedAtMs,ticksPerSecond);
                watch(new Probe() {
                @Override public Identity discover() {
                    Identity game=null;
                    File[] entries = new File("/proc").listFiles();
                    if (entries != null) for (File folder : entries) {
                        if (!folder.getName().matches("[0-9]+")) continue;
                        try {
                            if (Os.stat(folder.getPath()).st_uid != Process.myUid()) continue;
                            Identity candidate = read(folder);
                            if (earliestStart>=0 && candidate.started>=earliestStart &&
                                    candidate.alive && candidate.name.equalsIgnoreCase(executable) &&
                                    (game == null || candidate.started > game.started)) game = candidate;
                        } catch (IOException | ErrnoException | RuntimeException ignored) { }
                    }
                    if(!closed)GameSessionRecord.observeGameWatcher(cpuSession,
                            game!=null?RUNNING:entries!=null&&earliestStart>=0?SEARCHING:UNREADABLE);
                    return game;
                }
                @Override public Poll inspect(Identity game) {
                    File folder = new File("/proc/" + game.pid);
                    boolean gone = false;
                    int status = -1;
                    try {
                        Identity current = read(folder);
                        gone = !current.alive || current.started != game.started;
                        if (current.started == game.started && !current.alive) status = current.exitStatus;
                        if (!gone && !closed) {
                            GameSessionRecord.observeGameWatcher(cpuSession,RUNNING);
                            long now = SystemClock.elapsedRealtime();
                            GameSessionRecord.sampleGameProcess(cpuSession, current.pid, current.started,
                                    current.cpuTicks, cpuHz, current.residentPages, pageBytes, now);
                            GameSessionRecord.sampleGameResources(cpuSession, now);
                        }
                    } catch (IOException error) {
                        GameSessionRecord.pauseGameCpu(cpuSession);
                        try { Os.stat(folder.getPath()); }
                        catch (ErrnoException absent) { gone = absent.errno == OsConstants.ENOENT; }
                        if(!gone&&!closed)GameSessionRecord.observeGameWatcher(cpuSession,UNREADABLE);
                    } catch (RuntimeException ignored) {
                        GameSessionRecord.pauseGameCpu(cpuSession);
                        if(!closed)GameSessionRecord.observeGameWatcher(cpuSession,UNREADABLE);
                    }
                    return gone ? new Poll(true,status) : Poll.UNKNOWN_OR_ALIVE;
                }
                }, () -> closed, Thread::sleep, status -> {
                    GameSessionRecord.observeGameWatcher(cpuSession,status>=0?EXIT_KNOWN:EXIT_UNKNOWN);
                    if (status == 9) GameSessionRecord.recordGameSignal(cpuSession);
                    ended.accept(status);
                });
            } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }, "GameLifetime");
        worker.setDaemon(true);
        worker.start();
    }

    @Override public synchronized void close() {
        closed = true;
        if (worker != null) worker.interrupt();
    }
}
