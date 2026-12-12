package com.winlator.wowmobile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One reversible Wine extension filter. Call only before the classic prefix starts. */
public final class WrathRTVirglCompatibility {
    // Capability restoration is coupled to successful preparation of this filter
    // and an effective GL 2.1 launch environment in VirGLConfigDialog. WineD3D
    // re-enables copy-buffer support as core at GL 3.1 despite this registry filter.
    public static final boolean POLICY_ENABLED = true;
    public static final String TOKEN = "GL_ARB_copy_buffer";
    public static final String JOURNAL_NAME = ".imito-virgl-extension-v1";
    private static final String HEADER_KEY = "Software\\\\Wine\\\\OpenGL";
    private static final int REGISTRY_LIMIT = 32 * 1024 * 1024, JOURNAL_LIMIT = 8192;
    // Wine10.10 queries this UTF-16 registry value into a fixed 4096-byte buffer.
    private static final int VALUE_LIMIT = 1900;
    private static final Object LOCK = new Object();
    private static final Pattern HEADER = Pattern.compile("^\\[([^\\]]+)\\](?:[ \\t]+[^\\r\\n]*)?$");
    private static final Pattern VALUE_START = Pattern.compile("(?i)^[ \\t]*\"DisabledExtensions\"[ \\t]*=.*$");
    private static final Pattern VALUE = Pattern.compile("(?i)^([ \\t]*\"DisabledExtensions\"[ \\t]*=[ \\t]*\")([A-Za-z0-9_ \\t-]*)(\"[ \\t]*)(\\r?\\n)?$");
    private final File requestedRoot, root, registry, journal;

    public enum Result { UNCHANGED, APPLIED, RESTORED, PRESERVED_USER_CHANGE }

    /** Auto is saved unchanged; managed launches bound the effective GL version to 2.1. */
    public static boolean eligible(boolean enabled, boolean nativeRuntime, String driver,
            String mesaVersion, String wineVersion, String wrapper, String wrapperVersion,
            String renderer, String configuredGlVersion) {
        return enabled && !nativeRuntime && "virgl".equals(driver) && "23.1.9".equals(mesaVersion)
                && "10.10".equals(wineVersion) && "wined3d".equals(wrapper)
                && "10.10".equals(wrapperVersion) && "gl".equals(renderer)
                && ("auto".equals(configuredGlVersion) || "2.1".equals(configuredGlVersion));
    }

    public WrathRTVirglCompatibility(File prefix) throws IOException {
        if (prefix == null) throw invalid();
        requestedRoot = prefix.getAbsoluteFile();
        if (Files.isSymbolicLink(requestedRoot.toPath())) throw invalid();
        root = requestedRoot.getCanonicalFile();
        registry = new File(root, "user.reg"); journal = new File(root, JOURNAL_NAME);
        checkRoot();
    }

    /** Inactive calls recover only our previous change; custom user values remain intact. */
    public Result prepare(boolean active) throws IOException {
        synchronized (LOCK) {
            check(journal);
            boolean hasJournal = Files.exists(journal.toPath(), LinkOption.NOFOLLOW_LINKS);
            if (!active && !hasJournal) return Result.UNCHANGED;
            byte[] original = read(registry, REGISTRY_LIMIT);
            Value current = inspect(original);
            Result result = Result.UNCHANGED;
            if (hasJournal) {
                Record record = record(read(journal, JOURNAL_LIMIT));
                if (sameValue(record.applied, current.raw)) {
                    if (active) return Result.UNCHANGED;
                    commit(original, replace(original, current, record.before));
                    result = Result.RESTORED;
                } else {
                    // The player changed the value after our write; relinquish ownership.
                    result = Result.PRESERVED_USER_CHANGE;
                }
                check(journal); Files.delete(journal.toPath());
                if (!active) return result;
            }
            if (contains(current.raw)) return result;
            String applied = merged(current.raw, current.eol);
            byte[] replacement = replace(original, current, applied);
            writeAtomic(journal, recordBytes(current.raw, applied));
            commit(original, replacement);
            return Result.APPLIED;
        }
    }

    private static final class Value {
        int start = -1, end = -1, insert = -1;
        String raw, eol = "\n";
    }

    private static Value inspect(byte[] bytes) throws IOException {
        // Lossless mapping: unrelated UTF-8 names, bytes and line endings are never re-encoded.
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        if (!text.startsWith("WINE REGISTRY Version 2\n") && !text.startsWith("WINE REGISTRY Version 2\r\n")) throw invalid();
        Value found = new Value(); boolean target = false, seen = false;
        if (text.contains("\r\n")) found.eol = "\r\n";
        for (int start = 0; start < text.length();) {
            int newline = text.indexOf('\n', start), end = newline < 0 ? text.length() : newline + 1;
            String raw = text.substring(start, end), line = raw.replaceFirst("\\r?\\n$", "");
            Matcher header = HEADER.matcher(line);
            if (header.matches()) {
                if (target && found.insert < 0) found.insert = start;
                target = header.group(1).equalsIgnoreCase(HEADER_KEY);
                if (target) { if (seen) throw invalid(); seen = true; }
            } else if (target && VALUE_START.matcher(line).matches()) {
                Matcher value = VALUE.matcher(raw);
                if (found.raw != null || raw.length() > 3500 || !value.matches()
                        || value.group(2).length() > VALUE_LIMIT) throw invalid();
                found.start = start; found.end = end; found.raw = raw;
            }
            start = end;
        }
        if (seen && found.insert < 0) found.insert = text.length();
        return found;
    }

    private static boolean contains(String raw) throws IOException {
        if (raw == null) return false;
        Matcher value = VALUE.matcher(raw); if (!value.matches()) throw invalid();
        for (String token : value.group(2).split("[ \\t]+")) if (TOKEN.equals(token)) return true;
        return false;
    }

    private static boolean sameValue(String left, String right) throws IOException {
        if (left == null || right == null) return left == right;
        Matcher a = VALUE.matcher(left), b = VALUE.matcher(right);
        if (!a.matches() || !b.matches()) throw invalid();
        // Wine can rewrite the hive's line endings/casing without changing its value.
        // Compare the complete decoded string, never merely the presence of our token.
        return a.group(2).equals(b.group(2));
    }

    private static String merged(String raw, String eol) throws IOException {
        if (raw == null) return "\"DisabledExtensions\"=\"" + TOKEN + "\"" + eol;
        Matcher value = VALUE.matcher(raw); if (!value.matches() || contains(raw)) throw invalid();
        return value.group(1) + value.group(2) + (value.group(2).isEmpty() ? "" : " ") + TOKEN
                + value.group(3) + (value.group(4) == null ? "" : value.group(4));
    }

    private static byte[] replace(byte[] original, Value current, String raw) throws IOException {
        String text = new String(original, StandardCharsets.ISO_8859_1), changed;
        if (current.raw != null) changed = text.substring(0, current.start) + (raw == null ? "" : raw) + text.substring(current.end);
        else if (raw == null) return original;
        else if (current.insert >= 0) {
            String before = text.substring(0, current.insert);
            changed = before + (before.endsWith("\n") ? "" : current.eol) + raw + text.substring(current.insert);
        } else changed = text + (text.endsWith("\n") ? "" : current.eol) + current.eol
                + "[" + HEADER_KEY + "]" + current.eol + raw;
        byte[] bytes = changed.getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length > REGISTRY_LIMIT || !java.util.Objects.equals(inspect(bytes).raw, raw)) throw invalid();
        return bytes;
    }

    private static final class Record { String before, applied; }

    private static byte[] recordBytes(String before, String applied) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(0x49474331); out.writeBoolean(before != null);
            if (before != null) out.writeUTF(before);
            out.writeUTF(applied);
        }
        if (bytes.size() > JOURNAL_LIMIT) throw invalid();
        return bytes.toByteArray();
    }

    private static Record record(byte[] bytes) throws IOException {
        Record result = new Record();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != 0x49474331) throw invalid();
            if (in.readBoolean()) result.before = in.readUTF();
            result.applied = in.readUTF();
            if (in.available() != 0 || !result.applied.equals(merged(result.before,
                    result.applied.endsWith("\r\n") ? "\r\n" : "\n"))) throw invalid();
        }
        return result;
    }

    private void commit(byte[] before, byte[] after) throws IOException {
        if (!Arrays.equals(before, read(registry, REGISTRY_LIMIT))) throw invalid();
        writeAtomic(registry, after);
        if (!Arrays.equals(after, read(registry, REGISTRY_LIMIT))) throw invalid();
    }

    private void checkRoot() throws IOException {
        if (Files.isSymbolicLink(requestedRoot.toPath()) || !requestedRoot.getCanonicalFile().equals(root)
                || !Files.isDirectory(root.toPath(), LinkOption.NOFOLLOW_LINKS)
                || !root.toPath().toRealPath().equals(root.toPath())) throw invalid();
    }

    private void check(File file) throws IOException {
        checkRoot(); Path path = file.toPath();
        if (!root.equals(file.getParentFile()) || Files.isSymbolicLink(path)
                || Files.exists(path, LinkOption.NOFOLLOW_LINKS) && (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                || !path.toRealPath().equals(path))) throw invalid();
    }

    private byte[] read(File file, int limit) throws IOException {
        check(file);
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) || Files.size(file.toPath()) > limit) throw invalid();
        try (SeekableByteChannel channel = Files.newByteChannel(file.toPath(), StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream((int)Math.min(channel.size(), 8192));
            ByteBuffer buffer = ByteBuffer.allocate(8192); int count, total = 0;
            while ((count = channel.read(buffer)) != -1) {
                if ((total += count) > limit) throw invalid();
                output.write(buffer.array(), 0, count); buffer.clear();
            }
            return output.toByteArray();
        }
    }

    private void writeAtomic(File file, byte[] bytes) throws IOException {
        check(file); File temporary = File.createTempFile(".imito-virgl-", ".tmp", root);
        try {
            check(temporary);
            try (FileOutputStream stream = new FileOutputStream(temporary)) {
                stream.write(bytes); stream.getFD().sync();
            }
            check(file); check(temporary);
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { check(temporary); Files.deleteIfExists(temporary.toPath()); }
    }

    private static IOException invalid() { return new IOException("Cannot safely prepare the graphics compatibility setting."); }
}
