package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** One-time migration of our own addon. Never evaluates saved Lua or resets preferences. */
public final class AddonNamespaceMigration {
    private static final String CURRENT="WoWImito";
    // Historical identifiers are migration inputs only, never display labels.
    private static final String[] OLD={"WrathRTTouch"};
    private static final long MAX_SAVED=4L*1024*1024;
    private AddonNamespaceMigration() {}

    public static void migrate(File client) throws IOException {
        Path root=client.getCanonicalFile().toPath();
        Path marker=safe(root,root.resolve("Interface/AddOns/"+CURRENT+"/.namespace-v1"));
        if(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)) {
            disableOldDescriptors(root);
            return;
        }
        Path wtf=safe(root,root.resolve("WTF"));
        List<Path> saved=new ArrayList<>();
        if(Files.isDirectory(wtf,LinkOption.NOFOLLOW_LINKS))try(Stream<Path> walk=Files.walk(wtf,8)) {
            Iterator<Path> paths=walk.iterator();
            while(paths.hasNext()) {
                Path path=paths.next();
                if(!"SavedVariables".equalsIgnoreCase(path.getParent().getFileName().toString()))continue;
                for(String name:OLD)if(path.getFileName().toString().equalsIgnoreCase(name+".lua")) {
                    safe(root,path);
                    if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))saved.add(path);
                }
            }
        }
        // If both historical editions were copied into one client, use the newest settings.
        saved.sort((a,b)->Long.compare(b.toFile().lastModified(),a.toFile().lastModified()));
        for(Path source:saved) {
            Path target=safe(root,source.resolveSibling(CURRENT+".lua"));
            if(Files.exists(target,LinkOption.NOFOLLOW_LINKS)) {
                if(!Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid addon settings destination.");
                continue;
            }
            String text=read(source,MAX_SAVED);
            for(String old:OLD) {
                String prefix=old.substring(0,old.length()-5);
                text=text.replace(old,CURRENT)
                    .replace(prefix+"GraphicsDefaultsApplied","ImitoGraphicsDefaultsApplied")
                    .replace(prefix+"LowSpecsPrevious","ImitoLowSpecsPrevious");
            }
            atomic(target,text.getBytes(StandardCharsets.UTF_8));
            Files.setLastModifiedTime(target,Files.getLastModifiedTime(source));
        }
        // Disable the old addon only after every saved-settings copy succeeds.
        // Unlisted/modified files and original saved settings remain untouched.
        disableOldDescriptors(root);
        atomic(marker,"1\n".getBytes(StandardCharsets.US_ASCII));
    }
    private static void disableOldDescriptors(Path root) throws IOException {
        for(String old:OLD) {
            Path folder=safe(root,root.resolve("Interface/AddOns/"+old));
            Path toc=safe(root,folder.resolve(old+".toc"));
            if(!Files.isRegularFile(toc,LinkOption.NOFOLLOW_LINKS))continue;
            // A copied client can contain a third-party addon under an old name.
            // Only disable a descriptor that declares our exact saved variable.
            if(Files.size(toc)>65536)continue;
            boolean owned=false;
            for(String line:read(toc,65536).split("\\r?\\n")) {
                String field=line.trim();
                if(field.startsWith("\uFEFF"))field=field.substring(1).trim();
                if(!field.startsWith("##"))continue;
                int colon=field.indexOf(':',2);
                if(colon<0 || !field.substring(2,colon).trim().equalsIgnoreCase("SavedVariablesPerCharacter"))continue;
                for(String variable:field.substring(colon+1).split(","))
                    if(variable.trim().equals(old+"DB"))owned=true;
            }
            if(!owned)continue;
            Files.delete(toc);
        }
    }
    private static Path safe(Path root,Path path) throws IOException {
        return TouchAddonInstaller.safeClientPath(root.toFile(),path.toFile()).toPath();
    }
    private static String read(Path path,long limit)throws IOException {
        if(Files.size(path)>limit)throw new IOException("Addon settings are too large to migrate safely.");
        return new String(Files.readAllBytes(path),StandardCharsets.UTF_8);
    }
    private static void atomic(Path target,byte[] bytes)throws IOException {
        Path temp=Files.createTempFile(target.getParent(),".imito-migration-",".tmp");
        try {
            Files.write(temp,bytes);
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally {Files.deleteIfExists(temp);}
    }
}
