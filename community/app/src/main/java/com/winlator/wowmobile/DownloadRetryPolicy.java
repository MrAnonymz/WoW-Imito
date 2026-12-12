package com.winlator.wowmobile;

import java.net.*;

/** Only transient transfer failures are retried; integrity/storage errors require attention. */
public final class DownloadRetryPolicy {
    private DownloadRetryPolicy() {}
    public static boolean transientFailure(Throwable error) {
        return error instanceof ClientUpdateEngine.RetryableUpdateException || error instanceof SocketTimeoutException || error instanceof SocketException ||
                error instanceof UnknownHostException || error instanceof NoRouteToHostException;
    }
    public static long delayMillis(int attempt) { return Math.min(30000, 2000L << Math.min(4, Math.max(0, attempt))); }
}
