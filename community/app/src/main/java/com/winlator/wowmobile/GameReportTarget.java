package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Report identity is separate from the legacy client's executable/provisioner. */
public final class GameReportTarget {
    public static final String FOREVER = "World of Warcraft - Forever";
    public final File root;
    public final boolean forever;
    private final File windows;
    private GameReportTarget(File root, boolean forever) { this(root,forever,null); }
    private GameReportTarget(File root, boolean forever, File windows) { this.root=root; this.forever=forever; this.windows=windows; }
    public static GameReportTarget legacy(File root) { return root==null?null:new GameReportTarget(root,false); }
    public static GameReportTarget forever(File appFiles) throws IOException {
        File allowed=appFiles.getCanonicalFile();
        File root=com.winlator.wowmobile.official.ForeverExternalStorage.gameFolder(allowed,false);
        File windows=new File(allowed,"forever/runtime/home/xuser/.wine/drive_c").getCanonicalFile();
        if(!windows.toPath().startsWith(allowed.toPath()))throw new IOException("Forever launcher report folder is outside app storage");
        // Reports must work before installation and after failed startup too.
        return new GameReportTarget(root,true,windows);
    }
    public String scope() throws Exception {
        String identity=forever?"official:wowf":root.getCanonicalPath();
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
        StringBuilder value=new StringBuilder();
        for(byte b:digest)value.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        return value.toString();
    }
    public String clientKind() { return forever?FOREVER:GameClientIdentity.detect(root); }
    public GameCrashText.Snapshot snapshot() {
        if (!forever) {
            try { return GameCrashText.latestSnapshot(root); }
            catch(IOException | SecurityException unavailable) { return GameCrashText.unavailable(); }
        }
        GameCrashText.Snapshot selected;
        try { selected=GameCrashText.latestModernSnapshot(root); }
        catch(IOException | SecurityException unavailable) { selected=GameCrashText.unavailable(); }
        // Read crash text only, from fixed executable directories. Never
        // scan user profiles, login/configuration files or memory dumps.
        selected=componentSnapshot(selected,"Program Files (x86)/Battle.net","Battle.net\\.[0-9]{1,10}",GameCrashText.Component.LAUNCHER);
        selected=componentSnapshot(selected,"Program Files/Battle.net","Battle.net\\.[0-9]{1,10}",GameCrashText.Component.LAUNCHER);
        return componentSnapshot(selected,"ProgramData/Battle.net/Agent","Agent\\.[0-9]{1,10}",GameCrashText.Component.AGENT);
    }

    private GameCrashText.Snapshot componentSnapshot(GameCrashText.Snapshot selected, String relative,
            String versionPattern, GameCrashText.Component component) {
        try {
            File directory=new File(windows,relative);
            if (!safeDirectory(directory)) return selected;
            selected=newer(selected,GameCrashText.latestModernSnapshot(directory).forComponent(component));
            int count=0;
            try (java.nio.file.DirectoryStream<java.nio.file.Path> versions=java.nio.file.Files.newDirectoryStream(directory.toPath())) {
                for (java.nio.file.Path version:versions) {
                    if (++count>256) break;
                    if (!version.getFileName().toString().matches(versionPattern)||!safeDirectory(version.toFile())) continue;
                    try { selected=newer(selected,GameCrashText.latestModernSnapshot(version.toFile()).forComponent(component)); }
                    catch (IOException | SecurityException unreadable) { /* Other components can still supply evidence. */ }
                }
            }
        } catch (IOException | SecurityException unavailable) { /* Keep any readable game report. */ }
        return selected;
    }
    private boolean safeDirectory(File directory) throws IOException {
        if (!directory.isDirectory()||!directory.getCanonicalFile().toPath().startsWith(windows.toPath())) return false;
        for (File part=directory;part!=null&&!part.equals(windows);part=part.getParentFile())
            if (java.nio.file.Files.isSymbolicLink(part.toPath())) return false;
        return true;
    }
    private static GameCrashText.Snapshot newer(GameCrashText.Snapshot before,GameCrashText.Snapshot after) {
        return after.modifiedAt>before.modifiedAt?after:before;
    }
}
