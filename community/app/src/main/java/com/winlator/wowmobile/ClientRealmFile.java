package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read the client's own address; no DNS lookup or server-specific substitution. */
public final class ClientRealmFile {
    private ClientRealmFile() {}
    private static final Pattern SET = Pattern.compile(
            "(?im)^\\h*set\\h+(realmlist|locale)\\h+(?:\"([^\"\\r\\n]*)\"|([^\\s#;]+))\\h*(?:(?:#|//|;).*)?$");

    public static String read(File root) {
        File config = child(child(root, "WTF"), "Config.wtf");
        String configText = readText(config), locale = value(configText, "locale");
        File data = child(root, "Data");
        if (locale.matches("[a-zA-Z]{4}")) {
            String host = realm(child(child(data, locale), "realmlist.wtf"));
            if (!host.isEmpty()) return host;
        }
        File[] locales = data.listFiles(f -> f.isDirectory() && f.getName().matches("[a-zA-Z]{4}"));
        if (locales != null) {
            Arrays.sort(locales, (a,b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File dir : locales) {
                String host = realm(child(dir, "realmlist.wtf"));
                if (!host.isEmpty()) return host;
            }
        }
        String host = realm(child(root, "realmlist.wtf"));
        return host.isEmpty() ? value(configText, "realmlist") : host;
    }
    static String realm(File file) { return value(readText(file), "realmlist"); }
    private static File child(File parent, String name) {
        File exact = new File(parent, name);
        if (exact.exists()) return exact;
        File[] matches = parent.listFiles(f -> f.getName().equalsIgnoreCase(name));
        return matches != null && matches.length > 0 ? matches[0] : exact;
    }
    private static String readText(File file) {
        try {
            if (!file.isFile() || file.length() > 65536) return "";
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).replace("\uFEFF", "");
        } catch (IOException | SecurityException ignored) { return ""; }
    }
    private static String value(String text, String key) {
        String result = "";
        Matcher matcher = SET.matcher(text);
        while (matcher.find()) if (matcher.group(1).equalsIgnoreCase(key))
            result = (matcher.group(2) != null ? matcher.group(2) : matcher.group(3)).trim();
        return result;
    }
}
