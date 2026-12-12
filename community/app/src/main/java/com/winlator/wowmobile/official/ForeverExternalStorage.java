package com.winlator.wowmobile.official;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Explicit existing-install association; never copies or deletes external game files. */
public final class ForeverExternalStorage {
    static final String RECORD="external-game.path";
    private static final String SLOT="forever/runtime/home/xuser/.wine/drive_c/Program Files (x86)/World of Warcraft";
    private static final int LIMIT=8192;
    private static final String UNAVAILABLE="The selected Forever folder is unavailable. Reconnect its storage and try again.";
    private static final String SWITCH="Remove Forever setup before choosing another installation. Files on external storage will be kept.";
    private ForeverExternalStorage(){}
    private static final class Selection {
        final File root,volume;
        Selection(File root,File volume){this.root=root;this.volume=volume;}
    }

    /** The caller's listed storage volumes bound the only external locations accepted. */
    public static ForeverInstallation select(File files,File selected,Iterable<File> volumes,Iterable<File> legacy) throws IOException {
        return select(files,selected,volumes,legacy,()->true);
    }
    public static ForeverInstallation select(File files,File selected,Iterable<File> volumes,Iterable<File> legacy,
                                              java.util.function.BooleanSupplier commitSelection) throws IOException {
        try(ForeverStorage ignored=ForeverStorage.acquire(files)) {
            ForeverInstallation game=ForeverInstallation.inspectExisting(selected);
            File volume=null;
            for(File candidate:volumes)if(candidate!=null){
                File canonical=candidate.getCanonicalFile();
                if(!game.root.equals(canonical)&&game.root.toPath().startsWith(canonical.toPath())){volume=canonical;break;}
            }
            if(volume==null)throw new IOException("Choose a game folder inside internal storage or an SD card, not the storage root.");
            rejectGameLinks(selected,volume,volumes);
            Selection chosen=new Selection(game.root,volume);
            validate(files,chosen,true);
            probeWritable(chosen.root);
            ForeverInstallation.requireIndependentRoot(game.root,legacy);
            Selection previous=read(files);
            if(previous!=null&&!previous.root.equals(chosen.root))throw new IOException(SWITCH);
            safeSlot(files,previous);
            if(previous==null)write(files,chosen);
            boolean committed=false;
            try{committed=commitSelection.getAsBoolean();}
            finally{if(!committed&&previous==null)Files.deleteIfExists(privatePath(files,"forever/"+RECORD));}
            if(!committed)throw new IOException("Cannot save this selection. Please try again.");
            return game;
        }
    }

    /** UI/report use: no storage traversal beyond this one fixed private record. */
    public static boolean configured(File files) {
        try{return Files.exists(privatePath(files,"forever/"+RECORD),LinkOption.NOFOLLOW_LINKS);}
        catch(IOException|SecurityException invalid){return false;}
    }

    /** Reports must still be possible while the card is disconnected. */
    public static File gameFolder(File files,boolean requireAvailable) throws IOException {
        Selection choice=read(files);
        if(choice==null)return new File(privatePath(files,SLOT).toFile(),ForeverInstallation.FLAVOR);
        validate(files,choice,requireAvailable);
        File game=new File(choice.root,ForeverInstallation.FLAVOR);rejectLinks(game.toPath());return game;
    }

    /** Called under the session lease BEFORE any runtime/prefix archive is extracted. */
    public static void beforeBootstrap(File files) throws IOException {
        Selection choice=read(files);if(choice==null)return;
        validate(files,choice,true);
        probeWritable(choice.root);
        Path slot=safeSlot(files,choice);
        if(Files.isSymbolicLink(slot))Files.delete(slot);
    }

    /** Called under the same lease AFTER all runtime/prefix archives have been applied. */
    public static void attach(File files) throws IOException {
        Selection choice=read(files);if(choice==null)return;
        validate(files,choice,true);
        ForeverInstallation.inspectExisting(choice.root);
        Path slot=safeSlot(files,choice);
        if(Files.isSymbolicLink(slot))return;
        Files.createDirectories(slot.getParent());
        safeSlot(files,choice);
        boolean emptyDirectory=Files.isDirectory(slot,LinkOption.NOFOLLOW_LINKS);
        if(emptyDirectory)Files.delete(slot);
        try{Files.createSymbolicLink(slot,choice.root.toPath());}
        catch(IOException|RuntimeException failure){
            if(emptyDirectory&&!Files.exists(slot,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(slot);
            throw new IOException("Could not connect the selected Forever folder. Its game files were not changed.",failure);
        }
    }

    private static void validate(File files,Selection choice,boolean available) throws IOException {
        File owned=files.getCanonicalFile();
        if(choice.root.equals(choice.volume)||!choice.root.toPath().startsWith(choice.volume.toPath())||
                choice.volume.getParentFile()==null||choice.root.toPath().startsWith(owned.toPath())||owned.toPath().startsWith(choice.root.toPath()))
            throw new IOException("The Forever storage selection is invalid.");
        Path relative=choice.volume.toPath().relativize(choice.root.toPath());
        if(relative.getNameCount()>=2&&relative.getName(0).toString().equalsIgnoreCase("Android")&&
                (relative.getName(1).toString().equalsIgnoreCase("data")||relative.getName(1).toString().equalsIgnoreCase("obb")))
            throw new IOException("Choose a game folder outside Android/data and Android/obb.");
        if(!choice.root.equals(choice.root.getCanonicalFile())||!choice.volume.equals(choice.volume.getCanonicalFile()))
            throw new IOException("The Forever folder has moved or points to another location. Select it again.");
        rejectLinks(choice.root.toPath());
        if(available){
            if(!choice.volume.isDirectory()||!choice.root.isDirectory()||!choice.root.canRead())throw new IOException(UNAVAILABLE);
            if(!choice.root.canWrite())throw new IOException("The selected Forever folder is read-only. Allow storage access so Battle.net can update it.");
            for(String name:new String[]{"Data",ForeverInstallation.FLAVOR}){
                File child=new File(choice.root,name);rejectLinks(child.toPath());
                if(child.exists()&&(!child.isDirectory()||!child.canRead()||!child.canWrite()))
                    throw new IOException("The selected Forever folder is read-only. Allow storage access so Battle.net can update it.");
            }
        }
    }
    private static void probeWritable(File root) throws IOException {
        Path probe=null;
        try{probe=Files.createTempFile(root.toPath(),".imito-access-",".tmp");}
        catch(IOException denied){throw new IOException("The selected Forever folder is read-only. Allow storage access so Battle.net can update it.",denied);}
        finally{if(probe!=null)Files.deleteIfExists(probe);}
    }

    private static Path safeSlot(File files,Selection choice) throws IOException {
        Path slot=privatePath(files,SLOT,true);
        if(Files.isSymbolicLink(slot)){
            if(choice==null||!Files.readSymbolicLink(slot).equals(choice.root.toPath()))
                throw new IOException("The Forever installation link is not owned by this selection.");
        }else if(Files.exists(slot,LinkOption.NOFOLLOW_LINKS)){
            if(!Files.isDirectory(slot,LinkOption.NOFOLLOW_LINKS))throw new IOException("An existing Forever installation will not be replaced.");
            try(DirectoryStream<Path> children=Files.newDirectoryStream(slot)){
                if(children.iterator().hasNext())throw new IOException("An existing Forever installation will not be replaced. Remove its setup first if you want to use another folder.");
            }
        }
        return slot;
    }

    private static Selection read(File files) throws IOException {
        Path path=privatePath(files,"forever/"+RECORD);
        if(!Files.exists(path,LinkOption.NOFOLLOW_LINKS))return null;
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)<1||Files.size(path)>LIMIT)
            throw new IOException("The saved Forever storage selection is invalid.");
        byte[] bytes=Files.readAllBytes(path);if(bytes.length>LIMIT)throw new IOException("The saved Forever storage selection is invalid.");
        String text=new String(bytes,StandardCharsets.UTF_8);
        if(!java.util.Arrays.equals(bytes,text.getBytes(StandardCharsets.UTF_8)))throw new IOException("The saved Forever storage selection is invalid.");
        String[] lines=text.split("\n",-1);
        if(lines.length!=4||!lines[0].equals("1")||!lines[3].isEmpty())throw new IOException("The saved Forever storage selection is invalid.");
        File root=pathValue(lines[1]),volume=pathValue(lines[2]);
        Selection choice=new Selection(root,volume);validate(files,choice,false);return choice;
    }

    private static File pathValue(String text) throws IOException {
        if(text.isEmpty()||text.indexOf('\r')>=0||text.indexOf('\0')>=0)throw new IOException("The saved Forever storage selection is invalid.");
        File value=new File(text);
        if(!value.isAbsolute()||!value.toPath().normalize().equals(value.toPath()))throw new IOException("The saved Forever storage selection is invalid.");
        return value;
    }

    private static void write(File files,Selection choice) throws IOException {
        byte[] bytes=("1\n"+choice.root.getPath()+"\n"+choice.volume.getPath()+"\n").getBytes(StandardCharsets.UTF_8);
        if(bytes.length>LIMIT||choice.root.getPath().contains("\n")||choice.volume.getPath().contains("\n"))throw new IOException("The selected Forever path is too long or invalid.");
        Path path=privatePath(files,"forever/"+RECORD);
        Files.createDirectories(path.getParent());privatePath(files,"forever/"+RECORD);
        Path temp=Files.createTempFile(path.getParent(),".external-game-",".tmp");
        try{
            try(java.nio.channels.FileChannel output=java.nio.channels.FileChannel.open(temp,StandardOpenOption.WRITE)){
                java.nio.ByteBuffer buffer=java.nio.ByteBuffer.wrap(bytes);while(buffer.hasRemaining())output.write(buffer);output.force(true);
            }
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE);
        }
        finally{Files.deleteIfExists(temp);}
    }

    private static Path privatePath(File files,String relative) throws IOException {return privatePath(files,relative,false);}
    private static Path privatePath(File files,String relative,boolean allowLeafLink) throws IOException {
        Path root=files.getCanonicalFile().toPath(),target=root.resolve(relative);
        for(Path part=target;!part.equals(root);part=part.getParent())
            if(!(allowLeafLink&&part.equals(target))&&Files.isSymbolicLink(part))throw new IOException("The private Forever storage path is invalid.");
        return target;
    }
    private static void rejectLinks(Path path) throws IOException {
        for(Path part=path.toAbsolutePath();part!=null;part=part.getParent())
            if(Files.isSymbolicLink(part))throw new IOException("Choose the original Forever folder, not a linked folder.");
    }
    private static void rejectGameLinks(File selected,File canonicalVolume,Iterable<File> volumes) throws IOException {
        Path path=selected.getAbsoluteFile().toPath();
        if(!path.normalize().equals(path))throw new IOException("Choose the original Forever folder, not a linked folder.");
        java.util.List<File> aliases=new java.util.ArrayList<>();aliases.add(canonicalVolume);
        for(File volume:volumes)if(volume!=null&&volume.getCanonicalFile().equals(canonicalVolume))aliases.add(volume.getAbsoluteFile());
        // Android's standard primary-storage alias is not a player-created game link.
        File sdcard=new File("/sdcard");if(sdcard.getCanonicalFile().equals(canonicalVolume))aliases.add(sdcard);
        for(File alias:aliases){
            Path base=alias.toPath();if(!path.startsWith(base))continue;
            for(Path part=path;!part.equals(base);part=part.getParent())
                if(Files.isSymbolicLink(part))throw new IOException("Choose the original Forever folder, not a linked folder.");
            return;
        }
        throw new IOException("Choose the original Forever folder, not a linked folder.");
    }
}
