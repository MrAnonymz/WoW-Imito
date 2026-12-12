package com.winlator.wowmobile;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Rebuffed's per-entry CDN protocol. All work happens before Wine/game startup.
 * An archive is copied and changed off to the side; only a closed, verified MPQ
 * replaces the original. The durable marker prevents launching mixed versions. */
final class RebuffedUpdate {
    static final String PROVIDER="wrath-rebuffed";
    static final String BASE="https://rebuffed.gamefreedom.org/";
    static final Set<String> HOSTS=Collections.singleton("rebuffed.gamefreedom.org");
    static final class Root {
        final String line,channel,version,dll;final List<String> archives;
        Root(String line)throws IOException {
            String[] f=line.trim().split("\\|",-1);
            if(f.length!=4||!f[0].matches("live|ptr")||!f[1].matches("[a-f0-9]{32}"))throw new IOException("Unsupported Rebuffed update list.");
            channel=f[0];version=f[1];dll=f[3];this.line=line.trim();
            if(!dll.equals(channel.equals("ptr")?"rebuffed-ptr.dll":"rebuffed.dll"))throw new IOException("Invalid Rebuffed component.");
            archives=Arrays.asList(f[2].split(",",-1));Set<String> seen=new HashSet<>();
            if(archives.size()<1||archives.size()>12)throw new IOException("Invalid Rebuffed archive list.");
            for(String a:archives)if(!a.matches(channel.equals("ptr")?"rebuffed-ptr(?:-[a-z0-9-]+)?\\.mpq":"rebuffed(?:-[a-z0-9-]+)?\\.mpq")||!seen.add(a))throw new IOException("Invalid Rebuffed archive name.");
        }
    }
    static Root select(File root,String remote)throws IOException {
        String channel="live";File local=new File(root,".version");
        if(local.isFile())channel=new Root(ClientUpdateEngine.read(local,8192).split("\\r?\\n")[0]).channel;
        else if(!new File(root,"rebuffed.dll").isFile()&&new File(root,"rebuffed-ptr.dll").isFile())channel="ptr";
        Root selected=null;
        for(String line:remote.split("\\r?\\n"))if(!line.trim().isEmpty()){
            Root candidate=new Root(line);if(candidate.channel.equals(channel)){if(selected!=null)throw new IOException("Duplicate Rebuffed channel.");selected=candidate;}
        }
        if(selected==null)throw new IOException("The client's update channel is unavailable.");return selected;
    }
    static boolean current(File folder,Root remote)throws IOException {
        if(ClientUpdateEngine.incomplete(folder)||new File(folder,".rebuffed-update-incomplete").exists()||new File(folder,".version-pending").exists())return false;
        File f=new File(folder,".version");if(!f.isFile())return false;
        Root local=new Root(ClientUpdateEngine.read(f,8192).split("\\r?\\n")[0]);
        return local.line.equals(remote.line);
    }
    static final class Entry {
        final String path,hash,archive;final long size;
        Entry(String line,Root version)throws IOException {
            String[] f=line.split("\\|",-1);
            if(f.length!=5)throw new IOException("Invalid Rebuffed update entry.");
            path=f[1].isEmpty()?f[0]:f[1]+"/"+f[0];hash=f[3];archive=f[4];
            ClientUpdateManifest.validatePath(path);
            if(!hash.matches("[a-f0-9]{32}")||path.length()>1024||path.indexOf('|')>=0)throw new IOException("Invalid Rebuffed update checksum.");
            try{size=Long.parseLong(f[2]);}catch(NumberFormatException e){throw new IOException("Invalid Rebuffed update size.");}
            if(size<0||size>ClientUpdateManifest.MAX_FILE||archive.isEmpty()&&!path.equals(version.dll)||!archive.isEmpty()&&!version.archives.contains(archive))throw new IOException("Unsupported Rebuffed update component.");
            if(!archive.isEmpty()&&Arrays.asList("checksum","(listfile)","(attributes)","(signature)","signaturefile").contains(path.toLowerCase(Locale.ROOT)))throw new IOException("Reserved archive entry in update.");
        }
    }
    static final class Plan {
        final Root version;final File list;final List<Entry> changed;final long bytes,space;
        Plan(Root v,File list,List<Entry> changed,long bytes,long space){version=v;this.list=list;this.changed=changed;this.bytes=bytes;this.space=space;}
    }
    private final File root,state;private final ClientUpdateEngine engine;
    private final ClientUpdateEngine.Cancel cancel;private final ClientUpdateEngine.Progress progress;
    RebuffedUpdate(File root,File state,ClientUpdateEngine engine,ClientUpdateEngine.Cancel cancel,ClientUpdateEngine.Progress progress){this.root=root;this.state=state;this.engine=engine;this.cancel=cancel;this.progress=progress;}
    private void check()throws IOException{if(cancel.cancelled()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Update paused.");}
    private File resolve(String path)throws IOException{return ClientUpdateManifest.resolve(root,path);}
    private interface Row {void read(Entry e)throws IOException;}
    private void rows(File list,Root v,Row callback)throws IOException {
        // The live catalog has almost 300,000 names. Validate uniqueness one
        // archive at a time so its keys need not coexist with the whole plan.
        List<String> groups=new ArrayList<>(v.archives);
        groups.add("");
        long[] bytes={0};
        int matched=0, lines=0;
        for(String group:groups) {
            Set<String> seen=new HashSet<>();
            lines=groupRows(list,v,group,e->{
                if(!seen.add(e.path.toLowerCase(Locale.ROOT)))throw new IOException("Duplicate archive entry.");
                if((bytes[0]+=e.size)>128L*1024*1024*1024)throw new IOException("Update list exceeds client size limit.");
                callback.read(e);
            });
            if(seen.isEmpty() || group.isEmpty() && seen.size()!=1)throw new IOException("Incomplete Rebuffed update list.");
            matched+=seen.size();
        }
        // An unexpected archive or a malformed row must never be silently skipped.
        if(matched!=lines)throw new IOException("Unknown component in Rebuffed update list.");
    }
    private int groupRows(File list,Root version,String group,Row callback)throws IOException {
        int count=0;
        String suffix="|"+group;
        try(BufferedReader in=Files.newBufferedReader(list.toPath(),StandardCharsets.UTF_8)) {
            String line;
            while((line=in.readLine())!=null) {
                check();
                if(line.length()>4096 || ++count>500000)throw new IOException("Invalid update list size.");
                if(line.endsWith(suffix))callback.read(new Entry(line,version));
            }
        }
        return count;
    }
    private File loadList(Root version)throws IOException {
        File list=new File(state,"rebuffed-files.txt"),stamp=new File(state,"rebuffed-list.properties");Properties props=ClientUpdateEngine.load(stamp);
        if(!list.isFile()||!version.line.equals(props.getProperty("root"))||!RebuffedArchive.fileHash(list.getAbsolutePath()).equals(props.getProperty("hash"))) {
            engine.fetchFile(new URL(BASE+".version-"+version.channel),HOSTS,list,64L*1024*1024);
            Root after=select(root,engine.fetch(new URL(BASE+".version"),HOSTS,8192));
            if(!after.line.equals(version.line))throw new IOException("The server published another update. Please try again.");
            props.clear();props.setProperty("root",version.line);props.setProperty("hash",RebuffedArchive.fileHash(list.getAbsolutePath()));ClientUpdateEngine.save(stamp,props);
        }
        return list;
    }
    boolean currentVerified(Root version)throws IOException {
        if(!current(root,version))return false;
        // A copied/partially repaired client can carry the current version stamp
        // with an older DLL. Validate the small executable component, without
        // rehashing gigabytes of archives on every Play or touching game settings.
        check();
        File stamp=new File(state,"rebuffed-list.properties");Properties props=ClientUpdateEngine.load(stamp);
        if(!version.line.equals(props.getProperty("root")) || !version.dll.equals(props.getProperty("componentPath")) ||
                !props.getProperty("componentHash","").matches("[a-f0-9]{32}") ||
                !props.getProperty("componentSize","").matches("[0-9]{1,12}")) {
            File list=loadList(version);props=ClientUpdateEngine.load(stamp);
            final Entry[] component={null};
            rows(list,version,e->{if(e.archive.isEmpty())component[0]=e;});
            props.setProperty("componentPath",component[0].path);
            props.setProperty("componentHash",component[0].hash);
            props.setProperty("componentSize",Long.toString(component[0].size));
            ClientUpdateEngine.save(stamp,props);
        }
        // Private verified descriptor cache avoids parsing the full 30+ MB file
        // list on every launch. The actual DLL is still hashed every time.
        File module=resolve(version.dll);
        boolean matches=componentMatches(module,Long.parseLong(props.getProperty("componentSize")),props.getProperty("componentHash"));
        for(String name:version.archives){File archive=resolve("Data/"+name);if(!archive.isFile()||archive.length()==0)return false;}
        return matches;
    }
    private static boolean componentMatches(File module,long size,String expected)throws IOException {
        if(!module.isFile() || module.length()!=size)return false;
        if(expected.equals(RebuffedArchive.fileHash(module.getAbsolutePath())))return true;
        File original=PublicClientPerformance.originalRebuffedComponent(module);
        return original!=null && expected.equals(RebuffedArchive.fileHash(original.getAbsolutePath()));
    }
    Plan prepare(Root version)throws IOException {
        discardAbandonedCopy();
        File list=loadList(version);
        // Validate all paths before opening or changing any client archive.
        rows(list,version,e->{});
        List<Entry> changed=new ArrayList<>();long[] bytes={0},space={0};
        List<String> groups=new ArrayList<>(version.archives);groups.add("");
        for(String group:groups){check();progress.report("verifying",0,0,"Checking "+(group.isEmpty()?"game component":group)+"...");
            if(group.isEmpty()){
                groupRows(list,version,group,e->{File f=resolve(e.path);if(!componentMatches(f,e.size,e.hash)){changed.add(e);bytes[0]+=e.size;space[0]=Math.max(space[0],e.size);}});continue;
            }
            File archive=resolve("Data/"+group);if(!archive.isFile())throw new IOException("A required game archive is missing. Add a complete client first.");
            int before=changed.size();long[] extra={0};
            try(RebuffedArchive mpq=new RebuffedArchive(archive,false)) {
                Map<String,String> known=new HashMap<>();File record=new File(state,"rebuffed-record.txt");
                long recordSize=mpq.size("checksum");
                if(recordSize>0&&recordSize<=32*1024*1024){mpq.extract("checksum",record);
                    try(BufferedReader in=Files.newBufferedReader(record.toPath(),StandardCharsets.UTF_8)){
                        String line;while((line=in.readLine())!=null){int split=line.lastIndexOf(' ');if(split>0&&line.substring(split+1).matches("[a-f0-9]{32}"))known.put(line.substring(0,split).replace('\\','/').toLowerCase(Locale.ROOT),line.substring(split+1));}
                    }finally{Files.deleteIfExists(record.toPath());}
                }
                groupRows(list,version,group,e->{
                    long size=mpq.size(e.path);boolean same=size==e.size;
                    if(same){String hash=known.get(e.path.toLowerCase(Locale.ROOT));if(hash==null){progress.report("verifying",0,0,"Verifying "+group+"...");hash=mpq.hash(e.path);}same=e.hash.equals(hash);}
                    if(!same){changed.add(e);bytes[0]+=e.size;extra[0]+=e.size;}
                });
            }
            // Staging one archive preserves the working copy even if Android kills us.
            if(changed.size()>before)space[0]=Math.max(space[0],archive.length()+extra[0]*2+32L*1024*1024);
        }
        return new Plan(version,list,changed,bytes[0],space[0]+ClientUpdateEngine.RESERVE);
    }
    void apply(Plan plan)throws IOException {
        check();File staging=resolve(".imito-update");ClientUpdateEngine.mkdir(staging);
        File marker=resolve(".imito-update/pending.properties");
        if(marker.exists()&&!PROVIDER.equals(ClientUpdateEngine.load(marker).getProperty("provider")))throw new IOException("Finish the previous update first.");
        // Our abandoned archive copy is never a source of truth after interruption.
        File copy=resolve(".imito-update/rebuffed-stage.mpq");
        if(copy.exists())throw new IOException("An unexpected staged archive already exists.");
        if(root.getUsableSpace()<plan.space)throw new IOException(String.format(Locale.ROOT,"Not enough storage for this update. Need %.2f GiB free.",plan.space/1073741824.0));
        Properties tx=new Properties();tx.setProperty("provider",PROVIDER);tx.setProperty("fingerprint",plan.version.version);ClientUpdateEngine.save(marker,tx);
        ClientUpdateManifest transport=new ClientUpdateManifest(PROVIDER,plan.version.version,"{}",Collections.emptyList(),HOSTS);
        long done=0;
        for(String group:plan.version.archives){
            List<Entry> work=new ArrayList<>();for(Entry e:plan.changed)if(e.archive.equals(group))work.add(e);if(work.isEmpty())continue;
            File archive=resolve("Data/"+group);
            copyArchive(archive,copy);
            try(RebuffedArchive mpq=new RebuffedArchive(copy,true)){
                for(Entry e:work){check();File data=download(transport,e,done,plan.bytes);mpq.put(e.path,data);done+=e.size;progress.report("installing",done,plan.bytes,"Installing "+group+"...");}
                File record=new File(state,"rebuffed-record.txt");
                try(BufferedWriter out=Files.newBufferedWriter(record.toPath(),StandardCharsets.UTF_8)){
                    groupRows(plan.list,plan.version,group,e->out.write(e.path+" "+e.hash+"\r\n"));
                }
                mpq.put("checksum",record);Files.delete(record.toPath());
            }
            sync(copy);
            try(RebuffedArchive verify=new RebuffedArchive(copy,false)){
                for(Entry e:work){check();if(verify.size(e.path)!=e.size||!verify.hash(e.path).equals(e.hash))throw new IOException("Client archive failed verification. Resume to retry.");}
            }
            check();Files.move(copy.toPath(),archive.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            for(Entry e:work)Files.deleteIfExists(part(e).toPath());
        }
        for(Entry e:plan.changed)if(e.archive.isEmpty()){
            File data=download(transport,e,done,plan.bytes);check();File target=resolve(e.path);
            Files.move(data.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);done+=e.size;
        }
        // Commit the version only after all archives and the matching DLL exist.
        check();Root current=select(root,engine.fetch(new URL(BASE+".version"),HOSTS,8192));
        if(!current.line.equals(plan.version.line))throw new IOException("Another update is available. Resume to finish updating.");
        for(String pending:Arrays.asList(".version-pending",".version-pending-dll",".rebuffed-update-incomplete"))Files.deleteIfExists(resolve(pending).toPath());
        ClientUpdateEngine.write(resolve(".version"),(plan.version.line+"\n").getBytes(StandardCharsets.UTF_8));
        Files.delete(marker.toPath());progress.report("checking",plan.bytes,plan.bytes,"Update complete");
    }
    private File download(ClientUpdateManifest manifest,Entry e,long done,long total)throws IOException{
        File part=part(e);
        // Recover complete downloads made by the Windows updater, but never trust
        // a filename alone or append its potentially invalid partial response.
        File cacheDir=resolve(".cache"),cached=new File(cacheDir,e.hash);
        if(!part.exists()&&!Files.isSymbolicLink(cached.toPath())&&cached.isFile()&&cached.length()==e.size&&RebuffedArchive.fileHash(cached.getAbsolutePath()).equals(e.hash)){
            Files.copy(cached.toPath(),part.toPath());sync(part);
        }
        URL url=new URL(BASE+"cdn/"+e.hash.substring(0,2)+"/"+e.hash.substring(2,4)+"/"+e.hash);
        ClientUpdateManifest.Entry download=new ClientUpdateManifest.Entry(e.path,"b3-"+e.hash,e.size,url,Collections.emptyList());
        engine.downloadVerified(manifest,download,part,done,total);return part;
    }
    private void copyArchive(File from,File to)throws IOException{
        long expected=from.length(),modified=from.lastModified();
        try(InputStream in=new FileInputStream(from);FileOutputStream out=new FileOutputStream(to)){
            byte[] b=new byte[1024*1024];long done=0;int n;
            while((n=in.read(b))!=-1){check();out.write(b,0,n);done+=n;progress.report("installing",done,expected,"Preparing "+from.getName()+"...");}
            if(done!=expected||from.length()!=expected||from.lastModified()!=modified)throw new IOException("The client archive changed during the update.");out.getFD().sync();
        }
    }
    private File part(Entry e)throws IOException {
        File directory=resolve(".imito-update"),file=new File(directory,e.hash+".part");
        if(Files.isSymbolicLink(file.toPath()))throw new IOException("Unsafe update part.");return file;
    }
    private void discardAbandonedCopy()throws IOException {
        File marker=resolve(".imito-update/pending.properties");
        if(marker.isFile()&&PROVIDER.equals(ClientUpdateEngine.load(marker).getProperty("provider")))
            Files.deleteIfExists(resolve(".imito-update/rebuffed-stage.mpq").toPath());
    }
    private static void sync(File f)throws IOException{try(RandomAccessFile file=new RandomAccessFile(f,"rw")){file.getFD().sync();}}
}
