package com.winlator.wowmobile;

import java.io.*;
import java.nio.file.Files;
import java.util.*;

/** Validate the supplied client, never supply or change its server address. */
public final class PublicClientValidator {
    private PublicClientValidator() {}
    public static final String ASCENSION = "Ascension.exe";
    public static final String TBC_EXECUTABLE = "WowClient.exe";
    /** Prefer the modified entry point even when a stock Wow.exe is also present. */
    public static File executable(File root) {
        File modified = child(root, ASCENSION);
        if(modified.isFile())return modified;
        File standard=child(root,"Wow.exe");
        return standard.isFile()?standard:child(root,TBC_EXECUTABLE);
    }
    public static boolean isAscension(File root) {
        return executable(root).getName().equalsIgnoreCase(ASCENSION);
    }
    public static boolean isRebuffed(File root) {
        return !isAscension(root) && child(root, "rebuffed.dll").isFile();
    }
    public static File child(File parent, String name) {
        File exact = new File(parent, name);
        if (exact.exists()) return exact;
        File[] entries = parent.listFiles();
        if (entries != null) for (File entry : entries)
            if (entry.getName().equalsIgnoreCase(name)) return entry;
        return exact;
    }
    public static void validate(File root) throws IOException {
        validate(root, root == null ? null : executable(root));
    }
    public static void validate(File root, File exe) throws IOException {
        validate(root, exe, null);
    }

    interface LibraryRepairSource {
        boolean matches(File folder) throws IOException;
    }

    static WowClientVersion.Family validate(File root, File exe, LibraryRepairSource repair) throws IOException {
        if (root == null || !root.isDirectory()) throw new IOException("Select the folder containing Wow.exe or Ascension.exe and Data.");
        WowClientVersion.Family family;
        try (RandomAccessFile input = openComponent(exe)) {
            WowClientVersion.Reader image = componentHeader(exe, input, 0x14c, false);
            if (!child(root,"Data").isDirectory())
                throw new IOException("The client's Data folder is missing. Copy the complete game files or reconnect their storage.");
            try {
                validateImportedClientLibraries(root, image);
            } catch (RequiredClientLibraryException invalid) {
                if (repair == null || !exe.getName().equalsIgnoreCase("Wow.exe") || !repair.matches(root)) throw invalid;
            }
            family = clientFamily(image, input);
        }
        if (family == WowClientVersion.Family.TBC) { validateTbc(root); return family; }
        if (family == WowClientVersion.Family.VANILLA) { validateVanilla(root); return family; }
        if (family != WowClientVersion.Family.WOTLK)
            throw new IOException("Use an original WoW client: 1.12.1 / 1.12.2, 2.4.3 or 3.3.5a.");
        if (isAscension(root)) {
            File extension = child(root,"Extensions.dll");
            try (RandomAccessFile input = openComponent(extension)) {
                componentHeader(extension, input, 0x14c, true);
                // New CoA builds use a 64-bit memory helper; older clients may not.
                if (contains(input, "MMgr64.exe") || contains(input,
                    "M\0M\0g\0r\0" + "6\0" + "4\0.\0e\0x\0e\0")) {
                    File helper = child(root,"MMgr64.exe");
                    try (RandomAccessFile helperInput = openComponent(helper)) {
                        componentHeader(helper, helperInput, 0x8664, false);
                    }
                }
            }
        }
        boolean rebuffed = isRebuffed(root);
        if (rebuffed) {
            File extension = child(root,"rebuffed.dll");
            try (RandomAccessFile input = openComponent(extension)) {
                componentHeader(extension, input, 0x14c, true);
                if (!contains(input,"FrostmourneClient") || !contains(input,"gxVulkan"))
                    throw new IOException("Unrecognised rebuffed.dll. Use the complete Frostmourne Rebuffed client.");
            }
        }
        File data = child(root,"Data");
        if (rebuffed) {
            // Rebuffed merges the original seven archives into one MPQ v2.
            // Its locale archive also contains the expansion language data.
            mergedArchive(child(data,"common.MPQ"));
            mergedArchive(child(data,"rebuffed.mpq"));
            validateRebuffedArchives(root, data);
        } else for (String name : new String[]{"common.MPQ","common-2.MPQ","expansion.MPQ","lichking.MPQ","patch.MPQ","patch-2.MPQ","patch-3.MPQ"})
            archive(child(data,name), true);
        File locale = locale(root);
        if (locale==null) throw new IOException("The Data folder is missing its language files.");
        String language=locale.getName();
        if (rebuffed) mergedArchive(child(locale,"locale-"+language+".MPQ"));
        else validateWrathLocale(locale);
        if (!root.canRead() || !root.canWrite()) throw new IOException("The game folder must be readable and writable. Check storage access.");
        return family;
    }
    private static void validateWrathLocale(File locale) throws IOException {
        String language = locale.getName();
        for (String name : new String[]{"locale-","expansion-locale-","lichking-locale-"})
            archive(child(locale,name+language+".MPQ"), true);
        // Custom distributions can merge language patches. Validate the independent ones when present.
        for (String suffix : new String[]{"", "-2", "-3"}) {
            File patch = child(locale, "patch-" + language + suffix + ".MPQ");
            if (patch.exists()) archive(patch, true);
        }
    }
    private static void validateTbc(File root) throws IOException {
        File data=child(root,"Data");
        for(String name:new String[]{"common.MPQ","expansion.MPQ","patch.MPQ","patch-2.MPQ"})archive(child(data,name));
        File language=locale(root);
        if(language==null)throw new IOException("The TBC client is missing its language archives.");
        for(String prefix:new String[]{"locale-","expansion-locale-"})archive(child(language,prefix+language.getName()+".MPQ"));
        if(!root.canRead()||!root.canWrite())throw new IOException("The game folder must be readable and writable.");
    }
    private static void validateVanilla(File root) throws IOException {
        File data=child(root,"Data");
        for(String name:new String[]{"dbc.MPQ","interface.MPQ","misc.MPQ","model.MPQ","sound.MPQ",
                "speech.MPQ","terrain.MPQ","texture.MPQ","wmo.MPQ","patch.MPQ","patch-2.MPQ"})
            archive(child(data,name));
        if(!root.canRead()||!root.canWrite())throw new IOException("The game folder must be readable and writable.");
    }
    private static void validateRebuffedArchives(File root, File data) throws IOException {
        File version=child(root,".version");
        if (!version.exists()) {
            // Without the client's manifest, validate the complete known layout.
            for (String kind : new String[]{"ch","cr","it","wo"})
                mergedArchive(child(data,"rebuffed-hd-"+kind+".mpq"));
            return;
        }
        if (Files.isSymbolicLink(version.toPath()) || !version.isFile() || version.length()>16384)
            throw new IOException("Invalid Rebuffed content manifest.");
        String[] fields=new String(Files.readAllBytes(version.toPath()),java.nio.charset.StandardCharsets.UTF_8).trim().split("\\|",-1);
        if (fields.length!=4 || !fields[3].equalsIgnoreCase("rebuffed.dll") || fields[2].isEmpty())
            throw new IOException("Invalid Rebuffed content manifest. Update the complete client on PC first.");
        for (String name : fields[2].split(",",-1)) {
            if (!name.matches("(?i)rebuffed(?:-[a-z0-9-]+)?\\.mpq"))
                throw new IOException("Invalid archive name in Rebuffed content manifest.");
            mergedArchive(child(data,name));
        }
    }
    private static void mergedArchive(File file) throws IOException {
        archive(file);
        // Rebuffed's MPQ v2 files exceed 4 GiB. The 32-bit archive size wraps;
        // use the extended table offsets instead, and reject truncated copies.
        try (RandomAccessFile input=new RandomAccessFile(file,"r")) {
            byte[] h=new byte[44];input.readFully(h);
            if (number(h,0)!=0x1a51504d || number(h,4)!=44 || word(h,12)!=1)
                throw new IOException("Unsupported Rebuffed archive header: "+file.getName());
            long hashes=Integer.toUnsignedLong(number(h,24)), blocks=Integer.toUnsignedLong(number(h,28));
            long hashOffset=Integer.toUnsignedLong(number(h,16)) | ((long)word(h,40)<<32);
            long blockOffset=Integer.toUnsignedLong(number(h,20)) | ((long)word(h,42)<<32);
            long extended=Integer.toUnsignedLong(number(h,32)) | (Integer.toUnsignedLong(number(h,36))<<32);
            long size=input.length();
            if (hashes==0 || blocks==0 || hashOffset<44 || blockOffset<44 ||
                    hashOffset>size-hashes*16 || blockOffset>size-blocks*16 ||
                    (extended!=0 && (extended<44 || extended>size-blocks*2)))
                throw new IOException("Incomplete Rebuffed archive: "+file.getName()+". Finish copying the entire client.");
        }
    }

    private static void validateImportedClientLibraries(File root, WowClientVersion.Reader executable) throws IOException {
        for (String name : new ClientImports(executable).read()) {
            File library = child(root, name);
            try (RandomAccessFile input = openComponent(library)) {
                WowClientVersion.Reader dll = componentHeader(library, input, 0x14c, true);
                int pe = dll.i32(60);
                int sections = dll.u16(pe + 6);
                int table = pe + 24 + dll.u16(pe + 20);
                if (sections == 0 || sections > 96 || table + 40 * sections > dll.length)
                    throw new IOException("Incomplete section table");
                for (int i = 0; i < sections; i++) {
                    int field = table + i * 40 + 16;
                    long size = Integer.toUnsignedLong(dll.i32(field));
                    long start = Integer.toUnsignedLong(dll.i32(field + 4));
                    if (size != 0 && (start < table + 40 * sections || start + size > dll.length))
                        throw new IOException("Incomplete section data");
                }
            }
            catch (IOException invalid) {
                throw new RequiredClientLibraryException(name, invalid);
            }
        }
    }

    /** Only our bounded, fixed-name preflight message may cross the launch UI boundary. */
    static String launchErrorDetail(Throwable error) {
        return error instanceof RequiredClientLibraryException ? error.getMessage() : null;
    }

    private static final class RequiredClientLibraryException extends IOException {
        RequiredClientLibraryException(String name, IOException cause) {
            super("Missing or invalid required client library: " + name +
                    ". Restore it from the same complete game client before playing.", cause);
        }
    }

    /** Only libraries shipped by these clients, never Wine/system graphics DLLs.
     * Read the selected executable's import descriptors, not strings elsewhere
     * in the image: modified clients need not import the original video codec. */
    static Set<String> requiredClientLibraries(byte[] executable) throws IOException {
        return new ClientImports(new WowClientVersion.Reader(executable, null, executable.length)).read();
    }

    private static final class ClientImports {
        private final WowClientVersion.Reader bytes;
        private long[] addresses, rawSizes, rawOffsets;
        private long headers;
        ClientImports(WowClientVersion.Reader bytes) { this.bytes=bytes; }
        private IOException invalid() { return new IOException("The game executable has an invalid import table. Restore the complete client."); }
        private void range(long at, long count) throws IOException {
            if (at<0 || count<0 || at>bytes.length-count) throw invalid();
        }
        private int u16(int at) throws IOException { range(at,2);return bytes.u16(at); }
        private long u32(int at) throws IOException { range(at,4);return bytes.u32(at); }
        private int mapped(long rva, int count) throws IOException {
            if (rva<headers && count<=headers-rva) { range(rva,count);return (int)rva; }
            int found=-1;
            for(int i=0;i<addresses.length;i++) {
                long relative=rva-addresses[i], size=rawSizes[i], raw=rawOffsets[i];
                if(relative<0 || relative>size || count>size-relative)continue;
                range(raw+relative,count);
                if(found!=-1)throw invalid();
                found=(int)(raw+relative);
            }
            if(found<0)throw invalid();
            return found;
        }
        Set<String> read() throws IOException {
            Set<String> required=new LinkedHashSet<>();
            int pe=(int)u32(60);range(pe,24);
            int optional=pe+24, optionalSize=u16(pe+20);
            // A PE without this directory has no declared static imports.
            if(optionalSize<96)return required;
            range(optional,optionalSize);
            if(u32(optional+92)<2)return required;
            if(optionalSize<112)throw invalid();
            long table=u32(optional+104), size=u32(optional+108);
            if(table==0)return required;
            if(size<20)throw invalid();
            int sections=u16(pe+6), sectionTable=optional+optionalSize;
            if(sections<1 || sections>96)throw invalid();
            range(sectionTable,40L*sections);headers=u32(optional+60);
            // Keep the small section table resident while reading import names elsewhere in the file.
            addresses=new long[sections];rawSizes=new long[sections];rawOffsets=new long[sections];
            for (int i=0; i<sections; i++) {
                int section=sectionTable+40*i;
                addresses[i]=u32(section+12);rawSizes[i]=u32(section+16);rawOffsets[i]=u32(section+20);
            }
            for(int i=0;i<512 && 20L*(i+1)<=size;i++) {
                int descriptor=mapped(table+20L*i,20);
                boolean empty=true;
                for(int j=0;j<20;j++)if(bytes.byteAt(descriptor+j)!=0){empty=false;break;}
                if(empty)return required;
                long name=u32(descriptor+12);
                if(name==0)throw invalid();
                StringBuilder value=new StringBuilder();boolean ended=false;
                for(int j=0;j<260;j++) {
                    int c=bytes.byteAt(mapped(name+j,1));
                    if(c==0){ended=true;break;}
                    if(c<32 || c>126)throw invalid();
                    value.append((char)c);
                }
                if(!ended)throw invalid();
                for(String client:new String[]{"DivxDecoder.dll","ijl15.dll","fmod.dll"})
                    if(client.equalsIgnoreCase(value.toString()))required.add(client);
            }
            throw invalid();
        }
    }

    private static RandomAccessFile openComponent(File file) throws IOException {
        if (!file.isFile() || file.length() < 1024 || file.length() > 64L * 1024 * 1024)
            throw new IOException("Missing or incomplete client component: " + file.getName());
        return new RandomAccessFile(file, "r");
    }

    private static WowClientVersion.Reader componentHeader(File file, RandomAccessFile input, int machine, boolean dll) throws IOException {
        WowClientVersion.Reader image = new WowClientVersion.Reader(new byte[4096], input, input.length());
        int pe = image.i32(60);
        if (image.u16(0) != 0x5a4d || pe < 64 || pe > image.length - 26 || image.i32(pe) != 0x4550 ||
                image.u16(pe+4) != machine || image.u16(pe+24) != (machine == 0x14c ? 0x10b : 0x20b) ||
                ((image.u16(pe+22) & 0x2000) != 0) != dll)
            throw new IOException("Invalid " + (machine == 0x14c ? "32" : "64") + "-bit client component: " + file.getName());
        return image;
    }

    static WowClientVersion.Family clientFamily(File executable) throws IOException {
        try (RandomAccessFile input = openComponent(executable)) {
            return clientFamily(componentHeader(executable, input, 0x14c, false), input);
        }
    }

    private static WowClientVersion.Family clientFamily(WowClientVersion.Reader image, RandomAccessFile input) throws IOException {
        WowClientVersion.Family family = WowClientVersion.Family.UNKNOWN;
        IOException versionError = null;
        try {
            family = image.read().family;
            if (family != WowClientVersion.Family.UNKNOWN) return family;
        } catch (IOException invalidVersion) {
            versionError = invalidVersion;
        }
        // Some modified Wrath clients only provide a legacy fixed-file signature.
        // Keep the last 15 bytes so a signature crossing a block still matches.
        input.seek(0);
        byte[] block = new byte[65536 + 15];
        int overlap = 0, count;
        while ((count = input.read(block, overlap, 65536)) != -1) {
            int end = overlap + count;
            for (int i = 0; i <= end - 16; i++)
                if (block[i] == (byte)0xbd && number(block,i) == 0xfeef04bd &&
                        number(block,i+8) == 0x00030003 && number(block,i+12) == 0x00053034)
                    return WowClientVersion.Family.WOTLK;
            overlap = Math.min(15, end);
            System.arraycopy(block, end - overlap, block, 0, overlap);
        }
        if (versionError != null) throw versionError;
        return family;
    }

    private static boolean contains(RandomAccessFile input, String text) throws IOException {
        byte[] needle = text.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] block = new byte[65536 + needle.length - 1];
        input.seek(0);
        int overlap = 0, count;
        while ((count = input.read(block, overlap, 65536)) != -1) {
            int end = overlap + count;
            outer: for (int i=0; i<=end-needle.length; i++) {
                for (int j=0;j<needle.length;j++) if (block[i+j]!=needle[j]) continue outer;
                return true;
            }
            overlap = Math.min(needle.length - 1, end);
            System.arraycopy(block, end - overlap, block, 0, overlap);
        }
        return false;
    }
    private static int word(byte[] b,int p) { return (b[p]&255)|((b[p+1]&255)<<8); }
    private static int number(byte[] b,int p) {
        return (b[p]&255)|((b[p+1]&255)<<8)|((b[p+2]&255)<<16)|((b[p+3]&255)<<24);
    }
    private static void archive(File file) throws IOException {
        archive(file, false);
    }
    private static void archive(File file, boolean checkTables) throws IOException {
        if (!file.isFile() || file.length()<32) throw new IOException("Missing or incomplete game data: "+file.getName());
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            long length = input.length();
            byte[] h = new byte[(int)Math.min(length, 4096)];
            input.readFully(h);
            for (int p = 0; p + 4 <= h.length; p += 512) {
                int signature = number(h,p);
                if (signature != 0x1b51504d && signature != 0x1a51504d) continue;
                if (!checkTables) return;
                long available = length - p;
                if (signature == 0x1b51504d) {
                    // The user-data prefix points to the actual MPQ header.
                    if (p + 16 > h.length) throw incompleteArchive(file);
                    long skip = Integer.toUnsignedLong(number(h,p+8));
                    if (skip < 16 || skip > available - 32) throw incompleteArchive(file);
                    input.seek(p + skip);
                    available -= skip;
                    h = new byte[(int)Math.min(available, 44)];
                    input.readFully(h);
                    p = 0;
                    if (number(h,0) != 0x1a51504d) throw incompleteArchive(file);
                }
                if (p + 32 > h.length) throw incompleteArchive(file);
                int format = word(h,p+12), headerSize = number(h,p+4);
                if (Integer.toUnsignedLong(headerSize) > available) throw incompleteArchive(file);
                if ((format == 0 && headerSize == 32) || (format == 1 && headerSize == 44)) {
                    if (p + headerSize > h.length) throw incompleteArchive(file);
                    for (int i = 0; i < 2; i++) {
                        long offset = Integer.toUnsignedLong(number(h,p+16+4*i));
                        if (format == 1) offset |= (long)word(h,p+40+2*i) << 32;
                        long count = Integer.toUnsignedLong(number(h,p+24+4*i));
                        if (count > 0 && offset + count * 16 > available) throw incompleteArchive(file);
                    }
                }
                return;
            }
        }
        throw new IOException("Invalid game archive: "+file.getName());
    }
    private static IOException incompleteArchive(File file) {
        return new IOException("Missing or incomplete game data: " + file.getName());
    }
    private static final java.util.regex.Pattern CONFIG_LOCALE = java.util.regex.Pattern.compile(
            "(?im)^\\h*SET\\h+locale\\h+(?:\"([a-z]{4})\"|([a-z]{4}))(?:\\h|$)");

    public static File locale(File root) {
        File data = child(root, "Data");
        File[] languages = data.listFiles(f -> f.isDirectory() && f.getName().matches("[a-z]{2}[A-Z]{2}") &&
                child(f, "locale-" + f.getName() + ".MPQ").isFile());
        if (languages == null || languages.length == 0) return null;
        if (languages.length == 1) return languages[0];

        // Keep the player's installed language across launches and directory-order changes.
        File config = child(child(root,"WTF"),"Config.wtf");
        String selected = "";
        if (config.isFile() && config.length() <= 65536) {
            try {
                String text = new String(Files.readAllBytes(config.toPath()), java.nio.charset.StandardCharsets.UTF_8);
                java.util.regex.Matcher m = CONFIG_LOCALE.matcher(text.replace("\uFEFF",""));
                while (m.find()) selected = m.group(1) == null ? m.group(2) : m.group(1);
            } catch (IOException ignored) { /* Use an installed language if the settings cannot be read. */ }
        }
        Arrays.sort(languages, (a,c) -> a.getName().compareTo(c.getName()));
        boolean wrath = child(data,"lichking.MPQ").isFile() && !isRebuffed(root);
        File preferred = null;
        for (File language : languages) {
            if (language.getName().equalsIgnoreCase(selected)) {
                preferred = language;
                if (!wrath || usableWrathLocale(language)) return language;
                break;
            }
        }
        if (!wrath) return languages[0];
        File complete = null;
        for (File language : languages) {
            if (language.equals(preferred) || !usableWrathLocale(language)) continue;
            if (hasLanguagePatch(language)) return language;
            if (complete == null) complete = language;
        }
        // If all copies are damaged, validate() names the failing file in the original language.
        return complete != null ? complete : preferred != null ? preferred : languages[0];
    }

    static boolean usableWrathLocale(File language) {
        try {
            validateWrathLocale(language);
            return true;
        } catch (IOException incomplete) {
            return false;
        }
    }
    private static boolean hasLanguagePatch(File language) {
        return child(language,"patch-"+language.getName()+".MPQ").isFile();
    }
    /** Only walk a few wrapper folders; never scan the user's whole storage. */
    public static File find(File root) throws IOException {
        return find(root, null);
    }

    static File find(File root, LibraryRepairSource repair) throws IOException {
        ArrayDeque<File> queue=new ArrayDeque<>(); queue.add(root); int visited=0;
        String prefix=root.getCanonicalPath()+File.separator;
        while(!queue.isEmpty() && ++visited<=64) {
            File folder=queue.remove();
            File exe = executable(folder);
            if(exe.isFile()) { validate(folder, exe, repair); return folder; }
            File[] children=folder.listFiles();
            if(children!=null) for(File f:children)
                if(f.isDirectory() && !Files.isSymbolicLink(f.toPath()) && f.getCanonicalPath().startsWith(prefix) &&
                        f.toPath().getNameCount()-root.toPath().getNameCount()<4 && !f.getName().startsWith(".")) queue.add(f);
        }
        throw new IOException("No complete WoW client found. Select the folder containing the game executable and Data.");
    }
}
