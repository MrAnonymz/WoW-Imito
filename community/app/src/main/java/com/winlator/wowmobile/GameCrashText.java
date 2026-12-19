package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;

/** Whitelisted crash facts only: never copy a WoW memory dump or account header. */
public final class GameCrashText {
    private static final int LIMIT = 2 * 1024 * 1024;
    private static final Pattern ERROR = Pattern.compile("ERROR\\s*#(\\d+)(?:\\s*\\((0x[0-9a-fA-F]+)\\))?", Pattern.CASE_INSENSITIVE);
    private static final Pattern ERROR_HEADER = Pattern.compile("\\s*ERROR\\s*#(\\d{1,6})(?:\\s*\\(0x[0-9a-f]{1,8}\\))?(?:\\s+Fatal (?:Condition|Exception)!?)?\\s*", Pattern.CASE_INSENSITIVE);
    private static final Pattern STORM_PREFIX = Pattern.compile("\\[[0-9]{1,5}] err=[0-9]{1,10} text=");
    private static final String ASSET_TYPES = "mpq|dbc|m2|wmo|adt|blp|skin|wdt";
    private static final Pattern ASSET_TYPE = Pattern.compile("\\.(" + ASSET_TYPES + ")[\"']?\\.?$");
    static final Pattern CLIENT_DATA_FACT = Pattern.compile("Client data failure: (?:archive-decompress|"
            + "(?:archive-open|archive-read|asset-read)(?: \\((?:" + ASSET_TYPES + ")\\))?)");
    private static final Pattern EXCEPTION = Pattern.compile("Exception:\\s*(0x[0-9a-fA-F]+)\\s*\\(([A-Z_0-9 ]+)\\)(?:\\s*at\\s*([0-9a-fA-F:]+))?");
    private static final Pattern BUILD = Pattern.compile("(?:build|WoWBuild:)\\s*(\\d{4,7})", Pattern.CASE_INSENSITIVE);
    private static final Pattern MEMORY = Pattern.compile("The instruction at \"(0x[0-9a-fA-F]{8,16})\" referenced memory at \"(0x[0-9a-fA-F]{8,16})\"\\.");
    private static final Pattern ACCESS = Pattern.compile("The memory could not be \"(read|written|executed)\"\\.",Pattern.CASE_INSENSITIVE);
    private static final String REG="(?:EAX|EBX|ECX|EDX|ESI|EDI|EBP|ESP|EIP|EFL|EFlags|FLG|CS|DS|ES|SS|FS|GS)";
    // WoW's second register line ends with FLG, while segment lines use
    // four-digit values and spaces around '='. Rejecting that entire line
    // discarded EDI (the destination of the reported SSE store) and EIP.
    private static final Pattern REGISTERS=Pattern.compile("^\\s*(?:"+REG+"\\s*=\\s*(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{4})\\s*)+$");
    private static final Pattern REGISTER=Pattern.compile("("+REG+")\\s*=\\s*([0-9a-fA-F]{8}|[0-9a-fA-F]{4})");
    private static final Pattern ADDON_FUNCTION = Pattern.compile("^\\s*Current Addon function:\\s*(?:[^\\r\\n:]{1,160}:)?([A-Za-z_][A-Za-z_0-9]{0,80})\\s*$");
    private static final Pattern STACK = Pattern.compile("\\s*((?:0x)?[0-9a-f]{8,16})\\s+((?:0x)?[0-9a-f]{8,16})\\s+"
            + "(?:[0-9a-f]{1,8}:[0-9a-f]{1,16}\\s+)?(.+)", Pattern.CASE_INSENSITIVE);
    // A module is the whole final path component, optionally followed by a
    // symbol displacement or annotation. Never search the directory for names.
    private static final Pattern STACK_MODULE = Pattern.compile("(?:(?:[a-z]:)?[\\\\/](?:[^:\"<>|?*\\p{Cntrl}]*[\\\\/])?)?"
            + "([a-z0-9_+.-]{1,80}\\.(?:exe|dll|drv))(?:\\s*\\+(?:0x)?[0-9a-f]{1,16})?"
            + "(?:\\s*\\([^()\\\\/\\p{Cntrl}]*\\))?\\s*", Pattern.CASE_INSENSITIVE);
    private static final Pattern STACK_SECTION = Pattern.compile("Stack Trace \\((?:Manual|Using DBGHELP\\.DLL)\\)");
    private static final Pattern STACK_THREAD = Pattern.compile("--- Thread ID: [0-9]{1,10}( \\[Current Thread\\])? ---");
    private static final int FRAME_LIMIT = 32;
    // WoW writes this table AFTER its memory dumps. Read only complete table
    // records, never the intervening memory or PDB paths. Base/size permit
    // resolving a relocated DLL address to the correct module-relative offset.
    private static final Pattern MODULE = Pattern.compile("(?m)^DBG-MODULE<([0-9a-fA-F]{8,16}) ([0-9a-fA-F]{8,16}) \"([A-Za-z0-9_+.-]{1,80}\\.(?:exe|dll|drv))\" \"[^\"\\r\\n]{0,4096}\" [0-9]+ \\{([0-9a-fA-F-]{32,40})\\} ([0-9]{1,10}) ([0-9]{1,12})>\\r?$",Pattern.CASE_INSENSITIVE);
    private GameCrashText() {}

    public enum Component {
        GAME("Game"), LAUNCHER("Battle.net launcher"), AGENT("Battle.net update agent");
        public final String label;
        Component(String label) { this.label = label; }
    }

    /** Filtered, immutable report. Neither the path nor raw file bytes escape the reader. */
    public static final class Snapshot {
        public final String text, id;
        public final long modifiedAt;
        public final boolean hasCrash;
        public final Component component;
        private Snapshot(String text, long modifiedAt, boolean hasCrash) {
            this(text, modifiedAt, hasCrash, Component.GAME);
        }
        private Snapshot(String text, long modifiedAt, boolean hasCrash, Component component) {
            this.text = text;
            this.modifiedAt = modifiedAt;
            this.hasCrash = hasCrash;
            this.component = component;
            try {
                byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                        .digest((modifiedAt + "\n" + text).getBytes(StandardCharsets.UTF_8));
                StringBuilder hex = new StringBuilder(64);
                for (byte value : digest) hex.append(String.format(Locale.ROOT, "%02x", value & 255));
                id = hex.toString();
            } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        }
        Snapshot forComponent(Component component) {
            return new Snapshot("Crash component: " + component.label + "\n" + text,
                    modifiedAt, hasCrash, component);
        }
    }

    public static String summarize(String text) {
        Set<String> facts = new LinkedHashSet<>();
        Set<String> fatalFrames = new LinkedHashSet<>();
        Set<Long> instructionAddresses = new HashSet<>();
        int frames = 0;
        boolean archiveFailureContext = false;
        boolean inStackSection = false;
        boolean currentFatalThread = false;
        for (String line : text.split("\\r?\\n")) {
            if (facts.size() >= 96) break;
            String lower = line.toLowerCase(Locale.ROOT);
            // These native diagnostics can contain absolute file paths. Consume
            // them before testing generic markers, including dump boundaries.
            if (collectArchiveFailure(lower.trim(), archiveFailureContext, facts)) continue;
            if (lower.contains("memory dump") || lower.contains("stack dump")) break;
            Matcher header = ERROR_HEADER.matcher(line);
            if (header.matches()) {
                archiveFailureContext = header.group(1).equals("134");
                inStackSection = currentFatalThread = false;
            } else if (archiveFailureContext) {
                String heading = line.trim();
                if (STACK_SECTION.matcher(heading).matches()) {
                    inStackSection = true;
                    currentFatalThread = false;
                } else if (inStackSection) {
                    Matcher thread = STACK_THREAD.matcher(heading);
                    if (thread.matches()) currentFatalThread = thread.group(1) != null;
                }
            }
            Matcher m = ERROR.matcher(line);
            if (m.find()) facts.add("Error #" + m.group(1) + (m.group(2) == null ? "" : " (" + m.group(2) + ")"));
            m = EXCEPTION.matcher(line);
            if (m.find()) {
                facts.add("Exception: " + m.group(1) + " (" + m.group(2) + ")" + (m.group(3) == null ? "" : " at " + m.group(3)));
                rememberInstruction(instructionAddresses, m.group(3));
            }
            m = BUILD.matcher(line);
            if (m.find()) facts.add("Client build: " + m.group(1));
            m=MEMORY.matcher(line);
            if(m.find()) {
                facts.add("Memory reference: instruction="+m.group(1)+" address="+m.group(2));
                rememberInstruction(instructionAddresses, m.group(1));
            }
            m=ACCESS.matcher(line);
            if(m.find())facts.add("Memory access: "+m.group(1).toLowerCase(Locale.ROOT));
            if(REGISTERS.matcher(line).matches()) {
                m=REGISTER.matcher(line);while(m.find()) {
                    facts.add("Register: "+m.group(1)+"=0x"+m.group(2));
                    if ("EIP".equals(m.group(1))) rememberInstruction(instructionAddresses, m.group(2));
                }
            }
            m = ADDON_FUNCTION.matcher(line);
            // Only the method, never the frame/object name or its arguments.
            // Native UI crashes can share ERROR #132 but differ at Pause,
            // SetParent, etc.; omitting this field hides that distinction.
            if (m.matches()) facts.add("Current addon method: " + m.group(1));
            for (String flag : new String[]{"out of memory", "not enough memory", "stack overflow"})
                if (lower.contains(flag)) facts.add("Failure hint: " + flag);
            m = STACK.matcher(line);
            if ((frames < FRAME_LIMIT || currentFatalThread && fatalFrames.size() < FRAME_LIMIT) && m.matches()) {
                Matcher module = STACK_MODULE.matcher(m.group(3));
                if (!module.matches()) continue;
                String frame = "Frame: " + m.group(1) + " " + m.group(2) + " " + module.group(1);
                if (currentFatalThread && fatalFrames.size() < FRAME_LIMIT) fatalFrames.add(frame);
                if (frames < FRAME_LIMIT) {
                    facts.add(frame);
                    frames++;
                }
            }
        }
        // A fatal error can originate on a worker listed after several waiting
        // threads. Keep the report's marked current thread within the same cap.
        if (!fatalFrames.isEmpty()) {
            for (Iterator<String> iterator = facts.iterator(); iterator.hasNext();) {
                String fact = iterator.next();
                if (fact.startsWith("Frame: ")) {
                    if (fatalFrames.size() < FRAME_LIMIT) fatalFrames.add(fact);
                    iterator.remove();
                }
            }
            facts.addAll(fatalFrames);
        }
        Set<String> used=new HashSet<>();
        for(String fact:facts)if(fact.startsWith("Frame: "))used.add(fact.substring(fact.lastIndexOf(' ')+1).toLowerCase(Locale.ROOT));
        Matcher modules=MODULE.matcher(text);int moduleCount=0;
        while(modules.find()&&moduleCount<24) {
            String name=modules.group(3), lower=name.toLowerCase(Locale.ROOT);
            if(name.contains("..")||!(used.contains(lower)||containsInstruction(modules, instructionAddresses)||lower.matches("wow\\.exe|ascension\\.exe|extensions\\.dll|rebuffed\\.dll|epochconnection\\.dll|d3d9\\.dll|mmgr64\\.exe")))continue;
            facts.add("Module: "+name+" base=0x"+modules.group(1)+" size=0x"+modules.group(2)
                    +" stamp="+modules.group(6)+" debug="+modules.group(4)+"/"+modules.group(5));moduleCount++;
        }
        return facts.isEmpty() ? "No recognised crash signature in the available text.\n" : String.join("\n", facts) + "\n";
    }

    private static boolean collectArchiveFailure(String line, boolean archiveFailureContext, Set<String> facts) {
        String kind, argument;
        if (line.startsWith("failed to open archive ")) {
            kind = "archive-open";
            argument = line.substring("failed to open archive ".length());
            int explanation = argument.indexOf(": ");
            if (explanation >= 0) argument = argument.substring(0, explanation);
        } else if (line.startsWith("failed to read file ")) {
            kind = "asset-read";
            argument = line.substring("failed to read file ".length());
        } else if (line.startsWith("cmap::safeopen() failed ") || line.startsWith("cmap::loadwdt() failed ")) {
            kind = "asset-read";
            argument = line.substring(line.indexOf(" failed ") + " failed ".length());
        } else {
            Matcher storm = STORM_PREFIX.matcher(line);
            if (!storm.lookingAt()) return false;
            if (!archiveFailureContext || line.length() > 1024) return true;
            String operation = line.substring(storm.end());
            if (operation.equals("readsectors/decompressdata failed")) {
                facts.add("Client data failure: archive-decompress");
            } else if (operation.startsWith("sfilereadfile - ")) {
                int separator = operation.lastIndexOf(" - ");
                if (separator > "sfilereadfile".length())
                    facts.add("Client data failure: archive-read" + assetType(operation.substring(separator + 3)));
            }
            return true;
        }
        if (archiveFailureContext && !argument.isEmpty() && line.length() <= 1024)
            facts.add("Client data failure: " + kind + assetType(argument));
        return true;
    }

    private static String assetType(String argument) {
        Matcher type = ASSET_TYPE.matcher(argument.trim());
        return type.find() ? " (" + type.group(1) + ")" : "";
    }

    private static void rememberInstruction(Set<Long> addresses, String address) {
        if (address == null) return;
        // The segment selector is not part of the module's virtual address.
        String hex = address.substring(address.lastIndexOf(':') + 1).replaceFirst("^(?:0x|0X)", "");
        if (!hex.matches("[0-9a-fA-F]{8,16}")) return;
        try { addresses.add(Long.parseUnsignedLong(hex, 16)); }
        catch (NumberFormatException ignored) { /* Invalid address is not evidence. */ }
    }

    private static boolean containsInstruction(Matcher module, Set<Long> addresses) {
        // A failed stack unwind can leave no Frame lines at all. Retain the
        // faulting module's bounded facts, still excluding paths and raw memory.
        long base = Long.parseUnsignedLong(module.group(1), 16);
        long size = Long.parseUnsignedLong(module.group(2), 16);
        for (long address : addresses)
            if (Long.compareUnsigned(address, base) >= 0 &&
                    Long.compareUnsigned(address - base, size) < 0) return true;
        return false;
    }

    public static String latest(File client) throws IOException {
        return latestSnapshot(client).text;
    }

    public static Snapshot unavailable() {
        return new Snapshot("The client crash file could not be read. Other diagnostics are still available.\n",0,false);
    }

    public static Snapshot latestSnapshot(File client) throws IOException {
        return latestSnapshot(client, false);
    }

    /** Modern Blizzard clients may put crash.txt inside a dated Errors subfolder. */
    public static Snapshot latestModernSnapshot(File client) throws IOException {
        return latestSnapshot(client, true);
    }

    private static Snapshot latestSnapshot(File client, boolean modern) throws IOException {
        File errors = null;
        File[] children = client.listFiles();
        if (children != null) for (File child : children)
            if (child.getName().equalsIgnoreCase("Errors")) { errors = child; break; }
        if (errors == null || !errors.isDirectory()) return new Snapshot("The client has not written an Errors folder.\n", 0, false);
        if (Files.isSymbolicLink(errors.toPath()) || !errors.getCanonicalFile().toPath().startsWith(client.getCanonicalFile().toPath()))
            throw new IOException("Unsafe crash folder");
        File file;
        if (modern) file = latestModernFile(errors);
        else {
            File[] files = errors.listFiles(f -> f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".txt") && !Files.isSymbolicLink(f.toPath()));
            if (files == null || files.length == 0) return new Snapshot("No text crash report was found.\n", 0, false);
            Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
            file = files[0];
        }
        if (file == null) return new Snapshot("No text crash report was found.\n", 0, false);
        if (!file.getCanonicalFile().toPath().startsWith(errors.getCanonicalFile().toPath())) throw new IOException("Unsafe crash file");
        long modifiedAt = file.lastModified(), length = file.length();
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[8192]; int count;
            while (data.size() < LIMIT && (count = input.read(buffer, 0, Math.min(buffer.length, LIMIT - data.size()))) > 0) data.write(buffer, 0, count);
        }
        byte[] bytes = data.toByteArray();
        String text = bytes.length >= 2 && bytes[0] == (byte)0xff && bytes[1] == (byte)0xfe ?
                new String(bytes, StandardCharsets.UTF_16LE) : new String(bytes, StandardCharsets.UTF_8);
        if (modifiedAt != file.lastModified() || length != file.length())
            throw new IOException("The game is still writing its report. Try again shortly.");
        String facts = summarize(text);
        boolean hasCrash = Pattern.compile("(?m)^(?:Error #|Exception: |Failure hint: )").matcher(facts).find();
        return new Snapshot("Latest client report (UTC): " + java.time.Instant.ofEpochMilli(modifiedAt) + "\n" + facts
                + (length > LIMIT ? "Read limited to the first 2 MiB.\n" : ""), modifiedAt, hasCrash);
    }

    private static File latestModernFile(File errors) throws IOException {
        File newest = null;
        java.nio.file.Path boundary = errors.getCanonicalFile().toPath();
        int inspected = 0;
        try (java.nio.file.DirectoryStream<java.nio.file.Path> entries = Files.newDirectoryStream(errors.toPath())) {
            for (java.nio.file.Path entry : entries) {
                if (++inspected > 4096) throw new IOException("Too many crash reports");
                if (Files.isSymbolicLink(entry)) continue;
                File candidate = entry.toFile();
                if (Files.isDirectory(entry, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    // Exactly one level; never recursively traverse the game folder.
                    if (!candidate.getCanonicalFile().toPath().startsWith(boundary)) continue;
                    try (java.nio.file.DirectoryStream<java.nio.file.Path> nested = Files.newDirectoryStream(entry)) {
                        for (java.nio.file.Path child : nested) {
                            if (++inspected > 4096) throw new IOException("Too many crash reports");
                            if (child.getFileName().toString().equalsIgnoreCase("crash.txt"))
                                newest = newerCrash(newest, child.toFile(), boundary);
                        }
                    }
                } else if (candidate.getName().toLowerCase(Locale.ROOT).endsWith(".txt"))
                    newest = newerCrash(newest, candidate, boundary);
            }
        }
        return newest;
    }

    private static File newerCrash(File previous, File candidate, java.nio.file.Path boundary) throws IOException {
        if (!Files.isRegularFile(candidate.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || !candidate.getCanonicalFile().toPath().startsWith(boundary)) return previous;
        if (previous == null || candidate.lastModified() > previous.lastModified()) return candidate;
        return previous;
    }
}
