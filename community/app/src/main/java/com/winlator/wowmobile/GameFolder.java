package com.winlator.wowmobile;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a WoW 3.3.5a installation folder on shared storage.
 */
public class GameFolder {
    public static final String STANDARD_EXECUTABLE_NAME = "Wow.exe";
    public static final String COA64_EXECUTABLE_NAME = "CoA64.exe";
    public static boolean isGameExecutable(String name) {
        return STANDARD_EXECUTABLE_NAME.equalsIgnoreCase(name)
                || PublicClientValidator.ASCENSION.equalsIgnoreCase(name) || COA64_EXECUTABLE_NAME.equalsIgnoreCase(name)
                || PublicClientValidator.TBC_EXECUTABLE.equalsIgnoreCase(name);
    }
    public final File root;

    public GameFolder(File root) {
        this.root = root;
    }

    public GameFolder(String path) {
        this(new File(path));
    }

    public boolean isValid() {
        File executable = getWowExe();
        return executable.isFile() && executable.length() > 0 &&
            getDataDir().isDirectory() && (getLocaleDir() != null || isVanilla());
    }

    public boolean isVanilla() {
        // Check the flat layout first, avoiding executable reads for Wrath/TBC.
        if(!PublicClientValidator.child(getDataDir(),"interface.MPQ").isFile())return false;
        try{return WowClientVersion.read(getWowExe()).family==WowClientVersion.Family.VANILLA;}
        catch(java.io.IOException invalid){return false;}
    }

    public File getWowExe() {
        return PublicClientValidator.executable(root);
    }

    public File getLaunchExe(String realm) {
        return PublicClientValidator.executable(root);
    }

    public File getExecutable(String name) {
        if (!isGameExecutable(name)) throw new IllegalArgumentException("Unknown game executable");
        File exact = new File(root, name);
        if (exact.isFile()) return exact;
        File[] files = root.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.getName().equalsIgnoreCase(name)) return file;
            }
        }
        return exact;
    }

    public File getDataDir() {
        return PublicClientValidator.child(root, "Data");
    }

    /**
     * Detects the locale folder (enUS, enGB, deDE, ...) inside Data/.
     * A locale folder is a 4-letter directory; prefer the one holding realmlist.wtf.
     */
    public File getLocaleDir() { return PublicClientValidator.locale(root); }

    public String getLocale() {
        File localeDir = getLocaleDir();
        return localeDir != null ? localeDir.getName() : null;
    }

    public File getRealmlistFile() {
        // Stock TBC uses the root realmlist. Preserve an existing root file;
        // modified/localized layouts can instead provide Data/<locale>/realmlist.
        File rootRealm=PublicClientValidator.child(root,"realmlist.wtf");
        if(isVanilla())return rootRealm;
        try {
            if(WowClientVersion.read(getWowExe()).family==WowClientVersion.Family.TBC &&
                    (rootRealm.isFile() || getLocaleDir()==null ||
                    !PublicClientValidator.child(getLocaleDir(),"realmlist.wtf").isFile()))return rootRealm;
        } catch(java.io.IOException ignored) {}
        File localeDir = getLocaleDir();
        return localeDir != null ? PublicClientValidator.child(localeDir, "realmlist.wtf") : null;
    }

    public File getConfigWtf() {
        return PublicClientValidator.child(PublicClientValidator.child(root, "WTF"), "Config.wtf");
    }

    public File getAddOnsDir() {
        return new File(root, "Interface/AddOns");
    }

    public File getAccountRootDir() {
        return new File(root, "WTF/Account");
    }

    /** Account folders appear only after the first login. */
    public List<File> getAccountDirs() {
        ArrayList<File> accounts = new ArrayList<>();
        File[] files = getAccountRootDir().listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory() && !file.getName().equals("SavedVariables")) accounts.add(file);
            }
        }
        return accounts;
    }

    public File getMarkerFile() {
        return new File(root, "wrathrt-mobile.json");
    }
}
