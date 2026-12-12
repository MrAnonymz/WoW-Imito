package com.winlator.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Signed build-time paths, not a recursive scan of installed games or accounts. */
public final class NativeRuntimeIndex {
    private NativeRuntimeIndex() {}
    public static List<File> read(File root, InputStream input) throws IOException {
        File base = root.getCanonicalFile();
        Set<String> paths = new HashSet<>();
        List<File> files = new ArrayList<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        String path;
        int total = 0;
        while ((path = reader.readLine()) != null) {
            total += path.length() + 1;
            if (total > 1048576 || path.length() > 1024 || files.size() >= 10000 ||
                    path.isEmpty() || path.indexOf('\\') >= 0 || path.indexOf(':') >= 0 || path.indexOf('\0') >= 0 ||
                    !(path.startsWith("usr/") || path.startsWith("opt/") || path.startsWith("home/xuser/.wine/")))
                throw new IOException("Invalid managed runtime index.");
            for (String component : path.split("/", -1))
                if (component.isEmpty() || component.equals(".") || component.equals(".."))
                    throw new IOException("Invalid managed runtime path.");
            File file = new File(base, path);
            // The final symlink deliberately points into nativeLibraryDir. Its parent must stay inside this prefix.
            if (!file.getParentFile().getCanonicalFile().toPath().startsWith(base.toPath()) || !paths.add(path))
                throw new IOException("Invalid managed runtime location.");
            files.add(file);
        }
        if (files.isEmpty()) throw new IOException("Empty managed runtime index.");
        return files;
    }
}
