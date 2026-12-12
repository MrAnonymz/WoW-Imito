package com.winlator.wowmobile.official;

import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Bounded launcher health markers. Account text, paths and URLs never leave this reader. */
public final class ForeverLauncherDiagnostics {
    private static final Pattern LOADED = Pattern.compile("UAuth: finished loading\\. statusCode=([0-9]{3}) state=(LoginCredential|Login|Challenge|Done|None)\\b");
    private static final Pattern GOOGLE_PAGE = Pattern.compile(
            "\\bUAuth: begin loading:\\s+https://accounts[.]google[.]com(?::443)?(?=[/?#]|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ERROR = Pattern.compile("UAuth: browser error:.*?errorCode=(-?[0-9]{1,6})\\b");
    private static final Pattern CEF_SOURCE = Pattern.compile("(?:ERROR|FATAL):([a-z_]{1,64}\\.cc)\\(([0-9]{1,5})\\)");
    private static final Pattern NET_ERROR = Pattern.compile("\\b(ERR_(?:CONNECTION_REFUSED|CONNECTION_RESET|NAME_NOT_RESOLVED|TIMED_OUT|CONNECTION_TIMED_OUT|CERT_AUTHORITY_INVALID|CERT_DATE_INVALID|SSL_PROTOCOL_ERROR))\\b");
    private static final Pattern DOWNLOAD_NUMBER = Pattern.compile("(?:\\\"|\\b)(download_progress|progress|total_to_download|download_remaining|download_rate|download_speed|bytes_downloaded|downloaded_bytes|total_bytes|bytes_remaining)(?:\\\"\\s*:\\s*|=)([0-9]{1,15}(?:\\.[0-9]{1,9})?)(?=[,}\\s]|$)");
    private static final Pattern WINE_ERROR = Pattern.compile("\\b(err|warn):([a-z0-9_]{1,32}):([A-Za-z0-9_]{1,64}) ");
    private static final Pattern LOCK_WAIT = Pattern.compile("\\berr:sync:RtlpWaitForCriticalSection section (?:0x)?([0-9a-fA-F]{1,16}) .{0,512}? wait timed out in thread ([0-9a-fA-F]{1,8}), blocked by ([0-9a-fA-F]{1,8}), retrying \\(([0-9]{1,4}) sec\\)");
    private static final Pattern CURSOR_BUTTON = Pattern.compile("\\btrace:cursor:X11DRV_(ButtonPress|ButtonRelease) hwnd ((?:0x)?[0-9a-fA-F]{1,16}|\\(nil\\))/([0-9a-fA-F]{1,16}) button ([0-9]) pos (-?[0-9]{1,6}),(-?[0-9]{1,6})");
    private static final Pattern CURSOR_MAP = Pattern.compile("\\btrace:cursor:map_event_coords hwnd ((?:0x)?[0-9a-fA-F]{1,16}|\\(nil\\)), window ([0-9a-fA-F]{1,16}), event_root ([0-9a-fA-F]{1,16}), x_root (-?[0-9]{1,6}), y_root (-?[0-9]{1,6}),");
    private static final Pattern EXIT = Pattern.compile("\\btrace:process:(?:NtTerminateProcess|RtlExitUserProcess) .*?(?:status|code|exit_code)[ =]+(?:0x)?([0-9a-fA-F]{1,8})\\b");
    private static final Pattern EXCEPTION = Pattern.compile("\\bcode=([0-9a-fA-F]{1,8})\\b");
    private static final Pattern ADDRESS = Pattern.compile("\\baddr=(?:0x)?([0-9a-fA-F]{1,16})\\b");
    private static final Pattern MODULE_BASE = Pattern.compile("\\btrace:loaddll:build_module .*?\\b(libcef|ntdll|wow64|libwow64fex)\\.dll.*? at (?:0x)?([0-9a-fA-F]{4,16})\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FRAME = Pattern.compile("^\\s*(?:=>)?\\s*([0-9]{1,2})\\s+0x([0-9a-fA-F]{1,16})\\s+(?:[^\\r\\n]{0,160}?\\s+)?in ([A-Za-z0-9_.-]{1,80}) \\(\\+0x([0-9a-fA-F]{1,16})\\)");
    private ForeverLauncherDiagnostics() {}

    // Retry starts a new report generation. Only carry the previous, fixed setup
    // step while the new launcher is still silent. Never forward arbitrary intent text.
    static String withSetupRetry(String snapshot, String stage) {
        if (!"wineboot".equals(stage) && !"wineserver-stop".equals(stage) && !"wineserver-wait".equals(stage))
            return snapshot;
        if ("launcher-logs=none".equals(snapshot)) return snapshot + ",events=retry-after=" + stage;
        if ("launcher-logs=0,events=".equals(snapshot)) return snapshot + "retry-after=" + stage;
        return snapshot;
    }

    static String withLoginRecovery(String snapshot) {
        int events = snapshot.indexOf(",events=");
        if (events < 0) return snapshot + ",events=login-recovery-offered";
        int first = events + ",events=".length();
        return snapshot.substring(0, first) + "login-recovery-offered;" + snapshot.substring(first);
    }

    public static String agentNumber(String line) {
        if (line == null || line.length() > 4096) return null;
        Matcher value = DOWNLOAD_NUMBER.matcher(line);
        return value.find() ? value.group(1) + "=" + value.group(2) : null;
    }

    /** Integration diagnosis only: numeric field names/values, never raw Agent requests. */
    public static String agentSnapshot(File prefix) throws IOException {
        File agent = new File(prefix, "drive_c/ProgramData/Battle.net/Agent");
        File[] versions = agent.listFiles(file -> file.isDirectory() && file.getName().matches("Agent\\.[0-9]{1,8}"));
        if (versions == null) return "agent-logs=none";
        Arrays.sort(versions, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        Map<String, String> values = new LinkedHashMap<>(); int count = 0;
        for (int v = 0; v < Math.min(versions.length, 2); v++) {
            File[] logs = new File(versions[v], "Logs").listFiles(file -> file.isFile() &&
                    (file.getName().startsWith("Agent-") || file.getName().startsWith("bc-")) && file.getName().endsWith(".log"));
            if (logs == null) continue;
            Arrays.sort(logs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int n = 0; n < Math.min(logs.length, 2); n++) {
                count++;
                try (RandomAccessFile input = new RandomAccessFile(logs[n], "r")) {
                    long end = input.length(), begin = Math.max(0, end - 131072);
                    input.seek(begin); if (begin > 0) input.readLine();
                    String line;
                    while (input.getFilePointer() < end && (line = input.readLine()) != null) {
                        String value = agentNumber(line);
                        if (value != null) values.put(value.substring(0, value.indexOf('=')), value);
                    }
                }
            }
        }
        return "agent-logs=" + count + ",numbers=" + String.join(";", values.values());
    }

    public static String nativeCategory(String line) {
        if (line == null || line.length() > 4096) return null;
        Matcher wait = LOCK_WAIT.matcher(line);
        if (wait.find()) return "wine-lock=" + wait.group(1) + ",waiter=" + wait.group(2) +
                ",owner=" + wait.group(3) + ",retry-seconds=" + wait.group(4);
        Matcher button = CURSOR_BUTTON.matcher(line);
        if (button.find()) return "wine-pointer=" + button.group(1) + ",hwnd=" + button.group(2) +
                ",window=" + button.group(3) + ",button=" + button.group(4) +
                ",x=" + button.group(5) + ",y=" + button.group(6);
        Matcher map = CURSOR_MAP.matcher(line);
        if (map.find()) return "wine-pointer-map=" + map.group(1) + ",window=" + map.group(2) +
                ",root=" + map.group(3) + ",x=" + map.group(4) + ",y=" + map.group(5);
        if (line.contains(":seh:dispatch_exception")) {
            Matcher exception = EXCEPTION.matcher(line);
            if (exception.find()) {
                Matcher address = ADDRESS.matcher(line);
                boolean expected = exception.group(1).equalsIgnoreCase("e06d7363") || exception.group(1).equalsIgnoreCase("6ba");
                return "exception-code=" + exception.group(1) + (!expected && address.find() ? ",address=" + address.group(1) : "");
            }
        }
        Matcher module = MODULE_BASE.matcher(line);
        if (module.find()) return "module-base=" + module.group(1) + ",address=" + module.group(2);
        Matcher frame = FRAME.matcher(line);
        if (frame.find()) return "crash-frame=" + frame.group(1) + ",module=" + frame.group(3) + ",offset=" + frame.group(4);
        if (line.contains("virtual_setup_exception") && line.contains("stack overflow")) return "native-failure=stack-overflow";
        if (line.contains("__esync_wait_objects") && line.contains("invalid")) return "esync-failure=invalid-object";
        Matcher exit = EXIT.matcher(line);
        if (exit.find()) return "wine-exit-status=" + exit.group(1);
        Matcher wine = WINE_ERROR.matcher(line);
        if (wine.find()) return "wine-" + wine.group(1) + "=" + wine.group(2) + ":" + wine.group(3);
        for (String marker : new String[]{"SIGSEGV", "SIGILL", "SIGBUS", "Assertion failed", "Unhandled exception", "FATAL"})
            if (line.contains(marker)) return "native-failure=" + marker;
        return null;
    }

    public static String category(String line) {
        if (line == null || line.length() > 4096) return null;
        if (line.contains("Logged into Battle.net successfully.")) return "signed-in";
        if (line.contains("UAuth: web login complete")) return "web-login-complete";
        Matcher loaded = LOADED.matcher(line);
        if (loaded.find()) return "page-loaded=" + loaded.group(1) + ",state=" + loaded.group(2);
        Matcher error = ERROR.matcher(line);
        if (error.find()) return "browser-error=" + error.group(1);
        if (line.contains("UAuth: begin loading:")) return "page-loading";
        if (line.contains("UAuth: tassadar Login URL is empty!")) return "login-url-missing";
        Matcher network = NET_ERROR.matcher(line);
        if (network.find()) return "network=" + network.group(1);
        String lower = line.toLowerCase(Locale.ROOT);
        if ((lower.contains("renderer") || lower.contains("mojo")) &&
                (lower.contains("timed out") || lower.contains("crashed"))) return "renderer-failure";
        if (lower.contains("network service crashed")) return "network-service-failure";
        if (lower.contains("gpu process") && (lower.contains("crashed") || lower.contains("exited unexpectedly"))) return "gpu-process-failure";
        if (lower.contains("ssl_client_socket_impl") && lower.contains("handshake failed")) return "tls-handshake-failure";
        Matcher source = CEF_SOURCE.matcher(line);
        if (source.find()) return "cef=" + source.group(1) + ":" + source.group(2);
        if (line.contains("[UnifiedAuth]") && line.contains("browser state changed: Error")) return "browser-state=Error";
        if (line.contains("Failed GeoIp:")) return "geoip-failed";
        if (line.contains("[Agent]") && line.contains("failed to connect")) return "agent-connect-failed";
        return null;
    }

    public static String snapshot(File prefix, long since) throws IOException {
        File users = new File(prefix, "drive_c/users");
        File[] profiles = users.listFiles(File::isDirectory);
        if (profiles == null) return "launcher-logs=none";
        LinkedList<String> events = new LinkedList<>();
        ArrayList<File> recentFiles = new ArrayList<>();
        // Only the known launcher log directory; never read account/configuration files.
        for (int p = 0; p < Math.min(profiles.length, 16); p++) {
            File logs = new File(profiles[p], "AppData/Local/Battle.net/Logs");
            File[] files = logs.listFiles(f -> f.isFile() && f.lastModified() >= since &&
                    (f.getName().startsWith("battle.net-") || f.getName().startsWith("libcef-")) && f.getName().endsWith(".log"));
            if (files == null) continue;
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i = 0; i < Math.min(files.length, 4); i++) recentFiles.add(files[i]);
        }
        // Read rotated files oldest first, retaining the latest distinct markers.
        // Reports keep only four recognized events: put recent events first so
        // a late login failure cannot be crowded out by earlier loading/CEF noise.
        recentFiles.sort(Comparator.comparingLong(File::lastModified));
        for (File recent : recentFiles) {
            try (RandomAccessFile file = new RandomAccessFile(recent, "r")) {
                long end = file.length(), offset = Math.max(0, end - 65536);
                file.seek(offset);
                if (offset != 0) file.readLine();
                String line;
                while (file.getFilePointer() < end && (line = file.readLine()) != null) {
                    String event = category(line);
                    if ("page-loading".equals(event) && GOOGLE_PAGE.matcher(line).find()) event = "google-page-loading";
                    if (event != null) {
                        events.remove(event);
                        events.addFirst(event);
                        if (events.size() > 16) events.removeLast();
                    }
                }
            }
        }
        return "launcher-logs=" + recentFiles.size() + ",events=" + String.join(";", events);
    }
}
