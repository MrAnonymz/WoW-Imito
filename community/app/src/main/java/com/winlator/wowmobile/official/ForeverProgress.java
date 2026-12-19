package com.winlator.wowmobile.official;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Read-only, bounded progress from the launcher's main log. Never retains account data. */
public final class ForeverProgress {
    private static final Pattern MODE = Pattern.compile("IPC shared memory\\..*?mode=(server|client)\\b");
    private static final Pattern INSTALL = Pattern.compile("InstallState \\(wowf\\):([^\\r\\n]*)");
    private static final Pattern FIELD = Pattern.compile("(?:^|\\s)(currentOperation|currentStage|playable|progress)=([^\\s]+)");
    private static final Pattern AGENT_ERROR = Pattern.compile("An agent error occurred: wowf, code=([0-9]{1,8})\\b");
    private static final Pattern SELECTION = Pattern.compile("New selection for product group WoW: account=GameAccount\\(WoW:wowf region=(EU|US|KR|TW|CN) entity=([0-9a-fA-F:]{3,96})(?=\\s|\\))");
    private static final Pattern ACCOUNT_LABEL = Pattern.compile("\\sname=(WoW[1-9][0-9]{0,4})(?=\\s|\\))");
    private static final Set<String> OPERATIONS = new HashSet<>(Arrays.asList("Install", "Update", "Repair", "UpToDate", "None", "Uninstall"));
    private static final Set<String> STAGES = new HashSet<>(Arrays.asList("Initializing", "Preparing", "Downloading", "Installing", "Complete", "Waiting", "Paused", "Scanning", "Verifying"));

    public boolean signedIn, loginForm, loadingPage, playable, failed;
    public String operation = "", stage = "", errorCode = "";
    public double progress = -1;
    public boolean mainWindowReady;
    private long loginFailureAt = -1;
    private long loginPageStartedAt = -1;
    // Only a one-way identity digest stays in memory. It is never included in reports.
    private String selectedAccountHash = "";
    private String selectedAccountLabel = "";
    public String selectedAccountHash() { return selectedAccountHash; }
    /** Only standard game licence labels, never a login name or email. UI only. */
    public String selectedAccountLabel() { return selectedAccountLabel; }

    void feed(String line) { feed(line, -1); }

    private void feed(String line, long now) {
        if (line == null || line.length() > 4096) return;
        if (line.contains("[GameController]") && line.contains("New selection for product group WoW:")) {
            selectedAccountHash = "";
            selectedAccountLabel = "";
            Matcher selection = SELECTION.matcher(line);
            if (selection.find()) {
                try {
                    byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(
                            ("wowf:" + selection.group(1) + ":" + selection.group(2).toLowerCase(Locale.ROOT))
                                    .getBytes(StandardCharsets.US_ASCII));
                    StringBuilder hash = new StringBuilder(64);
                    for (byte value : digest) hash.append(String.format(Locale.ROOT, "%02x", value & 255));
                    selectedAccountHash = hash.toString();
                    Matcher label = ACCOUNT_LABEL.matcher(line.substring(selection.end()));
                    if (label.find()) selectedAccountLabel = label.group(1) + " (" + selection.group(1) + ")";
                } catch (java.security.NoSuchAlgorithmException unavailable) { /* manual Play remains available */ }
            }
        }
        if (line.contains("[Frontend]") && line.contains("Attempting to show main window.")) mainWindowReady = true;
        if (line.contains("Logged into Battle.net successfully.")) {
            signedIn = true; loginForm = false; loadingPage = false;
        } else if (line.contains("[BNLogin]") && (line.contains("Logout") || line.contains("Login failed."))) {
            signedIn = false;
            mainWindowReady = false; selectedAccountHash = ""; selectedAccountLabel = "";
        }
        String category = ForeverLauncherDiagnostics.category(line);
        if ("login-url-missing".equals(category) && !signedIn && !loginForm && loginFailureAt < 0)
            loginFailureAt = now;
        else if ("page-loading".equals(category) || "web-login-complete".equals(category) ||
                signedIn || category != null && category.startsWith("page-loaded=200,state="))
            loginFailureAt = -1;
        if ("page-loading".equals(category)) {
            if (!loadingPage) loginPageStartedAt = now;
            loadingPage = true;
            loginForm = false;
        }
        if (category != null && category.startsWith("page-loaded=200,state=")) {
            loadingPage = false;
            loginPageStartedAt = -1;
            loginForm = category.endsWith("state=Login") || category.endsWith("state=LoginCredential") || category.endsWith("state=Challenge");
        }
        if (!signedIn && !loginForm && loginFailureAt < 0 && category != null &&
                (category.startsWith("browser-error=") || category.startsWith("page-loaded=4")
                        || category.startsWith("page-loaded=5") || category.equals("browser-state=Error")))
            loginFailureAt = now;
        Matcher install = INSTALL.matcher(line);
        if (install.find()) {
            Matcher fields = FIELD.matcher(install.group(1));
            while (fields.find()) {
                String key = fields.group(1), value = fields.group(2);
                if (key.equals("currentOperation")) {
                    // An unknown new operation must revoke an earlier ready state.
                    String next = OPERATIONS.contains(value) ? value : "";
                    if (!operation.equals(next)) { progress = -1; stage = ""; }
                    if (next.isEmpty()) playable = false;
                    operation = next;
                } else if (key.equals("currentStage")) stage = STAGES.contains(value) ? value : "";
                else if (key.equals("playable")) playable = value.equals("1");
                else if (value.matches("(?:0(?:\\.[0-9]{1,12})?|1(?:\\.0{1,12})?)")) progress = Double.parseDouble(value);
            }
        }
        if (line.contains("[InstallManager]") && line.contains("operation for \"wowf\"") && line.contains("Starting [")) {
            failed = false; errorCode = "";
        }
        if (line.contains("[InstallManager]") &&
                (line.contains("Install failed: wowf ") || line.contains("Update failed: wowf ") || line.contains("Repair failed: wowf "))) failed = true;
        Matcher error = AGENT_ERROR.matcher(line);
        if (error.find()) { failed = true; errorCode = error.group(1); }
    }

    boolean loginPageStalled(long now, long launcherStarted) {
        return !signedIn && !loginForm && (loginFailureAt >= launcherStarted && now - loginFailureAt >= 15000
                || loadingPage && loginPageStartedAt >= launcherStarted && now - loginPageStartedAt >= 45000);
    }

    public boolean ready() { return signedIn && !failed && operation.equals("UpToDate") && playable; }

    // Battle.net can advertise Install before the user has started a download.
    boolean awaitingInstall(long gameDataBytes, boolean hasDownloadInfo) {
        return signedIn && !loginForm && !failed && !playable && operation.equals("Install")
                && stage.isEmpty() && progress <= 0 && gameDataBytes == 0 && !hasDownloadInfo;
    }

    public String operationLabel() {
        if (operation.equals("Repair")) {
            if (stage.equals("Downloading") || stage.equals("Installing")) return "Repairing game files";
            return "Scanning game files";
        }
        return stage.isEmpty() ? "Preparing download" : stage;
    }

    public String summary() {
        return "signed-in=" + signedIn + ",login-form=" + loginForm + ",loading=" + loadingPage +
                ",operation=" + operation + ",stage=" + stage + ",playable=" + playable +
                ",progress=" + progress + ",failed=" + failed + ",agent-code=" + errorCode;
    }

    public static final class Reader {
        private final File prefix;
        private final long since;
        private File current;
        private long offset;
        private long recoveryLauncherStarted = -1;
        private File previousLauncherLog;
        private long previousEnd = -1, previousChecksum;
        private final StringBuilder partial = new StringBuilder();
        private boolean oversized;
        private ForeverProgress state = new ForeverProgress();
        public Reader(File prefix, long since) { this.prefix = prefix; this.since = since; }

        // Take the boundary after the old UI has stopped and before spawning its
        // replacement. The first poll can be several seconds later. Save no text.
        static Reader beforeLaunch(File prefix, long started) throws IOException {
            Reader reader = new Reader(prefix, System.currentTimeMillis() - 2000);
            reader.recoveryLauncherStarted = started;
            File old = findMainLog(prefix, 0);
            if (old != null) {
                try (RandomAccessFile input = new RandomAccessFile(old, "r")) {
                    reader.current = old;
                    reader.offset = reader.previousEnd = input.length();
                    reader.previousChecksum = checksum(input, reader.offset);
                    if (reader.offset > 0) {
                        input.seek(reader.offset - 1);
                        reader.oversized = input.read() != '\n';
                    }
                } catch (FileNotFoundException rotated) { reader.current = null; }
            }
            return reader;
        }

        private static long checksum(RandomAccessFile input, long end) throws IOException {
            byte[] tail = new byte[(int)Math.min(512, end)];
            input.seek(end - tail.length);
            input.readFully(tail);
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(tail);
            return crc.getValue();
        }

        synchronized boolean launcherGraphicsReady(long started) {
            return started == recoveryLauncherStarted && current != null && !current.equals(previousLauncherLog)
                    && (state.loginForm || state.signedIn);
        }

        public synchronized ForeverProgress poll(long now, long launcherStarted) throws IOException {
            if (recoveryLauncherStarted != launcherStarted) {
                previousLauncherLog = current;
                state.loginFailureAt = -1;
                state.loginPageStartedAt = -1;
                recoveryLauncherStarted = launcherStarted;
            }
            File latest = findMainLog(prefix, since);
            if (latest == null) return state;
            try (RandomAccessFile input = new RandomAccessFile(latest, "r")) {
                if (!latest.equals(current) || input.length() < offset ||
                        (previousEnd > 0 && checksum(input, previousEnd) != previousChecksum)) {
                    previousEnd = -1;
                    current = latest; offset = 0; partial.setLength(0); oversized = false; state = new ForeverProgress();
                    if (latest.equals(previousLauncherLog)) previousLauncherLog = null;
                }
                // The previous launcher can finish writing after Reload is requested.
                long loginObservationTime = latest.equals(previousLauncherLog) ? -1 : now;
                input.seek(offset);
                byte[] buffer = new byte[8192];
                long remaining = Math.min(1024 * 1024, input.length() - offset);
                while (remaining > 0) {
                    int count = input.read(buffer, 0, (int)Math.min(buffer.length, remaining));
                    if (count < 0) break;
                    offset += count; remaining -= count;
                    for (int i = 0; i < count; i++) {
                        int value = buffer[i] & 255;
                        if (value == '\n') {
                            if (!oversized) state.feed(partial.toString(), loginObservationTime);
                            partial.setLength(0); oversized = false;
                        } else if (value != '\r') {
                            if (partial.length() < 4096) partial.append((char)value); else oversized = true;
                        }
                    }
                }
            }
            if (state.loginForm || state.signedIn) previousEnd = -1;
            return state;
        }
    }

    static File findMainLog(File prefix, long since) throws IOException {
        File[] users = new File(prefix, "drive_c/users").listFiles(File::isDirectory);
        if (users == null) return null;
        List<File> candidates = new ArrayList<>();
        for (int i = 0; i < Math.min(users.length, 16); i++) {
            File[] logs = new File(users[i], "AppData/Local/Battle.net/Logs").listFiles(file -> file.isFile() &&
                    file.getName().startsWith("battle.net-") && file.getName().endsWith(".log") && file.lastModified() >= since);
            if (logs != null) Collections.addAll(candidates, logs);
        }
        candidates.sort((a, b) -> b.getName().compareTo(a.getName()));
        for (int i = 0; i < Math.min(candidates.size(), 16); i++) {
            File file = candidates.get(i);
            try (InputStream input = new FileInputStream(file)) {
                byte[] head = new byte[16384]; int count = input.read(head);
                if (count < 1) continue;
                Matcher mode = MODE.matcher(new String(head, 0, count, StandardCharsets.UTF_8));
                if (mode.find() && mode.group(1).equals("server")) return file;
            }
        }
        return null;
    }

    /** Metadata only; does not open, modify or recursively scan game content. */
    public static long dataBytes(File prefix) {
        File data = new File(prefix, "drive_c/Program Files (x86)/World of Warcraft/Data/data");
        File[] files = data.listFiles(file -> file.isFile() && file.getName().matches("data\\.[0-9]{3,6}"));
        if (files == null) return 0;
        long bytes = 0;
        for (int i = 0; i < Math.min(files.length, 4096); i++) bytes += files[i].length();
        return bytes;
    }
}
