package com.winlator.wowmobile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Versioned Touch UI layouts and a literal-only reader for the addon's SavedVariables. */
public final class TouchLayoutBackupData {
    public static final String FILE_EXTENSION = ".imitolayout";
    public static final int MAX_BACKUP_BYTES = 2 * 1024 * 1024;
    public static final int MAX_SAVED_VARIABLES_BYTES = 256 * 1024;
    public static final int MAX_CHARACTERS = 128;

    private static final String BACKUP = "ImitoTouchLayoutBackup";
    private static final String ACCOUNT = "ImitoSharedLayoutCopy";
    private static final String COPY_CONTROLS = "controls";
    private static final String COPY_EXTRAS = "extras";
    private static final String[] HEADER = {"version", "client", "characters", "slots"};
    private static final String[] CHARACTER = {"realm", "name", "layout"};

    public enum Client {
        VANILLA("vanilla", "ImitoLegacy"), TBC("tbc", "ImitoLegacy"),
        WRATH("wrath", "WoWImito"), FOREVER("forever", "WoWImito");

        private final String id;
        private final String addon;

        Client(String id, String addon) {
            this.id = id;
            this.addon = addon;
        }

        public String savedVariablesName() { return addon + ".lua"; }
        private String characterVariable() { return addon + "DB"; }
    }

    /** A literal identity from the backup or a local directory inventory. */
    public static final class CharacterKey implements Comparable<CharacterKey> {
        private final String realm;
        private final String name;

        public CharacterKey(String realm, String name) {
            if (!validIdentity(realm) || !validIdentity(name))
                throw new IllegalArgumentException("Invalid character identity.");
            this.realm = realm;
            this.name = name;
        }

        public String realm() { return realm; }
        public String name() { return name; }

        @Override public int compareTo(CharacterKey other) {
            int order = realm.compareTo(other.realm);
            return order == 0 ? name.compareTo(other.name) : order;
        }

        @Override public boolean equals(Object other) {
            return other instanceof CharacterKey && compareTo((CharacterKey) other) == 0;
        }

        @Override public int hashCode() { return Objects.hash(realm, name); }
    }

    private static boolean validIdentity(String value) {
        if (value == null || value.length() > 128 || value.trim().isEmpty() ||
                value.equals(".") || value.equals("..")) return false;
        for (int i = 0; i < value.length();) {
            int ch = value.codePointAt(i);
            int type = Character.getType(ch);
            if (ch == '/' || ch == '\\' || ch == ':' || Character.isISOControl(ch) ||
                    type == Character.SURROGATE || type == Character.FORMAT ||
                    type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR) return false;
            i += Character.charCount(ch);
        }
        return true;
    }

    private final Client client;
    private final Map<CharacterKey, Map<Object, Object>> characters;
    private final Map<Object, Object> account;

    private TouchLayoutBackupData(Client client, Map<CharacterKey, Map<Object, Object>> characters,
                                  Map<Object, Object> account) {
        this.client = client;
        this.characters = characters;
        this.account = account;
    }

    /** Null source text represents a locally missing SavedVariables file. */
    public static TouchLayoutBackupData create(Client client, String accountSource,
                                               Map<CharacterKey, String> characterSources) throws IOException {
        Objects.requireNonNull(client);
        if (characterSources.size() > MAX_CHARACTERS) throw invalid("too many characters");
        Map<CharacterKey, Map<Object, Object>> characters = new TreeMap<>();
        for (Map.Entry<CharacterKey, String> entry : characterSources.entrySet()) {
            Map<Object, Node> roots = readSavedVariables(entry.getValue());
            characters.put(entry.getKey(), project(roots.get(client.characterVariable()), Shape.CHARACTER, false));
        }
        Map<Object, Node> roots = readSavedVariables(accountSource);
        return new TouchLayoutBackupData(client, characters, project(roots.get(ACCOUNT), Shape.ACCOUNT, false));
    }

    public static TouchLayoutBackupData decode(String text) throws IOException {
        Map<Object, Node> roots = new Parser(text, true).read();
        requireFields(roots, BACKUP);
        Map<Object, Node> backup = table(roots.get(BACKUP));
        requireFields(backup, HEADER);
        if (!Double.valueOf(1).equals(backup.get("version").value)) throw invalid("unsupported version");
        Object clientId = backup.get("client").value;
        Client client = null;
        for (Client value : Client.values()) if (value.id.equals(clientId)) client = value;
        if (client == null) throw invalid("unsupported client");

        Map<Object, Node> entries = table(backup.get("characters"));
        if (entries.size() > MAX_CHARACTERS) throw invalid("too many characters");
        Map<CharacterKey, Map<Object, Object>> characters = new TreeMap<>();
        for (int i = 1; i <= entries.size(); i++) {
            Map<Object, Node> entry = table(entries.get((double) i));
            requireFields(entry, CHARACTER);
            Object realm = entry.get("realm").value;
            Object name = entry.get("name").value;
            if (!(realm instanceof String) || !(name instanceof String) ||
                    !validIdentity((String) realm) || !validIdentity((String) name))
                throw invalid("invalid character identity");
            CharacterKey key = new CharacterKey((String) realm, (String) name);
            if (characters.put(key, project(entry.get("layout"), Shape.CHARACTER, true)) != null)
                throw invalid("duplicate character");
        }

        Map<Object, Object> account = new LinkedHashMap<>();
        Map<Object, Node> slots = table(backup.get("slots"));
        for (Map.Entry<Object, Node> entry : slots.entrySet()) {
            Object slot = entry.getKey();
            if (!integerBetween(slot, 1, 3)) throw invalid("invalid copy slot");
            Map<Object, Object> copy = project(entry.getValue(), Shape.COPY, true);
            if (slot.equals(1.0)) account.putAll(copy);
            else account.put(slot, copy);
        }
        return new TouchLayoutBackupData(client, characters, account);
    }

    public String encode() {
        Map<Object, Object> header = new LinkedHashMap<>();
        header.put("version", 1.0);
        header.put("client", client.id);
        Map<Object, Object> entries = new LinkedHashMap<>();
        for (Map.Entry<CharacterKey, Map<Object, Object>> character : characters.entrySet()) {
            Map<Object, Object> entry = new LinkedHashMap<>();
            entry.put("realm", character.getKey().realm);
            entry.put("name", character.getKey().name);
            entry.put("layout", character.getValue());
            entries.put((double) entries.size() + 1, entry);
        }
        header.put("characters", entries);
        Map<Object, Object> slots = new LinkedHashMap<>();
        if (account.containsKey(COPY_CONTROLS)) {
            Map<Object, Object> first = new LinkedHashMap<>();
            first.put(COPY_CONTROLS, account.get(COPY_CONTROLS));
            if (account.containsKey(COPY_EXTRAS)) first.put(COPY_EXTRAS, account.get(COPY_EXTRAS));
            slots.put(1.0, first);
        }
        for (double slot = 2; slot <= 3; slot++) if (account.containsKey(slot)) slots.put(slot, account.get(slot));
        header.put("slots", slots);
        StringBuilder text = new StringBuilder(BACKUP).append(" = ");
        write(text, header, "\n", 0);
        return text.append('\n').toString();
    }

    public Client client() { return client; }
    public Set<CharacterKey> characters() { return Collections.unmodifiableSet(characters.keySet()); }

    public String mergeCharacter(CharacterKey character, String target) throws IOException {
        Map<Object, Object> fields = characters.get(character);
        if (fields == null) throw invalid("character missing from backup");
        return merge(target, client.characterVariable(), Shape.CHARACTER, fields);
    }

    public String mergeAccount(String target) throws IOException {
        return merge(target, ACCOUNT, Shape.ACCOUNT, account);
    }

    /** Managed fields in TOC layouts. Bounds correspond to LayoutEditor and TouchSettings. */
    private enum Shape {
        CHARACTER, ACCOUNT, COPY, CONTROLS, BARS, CONTROL_POINT, BAR_POINT,
        BOOLEAN, TOUCH_SCALE, CONTROL_SCALE, NORMALIZED, BAR_COORDINATE;

        List<Object> keys() {
            switch (this) {
                case CHARACTER: return Arrays.asList("controlLayout", "touchScale", "secondSpellRow",
                        "extraBarPositions", "controlLayoutCopy");
                case ACCOUNT: return Arrays.asList(COPY_CONTROLS, COPY_EXTRAS, 2.0, 3.0);
                case COPY: return Arrays.asList(COPY_CONTROLS, COPY_EXTRAS);
                case CONTROLS: return CONTROL_KEYS;
                case BARS: return Arrays.asList(4.0, 5.0, 6.0);
                case CONTROL_POINT: return Arrays.asList(1.0, 2.0, 3.0);
                case BAR_POINT: return Arrays.asList(1.0, 2.0);
                default: return Collections.emptyList();
            }
        }

        Shape field(Object key) {
            switch (this) {
                case CHARACTER:
                    if ("controlLayout".equals(key)) return CONTROLS;
                    if ("extraBarPositions".equals(key)) return BARS;
                    if ("controlLayoutCopy".equals(key)) return COPY;
                    return "touchScale".equals(key) ? TOUCH_SCALE : BOOLEAN;
                case ACCOUNT:
                case COPY:
                    if (COPY_CONTROLS.equals(key)) return CONTROLS;
                    return COPY_EXTRAS.equals(key) ? BARS : COPY;
                case CONTROLS: return "mirrored".equals(key) ? BOOLEAN : CONTROL_POINT;
                case BARS: return BAR_POINT;
                case CONTROL_POINT: return Double.valueOf(3).equals(key) ? CONTROL_SCALE : NORMALIZED;
                case BAR_POINT: return BAR_COORDINATE;
                default: throw new AssertionError(this);
            }
        }
    }

    private static final List<Object> CONTROL_KEYS = new ArrayList<>();
    static {
        CONTROL_KEYS.add("mirrored");
        for (double id = 1; id <= 34; id++) CONTROL_KEYS.add(id);
    }

    private static Map<Object, Object> project(Node node, Shape shape, boolean strict) throws IOException {
        Map<Object, Object> result = new LinkedHashMap<>();
        if (absent(node) && !strict) return result;
        Map<Object, Node> entries = table(node);
        List<Object> keys = shape.keys();
        if (strict && !keys.containsAll(entries.keySet())) throw invalid("unexpected layout field");
        for (Object key : keys) {
            Node entry = entries.get(key);
            if (entry == null || (entry.value == null && !strict)) continue;
            Shape child = shape.field(key);
            if (child.keys().isEmpty()) result.put(key, scalar(entry, child));
            else {
                Map<Object, Object> data = project(entry, child, strict);
                if (child != Shape.COPY || data.containsKey(COPY_CONTROLS)) result.put(key, data);
            }
        }
        if ((shape == Shape.CONTROL_POINT || shape == Shape.BAR_POINT) &&
                (!result.containsKey(1.0) || !result.containsKey(2.0))) throw invalid("incomplete position");
        if (shape == Shape.COPY && strict && !result.containsKey(COPY_CONTROLS)) throw invalid("incomplete copy slot");
        if (shape == Shape.ACCOUNT && !result.containsKey(COPY_CONTROLS)) result.remove(COPY_EXTRAS);
        return result;
    }

    private static Object scalar(Node node, Shape shape) throws IOException {
        Object value = node.value;
        if (shape == Shape.BOOLEAN && value instanceof Boolean) return value;
        if (value instanceof Double) {
            double number = (double) value;
            switch (shape) {
                case TOUCH_SCALE: if (number >= .5 && number <= 1.25) return value; break;
                case CONTROL_SCALE: if (number >= .5 && number <= 2) return value; break;
                case NORMALIZED: if (number >= 0 && number <= 1) return value; break;
                // NativeBars saves the previous center plus the cursor delta before fitting to the screen.
                case BAR_COORDINATE: if (number >= -1 && number <= 2) return value; break;
                default: break;
            }
        }
        throw invalid("invalid layout value");
    }

    private static boolean integerBetween(Object value, int lower, int upper) {
        if (!(value instanceof Double)) return false;
        double number = (double) value;
        return number == Math.rint(number) && number >= lower && number <= upper;
    }

    private static void requireFields(Map<Object, Node> table, String... names) throws IOException {
        if (table.size() != names.length || !table.keySet().containsAll(Arrays.asList(names)))
            throw invalid("unexpected backup fields");
    }

    private static boolean absent(Node node) { return node == null || node.value == null; }

    @SuppressWarnings("unchecked")
    private static Map<Object, Node> table(Node node) throws IOException {
        if (node == null || !(node.value instanceof Map)) throw invalid("expected a literal table");
        return (Map<Object, Node>) node.value;
    }

    private static Map<Object, Node> readSavedVariables(String source) throws IOException {
        return new Parser(source == null ? "" : source, false).read();
    }

    private static String merge(String target, String variable, Shape shape, Map<Object, Object> fields)
            throws IOException {
        String source = target == null ? "" : target;
        Node old = readSavedVariables(source).get(variable);
        String newline = source.contains("\r\n") ? "\r\n" : "\n";
        List<Edit> edits = new ArrayList<>();
        if (old != null && old.value instanceof Map) {
            mergeFields(old, shape, fields, edits, newline, 1);
        } else if (!fields.isEmpty()) {
            if (!absent(old)) throw invalid("target variable is not a table");
            StringBuilder rendered = new StringBuilder();
            write(rendered, fields, newline, 0);
            if (old == null) {
                rendered.insert(0, (source.isEmpty() ? "" : newline) + variable + " = ");
                rendered.append(newline);
                edits.add(new Edit(source.length(), source.length(), rendered.toString()));
            } else edits.add(new Edit(old.start, old.end, rendered.toString()));
        } else if (!absent(old)) throw invalid("target variable is not a table");

        StringBuilder merged = new StringBuilder(source);
        edits.sort(Comparator.comparingInt((Edit edit) -> edit.start).reversed());
        for (Edit edit : edits) merged.replace(edit.start, edit.end, edit.text);
        String result = merged.toString();
        checkText(result, MAX_SAVED_VARIABLES_BYTES);
        return result;
    }

    @SuppressWarnings("unchecked")
    private static void mergeFields(Node old, Shape shape, Map<Object, Object> replacement,
                                    List<Edit> edits, String newline, int depth) throws IOException {
        Map<Object, Node> fields = table(old);
        StringBuilder inserted = new StringBuilder();
        for (Object key : shape.keys()) {
            Node previous = fields.get(key);
            Object next = replacement.get(key);
            Shape child = shape.field(key);
            if (next instanceof Map && previous != null && previous.value instanceof Map) {
                mergeFields(previous, child, (Map<Object, Object>) next, edits, newline, depth + 1);
            } else if (next == null && previous != null && previous.value instanceof Map &&
                    !child.keys().isEmpty() && hasUnmanaged(previous, child)) {
                // A position without coordinates is invalid. An account copy with an empty
                // controls table would remain active and mask the legacy fallback.
                if (child == Shape.CONTROL_POINT || child == Shape.BAR_POINT ||
                        child == Shape.CONTROLS && shape != Shape.CHARACTER)
                    throw invalid("target layout removal conflicts with an unrelated field");
                mergeFields(previous, child, Collections.emptyMap(), edits, newline, depth + 1);
            } else if (previous != null && !Objects.equals(previous.value, next)) {
                StringBuilder value = new StringBuilder();
                write(value, next, newline, depth);
                edits.add(new Edit(previous.start, previous.end, value.toString()));
            } else if (previous == null && next != null) {
                writeField(inserted, key, next, newline, depth);
            }
        }
        if (inserted.length() > 0) {
            if (fields.isEmpty()) indent(inserted, newline, depth - 1);
            else if (!Character.isWhitespace(old.sourceCharAfterOpening)) indent(inserted, newline, depth);
            edits.add(new Edit(old.start + 1, old.start + 1, inserted.toString()));
        }
    }

    private static boolean hasUnmanaged(Node node, Shape shape) throws IOException {
        for (Map.Entry<Object, Node> entry : table(node).entrySet()) {
            if (!shape.keys().contains(entry.getKey())) return true;
            Shape child = shape.field(entry.getKey());
            if (!child.keys().isEmpty() && entry.getValue().value instanceof Map &&
                    hasUnmanaged(entry.getValue(), child)) return true;
        }
        return false;
    }

    private static final class Edit {
        final int start;
        final int end;
        final String text;

        Edit(int start, int end, String text) { this.start = start; this.end = end; this.text = text; }
    }

    private static void write(StringBuilder text, Object value, String newline, int depth) {
        if (value instanceof Map) {
            Map<?, ?> entries = (Map<?, ?>) value;
            text.append('{');
            for (Map.Entry<?, ?> field : entries.entrySet())
                writeField(text, field.getKey(), field.getValue(), newline, depth + 1);
            if (!entries.isEmpty()) indent(text, newline, depth);
            text.append('}');
        } else if (value instanceof String) {
            text.append('"');
            for (int i = 0; i < ((String) value).length(); i++) {
                char ch = ((String) value).charAt(i);
                if (ch == '"' || ch == '\\') text.append('\\');
                text.append(ch);
            }
            text.append('"');
        } else if (value instanceof Double) {
            text.append(BigDecimal.valueOf((double) value).stripTrailingZeros().toString());
        } else text.append(value == null ? "nil" : value);
    }

    private static void writeField(StringBuilder text, Object key, Object value, String newline, int depth) {
        indent(text, newline, depth);
        text.append('[');
        write(text, key, newline, depth);
        text.append("] = ");
        write(text, value, newline, depth);
        text.append(',');
    }

    private static void indent(StringBuilder text, String newline, int depth) {
        text.append(newline);
        for (int i = 0; i < depth; i++) text.append('\t');
    }

    private static IOException invalid(String detail) { return new IOException("Invalid Touch UI data: " + detail + '.'); }

    private static void checkText(String source, int maxBytes) throws IOException {
        if (source == null || source.length() > maxBytes ||
                source.getBytes(StandardCharsets.UTF_8).length > maxBytes) throw invalid("file too large or missing");
        for (int i = 0; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (Character.isHighSurrogate(ch) && i + 1 < source.length() &&
                    Character.isLowSurrogate(source.charAt(i + 1))) i++;
            else if (Character.isSurrogate(ch) || ch == 0) throw invalid("invalid text encoding");
        }
    }

    private static final class Node {
        final Object value;
        final int start;
        final int end;
        final char sourceCharAfterOpening;

        Node(Object value, int start, int end, char sourceCharAfterOpening) {
            this.value = value;
            this.start = start;
            this.end = end;
            this.sourceCharAfterOpening = sourceCharAfterOpening;
        }
    }

    /** Recognizes data constructors and keeps character offsets for lossless edits to unrelated values. */
    private static final class Parser {
        private static final int MAX_DEPTH = 16;
        private static final int MAX_NODES = 128_000;
        private static final int MAX_NUMBER_LENGTH = 64;
        private static final Pattern NUMBER = Pattern.compile("-?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
        private static final Set<String> RESERVED = new HashSet<>(Arrays.asList("and", "break", "do", "else",
                "elseif", "end", "false", "for", "function", "if", "in", "local", "nil", "not", "or",
                "repeat", "return", "then", "true", "until", "while"));

        private final String text;
        private final boolean backup;
        private int offset;
        private int nodes;

        Parser(String text, boolean backup) throws IOException {
            checkText(text, backup ? MAX_BACKUP_BYTES : MAX_SAVED_VARIABLES_BYTES);
            this.text = text;
            this.backup = backup;
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') offset++;
        }

        Map<Object, Node> read() throws IOException {
            Map<Object, Node> roots = new LinkedHashMap<>();
            skip();
            while (offset < text.length()) {
                String name = identifier();
                if (RESERVED.contains(name)) throw syntax();
                require('=');
                put(roots, name, value(0));
                if (!backup) take(';');
                skip();
            }
            return roots;
        }

        private Node value(int depth) throws IOException {
            if (depth > MAX_DEPTH || ++nodes > MAX_NODES) throw invalid("table limit exceeded");
            skip();
            int start = offset;
            char ch = peek();
            if (ch == '{') return readTable(depth, start);

            Object value;
            if (ch == '\'' || ch == '"') value = quoted();
            else if (ch == '-' || ch == '.' || digit(ch)) value = number();
            else {
                switch (identifier()) {
                    case "true": value = true; break;
                    case "false": value = false; break;
                    case "nil": value = null; break;
                    default: throw syntax();
                }
            }
            return new Node(value, start, offset, '\0');
        }

        private Node readTable(int depth, int start) throws IOException {
            offset++;
            char opening = peek();
            Map<Object, Node> entries = new LinkedHashMap<>();
            int implicit = 0;
            while (!take('}')) {
                Object key = null;
                if (take('[')) {
                    Node literal = value(depth + 1);
                    key = literal.value;
                    if (!(key instanceof String || key instanceof Double || key instanceof Boolean)) throw syntax();
                    require(']');
                    require('=');
                } else if (identifierStart(peek())) {
                    int mark = offset;
                    String word = identifier();
                    if (take('=')) {
                        if (RESERVED.contains(word)) throw syntax();
                        key = word;
                    } else offset = mark;
                }
                if (key == null) key = (double) ++implicit;
                put(entries, key, value(depth + 1));
                if (!take(',') && !take(';')) {
                    require('}');
                    break;
                }
            }
            return new Node(entries, start, offset, opening);
        }

        private void put(Map<Object, Node> table, Object key, Node value) throws IOException {
            if (table.put(key, value) != null) throw invalid("duplicate key or variable");
        }

        private double number() throws IOException {
            Matcher match = NUMBER.matcher(text);
            match.region(offset, Math.min(text.length(), offset + MAX_NUMBER_LENGTH + 1));
            if (!match.lookingAt() || match.end() - offset > MAX_NUMBER_LENGTH) throw syntax();
            offset = match.end();
            if (identifierStart(peek()) || digit(peek()) || peek() == '.') throw syntax();
            try {
                BigDecimal decimal = new BigDecimal(match.group());
                if (Math.abs((long) decimal.scale()) > 400) throw syntax();
                double value = decimal.doubleValue();
                if (!Double.isFinite(value) || (value == 0 && decimal.signum() != 0)) throw syntax();
                return value == 0 ? 0 : value;
            } catch (NumberFormatException ignored) {
                throw syntax();
            }
        }

        private String quoted() throws IOException {
            char quote = text.charAt(offset++);
            StringBuilder value = new StringBuilder();
            while (offset < text.length()) {
                char ch = text.charAt(offset++);
                if (ch == quote) return value.toString();
                if (ch == '\r' || ch == '\n') throw syntax();
                if (ch == '\\') ch = escape();
                value.append(ch);
            }
            throw syntax();
        }

        private char escape() throws IOException {
            if (offset >= text.length()) throw syntax();
            char ch = text.charAt(offset++);
            switch (ch) {
                case '\\': case '"': case '\'': return ch;
                case 'a': return '\u0007';
                case 'b': return '\b';
                case 'f': return '\f';
                case 'n': return '\n';
                case 'r': return '\r';
                case 't': return '\t';
                case 'v': return '\u000B';
                case '\r': if (peek() == '\n') offset++; return '\n';
                case '\n': return '\n';
                default:
                    if (!digit(ch)) throw syntax();
                    int number = ch - '0';
                    for (int i = 0; i < 2 && digit(peek()); i++) number = number * 10 + text.charAt(offset++) - '0';
                    if (number > (backup ? 127 : 255)) throw syntax();
                    return (char) number;
            }
        }

        private String identifier() throws IOException {
            int start = offset;
            if (!identifierStart(peek())) throw syntax();
            do { offset++; } while (identifierStart(peek()) || digit(peek()));
            return text.substring(start, offset);
        }

        private static boolean identifierStart(char ch) {
            return ch >= 'a' && ch <= 'z' || ch >= 'A' && ch <= 'Z' || ch == '_';
        }

        private static boolean digit(char ch) { return ch >= '0' && ch <= '9'; }

        private char peek() { return offset < text.length() ? text.charAt(offset) : '\0'; }

        private boolean take(char ch) throws IOException {
            skip();
            if (peek() != ch) return false;
            offset++;
            return true;
        }

        private void require(char ch) throws IOException { if (!take(ch)) throw syntax(); }

        private void skip() throws IOException {
            while (offset < text.length()) {
                char ch = peek();
                if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\f' || ch == '\u000b') offset++;
                else if (!backup && text.startsWith("--", offset)) skipComment();
                else return;
            }
        }

        private void skipComment() throws IOException {
            offset += 2;
            if (peek() == '[') {
                int next = offset + 1;
                while (next < text.length() && text.charAt(next) == '=') next++;
                // SavedVariables uses line comments, common to every supported Lua version.
                if (next < text.length() && text.charAt(next) == '[') throw syntax();
            }
            while (offset < text.length() && peek() != '\r' && peek() != '\n') offset++;
        }

        private IOException syntax() { return invalid("expected a data literal at character " + (offset + 1)); }
    }
}
