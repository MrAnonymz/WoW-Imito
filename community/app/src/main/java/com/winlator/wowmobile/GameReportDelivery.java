package com.winlator.wowmobile;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Shared value helpers for the existing diagnostics collector and app updater. */
final class GameReportDelivery {
    private GameReportDelivery() {}

    static String field(String value) {
        String clean = value == null ? "" : value.replaceAll("[^A-Za-z0-9 ._()+,:/\\-]", " ").trim();
        String lower = clean.toLowerCase(Locale.ROOT);
        if (clean.isEmpty() || lower.contains("http:") || lower.contains("https:")) return "unknown";
        return clean.substring(0, Math.min(160, clean.length()));
    }

    static long retryAfter(String value, long now) {
        if (value == null) return 0;
        try {
            long seconds = Long.parseLong(value.trim());
            return Math.max(0, Math.min(7 * 86400L, seconds)) * 1000;
        } catch (NumberFormatException ignored) {
            try {
                long at = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
                return Math.max(0, Math.min(7 * 86400000L, at - now));
            } catch (RuntimeException invalid) {
                return 0;
            }
        }
    }
}
