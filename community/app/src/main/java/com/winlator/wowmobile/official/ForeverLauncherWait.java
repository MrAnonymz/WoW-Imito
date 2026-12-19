package com.winlator.wowmobile.official;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Keep the final status attached to the current launcher, including a UI reload. */
final class ForeverLauncherWait {
    static boolean offerRetry(boolean installing, boolean formReady, long elapsedMs) {
        return !formReady && elapsedMs >= (installing ? 180000 : 90000);
    }

    // Wine taskkill itself can hang while the bootstrap UI is unresponsive.
    // The Java Process is the exact setup child launched for this session.
    static boolean stopForReload(Process close, Process setup, long closeMs, long setupMs)
            throws InterruptedException {
        TimeUnit unit = TimeUnit.MILLISECONDS;
        boolean returned = close.waitFor(closeMs, unit);
        if (!returned) close.destroyForcibly();
        if (setup == null) return returned;
        if (!setup.isAlive() || setup.waitFor(setupMs, unit)) return true;
        setup.destroyForcibly();
        return setup.waitFor(setupMs, unit);
    }

    interface ServerWait { Process start() throws IOException; }

    static int await(Supplier<Process> launcher, BooleanSupplier reloading,
                     BooleanSupplier stopped, ServerWait server, Predicate<Process> claimExit)
            throws IOException, InterruptedException {
        int status = -1;
        while (!stopped.getAsBoolean()) {
            Process observed = launcher.get();
            status = observed.waitFor();
            // Reload ends the old UI intentionally while Agent can keep Wine alive.
            if (!stillCurrent(observed, launcher, reloading, stopped)) continue;
            IOException failure = null;
            try {
                Process waiter = server.start();
                try {
                    while (!stopped.getAsBoolean() && observed == launcher.get() &&
                            !waiter.waitFor(100, TimeUnit.MILLISECONDS)) { }
                } finally {
                    // This is the spawned wineserver -w client, not the server it waits for.
                    if (waiter.isAlive()) waiter.destroyForcibly();
                }
            } catch (IOException error) {
                failure = error;
            }
            while (stillCurrent(observed, launcher, reloading, stopped)) {
                if (!claimExit.test(observed)) {
                    // A spent launcher can be held for an explicit reload before
                    // the first game window appears. Avoid spinning on that exit.
                    Thread.sleep(100);
                    continue;
                }
                if (failure != null) throw failure;
                return status;
            }
        }
        return status;
    }

    private static boolean stillCurrent(Process observed, Supplier<Process> launcher, BooleanSupplier reloading,
                                        BooleanSupplier stopped) throws InterruptedException {
        while (!stopped.getAsBoolean() && observed == launcher.get() && reloading.getAsBoolean()) Thread.sleep(100);
        return !stopped.getAsBoolean() && observed == launcher.get();
    }
}
