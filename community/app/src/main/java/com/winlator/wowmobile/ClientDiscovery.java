package com.winlator.wowmobile;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Cancellable, read-only discovery across the accessible storage volumes. */
public final class ClientDiscovery {
    public interface Validator { boolean accept(File root) throws IOException; }
    public static final class Result {
        public final List<File> clients = new ArrayList<>();
        // Recognized CASC installs remain separate from legacy EXE/MPQ clients.
        // Detection is not a claim of Battle.net registration or play readiness.
        public final List<File> foreverInstallations = new ArrayList<>();
        public boolean limited;
        public int visited;
    }
    private static final class Entry {
        final File path; final int depth;
        Entry(File path,int depth){this.path=path;this.depth=depth;}
    }
    public static Result scan(List<File> roots, Validator validator, BooleanSupplier cancelled) {
        return scan(roots,validator,cancelled,Integer.MAX_VALUE,Integer.MAX_VALUE,Long.MAX_VALUE);
    }
    /** Recheck saved installs as well as new ones. Saved paths may be on a
     * disconnected SD card or outside the bounded search (including app storage).
     * Callers retain those paths separately; only complete clients are returned. */
    public static Result refresh(List<File> roots, List<File> saved, Validator validator, BooleanSupplier cancelled) {
        return refresh(roots,saved,Collections.emptyList(),validator,null,cancelled);
    }
    public static Result refresh(List<File> roots,List<File> saved,List<File> foreverSaved,
                                 Validator validator,Validator foreverValidator,BooleanSupplier cancelled) {
        return refresh(roots,saved,foreverSaved,validator,foreverValidator,cancelled,false);
    }
    private static final int AUTO_MAX_NODES=4096, AUTO_MAX_DEPTH=5;
    private static final long AUTO_MAX_MS=4000L;
    static Result refresh(List<File> roots,List<File> saved,List<File> foreverSaved,
                          Validator validator,Validator foreverValidator,BooleanSupplier cancelled,boolean automatic) {
        Map<String,Boolean> checked=new HashMap<>();
        Validator once=root->{
            String path=root.getCanonicalPath();
            Boolean valid=checked.get(path);
            if(valid==null) {
                try{valid=root.isDirectory() && root.canRead() && validator.accept(root);}
                catch(IOException|SecurityException unavailable){valid=false;}
                checked.put(path,valid);
            }
            return valid;
        };
        Result result=new Result();Set<String> added=new HashSet<>();int count=0;
        for(File path:saved) {
            if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())return result;
            if(++count>32){result.limited=true;break;}
            try {
                if(path!=null && once.accept(path)) {
                    File canonical=path.getCanonicalFile();
                    if(added.add(canonical.getPath()))result.clients.add(canonical);
                }
            }catch(IOException|SecurityException unavailable){}
        }
        Map<String,Boolean> modernChecked=new HashMap<>();
        Validator modern=foreverValidator==null?null:root->{
            String path=root.getCanonicalPath();Boolean valid=modernChecked.get(path);
            if(valid==null){
                try{valid=root.isDirectory()&&root.canRead()&&foreverValidator.accept(root);}
                catch(IOException|SecurityException unavailable){valid=false;}
                modernChecked.put(path,valid);
            }
            return valid;
        };
        count=0;
        if(modern!=null)for(File path:foreverSaved){
            if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())return result;
            if(++count>32){result.limited=true;break;}
            try{
                if(path==null)continue;
                File canonical=path.getCanonicalFile();
                if(added.contains(canonical.getPath()))continue;
                boolean isModern=modern.accept(canonical);
                if(!isModern && !once.accept(canonical))continue;
                if(result.clients.size()+result.foreverInstallations.size()>=32){result.limited=true;break;}
                added.add(canonical.getPath());
                (isModern ? result.foreverInstallations : result.clients).add(canonical);
            }catch(IOException|SecurityException unavailable){}
        }
        Result discovered=automatic
                ?scan(roots,once,modern,cancelled,AUTO_MAX_NODES,AUTO_MAX_DEPTH,AUTO_MAX_MS,true)
                :scan(roots,once,modern,cancelled,Integer.MAX_VALUE,Integer.MAX_VALUE,Long.MAX_VALUE);
        result.limited|=discovered.limited;result.visited=discovered.visited;
        for(File path:discovered.clients) {
            if(added.contains(path.getPath()))continue;
            if(result.clients.size()+result.foreverInstallations.size()>=32){result.limited=true;break;}
            added.add(path.getPath());result.clients.add(path);
        }
        for(File path:discovered.foreverInstallations){
            if(added.contains(path.getPath()))continue;
            if(result.clients.size()+result.foreverInstallations.size()>=32){result.limited=true;break;}
            added.add(path.getPath());result.foreverInstallations.add(path);
        }
        return result;
    }
    static Result scan(List<File> roots,Validator validator,BooleanSupplier cancelled,int maxNodes,int maxDepth,long maxMs) {
        return scan(roots,validator,null,cancelled,maxNodes,maxDepth,maxMs);
    }
    static Result scan(List<File> roots,Validator validator,Validator foreverValidator,BooleanSupplier cancelled,int maxNodes,int maxDepth,long maxMs) {
        return scan(roots,validator,foreverValidator,cancelled,maxNodes,maxDepth,maxMs,false);
    }
    private static Result scan(List<File> roots,Validator validator,Validator foreverValidator,BooleanSupplier cancelled,
                               int maxNodes,int maxDepth,long maxMs,boolean automatic) {
        Result result=new Result(); ArrayDeque<Entry> queue=new ArrayDeque<>(); Set<String> seen=new HashSet<>();
        long start=System.nanoTime();
        for(File root:roots) if(root!=null)queue.add(new Entry(root,0));
        while(!queue.isEmpty()) {
            if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())break;
            if(result.visited>=maxNodes || (System.nanoTime()-start)/1000000>=maxMs || result.clients.size()+result.foreverInstallations.size()>=32){result.limited=true;break;}
            Entry entry=queue.remove(); File dir=entry.path;
            try {
                if(Files.isSymbolicLink(dir.toPath()) || !dir.isDirectory() || !dir.canRead())continue;
                dir=dir.getCanonicalFile(); if(!seen.add(dir.getPath()))continue;
                result.visited++;
                boolean executable=false,data=false,buildInfo=false;
                List<File> children=new ArrayList<>();
                // Streaming enumeration also bounds giant folders containing thousands of files.
                boolean androidRoot=entry.depth==1 && "Android".equalsIgnoreCase(dir.getName());
                try(DirectoryStream<Path> stream=Files.newDirectoryStream(dir.toPath())) {
                    for(Path path:stream) {
                        if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted() || (System.nanoTime()-start)/1000000>=maxMs){result.limited=true;break;}
                        String name=path.getFileName().toString().toLowerCase(Locale.ROOT);
                        if(name.equals("wow.exe") || name.equals("ascension.exe") || name.equals("wow-wrathrt.exe") || name.equals("wowclient.exe"))executable|=Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS);
                        if(name.equals(".build.info"))buildInfo|=Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS);
                        if(Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)) {
                            if(name.equals("data"))data=true;
                            if(automatic && (name.startsWith(".") || name.equals("node_modules") || name.equals("__pycache__") || children.size()>=maxNodes)){
                                result.limited=true;continue;
                            }
                            if(!(androidRoot && (name.equals("data") || name.equals("obb"))) && !name.equals("system volume information") &&
                                    !name.equals("$recycle.bin") && !name.equals("lost.dir") && children.size()<maxNodes)
                                children.add(path.toFile());
                        }
                    }
                }
                if(foreverValidator!=null&&buildInfo&&data){
                    try{if(foreverValidator.accept(dir)){result.foreverInstallations.add(dir);continue;}}
                    catch(IOException|SecurityException ignored){}
                }
                if(executable && data) {
                    try{if(validator.accept(dir)){result.clients.add(dir);continue;}}catch(IOException|SecurityException ignored){}
                }
                // An incomplete or unrelated installation can still contain a separate, complete client.
                if(data && (executable || buildInfo))children.removeIf(child ->
                        "Data".equalsIgnoreCase(child.getName()) || "Interface".equalsIgnoreCase(child.getName()));
                if(entry.depth>=maxDepth){if(!children.isEmpty())result.limited=true;continue;}
                children.sort(Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
                for(File child:children) {
                    if(queue.size()>=maxNodes){result.limited=true;break;}
                    queue.add(new Entry(child,entry.depth+1));
                }
            } catch(IOException|SecurityException|DirectoryIteratorException ignored){}
        }
        return result;
    }
}
