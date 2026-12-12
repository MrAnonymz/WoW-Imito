package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Locale;

/** Reversible performance fixes for exact, verified client extension builds. */
public final class PublicClientPerformance {
    private PublicClientPerformance() {}
    static final String ORIGINAL = "3451a91b6b68980ab895a63bc6f121c312023c3698310a33d2a6878adbae9a2e";
    static final String PATCHED = "d9de5b8ecb3a31dc7356bd1461f19f0b4ec894534561a40c521f319d49b5d890";
    private static final int SIZE = 7018496;
    static final String REBUFFED_ORIGINAL = "e4a0c6460b40ea18e0ac355690af78aa838af537a5e6bc1e8aa9a3eef0c045c4";
    static final String REBUFFED_PATCHED = "f3ad89ae60bad37a0a6fb8914df8b3e22a58b485d2d8e1eccf23ffe9ca75df40";
    static final String REBUFFED_UPDATE_ORIGINAL = "d4ecd8faaa7d4818de7df773a51a97df74ab7613173477735c3273340fdacfb8";
    static final String REBUFFED_UPDATE_PATCHED = "ae2b44adca1e4eeadc09b4242992219abc3047818e77e41521a968738e6583f0";
    static final String REBUFFED_NOVEMBER_ORIGINAL = "561cda8815d9345b8ea86a67fd8aa7200a2311160e2e6ed05abb6f842fbcdb9f";
    static final String REBUFFED_NOVEMBER_PATCHED = "3d7b5e30471816c27ecd07aadebf983e27fe9e4d49462593ed043b0a6428d09e";
    static final String REBUFFED_NOVEMBER_UPDATE_ORIGINAL = "160bc76b2ec2645aa20a5888f93a6b1a250b9908d0f880a615aaf45f2a562756";
    static final String REBUFFED_NOVEMBER_UPDATE_PATCHED = "593b9b1315a87a931f1d886ea0a40f494d46630ac564bc3f967e0ade7718c550";
    static final String REBUFFED_REPORT101_ORIGINAL = "e576a8a795a0a6aa5838e60ce895da51226aec2c48d7eb2e45f24ebe7651ced5";
    static final String REBUFFED_REPORT101_PATCHED = "23a0d4ed1f5718319c45dca8129e09fb4a1c7f4f0b8fc57e0d0eff0701ba149f";
    static final String REBUFFED_NOV25_ORIGINAL = "5b40f038a074dc62b1d690a7477b9b4bdac4eaa6aad9cedf02a0f60a077fe413";
    static final String REBUFFED_NOV25_PATCHED = "24f4adbde11b2b5872c397d1c4fa7ebb18d746d9cd27e2dbc5d082651946e842";

    /** Prove which official component a known performance patch came from.
     * Used by the updater so our own three-byte fix does not trigger a repair
     * on every Play. Both files must match pinned full SHA-256 identities;
     * the updater still checks the original against the current server hash. */
    static File originalRebuffedComponent(File module) throws IOException {
        if (Files.isSymbolicLink(module.toPath()) || !module.isFile() ||
                (module.length()!=6593536 && module.length()!=6744576 && module.length()!=6747136 && module.length()!=6797824 && module.length()!=6801920)) return null;
        String patched=hash(Files.readAllBytes(module.toPath()));
        String original=REBUFFED_PATCHED.equals(patched) ? REBUFFED_ORIGINAL :
                REBUFFED_UPDATE_PATCHED.equals(patched) ? REBUFFED_UPDATE_ORIGINAL :
                REBUFFED_NOVEMBER_PATCHED.equals(patched) ? REBUFFED_NOVEMBER_ORIGINAL :
                REBUFFED_NOVEMBER_UPDATE_PATCHED.equals(patched) ? REBUFFED_NOVEMBER_UPDATE_ORIGINAL :
                REBUFFED_REPORT101_PATCHED.equals(patched) ? REBUFFED_REPORT101_ORIGINAL :
                REBUFFED_NOV25_PATCHED.equals(patched) ? REBUFFED_NOV25_ORIGINAL : null;
        if (original==null) return null;
        File root=module.getParentFile().getCanonicalFile();
        File directory=new File(root,".wow-imito/client-performance");
        File backup=new File(directory,"rebuffed-"+original+".dll");
        for(File part:new File[]{directory.getParentFile(),directory,backup})
            if(Files.isSymbolicLink(part.toPath()) || !part.getCanonicalFile().toPath().startsWith(root.toPath()))return null;
        if(!backup.isFile() || backup.length()!=module.length() ||
                !original.equals(hash(Files.readAllBytes(backup.toPath())))) return null;
        return backup;
    }

    public static void prepare(File root) throws IOException {
        boolean rebuffed = PublicClientValidator.isRebuffed(root);
        if (!rebuffed && !PublicClientValidator.isAscension(root)) return;
        String name = rebuffed ? "rebuffed.dll" : "Extensions.dll";
        String originalHash = rebuffed ? REBUFFED_ORIGINAL : ORIGINAL;
        File file = PublicClientValidator.child(root, name);
        if (Files.isSymbolicLink(file.toPath()) || !file.isFile() ||
                (rebuffed ? file.length() != 6593536 && file.length() != 6744576 && file.length() != 6747136 && file.length() != 6797824 && file.length() != 6801920 : file.length() != SIZE)) return;
        byte[] original = Files.readAllBytes(file.toPath());
        String actualHash = hash(original);
        if (rebuffed && REBUFFED_UPDATE_ORIGINAL.equals(actualHash)) originalHash = REBUFFED_UPDATE_ORIGINAL;
        if (rebuffed && REBUFFED_NOVEMBER_ORIGINAL.equals(actualHash)) originalHash = REBUFFED_NOVEMBER_ORIGINAL;
        if (rebuffed && REBUFFED_NOVEMBER_UPDATE_ORIGINAL.equals(actualHash)) originalHash = REBUFFED_NOVEMBER_UPDATE_ORIGINAL;
        if (rebuffed && REBUFFED_REPORT101_ORIGINAL.equals(actualHash)) originalHash = REBUFFED_REPORT101_ORIGINAL;
        if (rebuffed && REBUFFED_NOV25_ORIGINAL.equals(actualHash)) originalHash = REBUFFED_NOV25_ORIGINAL;
        // Unknown versions and already repaired clients are never rewritten.
        if (!originalHash.equals(actualHash)) return;
        byte[] patched = rebuffed ? patchRebuffed(original) : patchKnown(original);
        Path base = root.getCanonicalFile().toPath();
        File directory = new File(root, ".wow-imito/client-performance");
        for (File part : new File[]{directory.getParentFile(), directory}) {
            if (Files.isSymbolicLink(part.toPath()) || !part.getCanonicalFile().toPath().startsWith(base))
                throw new IOException("Unsafe client performance backup folder.");
            if (!part.isDirectory() && !part.mkdir()) throw new IOException("Cannot create client performance backup.");
        }
        String backupName = name.substring(0, name.length()-4) + "-" + originalHash + ".dll";
        Path backup = new File(directory, backupName).toPath();
        if (Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSymbolicLink(backup) || !Files.isRegularFile(backup) ||
                    Files.size(backup) != original.length || !originalHash.equals(hash(Files.readAllBytes(backup))))
                throw new IOException("The original client backup has changed. No client files were replaced.");
        } else {
            // Write and sync to a unique temporary file before publishing either file.
            atomicWrite(backup, original, false);
        }
        Path note = new File(directory, rebuffed ? "RESTORE-rebuffed.txt" : "RESTORE.txt").toPath();
        if (!Files.exists(note, LinkOption.NOFOLLOW_LINKS)) Files.write(note, (
                "WoW Imito: " + (rebuffed ? "disable the background frame-time sampler." : "CoA appearance-index performance fix.") + "\r\n" +
                "The complete original " + name + " is preserved here.\r\n" +
                "To restore: close the game and copy " + backupName +
                " into the client folder as " + name + ".\r\n" +
                "Only the exact verified build is changed. Authentication and game data are unchanged.\r\n"
        ).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
        // Recheck after backup creation: don't replace a concurrent desktop/client update.
        if (Files.isSymbolicLink(file.toPath()) || !originalHash.equals(hash(Files.readAllBytes(file.toPath()))))
            throw new IOException("The client changed during preparation. Please try PLAY again.");
        atomicWrite(file.toPath(), patched, true);
    }

    static byte[] patchRebuffed(byte[] original) throws IOException {
        String digest = hash(original);
        boolean nov25 = REBUFFED_NOV25_ORIGINAL.equals(digest);
        boolean report101 = REBUFFED_REPORT101_ORIGINAL.equals(digest);
        boolean novemberUpdate = REBUFFED_NOVEMBER_UPDATE_ORIGINAL.equals(digest);
        boolean november = REBUFFED_NOVEMBER_ORIGINAL.equals(digest);
        boolean updated = november || REBUFFED_UPDATE_ORIGINAL.equals(digest);
        if (!nov25 && !report101 && !novemberUpdate && !updated && !REBUFFED_ORIGINAL.equals(digest))
            throw new IOException("Unsupported client extension; unchanged.");
        // Exact PE mappings verified separately for all six official builds:
        // old RVA 0xbced0 -> 0xbc2d0; October/November RVA 0xd8e20 -> 0xd8220;
        // November update RVA 0xda560 -> 0xd9960; report101 RVA 0xda5a0 -> 0xd99a0;
        // November 25 RVA 0xdac40 -> 0xda040.
        int at = nov25 ? 0xda040 : report101 ? 0xd99a0 : novemberUpdate ? 0xd9960 : updated ? 0xd8220 : 0xbc2d0;
        byte[] entry = {0x53, (byte)0x8b, (byte)0xdc, (byte)0x83, (byte)0xec, 8};
        for (int i=0;i<entry.length;i++) if (original[at+i]!=entry[i])
            throw new IOException("Frame recorder initializer does not match.");
        byte[] result=original.clone();
        // bool initializer: return true before allocating its worker or hooking
        // ScenePresent. The recorder otherwise wakes every 10 ms and suspends
        // the game thread to sample its stack once a frame exceeds 30 ms.
        // Does not touch authentication, integrity checks, assets or rendering.
        result[at]=(byte)0xb0; result[at+1]=1; result[at+2]=(byte)0xc3;
        if (!(nov25 ? REBUFFED_NOV25_PATCHED : report101 ? REBUFFED_REPORT101_PATCHED : novemberUpdate ? REBUFFED_NOVEMBER_UPDATE_PATCHED : november ? REBUFFED_NOVEMBER_PATCHED : updated ? REBUFFED_UPDATE_PATCHED : REBUFFED_PATCHED).equals(hash(result)))
            throw new IOException("Frame recorder repair verification failed.");
        return result;
    }

    private static void atomicWrite(Path target, byte[] bytes, boolean replace) throws IOException {
        Path temporary = Files.createTempFile(target.getParent(), ".imito-performance-", ".tmp");
        try {
            try (FileOutputStream output = new FileOutputStream(temporary.toFile())) {
                output.write(bytes);
                output.getFD().sync();
            }
            if (replace) Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temporary); }
    }

    static byte[] patchKnown(byte[] original) throws IOException {
        if (original.length != SIZE || !ORIGINAL.equals(hash(original)))
            throw new IOException("Unsupported client extension; unchanged.");
        byte[] result = original.clone();
        // RVA to file offset is -0xc00 within this hash-verified .text section.
        // Replace Build*Index calls with PIC invalidators in unused INT3 padding.
        // Existing readers rebuild on first access; dependent-cache invalidation
        // and all rows/packets/builders stay unchanged. See build-tools/coa.
        int[][] sites = {{0x08f690,0x0902b0,0x20e690,0x686d01},
                         {0x08f6a0,0x0903a0,0x20e6a0,0x686d02}};
        for (int[] s : sites) {
            int call = s[0] - 0xc00, stub = s[2] - 0xc00;
            if ((original[call]&255) != 0xe8 || read32(original,call+1) != s[1]-s[0]-5)
                throw new IOException("Client callback does not match.");
            for (int i=0;i<14;i++) if ((original[stub+i]&255) != 0xcc)
                throw new IOException("Client code padding does not match.");
            write32(result,call+1,s[2]-s[0]-5);
            byte[] code = {(byte)0xe8,0,0,0,0,0x58,(byte)0xc6,(byte)0x80,0,0,0,0,0,(byte)0xc3};
            write32(code,8,s[3]-s[2]-5);
            System.arraycopy(code,0,result,stub,code.length);
        }
        if (!PATCHED.equals(hash(result))) throw new IOException("Client repair verification failed.");
        return result;
    }
    private static int read32(byte[] b,int p) {
        return (b[p]&255)|((b[p+1]&255)<<8)|((b[p+2]&255)<<16)|((b[p+3]&255)<<24);
    }
    private static void write32(byte[] b,int p,int v) {
        for(int i=0;i<4;i++) b[p+i]=(byte)(v>>>(8*i));
    }
    static String hash(byte[] data) {
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder text=new StringBuilder();
            for(byte b:digest) text.append(String.format(Locale.ROOT,"%02x",b&255));
            return text.toString();
        } catch(NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
