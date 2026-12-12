package com.winlator.wowmobile;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

/** File operations confined to Interface/AddOns, including symlink checks. */
public final class AddonFiles {
    private final Path root;
    public AddonFiles(File game) throws IOException {
        Path base = game.getCanonicalFile().toPath();
        Path ui = base.resolve("Interface"), addons = ui.resolve("AddOns");
        if (!Files.isDirectory(base) || Files.isSymbolicLink(ui) || Files.isSymbolicLink(addons))
            throw new IOException("The addon folder is unavailable.");
        Files.createDirectories(addons);
        root = addons.toRealPath();
        if (!root.startsWith(base)) throw new IOException("Invalid addon folder.");
    }
    public File resolve(String relative) throws IOException {
        if (relative == null || relative.startsWith("/") || relative.contains("\\") || relative.contains(":"))
            throw new IOException("Invalid addon path.");
        Path file = root;
        if (!relative.isEmpty()) for (String part : relative.split("/", -1)) {
            validName(part);
            file = file.resolve(part);
            if (Files.isSymbolicLink(file)) throw new IOException("Linked addon files are not exposed.");
        }
        if (!file.normalize().startsWith(root)) throw new IOException("Invalid addon path.");
        return file.toFile();
    }
    public String relative(File file) throws IOException {
        Path path = file.getCanonicalFile().toPath();
        if (!path.startsWith(root)) throw new IOException("Invalid addon path.");
        return root.relativize(path).toString().replace(File.separatorChar, '/');
    }
    public static boolean writable(String relative) {
        if (relative == null || relative.isEmpty()) return false;
        String top = relative.split("/", 2)[0];
        return !top.equalsIgnoreCase("WoWImito") && !top.equalsIgnoreCase("ImitoTouchUI") &&
                !top.equalsIgnoreCase("ImitoLegacy") && !top.startsWith(".");
    }
    public static void validName(String name) throws IOException {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..") || name.length() > 240 ||
                name.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*") || name.endsWith(".") || name.endsWith(" "))
            throw new IOException("Invalid file name.");
    }
    private File editable(String relative) throws IOException {
        File file = resolve(relative);
        if (!writable(relative)) throw new IOException("WoW Imito's control addons are managed by the app.");
        return file;
    }
    public File create(String parent, String name, boolean directory) throws IOException {
        validName(name);
        File folder = resolve(parent);
        if (!folder.isDirectory()) throw new IOException("Addon folder is missing.");
        String relative = parent.isEmpty() ? name : parent + "/" + name;
        File target = editable(relative);
        // Never replace a file through create; callers must explicitly open it for writing.
        if (directory) Files.createDirectory(target.toPath()); else Files.createFile(target.toPath());
        return target;
    }
    public File rename(String relative, String name) throws IOException {
        validName(name);
        File original = editable(relative);
        String parent = relative.contains("/") ? relative.substring(0, relative.lastIndexOf('/') + 1) : "";
        File target = editable(parent + name);
        Files.move(original.toPath(), target.toPath());
        return target;
    }
    public void delete(String relative) throws IOException {
        Path target = editable(relative).toPath();
        Files.walkFileTree(target, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path p, BasicFileAttributes a) throws IOException {
                Files.delete(p); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path p, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(p); return FileVisitResult.CONTINUE;
            }
        });
    }
}
