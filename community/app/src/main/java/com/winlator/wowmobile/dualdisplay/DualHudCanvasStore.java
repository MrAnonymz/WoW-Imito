package com.winlator.wowmobile.dualdisplay;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/**
 * Native-file adapter for temporary guest display settings. Use only while the
 * client is stopped: restore before ordinary settings preparation, arm after
 * it. The addon uses the native resolution API later in the world; cold startup
 * keeps the main resolution. All callers share a lock; the game itself must not
 * write concurrently.
 * The journal stores seven display values, never the rest of Config.wtf.
 */
public final class DualHudCanvasStore {
    private static final int CONFIG_LIMIT = 1024 * 1024, JOURNAL_LIMIT = 4096;
    private static final Object LOCK = new Object();
    private static final LinkOption NO_LINK = LinkOption.NOFOLLOW_LINKS;
    private final File requestedRoot, root;

    public DualHudCanvasStore(File gameRoot) throws IOException {
        if (gameRoot == null) throw new IOException("Missing game folder.");
        requestedRoot = gameRoot.getAbsoluteFile();
        if (Files.isSymbolicLink(requestedRoot.toPath())) throw unsafe();
        root = requestedRoot.getCanonicalFile();
        checkRoot();
    }

    /** Also call when dual display is disabled, to recover an interrupted run. */
    public boolean restore() throws IOException {
        synchronized (LOCK) { return restoreLocked(); }
    }

    /** A missing/unverified plan restores any old record and otherwise does nothing. */
    public boolean arm(DualHudCanvasSettings.Plan plan, boolean modeAvailable) throws IOException {
        synchronized (LOCK) {
            restoreLocked();
            if (plan == null || !modeAvailable) return false;
            Paths paths = paths();
            String before = read(paths.config, CONFIG_LIMIT);
            final DualHudCanvasSettings.Change change;
            try { change = DualHudCanvasSettings.arm(before, plan, true); }
            catch (IllegalArgumentException invalid) { throw invalidSettings(invalid); }
            byte[] journalBytes = encode(serialize(change.journal), JOURNAL_LIMIT);
            // Commit recovery before publishing the addon launch request. Never
            // start older clients with the extended canvas: their login renderer
            // can stall even though the mode works after entering the world.
            writeAtomic(paths.journal, journalBytes);
            return true;
        }
    }

    private boolean restoreLocked() throws IOException {
        Paths paths = paths();
        if (!Files.exists(paths.journal.toPath(), NO_LINK)) return false;
        DualHudCanvasSettings.Record previous = parse(read(paths.journal, JOURNAL_LIMIT));
        String before = read(paths.config, CONFIG_LIMIT);
        final DualHudCanvasSettings.Change change;
        try { change = DualHudCanvasSettings.restore(before, previous); }
        catch (IllegalArgumentException invalid) { throw invalidSettings(invalid); }
        if (change.configChanged) writeAtomic(paths.config, encode(change.text, CONFIG_LIMIT));
        // Never remove recovery until the replacement settings have committed.
        checkPath(paths.journal);
        Files.delete(paths.journal.toPath());
        return true;
    }

    private static String serialize(DualHudCanvasSettings.Record value) throws IOException {
        try {
            return new JSONObject().put("version", value.version).put("client", value.client.name())
                    .put("mainWidth", value.mainWidth).put("mainHeight", value.mainHeight)
                    .put("hudWidth", value.hudWidth)
                    .put("before", value.before == null ? JSONObject.NULL : value.before)
                    .put("applied", value.applied).toString();
        } catch (JSONException invalid) { throw invalidSettings(invalid); }
    }

    private static DualHudCanvasSettings.Record parse(String text) throws IOException {
        try {
            JSONTokener tokens = new JSONTokener(text);
            Object parsed = tokens.nextValue();
            if (!(parsed instanceof JSONObject) || tokens.nextClean() != 0) throw new JSONException("Invalid record");
            JSONObject object = (JSONObject) parsed;
            // Exact field count plus required typed access rejects unknown payload.
            if (object.length() != 7) throw new JSONException("Invalid record fields");
            Object before = object.get("before");
            if (before != JSONObject.NULL && !(before instanceof String)) throw new JSONException("Invalid original resolution");
            return DualHudCanvasSettings.Record.fromStored(integer(object, "version"),
                    DualHudCanvasSettings.Client.valueOf(string(object, "client")),
                    integer(object, "mainWidth"), integer(object, "mainHeight"), integer(object, "hudWidth"),
                    before == JSONObject.NULL ? null : (String) before, string(object, "applied"));
        } catch (JSONException | IllegalArgumentException invalid) { throw invalidSettings(invalid); }
    }

    private static int integer(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof Integer) && !(value instanceof Long)) throw new JSONException("Invalid number");
        long number = ((Number) value).longValue();
        if (number < 0 || number > DualHudCanvasSettings.MAX_DIMENSION) throw new JSONException("Invalid number range");
        return (int) number;
    }

    private static String string(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof String) || ((String) value).length() > 9) throw new JSONException("Invalid text value");
        return (String) value;
    }

    private static final class Paths {
        final File config, journal;
        Paths(File config, File journal) { this.config = config; this.journal = journal; }
    }

    private Paths paths() throws IOException {
        checkRoot();
        File settings = child(root, "WTF");
        checkPath(settings);
        if (Files.exists(settings.toPath(), NO_LINK) && !Files.isDirectory(settings.toPath(), NO_LINK)) throw unsafe();
        File config = child(settings, "Config.wtf");
        File journal = child(settings, ".imito-dual-display.json");
        checkPath(config); checkPath(journal);
        return new Paths(config, journal);
    }

    /** Match Windows client casing but reject ambiguous case-sensitive layouts. */
    private static File child(File parent, String name) throws IOException {
        if (!Files.exists(parent.toPath(), NO_LINK)) return new File(parent, name);
        File[] files = parent.listFiles();
        if (files == null) throw new IOException("Cannot inspect game settings folder.");
        File found = null;
        for (File item : files) if (item.getName().equalsIgnoreCase(name)) {
            if (found != null) throw new IOException("Ambiguous game settings path.");
            found = item;
        }
        return found == null ? new File(parent, name) : found;
    }

    private void checkRoot() throws IOException {
        if (Files.isSymbolicLink(requestedRoot.toPath()) || !requestedRoot.getCanonicalFile().equals(root) ||
                !Files.isDirectory(root.toPath(), NO_LINK) || !root.toPath().toRealPath().equals(root.toPath())) throw unsafe();
    }

    private void checkPath(File file) throws IOException {
        checkRoot();
        Path path = file.toPath().toAbsolutePath().normalize(), boundary = root.toPath();
        if (!path.startsWith(boundary) || path.equals(boundary)) throw unsafe();
        Path current = boundary;
        for (Path part : boundary.relativize(path)) {
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) throw unsafe();
            if (Files.exists(current, NO_LINK) && !current.toRealPath().equals(current)) throw unsafe();
        }
        // Check before canonicalization so internal links are rejected as well.
        if (!file.getCanonicalFile().toPath().equals(path)) throw unsafe();
    }

    private String read(File file, int limit) throws IOException {
        checkPath(file);
        Path path = file.toPath();
        if (!Files.exists(path, NO_LINK)) return "";
        if (!Files.isRegularFile(path, NO_LINK) || Files.size(path) > limit) throw invalidSettings(null);
        try (SeekableByteChannel channel = Files.newByteChannel(path, StandardOpenOption.READ, NO_LINK)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream((int) Math.min(channel.size(), 8192));
            ByteBuffer buffer = ByteBuffer.allocate(8192);
            int total = 0, count;
            while ((count = channel.read(buffer)) != -1) {
                total += count;
                if (total > limit) throw invalidSettings(null);
                output.write(buffer.array(), 0, count); buffer.clear();
            }
            try {
                return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(output.toByteArray())).toString();
            } catch (CharacterCodingException invalid) { throw invalidSettings(invalid); }
        }
    }

    private static byte[] encode(String text, int limit) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > limit) throw invalidSettings(null);
        return bytes;
    }

    private void writeAtomic(File target, byte[] bytes) throws IOException {
        checkPath(target);
        File parent = target.getParentFile();
        if (!Files.exists(parent.toPath(), NO_LINK)) Files.createDirectory(parent.toPath());
        checkPath(target);
        if (Files.exists(target.toPath(), NO_LINK) && !Files.isRegularFile(target.toPath(), NO_LINK)) throw unsafe();
        File temporary = File.createTempFile(".imito-dual-", ".tmp", parent);
        try {
            checkPath(temporary);
            try (FileOutputStream stream = new FileOutputStream(temporary)) {
                stream.write(bytes); stream.getFD().sync();
            }
            checkPath(target); checkPath(temporary);
            // No non-atomic fallback: retain recovery on unsupported storage.
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            checkPath(temporary);
            Files.deleteIfExists(temporary.toPath());
        }
    }

    private static IOException unsafe() { return new IOException("Unsafe dual-display settings path."); }
    private static IOException invalidSettings(Exception cause) {
        return new IOException("Invalid dual-display settings or recovery record.", cause);
    }
}
