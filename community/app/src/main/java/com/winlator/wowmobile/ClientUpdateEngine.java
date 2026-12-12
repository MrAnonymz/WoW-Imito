package com.winlator.wowmobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;

/** Bounded-memory updater. No graphics/runtime dependencies, timers or game hooks. */
public final class ClientUpdateEngine {
    public interface Cancel {boolean cancelled();}
    public interface Progress {
        void report(String phase,long done,long total,String file);
        default void files(int completed,int total){}
    }
    public interface Connections {HttpURLConnection open(URL url)throws IOException;}
    public interface Space {long available(File root);}
    public interface Equivalence {boolean same(String path,String expected,String actual);}
    public static final class RetryableUpdateException extends IOException {
        RetryableUpdateException(String message){super(message);}
    }
    public static final long RESERVE=256L*1024*1024;
    private final Cancel cancel;private final Progress progress;private final Connections connections;private final Space space;private final Equivalence equivalent;
    private final File root,state;private Properties verified;
    private String hashingPath;
    private long hashingBase,hashingTotal;
    public ClientUpdateEngine(File root,File state,Cancel cancel,Progress progress,Connections connections,Space space,Equivalence equivalent)throws IOException{
        if(Files.isSymbolicLink(root.toPath())||Files.isSymbolicLink(state.toPath()))throw new IOException("Unsafe update folder.");
        this.root=root.getCanonicalFile();this.state=state.getCanonicalFile();this.cancel=cancel;this.progress=progress;this.connections=connections;this.space=space;this.equivalent=equivalent;
        mkdir(this.state);verified=load(new File(this.state,"verified.properties"));
    }
    public static final class Plan {
        public final ClientUpdateManifest manifest;public final List<ClientUpdateManifest.Entry> changed;public final long bytes,extraSpace;
        Plan(ClientUpdateManifest m,List<ClientUpdateManifest.Entry> c,long bytes,long extra){manifest=m;changed=Collections.unmodifiableList(c);this.bytes=bytes;extraSpace=extra;}
    }
    /** Reuse checks made by the original installer; each stamp is still matched
     * against the current manifest hash, exact size and modification time. */
    public void seedVerified(String provider,Properties stamps) {
        for(String path:stamps.stringPropertyNames()) {
            String stamp=stamps.getProperty(path);
            if(stamp.matches("[a-f0-9]{64}:[0-9]+:[0-9]+"))
                verified.putIfAbsent(provider+":"+path.toLowerCase(Locale.ROOT),stamp);
        }
    }
    public Plan scan(ClientUpdateManifest manifest)throws IOException{
        return scan(manifest, false);
    }
    public Plan scan(ClientUpdateManifest manifest, boolean verifyContents)throws IOException{
        ClientUpdateManifest.Resolver paths=new ClientUpdateManifest.Resolver(root);
        List<ClientUpdateManifest.Entry> changes=new ArrayList<>();long bytes=0,extra=0,done=0,total=0;
        for(ClientUpdateManifest.Entry entry:manifest.files)total+=entry.size;
        int scanned=0;progress.files(0,manifest.files.size());
        for(ClientUpdateManifest.Entry entry:manifest.files){
            check();File target=paths.resolve(entry.path);String key=manifest.provider+":"+entry.path.toLowerCase(Locale.ROOT);
            boolean good=false;
            if(target.isFile()&&target.length()==entry.size){
                String stamp=entry.hash+":"+target.length()+":"+target.lastModified();
                if(!verifyContents && stamp.equals(verified.getProperty(key)))good=true;
                else {
                    progress.report("verifying",done,total,entry.path);
                    hashingPath=entry.path;hashingBase=done;hashingTotal=total;
                    String actual;
                    try { actual=fileHash(target,entry); } finally { hashingPath=null; }
                    good=actual.equals(entry.hash)||equivalent.same(entry.path,entry.hash,actual);
                    if(good)verified.setProperty(key,stamp);
                }
            }
            if(!good){
                // The download worker rescans the queued manifest. It must not
                // reuse a stamp for content the foreground check found damaged.
                verified.remove(key);
                changes.add(entry);bytes=Math.addExact(bytes,entry.size);extra=Math.max(extra,entry.size);
            }
            done+=entry.size;progress.files(++scanned,manifest.files.size());progress.report("verifying",done,total,entry.path);
        }
        save(new File(state,"verified.properties"),verified);
        if(changes.isEmpty())write(new File(state,"previous.json"),manifest.json.getBytes(StandardCharsets.UTF_8));
        return new Plan(manifest,changes,bytes,extra+RESERVE);
    }
    public static boolean incomplete(File root){return new File(root,".imito-update/pending.properties").exists();}
    public static String pendingProvider(File root)throws IOException{return load(new File(root,".imito-update/pending.properties")).getProperty("provider","");}
    /** Streaming stages one changed file at a time. The durable marker blocks Play
     * across interruption between files; complete files replace atomically. */
    public void apply(Plan plan)throws IOException{
        check();ClientUpdateManifest.Resolver paths=new ClientUpdateManifest.Resolver(root);
        File staging=paths.resolve(".imito-update");mkdir(staging);
        File marker=paths.resolve(".imito-update/pending.properties");
        if(marker.exists()&&!plan.manifest.provider.equals(load(marker).getProperty("provider")))throw new IOException("Finish the previous client's update first.");
        // Check actual remaining staging space before any client file is changed.
        long need=0;for(ClientUpdateManifest.Entry entry:plan.changed){File part=paths.resolve(".imito-update/"+entry.hash+".part");need=Math.max(need,Math.max(0,entry.size-(part.isFile()?Math.min(part.length(),entry.size):0)));}
        requireSpace(need);
        Properties transaction=new Properties();transaction.setProperty("provider",plan.manifest.provider);transaction.setProperty("fingerprint",plan.manifest.fingerprint);
        save(marker,transaction);
        write(new File(state,"pending.json"),plan.manifest.json.getBytes(StandardCharsets.UTF_8));
        Map<String,ClientUpdateManifest.Entry> previous=new HashMap<>();
        File old=new File(state,"previous.json");
        if(old.isFile())try{ClientUpdateManifest prior=ClientUpdateManifest.parse(plan.manifest.provider,read(old,4*1024*1024),source(plan.manifest));for(ClientUpdateManifest.Entry e:prior.files)previous.put(e.path.toLowerCase(Locale.ROOT),e);}catch(IOException ignored){}
        long done=0;int uncheckpointed=0;long checkpointAt=System.nanoTime();
        int completed=plan.manifest.files.size()-plan.changed.size();
        progress.files(completed,plan.manifest.files.size());
        try {
        for(ClientUpdateManifest.Entry entry:plan.changed){
            check();File target=paths.resolve(entry.path),part=paths.resolve(".imito-update/"+entry.hash+".part");
            requireSpace(Math.max(0,entry.size-(part.isFile()?Math.min(part.length(),entry.size):0)));
            stage(plan.manifest,entry,previous.get(entry.path.toLowerCase(Locale.ROOT)),target,part,done,plan.bytes);
            // Keep completed download progress while verifying this staged file.
            check();progress.report("installing",done+entry.size,plan.bytes,entry.path);
            if(part.length()!=entry.size||!fileHash(part,entry).equals(entry.hash)){Files.deleteIfExists(part.toPath());throw new IOException("Update checksum mismatch. Resume to download the file again.");}
            // Resolve once more immediately before replacing to reject changed links.
            target=paths.resolve(entry.path);mkdir(target.getParentFile());
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            verified.setProperty(plan.manifest.provider+":"+entry.path.toLowerCase(Locale.ROOT),entry.hash+":"+target.length()+":"+target.lastModified());
            // Stamps only avoid rehashing; they are not the completion marker.
            // Keep each file durable, but do not rewrite/fsync the growing whole
            // cache thousands of times. After process death, unrecorded files
            // are rehashed locally, never accepted unchecked or downloaded again.
            if(++uncheckpointed>=64 || System.nanoTime()-checkpointAt>=5_000_000_000L){
                save(new File(state,"verified.properties"),verified);uncheckpointed=0;checkpointAt=System.nanoTime();
            }
            done+=entry.size;progress.files(++completed,plan.manifest.files.size());progress.report("downloading",done,plan.bytes,entry.path);
        }
        } finally {
            // Best effort on pause/failure. A lost cache entry costs a local hash;
            // pending.properties still prevents launching an incomplete client.
            if(uncheckpointed>0)try{save(new File(state,"verified.properties"),verified);}catch(IOException ignored){}
        }
        check();write(new File(state,"previous.json"),plan.manifest.json.getBytes(StandardCharsets.UTF_8));
        Files.deleteIfExists(new File(state,"pending.json").toPath());
        Files.delete(marker.toPath());
        // Only updater-owned .part files, never arbitrary contents or client files.
        File[] leftovers=staging.listFiles();if(leftovers!=null)for(File f:leftovers)if(f.getName().matches("(?:(?:octo-)?[a-f0-9]{64}|xxh64f?-[a-f0-9]{16}|xxh32-[a-f0-9]{8})\\.part")&&!Files.isSymbolicLink(f.toPath()))Files.deleteIfExists(f.toPath());
    }
    private static URL source(ClientUpdateManifest m)throws IOException{
        if(m.provider.equals(ClientUpdateManifest.EPOCH))return new URL("https://updates.project-epoch.org/api/manifest");
        if(m.provider.equals(ClientUpdateManifest.COA))return new URL("https://launcher-api.coa-development.org/downloads/client/latest.json");
        // The private source is supplied by the existing encrypted configuration;
        // prior chunk reuse is only available for the public chunked providers.
        throw new IOException("No chunk history for this provider.");
    }
    private void stage(ClientUpdateManifest manifest,ClientUpdateManifest.Entry entry,ClientUpdateManifest.Entry old,File target,File part,long done,long total)throws IOException{
        if(part.exists()&&part.length()>entry.size)Files.delete(part.toPath());
        if(entry.chunks.isEmpty()) { transfer(manifest,entry,part,part.isFile()?part.length():0,entry.size,done,total,false);return; }
        Map<String,ClientUpdateManifest.Chunk> reusable=new HashMap<>();
        if(old!=null&&target.isFile()&&target.length()==old.size)for(ClientUpdateManifest.Chunk c:old.chunks)reusable.put(c.hash+":"+c.size,c);
        try(RandomAccessFile output=new RandomAccessFile(part,"rw")){
            for(ClientUpdateManifest.Chunk chunk:entry.chunks){
                check();
                if(output.length()>=chunk.offset+chunk.size&&hash(part,chunk.offset,chunk.size).equals(chunk.hash))continue;
                output.setLength(chunk.offset);output.seek(chunk.offset);
                ClientUpdateManifest.Chunk reuse=reusable.get(chunk.hash+":"+chunk.size);
                // On the first app update no older manifest may be cached yet.
                // Equal chunks at the new offset can still be reused safely.
                if(reuse==null && target.isFile() && target.length()>=chunk.offset+chunk.size &&
                        hash(target,chunk.offset,chunk.size).equals(chunk.hash))reuse=chunk;
                if(reuse!=null&&hash(target,reuse.offset,reuse.size).equals(chunk.hash)){
                    try(RandomAccessFile input=new RandomAccessFile(target,"r")){input.seek(reuse.offset);copy(input,output,chunk.size,done+chunk.offset,total,entry.path);}
                }else{
                    // Close no file handles across atomic replacement; this handle
                    // stays confined to staging and the network writes at its offset.
                    try{transfer(manifest,entry,part,chunk.offset,chunk.offset+chunk.size,done,total,true);}
                    catch(NoRanges e){output.setLength(0);transfer(manifest,entry,part,0,entry.size,done,total,false);return;}
                }
                if(!hash(part,chunk.offset,chunk.size).equals(chunk.hash)){output.setLength(chunk.offset);throw new IOException("Update part checksum mismatch. Resume to retry.");}
                output.getFD().sync();progress.report("downloading",done+chunk.offset+chunk.size,total,entry.path);
            }
            output.setLength(entry.size);output.getFD().sync();
        }
    }
    private static final class NoRanges extends IOException {}
    private void transfer(ClientUpdateManifest manifest,ClientUpdateManifest.Entry entry,File part,long from,long end,long done,long total,boolean chunk)throws IOException{
        if(from==end){if(!part.exists())try(FileOutputStream ignored=new FileOutputStream(part)){}return;}
        HttpURLConnection connection=open(entry.url,manifest.hosts,from,end,from>0||chunk);
        try{
            int status=connection.getResponseCode();long start=from;
            if(status==200){if(chunk)throw new NoRanges();start=0;end=entry.size;}
            else if(status==206){
                Matcher r=Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(Objects.toString(connection.getHeaderField("Content-Range"),""));
                if(!r.matches()||!r.group(1).equals(Long.toString(from))||!r.group(2).equals(Long.toString(end-1))||!r.group(3).equals(Long.toString(entry.size)))throw new IOException("Incorrect update byte range.");
            }else if(status==408||status==429||status>=500&&status<=599)
                throw new RetryableUpdateException("Update server is temporarily unavailable.");
            else throw new IOException("Update server returned HTTP "+status+".");
            String encoding=connection.getHeaderField("Content-Encoding");if(encoding!=null&&!encoding.equalsIgnoreCase("identity"))throw new IOException("Unexpected update encoding.");
            long length=connection.getContentLengthLong();if(length>=0&&length!=end-start)throw new IOException("Incorrect update response size.");
            // A server may ignore Range and restart a staged file. Truncation
            // reclaims its old bytes, so only the net growth needs extra space.
            requireSpace(Math.max(0,end-(part.isFile()?part.length():0)));
            try(InputStream input=connection.getInputStream();RandomAccessFile output=new RandomAccessFile(part,"rw")){
                output.setLength(start);output.seek(start);copy(input,output,end-start,done+start,total,entry.path);output.getFD().sync();
                if(input.read()!=-1)throw new IOException("Excess update data.");
            }
        }finally{connection.disconnect();}
    }
    private void copy(Object input,RandomAccessFile output,long length,long done,long total,String path)throws IOException{
        byte[] buffer=new byte[256*1024];long copied=0,spaceCheck=0;
        while(copied<length){check();if(copied>=spaceCheck){requireSpace(0);spaceCheck=copied+8*1024*1024;}
            int n=input instanceof RandomAccessFile?((RandomAccessFile)input).read(buffer,0,(int)Math.min(buffer.length,length-copied)):((InputStream)input).read(buffer,0,(int)Math.min(buffer.length,length-copied));
            if(n<0)throw new RetryableUpdateException("Update transfer interrupted.");if(n==0)continue;output.write(buffer,0,n);copied+=n;progress.report("downloading",done+copied,total,path);
        }
    }
    public String fetch(URL address,Set<String> hosts,int limit)throws IOException{
        HttpURLConnection c=open(address,hosts,0,0,false);try{
            requireManifestResponse(c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1){check();if(out.size()+n>limit)throw new IOException("Update list is too large.");out.write(b,0,n);}
                if(OctoClient.MANIFEST.equals(address.toString()))return OctoClient.envelope(out.toByteArray());
                if(TriumvirateClient.encryptedSource(address))return TriumvirateClient.decode(out.toByteArray());
                return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    /** Large manifests go to disk, with bounded memory, timeouts and cancellation. */
    void fetchFile(URL address,Set<String> hosts,File target,long limit)throws IOException {
        HttpURLConnection c=open(address,hosts,0,0,false);
        File part=new File(target.getPath()+".fetch");
        try {
            requireManifestResponse(c.getResponseCode());
            long length=c.getContentLengthLong(),done=0;
            if(length>limit)throw new IOException("Update list is too large.");
            try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(part)){
                byte[] b=new byte[65536];int n;
                while((n=in.read(b))!=-1){check();done+=n;if(done>limit)throw new IOException("Update list is too large.");out.write(b,0,n);progress.report("checking",done,Math.max(0,length),"Downloading update list...");}
                if(length>=0&&done!=length)throw new RetryableUpdateException("Update list transfer interrupted.");out.getFD().sync();
            }
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{c.disconnect();Files.deleteIfExists(part.toPath());}
    }
    private static void requireManifestResponse(int status)throws IOException {
        if(status==408||status==429||status>=500&&status<=599)throw new RetryableUpdateException("Update server is temporarily unavailable.");
        if(status!=200)throw new IOException("Update check failed (HTTP "+status+").");
    }
    /** Provider-specific archives still use the same checked HTTP range transport. */
    void downloadVerified(ClientUpdateManifest manifest,ClientUpdateManifest.Entry entry,File part,long done,long total)throws IOException {
        if(part.isFile()&&part.length()==entry.size&&fileHash(part,entry).equals(entry.hash))return;
        if(part.isFile()&&part.length()>=entry.size)Files.delete(part.toPath());
        stage(manifest,entry,null,part,part,done,total);
        check();
        if(part.length()!=entry.size||!fileHash(part,entry).equals(entry.hash)){
            Files.deleteIfExists(part.toPath());throw new IOException("Update checksum mismatch. Resume to retry.");
        }
    }
    private HttpURLConnection open(URL address,Set<String> hosts,long start,long end,boolean range)throws IOException{
        for(int i=0;i<5;i++){
            check();ClientUpdateManifest.validateUrl(address,hosts);HttpURLConnection c=connections.open(address);
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(20000);c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("User-Agent","WoW-Imito-Updater/1.0");
            if(range)c.setRequestProperty("Range","bytes="+start+"-"+(end-1));
            int code;try{code=c.getResponseCode();}catch(IOException e){c.disconnect();throw e;}
            if(code!=301&&code!=302&&code!=303&&code!=307&&code!=308)return c;
            String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("Invalid update redirect.");address=new URL(address,location);
        }throw new IOException("Too many update redirects.");
    }
    private String hash(File file,long start,long length)throws IOException{
        try{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(RandomAccessFile in=new RandomAccessFile(file,"r")){
            in.seek(start);byte[] buffer=new byte[256*1024];long processed=0,next=4*1024*1024;while(length>0){check();int n=in.read(buffer,0,(int)Math.min(length,buffer.length));if(n<0)throw new EOFException("Client file changed during verification.");digest.update(buffer,0,n);length-=n;processed+=n;
                if(hashingPath!=null&&processed>=next){progress.report("verifying",hashingBase+processed,hashingTotal,hashingPath);next=processed+4*1024*1024;}}}
            return ClientUpdateManifest.hex(digest.digest());
        }catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    private String fileHash(File file,ClientUpdateManifest.Entry entry)throws IOException {
        if(entry.octo!=null)return entry.octo.verify(file,this::readVerificationRange,processed->{
            check();if(hashingPath!=null)progress.report("verifying",hashingBase+processed,hashingTotal,hashingPath);
        })?entry.hash:"octo-checksum-mismatch";
        if(entry.hash.startsWith("b3-"))return "b3-"+RebuffedArchive.fileHash(file.getAbsolutePath());
        if(entry.hash.startsWith("xxh32-")) {
            ClientXxHash32 hash=new ClientXxHash32();long processed=0,next=4*1024*1024;
            try(InputStream in=new FileInputStream(file)) {
                byte[] buffer=new byte[256*1024];int n;
                while((n=in.read(buffer))!=-1){check();hash.update(buffer,0,n);processed+=n;
                    if(hashingPath!=null&&processed>=next){progress.report("verifying",hashingBase+processed,hashingTotal,hashingPath);next=processed+4*1024*1024;}}
            }
            return "xxh32-"+hash.hex();
        }
        boolean rounded64=entry.hash.startsWith("xxh64f-");
        if(!rounded64&&!entry.hash.startsWith("xxh64-"))return hash(file,0,file.length());
        ClientXxHash64 hash=new ClientXxHash64();long processed=0,next=4*1024*1024;
        try(InputStream in=new FileInputStream(file)) {
            byte[] buffer=new byte[256*1024];int n;
            while((n=in.read(buffer))!=-1){check();hash.update(buffer,0,n);processed+=n;
                if(hashingPath!=null&&processed>=next){progress.report("verifying",hashingBase+processed,hashingTotal,hashingPath);next=processed+4*1024*1024;}}
        }
        if(rounded64)return "xxh64f-"+String.format(Locale.ROOT,"%016x",Double.doubleToLongBits(new java.math.BigInteger(hash.hex(),16).doubleValue()));
        return "xxh64-"+hash.hex();
    }
    private byte[] readVerificationRange(URL address,long start,int count,long size)throws IOException {
        if(start<0||count<0||count>8*1024*1024||start>size-count)throw new IOException("Invalid update verification range.");
        HttpURLConnection c=open(address,Collections.singleton("dl.octowow.st"),start,start+count,true);
        try {
            String range="bytes "+start+"-"+(start+count-1)+"/"+size;
            if(c.getResponseCode()!=206||!range.equals(c.getHeaderField("Content-Range")))throw new IOException("Update server did not provide the required verification range.");
            byte[] data=new byte[count];int offset=0;
            try(InputStream in=c.getInputStream()) {
                while(offset<count){check();int n=in.read(data,offset,Math.min(65536,count-offset));if(n<0)throw new EOFException("Update verification interrupted.");offset+=n;}
                if(in.read()!=-1)throw new IOException("Update verification range is too large.");
            }
            return data;
        }finally{c.disconnect();}
    }
    private void requireSpace(long extra)throws IOException{if(space.available(root)<extra+RESERVE)throw new IOException(String.format(Locale.ROOT,"Not enough storage for this update. Need %.2f GiB free.",(extra+RESERVE)/1073741824.0));}
    private void check()throws InterruptedIOException{if(cancel.cancelled()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Update paused.");}
    static void mkdir(File f)throws IOException{if(Files.isSymbolicLink(f.toPath())||(!f.isDirectory()&&!f.mkdirs()))throw new IOException("Cannot create update folder.");}
    static String read(File f,int max)throws IOException{if(!f.isFile()||Files.isSymbolicLink(f.toPath())||f.length()>max)throw new IOException("Invalid update state.");return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);}
    static Properties load(File f)throws IOException{Properties p=new Properties();if(f.exists()){if(Files.isSymbolicLink(f.toPath())||f.length()>4*1024*1024)throw new IOException("Invalid update state.");try(InputStream in=new FileInputStream(f)){p.load(in);}}return p;}
    static void save(File f,Properties p)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();p.store(out,null);write(f,out.toByteArray());}
    static void write(File f,byte[] bytes)throws IOException{mkdir(f.getParentFile());if(Files.isSymbolicLink(f.toPath()))throw new IOException("Unsafe update state.");Path temp=Files.createTempFile(f.getParentFile().toPath(),".imito-state-",".tmp");try{
        try(FileOutputStream out=new FileOutputStream(temp.toFile())){out.write(bytes);out.getFD().sync();}Files.move(temp,f.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }finally{Files.deleteIfExists(temp);}}
}
