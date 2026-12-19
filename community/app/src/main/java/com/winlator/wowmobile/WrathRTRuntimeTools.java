package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;

/** Removes only the reviewed, unmodified Wine build tools from older installs. */
public final class WrathRTRuntimeTools {
    private WrathRTRuntimeTools() {}
    /** The native service host is retained. Retire only the previously shipped
     * unused x86 duplicate, including an older prefix's managed link to it. */
    public static void pruneLegacyFexService(File root) throws IOException {
        if (!"runtime-fex9".equals(root.getName())) return;
        pruneManagedTool(root, "opt/proton/lib/wine/i386-windows/svchost.exe",
                "home/xuser/.wine/drive_c/windows/syswow64/svchost.exe",
                "a3c3c5fff93b4c010dc25e24ef3f824026686162bc0e725ff72da66d7a426aef");
    }
    /** Retire only managed links to these exact 32-bit guest programs. */
    public static void pruneForeverGuestTools(File root) throws IOException {
        pruneManagedTool(root, "opt/proton-10.0-34-arm64ec/lib/wine/i386-windows/cscript.exe",
                "home/xuser/.wine/drive_c/windows/syswow64/cscript.exe",
                "d51aae8a824098bd1ce3e19997253574be36305360487cc839276cb0e9457b1b");
        pruneManagedTool(root, "opt/proton-10.0-34-arm64ec/lib/wine/i386-windows/msinfo32.exe",
                "home/xuser/.wine/drive_c/windows/syswow64/msinfo32.exe",
                "737a2c2c50f08c6713033d6a58d2944adee2f494554a74a0b793b5207343db21");
        pruneManagedTool(root, "opt/proton-10.0-34-arm64ec/lib/wine/i386-windows/svchost.exe",
                "home/xuser/.wine/drive_c/windows/syswow64/svchost.exe",
                "e3455b1a407e78b2af3fb7df7d27f814d66bfe4240179e2867beb26d6fbdb9a7");
    }
    /** Upgrade only our former patch DLL; never re-extract the player's prefix. */
    public static void upgradeForeverPatchLibrary(File root, File nativeDirectory) throws IOException {
        upgradeForeverWineLibrary(root, nativeDirectory, "atlthunk.dll",
                "4d1c21f140834f78b46961af547254c2142a2e1c834230067fc3e3cf9c573285",
                "6115886d7cd1d14abdd0d5adc32140e77e616ead195e6d8f325cb668015cd00d");
        upgradeForeverWineLibrary(root, nativeDirectory, "srvsvc.dll",
                "185da3205b203dfb0ac4797a52354356c671aa0aea8f5e375d3e55679a8eebc4",
                "53bfc682dcdaa5d4e100366ca9485d3da28612156b9e64617b552961ceeef3a9");
        upgradeManagedLibrary(root,nativeDirectory,
                "759808bd4f52ef49139cc975de22ae6933ed941e851742856b1f6e1bf5123455",
                "8f5746010c93ea17a4ad823f3fa00279794996fa4d61cfd9f2464fcd840d04ff",
                new String[]{"opt/proton-10.0-34-arm64ec/lib/wine/i386-windows/mspatcha.dll",
                    "home/xuser/.wine/drive_c/windows/syswow64/mspatcha.dll"});
        upgradeManagedLibrary(root,nativeDirectory,
                "96d87fb1955e65368ddeb03adaafee0f8c8689b7d0787059972e5e541d74418d",
                "968193369e4aa6b2f0b5fced8bbabeb7138780d33cfeea7e94f28c88b32797bd",
                new String[]{"home/xuser/.wine/drive_c/Program Files (x86)/Common Files/System/OLE DB/msdasql.dll"});
    }

    private static synchronized void upgradeForeverWineLibrary(File root, File nativeDirectory,
            String library, String oldHash, String newHash) throws IOException {
        Path base = root.toPath().toRealPath();
        Path replacement = new File(nativeDirectory, "libwrathrt_rt_" + newHash + ".so").toPath().toAbsolutePath().normalize();
        if (!Files.isRegularFile(replacement, LinkOption.NOFOLLOW_LINKS) || !matchesDigest(replacement, newHash))
            throw new IOException("Invalid packaged Wine service library");

        for (String relative : new String[]{"opt/proton-10.0-34-arm64ec/lib/wine/i386-windows/" + library,
                "home/xuser/.wine/drive_c/windows/syswow64/" + library}) {
            Path target = base.resolve(relative);
            Path parent = target.getParent();
            if (!Files.isDirectory(parent)) continue;
            Path physicalParent = parent.toRealPath();
            if (!physicalParent.equals(parent)) {
                // An external redirect is rejected by NativeRuntimeIndex. Never
                // write through an internal one or allow a retired DLL there.
                if (physicalParent.startsWith(base)) rejectRetiredLibrary(target, oldHash);
                continue;
            }

            if (Files.isSymbolicLink(target)) {
                Path link = Files.readSymbolicLink(target);
                boolean live = Files.exists(target);
                if (live && Files.isSameFile(target, replacement)) continue;
                // Resolve live paths before considering a managed APK slot.
                // Normalizing ".." before resolving a symlink can change its target.
                Path destination = live ? target.toRealPath() : link;
                if (!link.isAbsolute() || !link.equals(link.normalize()) ||
                        !managedNativeParent(destination.getParent(), replacement.getParent()) ||
                        !managedNativeParent(link.getParent(), replacement.getParent())) {
                    rejectRetiredLibrary(target, oldHash);
                    continue;
                }
                if (!isRetiredLink(target, oldHash) && !isRetiredLink(target, newHash)) {
                    rejectRetiredLibrary(target, oldHash);
                    continue;
                }
            } else if (!Files.notExists(target, LinkOption.NOFOLLOW_LINKS)
                    && (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) || !matchesDigest(target, oldHash))) continue;
            installManagedLibraryLink(target, replacement);
        }
    }

    private static void rejectRetiredLibrary(Path path, String oldHash) throws IOException {
        if (Files.isRegularFile(path) && matchesDigest(path, oldHash))
            throw new IOException("Retired Wine library in custom path: " + path.getFileName());
    }

    private static boolean managedNativeParent(Path previous, Path current) {
        if (previous == null) return false;
        if (previous.equals(current)) return true;
        String oldSlot = androidPackageSlot(previous), currentSlot = androidPackageSlot(current);
        if (oldSlot == null || currentSlot == null || !previous.getFileName().equals(current.getFileName())) return false;
        int separator = currentSlot.indexOf('-');
        if (separator <= 0) return false;
        String packageName = currentSlot.substring(0, separator);
        return packageName.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
                && oldSlot.startsWith(packageName + "-") && oldSlot.length() > separator + 1;
    }

    private static String androidPackageSlot(Path path) {
        int count = path.getNameCount();
        if (path.getRoot() == null || (count != 5 && count != 6)
                || !path.getName(0).toString().equals("data") || !path.getName(1).toString().equals("app")
                || !path.getName(count - 2).toString().equals("lib")
                || (count == 6 && !path.getName(2).toString().startsWith("~~"))) return null;
        return path.getName(count - 3).toString();
    }

    private static void upgradeManagedLibrary(File root,File nativeDirectory,String oldHash,String newHash,String[] paths) throws IOException {
        Path base=root.toPath().toRealPath();
        File replacement=new File(nativeDirectory,"libwrathrt_rt_"+newHash+".so");
        if(!replacement.isFile())throw new IOException("Missing packaged patch library");
        for(String relative:paths){
            Path target=base.resolve(relative);
            if(!Files.isDirectory(target.getParent())||!target.getParent().toRealPath().equals(target.getParent()))continue;
            boolean managed=!Files.exists(target,LinkOption.NOFOLLOW_LINKS);
            if(Files.isSymbolicLink(target)){
                String name=Files.readSymbolicLink(target).getFileName().toString();
                managed=name.equals("libwrathrt_rt_"+oldHash+".so")||name.equals("libwrathrt_rt_"+oldHash+".so");
            }else if(Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS)&&Files.size(target)<=1048576){
                try{
                    byte[] hash=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(target));
                    StringBuilder hex=new StringBuilder();for(byte b:hash)hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
                    managed=oldHash.equals(hex.toString());
                }catch(java.security.NoSuchAlgorithmException impossible){throw new IOException(impossible);}
            }
            if(!managed)continue;
            installManagedLibraryLink(target, replacement.toPath().toAbsolutePath());
        }
    }

    private static void installManagedLibraryLink(Path target, Path replacement) throws IOException {
        Path pending = Files.createTempFile(target.getParent(), ".imito-patch-", ".link");
        try {
            Files.delete(pending);
            Files.createSymbolicLink(pending, replacement);
            Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static void pruneManagedTool(File root, String sourcePath, String prefixPath, String digest) throws IOException {
        Path base = root.toPath().toRealPath();
        Path source = base.resolve(sourcePath);
        Path prefix = base.resolve(prefixPath);
        Path sourceParent = source.getParent();
        boolean localSource = Files.isDirectory(sourceParent) && sourceParent.toRealPath().equals(sourceParent);
        boolean originalSource = localSource && isRetiredLink(source, digest);
        for (Path target : new Path[]{prefix, source}) {
            if (!Files.isDirectory(target.getParent()) || !target.getParent().toRealPath().equals(target.getParent())) continue;
            if (!Files.isSymbolicLink(target)) continue;
            Path link = Files.readSymbolicLink(target);
            boolean managed = target.equals(source) ? originalSource : isRetiredLink(target, digest);
            // Old prefixes refer to the runtime's logical path, which can use
            // Android's /data/user/0 alias rather than the canonical /data/data.
            if (target.equals(prefix)) managed |= originalSource && target.getParent().resolve(link).normalize().toFile().getCanonicalFile().toPath()
                    .equals(source.toFile().getCanonicalFile().toPath());
            if (managed) Files.deleteIfExists(target);
        }
    }

    private static boolean isRetiredLink(Path link, String digest) throws IOException {
        if (!Files.isSymbolicLink(link)) return false;
        Path name = Files.readSymbolicLink(link).getFileName();
        if (name == null || !name.toString().equals("libwrathrt_rt_" + digest + ".so") &&
                !name.toString().equals("libwrathrt_rt_" + digest + ".so")) return false;
        if (Files.notExists(link)) return true;
        return Files.isRegularFile(link) && matchesDigest(link, digest);
    }

    private static boolean matchesDigest(Path path, String digest) throws IOException {
        if (Files.size(path) > 1048576) return false;
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(path)) {
                byte[] buffer = new byte[8192];
                int count, total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > 1048576) return false;
                    hash.update(buffer, 0, count);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte value : hash.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
            return digest.contentEquals(hex);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IOException(impossible);
        }
    }
    public static int prune(File root, InputStream policy) throws IOException {
        Path base = root.toPath().toRealPath();
        int removed = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(policy, StandardCharsets.US_ASCII))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\t", -1);
                if (fields.length != 2 || !fields[0].matches("opt/wine/bin/[a-z+_.]+"))
                    throw new IOException("Invalid runtime cleanup policy");
                Path target = base.resolve(fields[0]);
                // A customized parent link must never redirect cleanup elsewhere.
                if (!Files.isDirectory(target.getParent()) || !target.getParent().toRealPath().equals(target.getParent())) continue;
                boolean matches = false;
                if (fields[1].startsWith("link:")) {
                    matches = Files.isSymbolicLink(target) &&
                            Files.readSymbolicLink(target).toString().equals(fields[1].substring(5));
                } else if (fields[1].matches("[0-9a-f]{64}") &&
                        Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) && Files.size(target) <= 1048576) {
                    try {
                        MessageDigest hash = MessageDigest.getInstance("SHA-256");
                        hash.update(Files.readAllBytes(target));
                        StringBuilder hex = new StringBuilder();
                        for (byte b : hash.digest()) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
                        matches = fields[1].equals(hex.toString());
                    } catch (java.security.NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
                }
                if (matches && Files.deleteIfExists(target)) removed++;
            }
        }
        return removed;
    }
}
