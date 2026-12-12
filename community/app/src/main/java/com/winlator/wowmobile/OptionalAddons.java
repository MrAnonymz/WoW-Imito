package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Per-client installation choices. Character SavedVariables are never removed. */
public final class OptionalAddons {
    private static final String MARKER = ".imito-optional-addons";
    private static final String FORMAT = "# enabled groups v2";
    private static final String PENDING = "# apply new defaults";
    private final File client;
    private final Set<String> choices = new HashSet<>();
    private boolean legacyDisabledList, pendingDefaults;

    public OptionalAddons(File client) throws IOException {
        this.client = client.getCanonicalFile();
        readChoices();
    }

    private void readChoices() throws IOException {
        choices.clear();
        Path marker = client.toPath().resolve(MARKER);
        pendingDefaults = !Files.exists(marker, LinkOption.NOFOLLOW_LINKS);
        legacyDisabledList = false;
        if (pendingDefaults) {
            choices.add("MoveAnything");
            readEnabledGameAddons();
            return;
        }
        if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS) || Files.size(marker) > 16384)
            throw new IOException("Invalid addon settings location.");
        List<String> lines = Files.readAllLines(marker, StandardCharsets.UTF_8);
        legacyDisabledList = !lines.contains(FORMAT); // An empty old file means the player selected every bundle.
        pendingDefaults = !legacyDisabledList && lines.contains(PENDING);
        for (String line : lines) if (line.matches("[A-Za-z0-9!_-]{1,64}")) choices.add(line);
    }

    // The game can store different switches for different characters. Keep a
    // bundle available if any character explicitly enabled an installed module.
    private void readEnabledGameAddons() throws IOException {
        Path root = client.toPath();
        Path wtf = root.resolve("WTF");
        Path addons = root.resolve("Interface/AddOns");
        if (!Files.isDirectory(wtf, LinkOption.NOFOLLOW_LINKS) || !Files.isDirectory(addons)) return;
        TouchAddonInstaller.safeClientPath(client, addons.toFile());
        String[] bundled = TouchAddonInstaller.BUNDLED_ADDONS;
        Map<String,String> catalogue = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String[] family : new String[][]{bundled, TouchAddonInstaller.TBC_ADDONS, TouchAddonInstaller.VANILLA_ADDONS})
            for (String name : family) if (group(name) != null) catalogue.put(name, name);
        try (java.util.stream.Stream<Path> paths = Files.find(wtf, 7, (file, attr) ->
                attr.isRegularFile() && file.getFileName().toString().equalsIgnoreCase("AddOns.txt"))) {
            Iterator<Path> files = paths.iterator();
            while (files.hasNext()) {
                Path file = files.next();
                if (Files.size(file) > 1024 * 1024) continue;
                // AddOns.txt is sometimes saved in a Windows code page. The managed names and switches are ASCII.
                try (BufferedReader lines = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) {
                    for (String line; (line = lines.readLine()) != null;) {
                        if (line.startsWith("\u00ef\u00bb\u00bf")) line = line.substring(3);
                        int colon = line.indexOf(':');
                        if (colon < 1 || !line.substring(colon + 1).trim().equalsIgnoreCase("enabled")) continue;
                        String name = catalogue.get(line.substring(0,colon).trim());
                        if (name != null && Files.isRegularFile(addons.resolve(name).resolve(name+".toc"), LinkOption.NOFOLLOW_LINKS))
                            choices.add(group(name));
                    }
                }
            }
        }
    }

    public static String group(String addon) {
        if (addon.equals("WoWImito") || addon.equals("ImitoLegacy") || addon.equals("ImitoTouchUI")) return null;
        for (String family : new String[]{"ConsolePort", "AtlasLoot", "Bagnon", "DBM", "Titan", "XPerl", "NotPlater", "OmniCC"})
            // Bundle modules also use unseparated names (ConsolePortBar,
            // AtlasLootFu, TitanAmmo). This is only applied to our managed list.
            if (addon.startsWith(family)) return family;
        return addon.equals("!OmniCC") ? "OmniCC" : addon;
    }

    public boolean includes(String addon) {
        String group = group(addon);
        return group == null || (legacyDisabledList ? !choices.contains(group) : choices.contains(group));
    }

    public static String[] groups(String[] addons) {
        Set<String> groups = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String addon : addons) if (group(addon) != null) groups.add(group(addon));
        return groups.toArray(new String[0]);
    }

    public interface DisableBundle { void disable(String addon) throws IOException; }

    /** Run once for older clients without explicit app choices and for new clients. */
    public void prepareDefaults(String[] managed, DisableBundle action) throws IOException {
        synchronized (OptionalAddons.class) {
            if (!pendingDefaults) return;
            if (Files.exists(client.toPath().resolve(MARKER), LinkOption.NOFOLLOW_LINKS)) readChoices();
            if (!pendingDefaults) return;
            for (String name : managed) {
                validateName(name);
                if (!includes(name)) action.disable(name);
            }
            Set<String> selected = new TreeSet<>();
            for (String name : groups(managed)) if (includes(name)) selected.add(name);
            save(selected, false);
        }
    }

    /** Explicit user action. Disable only verified bundled descriptors. */
    public void apply(String[] managed, Set<String> selected, DisableBundle action) throws IOException {
        synchronized (OptionalAddons.class) {
            for (String addon : managed) validateName(addon);
            readChoices();
            Set<String> next = new TreeSet<>();
            for (String name : groups(managed)) if (selected.contains(name)) next.add(name);
            for (String addon : managed) {
                String group = group(addon);
                if (group != null && !next.contains(group) && includes(addon)) action.disable(addon);
            }
            save(next, pendingDefaults);
        }
    }

    private void save(Set<String> selected, boolean pending) throws IOException {
        Path marker = client.toPath().resolve(MARKER);
        List<String> lines = new ArrayList<>();
        lines.add(FORMAT);
        if (pending) lines.add(PENDING);
        lines.addAll(selected);
        Path temporary = Files.createTempFile(client.toPath(), ".imito-addons-", ".tmp");
        try {
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            Files.move(temporary, marker, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
        choices.clear(); choices.addAll(selected);
        legacyDisabledList = false;
        pendingDefaults = pending;
    }

    private static void validateName(String addon) throws IOException {
        if (addon == null || !addon.matches("[A-Za-z0-9!_-][A-Za-z0-9!_.-]{0,79}"))
            throw new IOException("Invalid optional addon.");
    }

}
