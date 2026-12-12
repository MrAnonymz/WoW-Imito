package com.winlator.wowmobile;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Installs only this app's versioned touch addon; never rewrites account bindings. */
public final class TouchAddonInstaller {
    static final String OPTIONAL_RECEIPTS = "verified-optional-addons";
    // Original-client variants; never install Wrath Lua into 1.12 or 2.4.3.
    public static final String[] TBC_ADDONS = {
        "ConsolePort",
        "Bagnon", "Bagnon_Config", "OmniCC", "OmniCC_Options", "NotPlater-2.4.3", "MBB", "MoveAnything",
        "Titan", "TitanAmmo", "TitanBag", "TitanClock", "TitanCoords", "TitanGoldTracker",
        "TitanLootType", "TitanPerformance", "TitanRegen", "TitanRepair", "TitanXP"
    };
    public static final String[] VANILLA_ADDONS = { "ConsolePort", "Bagnon", "!OmniCC", "MBB", "MoveAnything",
        "Titan", "TitanAmmo", "TitanBag", "TitanClock", "TitanCoords", "TitanMoney",
        "TitanLootType", "TitanPerformance", "TitanRegen", "TitanRepair", "TitanVolume2", "TitanXP" };
    public static final String[] BUNDLED_ADDONS = {
        "ImitoTouchUI",
        "ConsolePort", "ConsolePortBar", "ConsolePortAdvanced", "ConsolePortHelp",
        "ConsolePortUI_Menu", "ConsolePortUI_Loot",
        "AtlasLoot",
        "AtlasLootFu",
        "AtlasLoot_BurningCrusade",
        "AtlasLoot_Crafting",
        "AtlasLoot_OriginalWoW",
        "AtlasLoot_WorldEvents",
        "AtlasLoot_WrathoftheLichKing",
        "Bagnon",
        "Bagnon_Config",
        "DBM-AQ20",
        "DBM-AQ40",
        "DBM-Azeroth",
        "DBM-BWL",
        "DBM-BlackTemple",
        "DBM-ChamberOfAspects",
        "DBM-Coliseum",
        "DBM-Core",
        "DBM-EyeOfEternity",
        "DBM-GUI",
        "DBM-Gruul",
        "DBM-Hyjal",
        "DBM-Icecrown",
        "DBM-Karazhan",
        "DBM-MC",
        "DBM-Magtheridon",
        "DBM-Naxx",
        "DBM-Onyxia",
        "DBM-Outland",
        "DBM-Party-BC",
        "DBM-Party-Classic",
        "DBM-Party-WotLK",
        "DBM-PvP",
        "DBM-Serpentshrine",
        "DBM-SpellTimers",
        "DBM-StatusBarTimers",
        "DBM-Sunwell",
        "DBM-TheEye",
        "DBM-Ulduar",
        "DBM-VPVEM",
        "DBM-VanillaNaxx",
        "DBM-VanillaOnyxia",
        "DBM-VoA",
        "DBM-WorldEvents",
        "DBM-ZG",
        "DBM-ZulAman",
        "GearScoreLite",
        "Immersion",
        "LoseControl",
        "MBB",
        "MoveAnything",
        "NotPlater-3.3.5",
        "OmniCC",
        "OmniCC_Config",
        "Titan",
        "TitanAmmo",
        "TitanBag",
        "TitanClock",
        "TitanCoords",
        "TitanGoldTracker",
        "TitanLootType",
        "TitanPerformance",
        "TitanRegen",
        "TitanRepair",
        "TitanVolume",
        "TitanXP",
        "SexyMap",
        "XPerl",
        "XPerl_ArcaneBar",
        "XPerl_CustomHighlight",
        "XPerl_Options",
        "XPerl_Party",
        "XPerl_PartyPet",
        "XPerl_Player",
        "XPerl_PlayerBuffs",
        "XPerl_PlayerPet",
        "XPerl_RaidAdmin",
        "XPerl_RaidFrames",
        "XPerl_RaidHelper",
        "XPerl_RaidMonitor",
        "XPerl_RaidPets",
        "XPerl_Target",
        "XPerl_TargetTarget",
        "XPerl_Tutorial"
    };

    public interface Assets {
        InputStream open(String relativePath) throws IOException;
    }

    private static final int MAX_FILE_BYTES = 16 * 1024 * 1024;
    private final String addonPath, addonName;
    private final File root;
    private final Assets assets;

    public TouchAddonInstaller(File clientRoot, Assets assets) throws IOException {
        this(clientRoot, assets, "WoWImito");
    }

    public TouchAddonInstaller(File clientRoot, Assets assets, String addonName) throws IOException {
        if (!"WoWImito".equals(addonName) && !"ImitoLegacy".equals(addonName) && !"ImitoFonts".equals(addonName) &&
                !java.util.Arrays.asList(BUNDLED_ADDONS).contains(addonName) &&
                !java.util.Arrays.asList(TBC_ADDONS).contains(addonName) &&
                !java.util.Arrays.asList(VANILLA_ADDONS).contains(addonName))
            throw new IOException("Unknown managed addon.");
        this.addonName = addonName;
        this.addonPath = "Interface/AddOns/" + addonName + "/";
        this.root = clientRoot.getCanonicalFile();
        this.assets = assets;
        if (!root.isDirectory()) throw new IOException("Client directory is missing.");
    }

    public static final class Result {
        public final String manifestHash;
        public final int updatedFiles, disabledLegacyAddons;
        private Result(String hash, int files, int legacy) {
            manifestHash = hash;
            updatedFiles = files;
            disabledLegacyAddons = legacy;
        }
    }

    private static final java.util.regex.Pattern INDEX_LINE =
            java.util.regex.Pattern.compile("[a-f0-9]{64}  [A-Za-z0-9_ !.'/-]+");
    private static final String HEX = "0123456789abcdef";

    private static final class Entry {
        final String path, hash;
        Entry(String path, String hash) { this.path = path; this.hash = hash; }
    }

    /** Disable only a descriptor supplied by this app. An imported custom TOC and
     * all Lua, artwork and character data stay where the player put them. */
    void disableBundledDefault(File receiptDirectory, File legacyCache) throws IOException {
        String name = addonName + ".toc";
        File target = safeFile(addonPath + name);
        if (!target.isFile() || target.length() > MAX_FILE_BYTES) return;
        byte[] buffer = new byte[16384];
        String actual = hashFile(target, buffer);
        migrateOptionalReceipt(receiptDirectory, legacyCache);
        File copy = safeFile(addonPath + name + ".imito-off");
        boolean sameBackup = copy.isFile() && copy.length() == target.length() &&
                actual.equals(hashFile(copy, buffer));
        if (!sameBackup && !matchesBundledDescriptor(receiptDirectory, name, actual, buffer)) return;
        // Keep the most recently disabled descriptor at the well-known path.
        if (!copy.exists()) Files.move(target.toPath(), copy.toPath(), StandardCopyOption.ATOMIC_MOVE);
        else if (sameBackup) Files.delete(target.toPath());
        else {
            if (!copy.isFile()) throw new IOException("Invalid location for the disabled addon descriptor.");
            Path backup = Files.createTempFile(target.getParentFile().toPath(), name + ".imito-off-", ".bak");
            try {
                Files.move(copy.toPath(), backup, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException error) {
                Files.deleteIfExists(backup);
                throw error;
            }
            Files.move(target.toPath(), copy.toPath(), StandardCopyOption.ATOMIC_MOVE);
        }
    }

    private boolean matchesBundledDescriptor(File cacheDirectory, String name, String actual, byte[] buffer) throws IOException {
        java.util.Properties receipt = new java.util.Properties();
        File cache = receiptFile(cacheDirectory);
        if (cache != null && cache.isFile()) {
            try (InputStream input = new FileInputStream(cache)) { receipt.load(input); }
            catch (IOException | IllegalArgumentException ignored) { receipt.clear(); }
        }
        if (receipt.getProperty(name, "").startsWith(actual + ":")) return true;
        try (InputStream input = assets.open(name)) {
            return actual.equals(hashStream(input, buffer, null));
        } catch (java.io.FileNotFoundException missingDescriptor) { return false; }
    }

    /** The game may already have enabled a player's own edition of a bundled addon. */
    void installOptional(File receiptDirectory, File legacyCache, String stamp) throws IOException {
        String name = addonName + ".toc";
        File target = safeFile(addonPath + name);
        migrateOptionalReceipt(receiptDirectory, legacyCache);
        // Restore the old descriptor first. If its receipt was lost before
        // migration, the existing addon remains usable with its original files.
        if (!target.exists()) {
            File disabled = safeFile(addonPath + name + ".imito-off");
            if (disabled.isFile() && disabled.length() <= MAX_FILE_BYTES) {
                Path restored = Files.createTempFile(target.getParentFile().toPath(), name + ".imito-restore-", ".tmp");
                try {
                    Files.copy(disabled.toPath(), restored, StandardCopyOption.REPLACE_EXISTING);
                    if (!target.exists()) Files.move(restored, target.toPath(), StandardCopyOption.ATOMIC_MOVE);
                } finally { Files.deleteIfExists(restored); }
            }
        }
        if (target.isFile()) {
            byte[] buffer = new byte[16384];
            if (target.length() > MAX_FILE_BYTES ||
                    !matchesBundledDescriptor(receiptDirectory, name, hashFile(target, buffer), buffer)) return;
        }
        install(receiptDirectory, stamp, false, true);
    }

    private void migrateOptionalReceipt(File directory, File legacyCache) throws IOException {
        File receipt = receiptFile(directory), previous = receiptFile(legacyCache);
        if (receipt == null || previous == null) return;
        synchronized (OptionalAddons.class) {
            if (receipt.exists() || !previous.isFile()) return;
            Files.createDirectories(directory.toPath());
            File temporary = File.createTempFile("optional-receipt-", ".tmp", directory);
            try {
                Files.copy(previous.toPath(), temporary.toPath(), StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporary.toPath(), receipt.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.NoSuchFileException evicted) {
                if (previous.exists()) throw evicted;
            } finally { Files.deleteIfExists(temporary.toPath()); }
        }
    }

    private File receiptFile(File directory) {
        return directory == null ? null : new File(directory,
                hash((root.getPath() + "/" + addonName).getBytes(StandardCharsets.UTF_8)) + ".properties");
    }

    public Result install() throws IOException {
        return install(null, "");
    }

    /** Cache lives in app-private storage; player settings remain in WTF. */
    public Result install(File cacheDirectory, String packageStamp) throws IOException {
        return install(cacheDirectory, packageStamp, false);
    }

    /** Only use when the caller regenerates Display.lua and Language.lua before launch. */
    public Result install(File cacheDirectory, String packageStamp, boolean generatesDisplay) throws IOException {
        return install(cacheDirectory, packageStamp, generatesDisplay, false);
    }

    private Result install(File cacheDirectory, String packageStamp, boolean generatesDisplay,
                           boolean preserveCustomFiles) throws IOException {
        byte[] manifest;
        try (InputStream input = assets.open("files.sha256")) {
            manifest = readBounded(input, 128 * 1024);
        }
        List<Entry> entries = parseManifest(manifest);
        String manifestHash = hash(manifest);
        java.util.Properties cache = new java.util.Properties();
        File cacheFile = receiptFile(cacheDirectory);
        if (cacheFile != null && cacheFile.isFile()) {
            try (InputStream input = new FileInputStream(cacheFile)) { cache.load(input); }
            catch (IOException | IllegalArgumentException damaged) { cache.clear(); }
        }
        java.util.Properties previousCache = new java.util.Properties();
        previousCache.putAll(cache);
        String packageKey = manifestHash + ":" + packageStamp;
        boolean verifiedPackage = cacheFile != null && packageKey.equals(cache.getProperty("@package"));
        byte[] buffer = new byte[16384];
        // Validate every packaged byte before replacing any installed file.
        // A damaged or incomplete APK must not leave a partially updated addon.
        for (Entry entry : entries) {
            if (verifiedPackage) break; // PackageManager's installed APK is immutable.
            try (InputStream input = assets.open(entry.path)) {
                if (!entry.hash.equals(hashStream(input, buffer, null)))
                    throw new IOException("Touch addon package failed verification.");
            }
            safeFile(addonPath + entry.path);
        }
        int updated = 0;
        for (Entry entry : entries) {
            File target = safeFile(addonPath + entry.path);
            if (generatesDisplay && ("WoWImito".equals(addonName) || "ImitoLegacy".equals(addonName))
                    && ("Display.lua".equals(entry.path) || "Language.lua".equals(entry.path)) && target.isFile()) continue;
            if (target.isFile()) {
                String stamp = fileStamp(target, entry.hash);
                if (cacheFile != null && target.lastModified() > 0 && stamp.equals(cache.getProperty(entry.path))) continue;
                String actual = hashFile(target, buffer);
                if (entry.hash.equals(actual)) {
                    cache.setProperty(entry.path, stamp);
                    continue;
                }
                if (preserveCustomFiles && !cache.getProperty(entry.path, "").startsWith(actual + ":")) continue;
            }
            File parent = target.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs())
                throw new IOException("Cannot create the touch addon directory.");
            safeFile(addonPath + entry.path);
            File temporary = File.createTempFile(".wrathrt-install-", ".tmp", parent);
            try {
                try (InputStream input = assets.open(entry.path);
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    if (!entry.hash.equals(hashStream(input, buffer, output)))
                        throw new IOException("Touch addon package changed during installation.");
                    output.getFD().sync();
                }
                safeFile(addonPath + entry.path);
                Files.move(temporary.toPath(), target.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                updated++;
                cache.setProperty(entry.path, fileStamp(target, entry.hash));
            } finally {
                // This is our own newly created temporary file, never a user file.
                Files.deleteIfExists(temporary.toPath());
            }
        }
        if ("WoWImito".equals(addonName)) AddonNamespaceMigration.migrate(root);
        int disabled = "WoWImito".equals(addonName) ? disableLegacyConsoleControls() : 0;
        if (cacheFile != null) {
            cache.setProperty("@package", packageKey);
            File temporary = null;
            try {
                if (!cache.equals(previousCache)) {
                    cacheDirectory.mkdirs();
                    temporary = File.createTempFile("addon-cache-", ".tmp", cacheDirectory);
                    try (FileOutputStream output = new FileOutputStream(temporary)) { cache.store(output, null); }
                    Files.move(temporary.toPath(), cacheFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException optionalCache) {
                // Successful installation is not invalidated by a full cache partition.
            } finally { if (temporary != null) Files.deleteIfExists(temporary.toPath()); }
        }
        return new Result(manifestHash, updated, disabled);
    }

    private static String fileStamp(File target, String hash) throws IOException {
        java.nio.file.attribute.BasicFileAttributes attributes = Files.readAttributes(target.toPath(),
                java.nio.file.attribute.BasicFileAttributes.class, java.nio.file.LinkOption.NOFOLLOW_LINKS);
        return hash + ":" + attributes.size() + ":" + attributes.lastModifiedTime() + ":" + attributes.fileKey();
    }

    private List<Entry> parseManifest(byte[] manifest) throws IOException {
        List<Entry> entries = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new java.io.ByteArrayInputStream(manifest), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty() || line.startsWith("#")) continue;
                if (!INDEX_LINE.matcher(line).matches())
                    throw new IOException("Invalid touch addon package index.");
                String path = line.substring(66);
                validateRelativePath(path);
                if ("files.sha256".equals(path) || entries.size() >= 2048 ||
                        !paths.add(path.toLowerCase(Locale.ROOT)))
                    throw new IOException("Duplicate or invalid touch addon package member.");
                entries.add(new Entry(path, line.substring(0, 64)));
            }
        }
        String[] requiredFiles = "WoWImito".equals(addonName)
                ? new String[]{"wowimito.toc", "core.lua", "actions.lua", "ui.lua", "diagnostics.lua", "art/flatframe.tga", "art/flattarget.tga", "art/flatjump.tga", "art/flatpill.tga"}
                : "ImitoFonts".equals(addonName)
                ? new String[]{"latin.ttf", "arabic.ttf", "chinese.ttf", "japanese.ttf"}
                : new String[]{addonName.toLowerCase(Locale.ROOT) + ".toc"};
        for (String required : requiredFiles) {
            if (!paths.contains(required)) throw new IOException("Touch addon package is incomplete.");
        }
        return entries;
    }

    private static void validateRelativePath(String path) throws IOException {
        if (path.isEmpty() || path.length() > 240 || path.startsWith("/") ||
                path.contains("\\") || path.contains(":"))
            throw new IOException("Unsafe touch addon package path.");
        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals(".."))
                throw new IOException("Unsafe touch addon package path.");
        }
    }

    private File safeFile(String relative) throws IOException {
        validateRelativePath(relative);
        File expected = safeClientPath(root, new File(root, relative));
        if (expected.exists() && !expected.isFile() && relative.endsWith(".toc"))
            throw new IOException("Invalid addon descriptor.");
        return expected;
    }

    /** Android shared storage may canonicalize AddOns to an existing addons.
     * A spelling change is not a redirect. Still reject symbolic links at every
     * component, including dangling links and links back inside the client. */
    static File safeClientPath(File canonicalRoot, File expected) throws IOException {
        java.nio.file.Path base=canonicalRoot.toPath();
        java.nio.file.Path absolute=expected.toPath().toAbsolutePath().normalize();
        File canonical=expected.getCanonicalFile();
        if(!absolute.startsWith(base) || !canonical.toPath().startsWith(base))
            throw new IOException("Client addon path escapes its folder.");
        java.nio.file.Path component=base;
        for(java.nio.file.Path part:base.relativize(absolute)) {
            component=component.resolve(part);
            if(Files.isSymbolicLink(component))throw new IOException("Client addon path is redirected.");
        }
        if(!canonical.getPath().equalsIgnoreCase(absolute.toString()))
            throw new IOException("Client addon path is redirected.");
        return canonical;
    }

    private int disableLegacyConsoleControls() throws IOException {
        File addonRoot = safeFile("Interface/AddOns");
        File[] folders = addonRoot.listFiles();
        if (folders == null) return 0;
        int disabled = 0;
        for (File folder : folders) {
            String name = folder.getName();
            if (!name.matches("ConsolePort[A-Za-z0-9_]*")) continue;
            if (java.util.Arrays.asList(BUNDLED_ADDONS).contains(name)) continue;
            File descriptor = safeFile("Interface/AddOns/" + name + "/" + name + ".toc");
            if (!descriptor.isFile()) continue;
            // Retain the original descriptor alongside the addon, but under a
            // non-.toc name that the game does not load. Never delete settings.
            String backupRelative = "Interface/AddOns/" + name + "/" + name +
                    ".toc.wrathrt-before-touch";
            File backup = safeFile(backupRelative);
            if (backup.exists()) {
                backup = safeFile(backupRelative + "." + System.currentTimeMillis());
                if (backup.exists()) throw new IOException("Legacy addon backup already exists.");
            }
            Files.move(descriptor.toPath(), backup.toPath(), StandardCopyOption.ATOMIC_MOVE);
            disabled++;
        }
        return disabled;
    }

    private static byte[] readBounded(InputStream input, int maximum) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (count == 0) continue;
            if (output.size() > maximum - count)
                throw new IOException("Touch addon asset exceeds its size limit.");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static String hashFile(File file, byte[] buffer) throws IOException {
        try (InputStream input = new FileInputStream(file)) {
            return hashStream(input, buffer, null);
        }
    }

    private static String hashStream(InputStream input, byte[] buffer, FileOutputStream copy) throws IOException {
        MessageDigest digest = sha256();
        int total = 0, count;
        while ((count = input.read(buffer)) != -1) {
            if (total > MAX_FILE_BYTES - count) throw new IOException("Touch addon asset exceeds its size limit.");
            total += count;
            digest.update(buffer, 0, count);
            if (copy != null) copy.write(buffer, 0, count);
        }
        return hex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String hex(byte[] digest) {
        char[] text = new char[digest.length * 2];
        for (int i = 0; i < digest.length; i++) {
            int value = digest[i] & 255;
            text[2*i] = HEX.charAt(value >>> 4);
            text[2*i+1] = HEX.charAt(value & 15);
        }
        return new String(text);
    }

    private static String hash(byte[] bytes) {
        return hex(sha256().digest(bytes));
    }
}
