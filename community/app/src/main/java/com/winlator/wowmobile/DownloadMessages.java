package com.winlator.wowmobile;

/** Download UI must not expose a URL, private storage path or server exception. */
public final class DownloadMessages {
    private DownloadMessages() {}
    public static String file(String path) {
        if (path == null) return "";
        if (path.toLowerCase(java.util.Locale.ROOT).contains("wrathrt")) return "Game client component";
        return path;
    }
    public static String failure(Exception error) {
        String message = error.getMessage();
        if (message != null && message.matches("Not enough storage\\. Free another [0-9]+\\.[0-9] GiB\\."))
            return message;
        if (message != null && message.matches("Not enough storage for this update\\. Need [0-9]+\\.[0-9]{2} GiB free\\."))
            return message;
        if (message != null && (message.startsWith("Update checksum mismatch.") || message.startsWith("Update part checksum mismatch.")))
            return "An update file failed verification. Tap Resume to retry.";
        if (message != null && (message.startsWith("Checksum mismatch:") || message.contains("failed verification")))
            return "A game file failed verification. Tap Resume to retry.";
        if (error instanceof java.net.SocketTimeoutException || error instanceof java.net.UnknownHostException)
            return "Connection unavailable. Tap Resume to try again.";
        if (error instanceof javax.net.ssl.SSLException)
            return "Unable to establish a secure download connection. Check your network and device date.";
        return "Download failed. Check your connection and available storage, then tap Resume.";
    }
}
