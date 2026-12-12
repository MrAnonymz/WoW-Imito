package com.winlator.wowmobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;

/** Streams into final files. Never creates a full ZIP or a second client copy. */
public final class PublicZipInstaller {
    public interface Listener {void progress(String phase,long done,long total,String file);}
    public interface FreeSpace {long available(File directory);}
    private static final long LIMIT=64L*1024*1024*1024, RESERVE=2L*1024*1024*1024;
    private final Listener listener;
    private final RemoteZipChannel.Cancellation cancellation;
    private final FreeSpace freeSpace;
    private File root, ledgerFile;
    private boolean unknownSize;
    private Properties ledger;
    private long written, lastProgress, remainingStorage;
    private Set<String> seen;
    public PublicZipInstaller(Listener listener,RemoteZipChannel.Cancellation cancellation){this(listener,cancellation,File::getUsableSpace);}
    public PublicZipInstaller(Listener listener,RemoteZipChannel.Cancellation cancellation,FreeSpace freeSpace){this.listener=listener;this.cancellation=cancellation;this.freeSpace=freeSpace;}
    public File install(File base,String link)throws IOException {
        return install(base,link,new File(base,"client"));
    }
    public File install(File base,String link,File destination)throws IOException {
        URL url=RemoteZipChannel.validate(link);
        if(!base.mkdirs() && !base.isDirectory())throw new IOException("Cannot create the download folder.");
        root=destination.getAbsoluteFile();
        if(!root.equals(root.getCanonicalFile()))throw new IOException("Invalid download folder.");
        mkdir(root);
        requireSpace(0); // Even an empty client still needs installation/cache headroom.
        File targetRecord=new File(base,"target.path");
        if(targetRecord.isFile() && !new String(Files.readAllBytes(targetRecord.toPath()),StandardCharsets.UTF_8).equals(root.getPath()))
            throw new IOException("The download folder changed. Remove the previous download before choosing another destination.");
        writeAtomic(targetRecord,root.getPath().getBytes(StandardCharsets.UTF_8));
        ArchiveIdentity identity=ArchiveIdentity.load(base,hash(link));
        ledgerFile=new File(base,"completed.properties");ledger=new Properties();
        if(ledgerFile.isFile())try(InputStream in=new FileInputStream(ledgerFile)){ledger.load(in);}
        seen=new HashSet<>();written=0;unknownSize=false;remainingStorage=0;lastProgress=0;
        listener.progress("checking",0,0,"1/4 - Connecting to the ZIP server");
        try(RemoteZipChannel remote=new RemoteZipChannel(url,cancellation,(step,bytes)->listener.progress("checking",0,0,
                step+(bytes>0?String.format(Locale.ROOT," - %.1f KiB received",bytes/1024.0):"")))) {
            try(ZipFile archive=ZipFile.builder().setSeekableByteChannel(remote).setIgnoreLocalFileHeader(true).get()) {
                List<ZipArchiveEntry> entries=Collections.list(archive.getEntriesInPhysicalOrder());
                if(entries.size()>100000)throw new IOException("The ZIP contains too many files.");
                long total=0, needed=0;Set<String> completed=new HashSet<>();
                ArchiveFingerprint fingerprint=new ArchiveFingerprint();
                int checked=0;
                for(ZipArchiveEntry e:entries) {
                    check();checked++;
                    listener.progress("checking",checked,entries.size(),"3/4 - Checking files "+checked+" / "+entries.size()+" - "+e.getName());
                    checkedPath(e.getName(),e.isDirectory());
                    fingerprint.add(e);
                    if(e.isDirectory())continue;
                    if(e.isUnixSymlink() || !archive.canReadEntryData(e) || e.getSize()<0 || e.getSize()>16L*1024*1024*1024)
                        throw new IOException("Unsupported ZIP entry. Use a single, unencrypted ZIP with regular game files.");
                    total+=e.getSize();if(total>LIMIT)throw new IOException("The unpacked client is too large.");
                }
                String archiveIdentity=fingerprint.finish();
                identity.verify(archiveIdentity);
                // Identity is checked before inspecting/replacing owned output.
                for(ZipArchiveEntry e:entries)if(!e.isDirectory()) {
                    if(complete(e.getName(),e.getSize(),e.getCrc()))completed.add(e.getName());else needed+=allocated(e.getSize());
                }
                listener.progress("checking",0,0,String.format(Locale.ROOT,"4/4 - Checking storage: %.2f GiB to unpack + 2 GiB reserve",needed/(1024.0*1024*1024)));
                requireSpace(needed);
                remainingStorage=needed;
                identity.save(archiveIdentity,"range");
                Properties planned=new Properties();
                for(ZipArchiveEntry e:entries)if(!e.isDirectory()&&!completed.contains(e.getName()))planned.setProperty(e.getName(),"pending");
                writeProperties(new File(base,"planned.properties"),planned);
                seen.clear();remote.extractionStarted();
                for(ZipArchiveEntry e:entries) {
                    check();File target=checkedPath(e.getName(),e.isDirectory());
                    if(e.isDirectory()){mkdir(target);continue;}
                    if(completed.contains(e.getName())){written+=e.getSize();progress(total,e.getName(),true);continue;}
                    try(InputStream in=archive.getInputStream(e)){extract(in,target,e.getName(),e.getSize(),e.getCrc(),total);}
                }
            }
        } catch(RemoteZipChannel.NoRanges unsupported) {
            StreamProof proof=null;
            if(identity.changedLink()||"range".equals(identity.mode)) {
                identity.requireComplete();
                proof=inspectStream(url);
                identity.verify(proof.fingerprint);
                proof.requireStableValidator();
            }
            // Explicit user policy: if exact size is unavailable, budget 20 GiB
            // (18 GiB client estimate plus 2 GiB installation reserve).
            listener.progress("checking",0,0,"Unpacked size unavailable. Checking a 20 GiB storage budget...");
            long saved=0;
            for(String name:ledger.stringPropertyNames()) {
                checkedPath(name,false);
                String[] fields=ledger.getProperty(name).split(":");
                try{if(fields.length==3 && complete(name,Long.parseLong(fields[0]),Long.parseLong(fields[1])))saved+=Long.parseLong(fields[0]);}
                catch(NumberFormatException ignored){}
            }
            try{requireSpace(Math.max(0,18L*1024*1024*1024-saved));}
            catch(IOException error){throw new IOException("Unpacked size unavailable. "+error.getMessage());}
            unknownSize=true;remainingStorage=0;
            listener.progress("downloading_unknown",0,0,"Size unavailable; storage check passed. Starting download...");
            StreamProof streamed=stream(url,proof,identity);
            identity.verify(streamed.fingerprint);
            identity.save(streamed.fingerprint,"stream",streamed.etag,streamed.length);
        }
        listener.progress("checking",written,written,"Download complete - recognising WoW 3.3.5a (12340)...");
        return PublicClientValidator.find(root);
    }
    private static long allocated(long size){return Math.max(4096,((size+4095)/4096)*4096);}
    private StreamProof stream(URL url,StreamProof proof,ArchiveIdentity identity)throws IOException {
        seen.clear();written=0;int count=0;
        ArchiveFingerprint fingerprint=new ArchiveFingerprint();
        String expectedEtag=proof==null?identity.streamEtag:proof.etag;
        HttpURLConnection connection=RemoteZipChannel.connect(url,null,expectedEtag.isEmpty()?null:expectedEtag,null);
        File pending=new File(ledgerFile.getParentFile(),"pending.path");
        try {
            if(connection.getResponseCode()!=200)throw new IOException("The ZIP link did not return a downloadable file.");
            if(proof!=null)proof.verifyResponse(connection);else identity.verifyStreamResponse(connection);
            String responseEtag=connection.getHeaderField("ETag");long responseLength=connection.getContentLengthLong();
            // Retain the old URL on an interrupted renewal. Every retry of a
            // replacement URL must prove itself again until extraction finishes.
            if(!identity.changedLink())identity.save(identity.fingerprint,"stream",responseEtag,responseLength);
            try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(connection.getInputStream(),131072))) {
                ZipEntry entry;
                while((entry=zip.getNextEntry())!=null) {
                    check();if(++count>100000)throw new IOException("The ZIP contains too many files.");
                    File target=checkedPath(entry.getName(),entry.isDirectory());
                    if(entry.isDirectory()){mkdir(target);zip.closeEntry();fingerprint.add(entry);continue;}
                    if(entry.getSize()>16L*1024*1024*1024)throw new IOException("A ZIP entry is too large.");
                    if(complete(entry.getName(),entry.getSize(),entry.getCrc())) {
                        byte[] buffer=new byte[131072];int n;
                        while((n=zip.read(buffer))!=-1){check();written+=n;if(written>LIMIT)throw new IOException("ZIP expansion limit exceeded.");progress(0,entry.getName(),false);}
                    } else {
                        remainingStorage=Math.max(0,entry.getSize());
                        Files.write(pending.toPath(),entry.getName().getBytes(StandardCharsets.UTF_8));
                        extract(zip,target,entry.getName(),entry.getSize(),entry.getCrc(),0);
                        Files.deleteIfExists(pending.toPath());
                    }
                    zip.closeEntry();
                    fingerprint.add(entry);
                }
            }
            if(count==0)throw new IOException("This link is not a ZIP file. Use a direct download link, not a web page.");
            return new StreamProof(fingerprint.finish(),responseEtag,responseLength);
        } finally {connection.disconnect();}
    }

    /** Renewed streaming URLs need a read-only pass because no directory is seekable. */
    private StreamProof inspectStream(URL url)throws IOException {
        seen.clear();long expanded=0;int count=0;
        ArchiveFingerprint fingerprint=new ArchiveFingerprint();
        HttpURLConnection connection=RemoteZipChannel.connect(url,null,null,null);
        try {
            if(connection.getResponseCode()!=200)throw new IOException("The ZIP link did not return a downloadable file.");
            String etag=connection.getHeaderField("ETag");long length=connection.getContentLengthLong();
            listener.progress("checking",0,0,"Verifying renewed ZIP link before resuming. No game files are being changed...");
            long lastNotice=0;
            try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(connection.getInputStream(),131072))) {
                byte[] buffer=new byte[131072];ZipEntry entry;
                while((entry=zip.getNextEntry())!=null) {
                    check();if(++count>100000)throw new IOException("The ZIP contains too many files.");
                    checkedPath(entry.getName(),entry.isDirectory());
                    long fileBytes=0;int n;
                    while((n=zip.read(buffer))!=-1) {
                        check();fileBytes+=n;expanded+=n;
                        if(fileBytes>16L*1024*1024*1024||expanded>LIMIT)throw new IOException("ZIP expansion limit exceeded.");
                        long now=System.currentTimeMillis();
                        if(now-lastNotice>=750) {
                            lastNotice=now;listener.progress("checking",expanded,0,"Verifying renewed ZIP link: "+entry.getName());
                        }
                    }
                    zip.closeEntry();fingerprint.add(entry);
                }
            }
            if(count==0)throw new IOException("This link is not a ZIP file. Use a direct download link, not a web page.");
            check();return new StreamProof(fingerprint.finish(),etag,length);
        } finally {connection.disconnect();seen.clear();}
    }
    private void requireSpace(long remaining)throws IOException {
        long available=Math.max(0,freeSpace.available(root)),required=Math.max(0,remaining)+RESERVE;
        if(available<required)throw new IOException(String.format(Locale.ROOT,
                "Not enough storage.\nNeeded: %.2f GiB including 2 GiB reserve.\nAvailable: %.2f GiB. Free up %.2f GiB and tap Resume.",
                required/1073741824.0,available/1073741824.0,(required-available)/1073741824.0));
    }
    private File checkedPath(String raw,boolean directory)throws IOException {
        String path=raw.replace('\\','/');
        if(directory && path.endsWith("/"))path=path.substring(0,path.length()-1);
        if(path.isEmpty() || path.length()>1024 || path.startsWith("/") || path.contains(":"))throw new IOException("Unsafe path in ZIP.");
        for(String part:path.split("/",-1)) {
            if(part.isEmpty()||part.equals(".")||part.equals("..")||part.endsWith(".")||part.endsWith(" ")||part.endsWith(".mobile-part"))throw new IOException("Unsafe path in ZIP.");
            for(int i=0;i<part.length();i++)if(Character.isISOControl(part.charAt(i)))throw new IOException("Unsafe path in ZIP.");
        }
        String key=path.toLowerCase(Locale.ROOT);
        if(!seen.add(key))throw new IOException("Duplicate path in ZIP.");
        File target=new File(root,path);
        if(!target.getCanonicalPath().equals(root.getCanonicalPath()+File.separator+path.replace('/',File.separatorChar)))
            throw new IOException("ZIP path escapes its download folder.");
        return target;
    }
    private boolean complete(String name,long size,long crc)throws IOException {
        File target=new File(root,name.replace('\\','/'));
        String record=ledger.getProperty(name);
        if(record==null && target.exists()) {
            // A player may have copied their own client to the shared destination.
            // Reuse identical files, never overwrite or claim ownership of them.
            if(!target.isFile() || target.length()!=size || verifyChecksum(target,name)!=crc)
                throw new IOException("The client folder contains different files copied by you. Use Choose folder, or move those files before downloading here.");
            return true;
        }
        if(size<0||crc<0||record==null||!target.isFile()||target.length()!=size ||
                !record.equals(size+":"+crc+":"+target.lastModified()))return false;
        // Avoid accepting edited/corrupted output after an interrupted download.
        return verifyChecksum(target,name)==crc;
    }

    private long verifyChecksum(File target,String name)throws IOException {
        long size=target.length();
        listener.progress("checking",0,size,"Checking saved file: "+name);
        return checksum(target,cancellation,verified->{
            long now=System.currentTimeMillis();
            if(now-lastProgress>=750) {
                lastProgress=now;
                listener.progress("checking",verified,size,String.format(Locale.ROOT,"Checking saved file: %s - %.1f / %.1f MiB",name,verified/1048576.0,size/1048576.0));
            }
        });
    }
    private void extract(InputStream input,File target,String name,long size,long crc,long total)throws IOException {
        requireSpace(remainingStorage);
        mkdir(target.getParentFile());
        File part=new File(target.getPath()+".mobile-part");
        if(Files.isSymbolicLink(part.toPath()))throw new IOException("Unsafe partial file.");
        // Preserve the old output until its replacement passes length and CRC checks.
        CRC32 checksum=new CRC32();long fileBytes=0;
        try {
            try(FileOutputStream output=new FileOutputStream(part)) {
                byte[] buffer=new byte[131072];int n;
                while((n=input.read(buffer))!=-1) {
                    check();fileBytes+=n;written+=n;
                    if(fileBytes>16L*1024*1024*1024 || written>LIMIT || (size>=0 && fileBytes>size))throw new IOException("ZIP expansion limit exceeded.");
                    if((fileBytes&0x7fffff)<n)requireSpace(remainingStorage);
                    output.write(buffer,0,n);remainingStorage=Math.max(0,remainingStorage-n);checksum.update(buffer,0,n);progress(total,name,false);
                }
                output.getFD().sync();
            }
            if((size>=0 && fileBytes!=size)||(crc>=0 && checksum.getValue()!=crc))throw new IOException("ZIP checksum mismatch. Resume to retry the file.");
            if(!unknownSize)remainingStorage=Math.max(0,remainingStorage-(allocated(size)-size));
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
            ledger.setProperty(name,fileBytes+":"+checksum.getValue()+":"+target.lastModified());
            writeProperties(ledgerFile,ledger);
            progress(total,name,true);
        } finally {Files.deleteIfExists(part.toPath());}
    }
    private static long checksum(File file)throws IOException {
        return checksum(file,()->false,done->{});
    }
    private static long checksum(File file,RemoteZipChannel.Cancellation cancellation,java.util.function.LongConsumer progress)throws IOException {
        CRC32 crc=new CRC32();byte[] bytes=new byte[131072];
        long done=0;
        try(InputStream in=new FileInputStream(file)){
            for(;;) {
                if(cancellation.cancelled()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Paused.");
                int n=in.read(bytes);if(n<0)break;
                crc.update(bytes,0,n);done+=n;progress.accept(done);
            }
        }
        return crc.getValue();
    }

    private static void writeProperties(File file,Properties properties)throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();properties.store(bytes,null);writeAtomic(file,bytes.toByteArray());
    }
    private static void writeAtomic(File file,byte[] bytes)throws IOException {
        if(Files.isSymbolicLink(file.toPath()))throw new IOException("Unsafe download state.");
        if(file.isFile()&&file.length()==bytes.length&&Arrays.equals(Files.readAllBytes(file.toPath()),bytes))return;
        Path pending=Files.createTempFile(file.getParentFile().toPath(),".download-state-",".tmp");
        try {
            try(FileOutputStream out=new FileOutputStream(pending.toFile())){out.write(bytes);out.getFD().sync();}
            Files.move(pending,file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(pending);}
    }

    private static final class ArchiveIdentity {
        private final File file;
        private final String currentLink,previousLink;
        private final String fingerprint,mode,streamEtag;
        private final long streamLength;
        private ArchiveIdentity(File file,String currentLink,String previousLink,String fingerprint,String mode,String streamEtag,long streamLength) {
            this.file=file;this.currentLink=currentLink;this.previousLink=previousLink;this.fingerprint=fingerprint;
            this.mode=mode;this.streamEtag=streamEtag;this.streamLength=streamLength;
        }
        static ArchiveIdentity load(File base,String link)throws IOException {
            File file=new File(base,"archive.identity");String previous="",fingerprint="",mode="",etag="";long length=-1;
            if(file.exists()) {
                if(Files.isSymbolicLink(file.toPath())||file.length()>4096)throw new IOException("Invalid download identity. Existing files have been kept.");
                Properties properties=new Properties();
                try(InputStream in=new FileInputStream(file)){properties.load(in);}
                catch(IllegalArgumentException malformed){throw new IOException("Invalid download identity. Existing files have been kept.",malformed);}
                previous=properties.getProperty("url","");fingerprint=properties.getProperty("fingerprint","");
                mode=properties.getProperty("mode","");etag=properties.getProperty("etag","");
                try{length=Long.parseLong(properties.getProperty("length","-1"));}catch(NumberFormatException badLength){throw new IOException("Invalid download identity. Existing files have been kept.",badLength);}
                if(!"1".equals(properties.getProperty("schema"))||!previous.matches("[a-f0-9]{64}")||
                        !fingerprint.isEmpty()&&!fingerprint.matches("[a-f0-9]{64}")||length< -1||length>LIMIT||etag.length()>1024)
                    throw new IOException("Invalid download identity. Existing files have been kept.");
            } else {
                File legacy=new File(base,"source.id");
                if(legacy.exists()) {
                    if(Files.isSymbolicLink(legacy.toPath())||legacy.length()!=64)throw new IOException("Invalid previous download identity. Existing files have been kept.");
                    previous=new String(Files.readAllBytes(legacy.toPath()),StandardCharsets.UTF_8);
                    if(!previous.matches("[a-f0-9]{64}"))throw new IOException("Invalid previous download identity. Existing files have been kept.");
                }
            }
            return new ArchiveIdentity(file,link,previous,fingerprint,mode,etag,length);
        }
        boolean changedLink(){return !previousLink.isEmpty()&&!previousLink.equals(currentLink);}
        void requireComplete()throws IOException {
            if(fingerprint.isEmpty())throw new IOException("This older or unfinished download has no complete ZIP identity. Resume its original link first, or use Game files to remove only recorded downloads before choosing a different ZIP. Existing files have been kept.");
        }
        void verify(String actual)throws IOException {
            if(changedLink())requireComplete();
            if(!fingerprint.isEmpty()&&!fingerprint.equals(actual))
                throw new IOException("This ZIP has different contents from the saved download. Use its original archive, or remove recorded downloads in Game files first. Existing files have been kept.");
        }
        void save(String verified,String mode)throws IOException {
            save(verified,mode,"",-1);
        }
        void save(String verified,String mode,String etag,long length)throws IOException {
            Properties properties=new Properties();properties.setProperty("schema","1");properties.setProperty("url",currentLink);
            properties.setProperty("fingerprint",verified);properties.setProperty("mode",mode);
            if(etag!=null&&!etag.startsWith("W/")&&etag.length()<=1024)properties.setProperty("etag",etag);
            properties.setProperty("length",Long.toString(length));writeProperties(file,properties);
        }
        void verifyStreamResponse(HttpURLConnection connection)throws IOException {
            if(!"stream".equals(mode))return;
            if(!streamEtag.isEmpty()&&!streamEtag.equals(connection.getHeaderField("ETag"))||
                    streamLength>=0&&streamLength!=connection.getContentLengthLong())
                throw new IOException("The ZIP changed since this download started. Existing download progress has been kept.");
        }
    }

    /** Full ordered ZIP inventory, independent of the URL's expiring query/token. */
    private static final class ArchiveFingerprint {
        private final MessageDigest digest;
        private int entries;
        ArchiveFingerprint(){try{digest=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
        void add(ZipEntry entry)throws IOException {
            if(entry.getSize()<0||entry.getCompressedSize()<0||entry.getCrc()<0)throw new IOException("The ZIP is missing its file integrity metadata.");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(DataOutputStream out=new DataOutputStream(bytes)) {
                byte[] name=entry.getName().getBytes(StandardCharsets.UTF_8);out.writeInt(name.length);out.write(name);
                out.writeBoolean(entry.isDirectory());out.writeLong(entry.getSize());out.writeLong(entry.getCompressedSize());
                out.writeLong(entry.getCrc());out.writeInt(entry.getMethod());
            }
            digest.update(bytes.toByteArray());entries++;
        }
        String finish(){digest.update(java.nio.ByteBuffer.allocate(4).putInt(entries).array());StringBuilder value=new StringBuilder();for(byte b:digest.digest())value.append(String.format(Locale.ROOT,"%02x",b&255));return value.toString();}
    }

    private static final class StreamProof {
        private final String fingerprint,etag;
        private final long length;
        StreamProof(String fingerprint,String etag,long length){this.fingerprint=fingerprint;this.etag=etag;this.length=length;}
        void requireStableValidator()throws IOException {
            if(etag==null||etag.isEmpty()||etag.startsWith("W/"))throw new IOException("This streaming server cannot keep a renewed ZIP link stable during verification. Resume the original link or use a ZIP server with byte-range support. Existing files have been kept.");
        }
        void verifyResponse(HttpURLConnection connection)throws IOException {
            if(!etag.equals(connection.getHeaderField("ETag"))||length!=connection.getContentLengthLong())
                throw new IOException("The ZIP changed after verification. Existing download progress has been kept.");
        }
    }
    /** Shared storage cleanup only removes our recorded, unchanged files and partials. */
    public static void removeDownloaded(File base,File destination)throws IOException {
        File root=destination.getAbsoluteFile();
        File record=new File(base,"target.path");
        if(!record.isFile())return; // Only private bookkeeping exists; no shared file is owned.
        if(!root.equals(root.getCanonicalFile()) ||
                !new String(Files.readAllBytes(record.toPath()),StandardCharsets.UTF_8).equals(root.getPath()))
            throw new IOException("Cannot safely identify the downloaded files. Manage this folder using your file manager.");
        Properties complete=new Properties(),planned=new Properties();
        File ledger=new File(base,"completed.properties"),plan=new File(base,"planned.properties");
        if(ledger.isFile())try(InputStream in=new FileInputStream(ledger)){complete.load(in);}
        if(plan.isFile())try(InputStream in=new FileInputStream(plan)){planned.load(in);}
        File pending=new File(base,"pending.path");
        if(pending.isFile())planned.setProperty(new String(Files.readAllBytes(pending.toPath()),StandardCharsets.UTF_8),"pending");
        Set<String> paths=new HashSet<>(planned.stringPropertyNames());paths.addAll(complete.stringPropertyNames());
        for(String name:paths) {
            File target=new File(root,name.replace('\\','/'));
            String expected=root.getPath()+File.separator+name.replace('\\','/').replace('/',File.separatorChar);
            if(!target.getCanonicalPath().equals(expected) || !expected.startsWith(root.getPath()+File.separator))
                throw new IOException("Unsafe downloaded file path.");
            String value=complete.getProperty(name);
            if(value!=null && target.isFile()) {
                String[] fields=value.split(":");
                try {
                    if(fields.length==3 && target.length()==Long.parseLong(fields[0]) && target.lastModified()==Long.parseLong(fields[2]) && checksum(target)==Long.parseLong(fields[1]))
                        Files.delete(target.toPath());
                }catch(NumberFormatException ignored){} // An invalid record grants no deletion permission.
            }
            File part=new File(target.getPath()+".mobile-part");
            if(planned.containsKey(name) && part.getCanonicalFile().equals(part.getAbsoluteFile()))Files.deleteIfExists(part.toPath());
            for(File dir=target.getParentFile();dir!=null && dir.getPath().startsWith(root.getPath()+File.separator);dir=dir.getParentFile()) {
                try{Files.deleteIfExists(dir.toPath());}catch(DirectoryNotEmptyException e){break;}
            }
        }
    }
    private void progress(long total,String name,boolean force){long now=System.currentTimeMillis();if(force||now-lastProgress>=500){lastProgress=now;listener.progress(unknownSize?"downloading_unknown":"downloading",written,total,name);}}
    private void check()throws InterruptedIOException{if(cancellation.cancelled()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Paused.");}
    private static void mkdir(File path)throws IOException{if(!path.mkdirs()&&!path.isDirectory())throw new IOException("Cannot create the game folder.");}
    private static String hash(String value)throws IOException{try{StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)))s.append(String.format("%02x",b&255));return s.toString();}catch(Exception e){throw new IOException("Cannot identify the download.");}}
}
