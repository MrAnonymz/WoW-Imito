package com.winlator.wowmobile.official;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Read-only recognition of Blizzard's release ARM64 client. Never routes a
 * modern installation through the legacy MPQ validator/provisioner.
 * Recognition is not a completed download, login or gameplay certification.
 */
public final class ForeverInstallation {
    public static final String FLAVOR = "_forever_";
    public static final String EXECUTABLE = "Wow-arm64.exe";
    public final File root, gameDirectory, executable;
    public final BlizzardPatchCatalog.Build build;

    private ForeverInstallation(File root, File gameDirectory, File executable, BlizzardPatchCatalog.Build build) {
        this.root = root;
        this.gameDirectory = gameDirectory;
        this.executable = executable;
        this.build = build;
    }

    /** Dispatch only; a positive result still requires bounded metadata validation. */
    public static boolean looksLike(File selected) {
        return selected!=null && (FLAVOR.equals(selected.getName()) ||
                new File(selected,".build.info").isFile() || new File(selected,FLAVOR).isDirectory());
    }

    /** A leftover launcher manifest in an MPQ installation is only a hint.
     * Returning null lets the picker run its complete classic-client validation. */
    public static ForeverInstallation forSelection(File folder, File classicExecutable) throws IOException {
        if (!looksLike(folder)) return null;
        ForeverInstallation modern;
        try {
            modern = inspectExisting(folder);
        } catch (IOException invalidModern) {
            if (FLAVOR.equals(folder.getName()) || !classicExecutable.isFile()) throw invalidModern;
            return null;
        }
        if (modern.executable == null && !FLAVOR.equals(folder.getName()) && classicExecutable.isFile()) {
            try {
                com.winlator.wowmobile.PublicClientValidator.validate(folder, classicExecutable);
                return null;
            } catch (IOException incompleteClassic) {
                // Battle.net can still finish a recognized partial Forever installation.
            }
        }
        return modern;
    }

    /** Resolve explicit picker choices only. Never search another app's sandbox or change files. */
    public static File manualFolder(File folder, File classicExecutable) throws IOException {
        if (folder == null || java.nio.file.Files.isSymbolicLink(folder.toPath())) return null;
        File candidate=folder;
        if (!looksLike(folder)) {
            if (classicExecutable.isFile()) return null;
            if ("Data".equalsIgnoreCase(folder.getName())) {
                candidate=folder.getParentFile();
                if (candidate == null || !looksLike(candidate)) return null;
            } else {
                candidate=new File(folder,"World of Warcraft");
                if (!looksLike(candidate)) return null;
            }
        }
        if (java.nio.file.Files.isSymbolicLink(candidate.toPath())) return null;
        File classic = folder.equals(candidate) ? classicExecutable :
                com.winlator.wowmobile.PublicClientValidator.executable(candidate);
        return forSelection(candidate,classic)==null ? null : candidate;
    }

    /** Recognize official data without claiming that an ARM64 download is complete. */
    public static ForeverInstallation inspectExisting(File selected) throws IOException {
        if(selected==null)throw new IOException("Choose the World of Warcraft folder containing .build.info and Data.");
        File root=selected.getCanonicalFile();
        if(FLAVOR.equals(root.getName()))root=root.getParentFile();
        if(root==null || !root.isDirectory())throw new IOException("The selected Forever folder is unavailable. Reconnect its storage and try again.");
        byte[] info=readSmall(contained(root,".build.info"));
        BlizzardPatchCatalog.Build build=null;
        for(String region:new String[]{"eu","us","kr","tw","cn"}) {
            try{build=BlizzardPatchCatalog.readInstalled(info,region);break;}catch(IOException ignored){}
        }
        if(build==null)throw new IOException("This folder does not contain recognized WoW Forever data. Choose the World of Warcraft folder containing .build.info and Data.");
        File data=contained(root,"Data"),game=contained(root,FLAVOR);
        if(!data.isDirectory())throw new IOException("Forever's Data folder is missing. Choose the complete installation folder.");
        // Reject redirected build metadata even for an incomplete installation.
        contained(root,"Data/config/"+build.buildKey.substring(0,2)+"/"+build.buildKey.substring(2,4)+"/"+build.buildKey);
        findExecutable(game); // A redirected executable is unsafe, not merely incomplete.
        File executable=null;
        try{executable=inspect(root,build.region).executable;}catch(IOException incomplete){}
        return new ForeverInstallation(root,game,executable,build);
    }

    public static ForeverInstallation inspect(File selected, String region) throws IOException {
        if (selected == null) throw new IOException("No Forever folder selected.");
        File root = selected.getCanonicalFile();
        if (FLAVOR.equals(root.getName())) root = root.getParentFile();
        if (root == null || !root.isDirectory()) throw new IOException("The Forever installation folder is unavailable.");
        File info = contained(root, ".build.info");
        BlizzardPatchCatalog.Build build = BlizzardPatchCatalog.readInstalled(readSmall(info), region);
        File game = contained(root, FLAVOR);
        File data = contained(root, "Data");
        if (!game.isDirectory() || !data.isDirectory())
            throw new IOException("Forever's game or CASC data folder is missing. Continue setup in Battle.net.");
        File config = contained(root, "Data/config/" + build.buildKey.substring(0, 2) + "/"
                + build.buildKey.substring(2, 4) + "/" + build.buildKey);
        if (!config.isFile() || config.length() == 0)
            throw new IOException("Forever's active build configuration is missing. Repair it in Battle.net.");
        File exe = findExecutable(game);
        if (exe == null) throw new IOException("The Windows ARM64 Forever client is not installed.");
        validateArm64Executable(exe);
        return new ForeverInstallation(root, game, exe, build);
    }

    /** New installations must not contain, or be inside, an existing client. */
    public static void requireIndependentRoot(File proposed, Iterable<File> existingClients) throws IOException {
        if (proposed == null) throw new IOException("No Forever installation location selected.");
        File root = proposed.getCanonicalFile();
        if (root.getParentFile() == null) throw new IOException("A storage root cannot be a game installation.");
        for (File existing : existingClients) {
            if (existing == null) continue;
            File other = existing.getCanonicalFile();
            if (contains(root, other) || contains(other, root))
                throw new IOException("Forever needs a separate folder outside your existing clients.");
        }
        if (new File(root, "Wow.exe").exists() || new File(root, "realmlist.wtf").exists())
            throw new IOException("This folder already contains another WoW client.");
    }

    private static boolean contains(File parent, File child) {
        return child.toPath().startsWith(parent.toPath());
    }

    private static File contained(File root, String name) throws IOException {
        File child = new File(root, name).getCanonicalFile();
        if (!contains(root, child) || child.equals(root)) throw new IOException("A game path points outside its installation.");
        return child;
    }

    static File findExecutable(File parent) throws IOException {
        parent = parent.getCanonicalFile();
        if (!parent.isDirectory()) return null;
        File[] children = parent.listFiles();
        if (children == null) throw new IOException("Cannot read the Forever game directory.");
        File result = null;
        for (File child : children) if (EXECUTABLE.equalsIgnoreCase(child.getName())) {
            if (result != null) throw new IOException("Multiple ARM64 executable names found.");
            result = contained(parent, child.getName());
        }
        return result;
    }

    private static byte[] readSmall(File file) throws IOException {
        if (!file.isFile() || file.length() > BlizzardPatchCatalog.MAX_METADATA_BYTES)
            throw new IOException("Missing or oversized .build.info.");
        try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (out.size() > BlizzardPatchCatalog.MAX_METADATA_BYTES - count)
                    throw new IOException("Build metadata grew beyond its permitted size.");
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        }
    }

    /** Read only the PE headers: current game executables can exceed the old 64 MiB limit. */
    public static void validateArm64Executable(File file) throws IOException {
        if (!file.isFile() || file.length() < 512) throw new IOException("The Forever executable is missing or incomplete.");
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            if (u16(in) != 0x5a4d) throw invalidExe();
            in.seek(60);
            long pe = u32(in);
            if (pe < 64 || pe > 1024 * 1024 || pe > in.length() - 24) throw invalidExe();
            in.seek(pe);
            if (u32(in) != 0x4550 || u16(in) != 0xaa64) throw invalidExe();
            int sections = u16(in);
            in.seek(pe + 20);
            int optionalSize = u16(in), flags = u16(in);
            if ((flags & 0x2000) != 0 || (flags & 0x2) == 0 || sections < 1 || sections > 96
                    || optionalSize < 112 || pe + 24L + optionalSize + sections * 40L > in.length()) throw invalidExe();
            if (u16(in) != 0x20b) throw invalidExe();
            long sectionTable = pe + 24L + optionalSize;
            for (int i = 0; i < sections; i++) {
                in.seek(sectionTable + 40L * i + 16);
                long size = u32(in), offset = u32(in);
                if (size != 0 && (offset < sectionTable + sections * 40L || offset > in.length()
                        || size > in.length() - offset)) throw invalidExe();
            }
        }
    }

    static File installedLauncher(File prefix) {
        for (String directory : new String[]{"Program Files (x86)", "Program Files"}) {
            File candidate = new File(prefix, "drive_c/" + directory + "/Battle.net/Battle.net.exe");
            if (completeExecutable(candidate) && !incompleteKnownBootstrap(candidate,
                    "7e7c2501ebe31cfa872e4b97f511ae03fc783b79494c5c840cab8896b07f4a4d")) return candidate;
        }
        return null;
    }

    /** A finished bootstrap EXE alone is not a finished installation. Only the
     * exact bootstrap supplied with this release is classified this way. Keep
     * unknown/newer layouts and any existing launcher payload untouched. */
    static boolean incompleteKnownBootstrap(File executable, String bootstrapSha256) {
        File directory = executable.getParentFile();
        File[] entries = directory == null ? null : directory.listFiles();
        if (entries == null || entries.length > 256) return false;
        if (new File(directory, "battle.net.dll").length() > 0) return false;
        for (File entry : entries) {
            if (!entry.isDirectory() || !entry.getName().matches("(?i)Battle\\.net\\.[0-9]+")) continue;
            // Versions can coexist while Battle.net updates itself. A working
            // older payload must not be replaced because a newer one is partial.
            if (new File(entry, "battle.net.dll").length() > 0 ||
                    new File(entry, "Battle.net.exe").length() > 0) return false;
        }
        if (executable.length() <= 0 || executable.length() > 4 * 1024 * 1024) return false;
        try (FileInputStream input = new FileInputStream(executable)) {
            java.security.MessageDigest hash = java.security.MessageDigest.getInstance("SHA-256");
            byte[] bytes = new byte[8192]; int count, total = 0;
            while ((count = input.read(bytes)) != -1) {
                total += count;
                if (total > 4 * 1024 * 1024) return false;
                hash.update(bytes, 0, count);
            }
            StringBuilder actual = new StringBuilder();
            for (byte value : hash.digest()) actual.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return bootstrapSha256.equals(actual.toString());
        } catch (IOException | java.security.NoSuchAlgorithmException unavailable) {
            return false; // An unreadable installation is not permission to replace it.
        }
    }

    static boolean completeSetup(File file) {
        return file.length() >= 1024 * 1024 && completeExecutable(file);
    }

    /** Read the declared file extents before starting setup or an installed launcher. */
    static boolean completeExecutable(File file) {
        if (!file.isFile()) return false;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            if (u16(in) != 0x5a4d) return false;
            in.seek(60);
            long pe = u32(in);
            if (pe < 64 || pe > length - 24) return false;
            in.seek(pe);
            if (u32(in) != 0x4550) return false;
            int machine = u16(in), count = u16(in);
            if (count == 0 || count > 96 || (machine != 0x14c && machine != 0x8664 && machine != 0xaa64)) return false;
            in.seek(pe + 20);
            int optionalSize = u16(in), flags = u16(in);
            if ((flags & 0x2000) != 0 || (flags & 0x2) == 0) return false;
            long optional = pe + 24, sections = optional + optionalSize;
            if (sections + count * 40L > length) return false;
            in.seek(optional);
            int magic = u16(in);
            if (magic != (machine == 0x14c ? 0x10b : 0x20b)) return false;
            int dataDirectories = magic == 0x10b ? 96 : 112;
            if (optionalSize < dataDirectories) return false;
            in.seek(optional + dataDirectories - 4);
            if (u32(in) > 4) {
                if (optionalSize < dataDirectories + 40) return false;
                // Unlike other directories, Authenticode uses a file offset and often ends at EOF.
                in.seek(optional + dataDirectories + 32);
                long offset = u32(in), size = u32(in);
                if (size > 0 && (offset == 0 || offset + size > length)) return false;
            }
            for (int index = 0; index < count; index++) {
                in.seek(sections + index * 40L + 16);
                long size = u32(in), offset = u32(in);
                if (size > 0 && (offset == 0 || offset + size > length)) return false;
            }
            return true;
        } catch (IOException unreadable) { return false; }
    }

    private static int u16(RandomAccessFile in) throws IOException {
        return in.readUnsignedByte() | (in.readUnsignedByte() << 8);
    }

    private static long u32(RandomAccessFile in) throws IOException {
        return Integer.toUnsignedLong(u16(in) | (u16(in) << 16));
    }

    private static IOException invalidExe() {
        return new IOException("Forever requires a complete Windows ARM64 executable for this runtime.");
    }
}
