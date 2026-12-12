package com.winlator.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Relocate the embedded data paths of the bundled x86-64 Wine guest in secondary Android profiles. */
public final class WineProfilePaths {
    private WineProfilePaths() {}

    // Each digest is the original unmodified guest file, for the upstream and rebased community editions respectively.
    private static final String[][] MODULES = {
        {"opt/wine/bin/wineserver", "5714013c4b56a6ae3ead3c95b9316f0c72859e249f3766999443bdb6f58d8292", "6064959995987ee051ab74162745b4f60c97af88ebb1261756319a1d2b630c75"},
        {"opt/wine/lib/wine/x86_64-unix/ntdll.so", "e9149e501301a6a716e86b9777ff8d1dbb6e54e25fa635c986de77f43e7fc3cf", "cc00c0f157ac0a199153771bb12e74fece02a0f404d9fa6212c4b4ec1e273edf"},
        {"opt/wine/lib/wine/x86_64-unix/nsiproxy.so", "2fc475abc211c1c681ccd293dfa70b135ef2556cd2bf8914b424609a2a820ef2", "8a62fdf5bcc363af4c8a09d4162a85ad040e7a022fecce794f50583d5bca0ecc"}
    };

    public static synchronized void prepare(File data, File root, String packageName) throws IOException {
        Path alias=data.toPath().resolve("r");
        // Resolving this link stays in the calling profile. Both Wine processes need the same socket path.
        if (!root.getCanonicalFile().equals(new File(data,"files/rootfs").getCanonicalFile()))
            throw new IOException("Unexpected classic Wine root");
        try {
            Files.createSymbolicLink(alias, root.toPath());
        } catch (FileAlreadyExistsException exists) {
            if (!Files.isSymbolicLink(alias) || !Files.isSameFile(alias,root.toPath()))
                throw new IOException("Wine profile directory is in use",exists);
        }
        String original="/data/data/"+packageName+"/files/rootfs";
        byte[] old=original.getBytes(StandardCharsets.UTF_8);
        byte[] shortPath=alias.toString().getBytes(StandardCharsets.UTF_8);
        if(shortPath.length>old.length)throw new IOException("Wine profile path exceeds the packaged field");
        byte[] profile=Arrays.copyOf(shortPath,old.length);
        Arrays.fill(profile,shortPath.length,profile.length,(byte)'/');
        Path base=root.toPath().toRealPath();
        for(String[] module:MODULES) {
            Path target=base.resolve(module[0]);
            if(!Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS) || !target.toRealPath().equals(target)
                    || Files.size(target)>2*1024*1024)throw new IOException("Invalid packaged Wine module: "+module[0]);
            byte[] bytes=Files.readAllBytes(target);
            boolean pending=replace(bytes,profile,old)==0;
            String digest=sha256(bytes);
            if(!digest.equals(module[1]) && !digest.equals(module[2]))
                throw new IOException("Unexpected Wine module version: "+module[0]);
            if(!pending)continue;
            if(replace(bytes,old,profile)==0)throw new IOException("Missing Wine profile field: "+module[0]);
            // Equal-width path substitution preserves all ELF offsets and all suffix string references.
            Path temp=Files.createTempFile(target.getParent(),".imito-profile-", ".tmp");
            try {
                Files.write(temp,bytes);
                Files.setPosixFilePermissions(temp,Files.getPosixFilePermissions(target));
                Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally {Files.deleteIfExists(temp);}
        }
    }

    static int replace(byte[] data,byte[] from,byte[] to) {
        int count=0;
        for(int i=0;i<=data.length-from.length;i++){
            if(data[i]!=from[0])continue;
            int j=1;
            while(j<from.length && data[i+j]==from[j])j++;
            if(j!=from.length)continue;
            System.arraycopy(to,0,data,i,to.length);
            i+=from.length-1;
            count++;
        }
        return count;
    }

    private static String sha256(byte[] data) {
        try {
            StringBuilder hex=new StringBuilder(64);
            for(byte b:MessageDigest.getInstance("SHA-256").digest(data)) {
                hex.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
            }
            return hex.toString();
        } catch(NoSuchAlgorithmException unavailable) {throw new AssertionError(unavailable);}
    }
}
