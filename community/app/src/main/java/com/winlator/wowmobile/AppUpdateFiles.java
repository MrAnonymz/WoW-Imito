package com.winlator.wowmobile;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Only this updater's flat namespace; never recursively walks user storage. */
public final class AppUpdateFiles {
    public static boolean owned(String name) {
        return name.matches("update-[0-9]{1,5}(?:\\.[0-9]{1,5}){2,3}-[a-f0-9]{16}\\.apk(?:\\.building)?") ||
                name.matches("patch-[a-f0-9]{64}\\.imdelta");
    }
    public static void clean(File directory,Set<String> keep)throws IOException {
        if(directory==null || !directory.isDirectory() || Files.isSymbolicLink(directory.toPath()))return;
        File[] entries=directory.listFiles();if(entries==null)return;
        for(File entry:entries)if(owned(entry.getName()) && !keep.contains(entry.getName()) &&
                Files.isRegularFile(entry.toPath(),LinkOption.NOFOLLOW_LINKS))Files.deleteIfExists(entry.toPath());
    }
    private AppUpdateFiles() {}
}
