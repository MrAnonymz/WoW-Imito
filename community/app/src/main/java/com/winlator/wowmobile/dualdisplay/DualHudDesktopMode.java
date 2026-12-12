package com.winlator.wowmobile.dualdisplay;

import com.winlator.core.WineRegistryEditor;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Reversible per-prefix Wine mode enumeration, used only before Wine starts or
 * after it stops. Registers a normal game's fitted size or the companion canvas;
 * it does not change the host display or patch a client/module.
 */
public final class DualHudDesktopMode {
    public static final String JOURNAL_NAME = ".imito-dual-desktop.json";
    private static final String KEY = "Software\\Wine\\Explorer\\Desktops";
    private static final String HEADER_KEY = KEY.replace("\\", "\\\\");
    private static final int REGISTRY_LIMIT = 32 * 1024 * 1024, JOURNAL_LIMIT = 4096;
    private static final Object LOCK = new Object();
    private static final Pattern HEADER = Pattern.compile("^\\[([^\\]]+)\\](?:[ \\t]+[^\\r\\n]*)?$");
    private static final Pattern DEFAULT = Pattern.compile("(?i)^\"Default\"[ \\t]*=[ \\t]*\"([0-9]{1,5}x[0-9]{1,5})\"[ \\t]*$");
    private static final Pattern DEFAULT_START = Pattern.compile("(?i)^\"Default\"[ \\t]*=.*$");
    private final File requestedRoot, root, registry, journal;
    private final Editor editor;

    interface Editor { void edit(File staging, String value) throws IOException; }

    public DualHudDesktopMode(File prefix) throws IOException {
        this(prefix, (staging, value) -> {
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(staging)) {
                if (value == null) registryEditor.removeValue(KEY, "Default");
                else registryEditor.setStringValue(KEY, "Default", value);
            }
        });
    }

    DualHudDesktopMode(File prefix, Editor editor) throws IOException {
        if (prefix == null || editor == null) throw invalid();
        requestedRoot = prefix.getAbsoluteFile();
        if (Files.isSymbolicLink(requestedRoot.toPath())) throw invalid();
        root = requestedRoot.getCanonicalFile();
        this.editor = editor;
        registry = new File(root, "user.reg"); journal = new File(root, JOURNAL_NAME);
        checkRoot();
    }

    public boolean restore() throws IOException { synchronized (LOCK) { return restoreLocked(); } }

    /** Null means recover the old mode only. The caller must still verify enumeration. */
    public boolean inject(DualHudCanvasSettings.Plan plan) throws IOException {
        return injectResolution(plan == null ? null : plan.canvasResolution());
    }

    /** Internal runtime geometry only; accepts a bounded landscape game/canvas. */
    public boolean injectResolution(String resolution) throws IOException {
        if (resolution != null) {
            if (!resolution.matches("[0-9]{3,4}x[0-9]{3,4}")) throw invalid();
            String[] parts = resolution.split("x");
            int width = Integer.parseInt(parts[0]), height = Integer.parseInt(parts[1]);
            if (width < 640 || width > 4032 || height < 360 || height > 4032 || width < height) throw invalid();
        }
        synchronized (LOCK) {
            restoreLocked();
            if (resolution == null) return false;
            byte[] original = read(registry, REGISTRY_LIMIT, true);
            Value current = inspect(decode(original));
            String applied = resolution;
            if (Objects.equals(current.value, applied)) return true;
            byte[] replacement = prepare(original, current, applied);
            writeAtomic(journal, journalBytes(current.value, applied));
            commit(original, replacement);
            return true;
        }
    }

    private boolean restoreLocked() throws IOException {
        check(journal);
        if (!Files.exists(journal.toPath(), LinkOption.NOFOLLOW_LINKS)) return false;
        String[] record = parseJournal(decode(read(journal, JOURNAL_LIMIT, true)));
        byte[] original = read(registry, REGISTRY_LIMIT, true);
        Value current = inspect(decode(original));
        if (Objects.equals(current.value, record[1])) commit(original, prepare(original, current, record[0]));
        // A manually changed Default belongs to the player; do not restore over it.
        check(journal); Files.delete(journal.toPath());
        return true;
    }

    private byte[] prepare(byte[] original, Value before, String value) throws IOException {
        checkRoot();
        File staging = File.createTempFile(".imito-dual-mode-", ".reg", root);
        String temporaryPrefix = staging.getName().substring(0, staging.getName().length() - 4) + "-";
        try {
            Files.write(staging.toPath(), original);
            editor.edit(staging, value);
            byte[] changed = read(staging, REGISTRY_LIMIT, true);
            Value after = inspect(decode(changed));
            // WineRegistryEditor suppresses copy/rename errors internally. Verify
            // both the desired value and every unrelated meaningful registry line
            // before touching the real hive, including when Default was absent.
            if (!Objects.equals(after.value, value) || !before.otherLines.toString().contentEquals(after.otherLines)) throw invalid();
            return changed;
        } finally {
            check(staging); Files.deleteIfExists(staging.toPath());
            File[] leftovers = root.listFiles();
            if (leftovers != null) for (File file : leftovers)
                if (file.getName().startsWith(temporaryPrefix) && file.getName().endsWith(".tmp")) {
                    check(file); Files.deleteIfExists(file.toPath());
                }
        }
    }

    private void commit(byte[] before, byte[] after) throws IOException {
        if (!Arrays.equals(before, read(registry, REGISTRY_LIMIT, true))) throw new IOException("Wine registry changed during display preparation.");
        writeAtomic(registry, after);
        if (!Arrays.equals(after, read(registry, REGISTRY_LIMIT, true))) throw invalid();
    }

    private static final class Value {
        String value;
        final StringBuilder otherLines = new StringBuilder();
    }

    private static Value inspect(String text) throws IOException {
        if (!text.startsWith("WINE REGISTRY Version 2")) throw invalid();
        Value result = new Value();
        boolean inTarget = false, sawTarget = false, sawValue = false;
        for (String line : text.split("\\r?\\n", -1)) {
            Matcher header = HEADER.matcher(line);
            if (header.matches()) {
                inTarget = header.group(1).equalsIgnoreCase(HEADER_KEY);
                if (inTarget) {
                    if (sawTarget) throw invalid();
                    sawTarget = true; continue;
                }
            }
            if (inTarget && DEFAULT_START.matcher(line).matches()) {
                Matcher value = DEFAULT.matcher(line);
                if (sawValue || !value.matches() || !validResolution(value.group(1))) throw invalid();
                sawValue = true; result.value = value.group(1); continue;
            }
            if (inTarget && line.matches("#time=[0-9a-fA-F]+")) continue;
            // Creating a missing key can add blank separators; all other content,
            // including other desktop values and account/launcher keys, must match.
            if (!line.trim().isEmpty()) result.otherLines.append(line).append('\n');
        }
        return result;
    }

    private static byte[] journalBytes(String before, String applied) throws IOException {
        try {
            return new JSONObject().put("version", 1).put("before", before == null ? JSONObject.NULL : before)
                    .put("applied", applied).toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException failure) { throw invalid(); }
    }

    private static String[] parseJournal(String text) throws IOException {
        try {
            JSONTokener tokens = new JSONTokener(text); Object parsed = tokens.nextValue();
            if (!(parsed instanceof JSONObject) || tokens.nextClean() != 0) throw invalid();
            JSONObject record = (JSONObject) parsed;
            if (record.length() != 3 || !(record.get("version") instanceof Integer) || record.getInt("version") != 1) throw invalid();
            Object before = record.get("before"), applied = record.get("applied");
            if (before != JSONObject.NULL && (!(before instanceof String) || !validResolution((String) before)) ||
                    !(applied instanceof String) || !validResolution((String) applied)) throw invalid();
            return new String[]{before == JSONObject.NULL ? null : (String) before, (String) applied};
        } catch (JSONException failure) { throw invalid(); }
    }

    private static boolean validResolution(String text) {
        if (text == null || !text.matches("[0-9]{1,5}x[0-9]{1,5}")) return false;
        String[] dimensions = text.split("x");
        int width = Integer.parseInt(dimensions[0]), height = Integer.parseInt(dimensions[1]);
        return width > 0 && width <= 32768 && height > 0 && height <= 32768;
    }

    private void checkRoot() throws IOException {
        if (Files.isSymbolicLink(requestedRoot.toPath()) || !requestedRoot.getCanonicalFile().equals(root) ||
                !Files.isDirectory(root.toPath(), LinkOption.NOFOLLOW_LINKS) || !root.toPath().toRealPath().equals(root.toPath())) throw invalid();
    }

    private void check(File file) throws IOException {
        checkRoot(); Path path = file.toPath();
        if (!root.equals(file.getParentFile()) || Files.isSymbolicLink(path) ||
                Files.exists(path, LinkOption.NOFOLLOW_LINKS) && (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) ||
                !path.toRealPath().equals(path))) throw invalid();
    }

    private byte[] read(File file, int limit, boolean required) throws IOException {
        check(file);
        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            if (required) throw invalid(); else return new byte[0];
        }
        if (Files.size(file.toPath()) > limit) throw invalid();
        try (SeekableByteChannel channel = Files.newByteChannel(file.toPath(), StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream((int) Math.min(channel.size(), 8192));
            ByteBuffer buffer = ByteBuffer.allocate(8192); int count, total = 0;
            while ((count = channel.read(buffer)) != -1) {
                if ((total += count) > limit) throw invalid();
                output.write(buffer.array(), 0, count); buffer.clear();
            }
            return output.toByteArray();
        }
    }

    private static String decode(byte[] bytes) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
    }

    private void writeAtomic(File target, byte[] bytes) throws IOException {
        check(target);
        File temporary = File.createTempFile(".imito-dual-desktop-", ".tmp", root);
        try {
            check(temporary);
            try (FileOutputStream stream = new FileOutputStream(temporary)) {
                stream.write(bytes); stream.getFD().sync();
            }
            check(target); check(temporary);
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { check(temporary); Files.deleteIfExists(temporary.toPath()); }
    }

    private static IOException invalid() { return new IOException("Invalid or unavailable Wine desktop mode settings."); }
}
