package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

/** Recover the unmodified build 12340 survey-table startup failure from installed game data. */
final class WrathStartupLanguage {
    private static final String TABLE = "DBFilesClient/GMSurveyAnswers.dbc";

    private WrathStartupLanguage() {}

    static String forLaunch(File root, File selected) throws IOException {
        if (selected == null) return null;
        String language = selected.getName();
        File data = selected.getParentFile();
        if (!PublicClientValidator.child(root, "Errors").isDirectory() ||
                !PublicClientValidator.child(data, "lichking.MPQ").isFile()) return language;
        File[] alternatives = data.listFiles(f -> !f.equals(selected) && f.isDirectory() &&
                f.getName().matches("[a-z]{2}[A-Z]{2}"));
        if (alternatives == null) return language;
        try {
            String crash = GameCrashText.latest(root).toLowerCase(Locale.ROOT);
            if (!crash.contains("error #121 ") || !crash.replace("-", "").contains("debug=8805d059f6a34565a646aa69736d4efe/1") ||
                    !crash.contains("frame: 00640ca8 ") || !crash.contains("frame: 00633c54 ")) return language;
            if (containsTable(selected) || looseTable(root) || containsTable(data)) return language;
            String currentRealm = ClientRealmFile.realm(PublicClientValidator.child(selected, "realmlist.wtf"));
            Arrays.sort(alternatives, Comparator.comparing(File::getName));
            for (File other : alternatives) {
                if (!PublicClientValidator.usableWrathLocale(other) || !currentRealm.equalsIgnoreCase(
                        ClientRealmFile.realm(PublicClientValidator.child(other, "realmlist.wtf")))) continue;
                // A backup MPQ on disk need not be mounted by the game. Only
                // switch to a table verified in a standard, mounted language archive.
                String name = other.getName();
                for (String archive : new String[]{"patch-" + name + "-3", "patch-" + name + "-2", "patch-" + name,
                        "lichking-locale-" + name, "expansion-locale-" + name, "locale-" + name}) {
                    File file = PublicClientValidator.child(other, archive + ".MPQ");
                    if (file.isFile() && archiveHasTable(file)) return name;
                }
            }
        } catch (IOException unavailable) {
            // A concurrent copy or an unreadable custom archive cannot justify changing the player's language.
            return language;
        }
        // Never supply or overwrite client data. Name the missing member and
        // its stock language archive so the player can restore their own copy.
        throw new IOException("Missing or incomplete game data: " + TABLE + " (Data/" + language +
                "/patch-" + language + ".MPQ)");
    }

    private static boolean looseTable(File directory) {
        File loose = PublicClientValidator.child(PublicClientValidator.child(directory, "DBFilesClient"), "GMSurveyAnswers.dbc");
        return loose.isFile() && loose.length() >= 20;
    }

    private static boolean containsTable(File directory) throws IOException {
        if (looseTable(directory)) return true;
        File[] archives = directory.listFiles(f -> f.getName().toLowerCase(Locale.ROOT).endsWith(".mpq"));
        if (archives == null) throw new IOException("Cannot read the client archives.");
        File patch = PublicClientValidator.child(directory, "patch-" + directory.getName() + ".MPQ");
        if (patch.isFile() && archiveHasTable(patch)) return true;
        for (File file : archives) {
            if (file.equals(patch)) continue;
            if (!file.isFile()) throw new IOException("Unsupported archive layout.");
            if (archiveHasTable(file)) return true;
        }
        return false;
    }

    private static boolean archiveHasTable(File file) throws IOException {
        try (RebuffedArchive archive = new RebuffedArchive(file, false)) {
            long size = archive.size(TABLE);
            if (size < 20) return false;
            if (size > 1024 * 1024) throw new IOException("Unrecognized survey table.");
            try {
                archive.hash(TABLE); // Read and decompress the member before relying on this language.
                return true;
            } catch (IOException damagedMember) {
                return false;
            }
        }
    }
}
