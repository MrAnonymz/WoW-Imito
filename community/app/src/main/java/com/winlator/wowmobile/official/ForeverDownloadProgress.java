package com.winlator.wowmobile.official;

import java.io.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Read-only live wowf responses already written by the official Agent.
 * No HTTP requests, credentials, game modifications or persistent log copies.
 */
public final class ForeverDownloadProgress {
    private static final Pattern REQUEST = Pattern.compile("^\\[[IWD] [^\\]]{10,40}\\] Request GET /update/wowf\\s*$");
    private static final Pattern RESPONSE = Pattern.compile("^Response 200 \\([^\\r\\n]{0,40}\\): \\{\\s*$");
    private static final long MAX_BYTES = 1L << 50;
    public final double fraction;
    public final long rate, remaining, receivedAt;
    public final boolean paused, complete;

    private ForeverDownloadProgress(double fraction, long rate, long remaining, boolean paused, boolean complete, long now) {
        this.fraction = fraction; this.rate = rate; this.remaining = remaining;
        this.paused = paused; this.complete = complete; receivedAt = now;
    }
    public boolean fresh(long now) { return now >= receivedAt && now - receivedAt <= 15000; }
    public String summary() { return "live-progress=" + fraction + ",rate=" + rate + ",remaining=" + remaining + ",paused=" + paused + ",complete=" + complete; }

    static ForeverDownloadProgress parse(String body, long now) {
        if (body == null || body.length() > 65536) return null;
        try {
            JSONObject json = new JSONObject(body);
            Object value = json.opt("progress");
            if (!(value instanceof Number)) return null;
            double progress = ((Number)value).doubleValue();
            if (!Double.isFinite(progress) || progress < 0 || progress > 1) return null;
            long rate = integer(json.opt("download_rate")), remaining = integer(json.opt("download_remaining"));
            if (rate < 0 || remaining < 0) return null;
            boolean paused = Boolean.TRUE.equals(json.opt("paused"));
            boolean complete = Boolean.TRUE.equals(json.opt("download_complete")) &&
                    Boolean.TRUE.equals(json.opt("patch_application_complete")) && Boolean.TRUE.equals(json.opt("installed"));
            return new ForeverDownloadProgress(progress, rate, remaining, paused, complete, now);
        } catch (JSONException | IllegalArgumentException malformed) { return null; }
    }
    private static long integer(Object value) {
        if (!(value instanceof Number)) return -1;
        double number = ((Number)value).doubleValue();
        return Double.isFinite(number) && number >= 0 && number <= MAX_BYTES && number == Math.rint(number) ? ((Number)value).longValue() : -1;
    }

    static final class Parser {
        private boolean request;
        private StringBuilder body;
        private int depth;
        ForeverDownloadProgress latest;
        void reset() { request = false; body = null; depth = 0; }
        void feed(String line, long now) {
            if (line == null || line.length() > 8192) { reset(); return; }
            if (line.startsWith("[")) {
                reset(); request = REQUEST.matcher(line).matches(); return;
            }
            if (request) {
                request = false;
                if (RESPONSE.matcher(line).matches()) { body = new StringBuilder("{\n"); depth = 1; }
                return;
            }
            if (body == null) return;
            if (body.length() + line.length() > 65536) { reset(); return; }
            body.append(line).append('\n');
            boolean quoted = false, escaped = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (escaped) { escaped = false; continue; }
                if (quoted && c == '\\') { escaped = true; continue; }
                if (c == '"') quoted = !quoted;
                else if (!quoted && (c == '{' || c == '[')) depth++;
                else if (!quoted && (c == '}' || c == ']')) depth--;
                if (depth > 32 || depth < 0) { reset(); return; }
            }
            if (quoted || depth < 0 || depth > 32) { reset(); return; }
            if (depth == 0) {
                ForeverDownloadProgress next = parse(body.toString(), now);
                // A malformed newer response revokes the previous progress.
                latest = next; reset();
            }
        }
    }

    public static final class Reader {
        private final File prefix;
        private File current;
        private long offset;
        private boolean oversized;
        private final StringBuilder line = new StringBuilder();
        private final Parser parser = new Parser();
        public Reader(File prefix) { this.prefix = prefix; }
        public ForeverDownloadProgress poll(long now) throws IOException {
            File latest = newest(prefix);
            if (latest == null) return null;
            if (!latest.equals(current) || latest.length() < offset) {
                current = latest; parser.reset(); parser.latest = null; line.setLength(0); oversized = false;
                // Attachment/rotation must not relabel historical records as live.
                // Wait for the next appended response (normally one per second).
                offset = latest.length();
            }
            try (RandomAccessFile input = new RandomAccessFile(current, "r")) {
                long end = input.length();
                if (end - offset > 262144) {
                    offset = end - 262144; parser.reset(); parser.latest = null; line.setLength(0); oversized = true;
                }
                input.seek(offset); byte[] buffer = new byte[8192];
                while (offset < end) {
                    int count = input.read(buffer, 0, (int)Math.min(buffer.length, end - offset));
                    if (count < 0) break;
                    offset += count;
                    for (int i = 0; i < count; i++) {
                        int c = buffer[i] & 255;
                        if (c == '\n') {
                            parser.feed(oversized ? null : line.toString(), now);
                            line.setLength(0); oversized = false;
                        } else if (c != '\r') {
                            if (line.length() < 8192) line.append((char)c); else oversized = true;
                        }
                    }
                }
            }
            return parser.latest != null && parser.latest.fresh(now) ? parser.latest : null;
        }
        private static File newest(File prefix) {
            File root = new File(prefix, "drive_c/ProgramData/Battle.net/Agent");
            File[] versions = root.listFiles(file -> file.isDirectory() && file.getName().matches("Agent\\.[0-9]{1,8}"));
            if (versions == null) return null;
            Arrays.sort(versions, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            File latest = null;
            for (int i = 0; i < Math.min(versions.length, 4); i++) {
                File[] logs = new File(versions[i], "Logs").listFiles(file -> file.isFile() && file.getName().matches("Agent-[0-9T-]{8,30}\\.log"));
                if (logs == null) continue;
                for (File file : logs) if (latest == null || file.lastModified() > latest.lastModified()) latest = file;
            }
            return latest;
        }
    }
}
