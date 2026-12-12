package com.winlator.wowmobile;

import com.winlator.core.NativePageLayout;
import com.github.luben.zstd.ZstdInputStream;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.tukaani.xz.XZInputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;

/** Private, bounded import of one Android Vulkan HAL. No scripts or target templates. */
public final class ClassicVulkanPackage {
    public enum Reason { INVALID, INCOMPATIBLE, COMPONENT }
    public static final class Failure extends IOException {
        public final Reason reason;
        public Failure(Reason reason) { super(reason==Reason.INCOMPATIBLE?"The Vulkan package is not compatible with this device."
                :reason==Reason.COMPONENT?"This package is not a standalone Android Vulkan driver."
                :"The Vulkan package is invalid or incomplete.");this.reason=reason; }
    }
    public static final class Descriptor {
        public final String name,libraryName,librarySha256,packageSha256;
        private Descriptor(String name,String library,String hash,String source) {
            this.name=name;libraryName=library;librarySha256=hash;packageSha256=source;
        }
    }
    private static final long PACKAGE_LIMIT=128L*1024*1024,EXPANDED_LIMIT=256L*1024*1024,LIBRARY_LIMIT=128L*1024*1024;
    private static final int FILE_LIMIT=32,JSON_LIMIT=65536;
    private static final String PACKAGE="package.bin",RECORD=".imito-vulkan-package.json";
    // Android HAL dependency used by published Turnip builds. Availability and
    // rendering remain checked by the isolated native probe before selection.
    private static final Set<String> DEPENDENCIES=new HashSet<>(Arrays.asList("libc.so","libcutils.so","libdl.so","libm.so",
            "liblog.so","libandroid.so","libnativewindow.so","libhardware.so","libsync.so","libz.so","libc++_shared.so"));
    private ClassicVulkanPackage() {}
    private static Failure invalid(){return new Failure(Reason.INVALID);}
    private static Failure component(){return new Failure(Reason.COMPONENT);}
    private static Failure incompatible(){return new Failure(Reason.INCOMPATIBLE);}

    public static Descriptor unpack(InputStream input,File emptyStage,int androidApi,long pageBytes,BooleanSupplier cancelled)throws IOException {
        if(input==null || cancelled==null)throw invalid();
        File stage=directory(emptyStage);File[] existing=stage.listFiles();
        if(existing==null || existing.length!=0)throw invalid();
        Check check=new Check(cancelled);
        try {
            File archive=child(stage,PACKAGE);
            try(OutputStream output=Files.newOutputStream(archive.toPath(),StandardOpenOption.CREATE_NEW)) {
                copy(input,output,PACKAGE_LIMIT,check,null);
            }
            if(archive.length()<4)throw invalid();
            byte[] magic=new byte[6];try(InputStream stream=new FileInputStream(archive)){int n=stream.read(magic);if(n<4)throw invalid();}
            Extract extract=new Extract(stage,check);
            boolean tar=false;
            if(magic[0]=='P' && magic[1]=='K' && magic[2]==3 && magic[3]==4)readZip(archive,extract);
            else if((magic[0]&255)==0xfd && magic[1]=='7' && magic[2]=='z' && magic[3]=='X' && magic[4]=='Z' && magic[5]==0) {
                tar=true;
                try(InputStream compressed=new FileInputStream(archive);InputStream decoded=new XZInputStream(compressed,65536)) {readTar(decoded,extract);}
            } else if((magic[0]&255)==0x28 && (magic[1]&255)==0xb5 && (magic[2]&255)==0x2f && (magic[3]&255)==0xfd) {
                tar=true;
                zstdFrame(archive,check);
                try(InputStream compressed=new FileInputStream(archive);ZstdInputStream decoded=new ZstdInputStream(compressed)) {
                    readTar(decoded,extract);
                }
            } else throw invalid();
            check.run();
            validateProfile(stage,extract.files,tar);
            Meta meta=metadata(child(stage,"meta.json"),androidApi);
            checkFiles(extract.files,meta.library);
            File library=child(stage,meta.library);elf(library,pageBytes,check);
            String libraryHash=hash(library,LIBRARY_LIMIT,check),packageHash=hash(archive,PACKAGE_LIMIT,check);
            JSONObject record=new JSONObject();record.put("schema",1);record.put("name",meta.name);record.put("libraryName",meta.library);
            record.put("librarySha256",libraryHash);record.put("packageSha256",packageHash);
            JSONArray inventory=new JSONArray();
            for(String name:extract.files) {
                File file=child(stage,name);JSONObject row=new JSONObject();row.put("name",name);row.put("size",file.length());
                row.put("sha256",name.equals(meta.library)?libraryHash:hash(file,1024*1024,check));inventory.put(row);
            }
            record.put("files",inventory);
            byte[] bytes=record.toString().getBytes(StandardCharsets.UTF_8);if(bytes.length>JSON_LIMIT)throw invalid();
            try(OutputStream out=Files.newOutputStream(child(stage,RECORD).toPath(),StandardOpenOption.CREATE_NEW)){out.write(bytes);}
            return new Descriptor(meta.name,meta.library,libraryHash,packageHash);
        } catch(Failure failure){throw failure;}
        catch(InterruptedIOException cancelledFailure){throw cancelledFailure;}
        catch(LinkageError unavailableDecoder){throw invalid();}
        catch(Exception failure){throw invalid();}
    }

    /** Revalidates immutable extracted content without decompressing the archive again. */
    public static Descriptor verify(File directory,int androidApi,long pageBytes)throws IOException {
        File stage=directory(directory);Check check=new Check(()->false);
        try {
            Map<String,Object> record=json(child(stage,RECORD),JSON_LIMIT);
            if(number(record,"schema")!=1)throw invalid();
            String name=string(record,"name"),library=string(record,"libraryName"),expectedLibrary=string(record,"librarySha256"),expectedPackage=string(record,"packageSha256");
            if(!hex(expectedLibrary) || !hex(expectedPackage))throw invalid();
            Object list=record.get("files");if(!(list instanceof List) || ((List<?>)list).size()>FILE_LIMIT)throw invalid();
            LinkedHashSet<String> files=new LinkedHashSet<>();Set<String> insensitive=new HashSet<>();long expanded=0;String actualLibrary=null;
            for(Object value:(List<?>)list) {
                if(!(value instanceof Map))throw invalid();Map<String,Object> row=cast(value);
                String filename=string(row,"name"),digest=string(row,"sha256");long size=number(row,"size");
                if(!basename(filename) || !allowedFile(filename) || !files.add(filename) || !insensitive.add(filename.toLowerCase(Locale.ROOT)) || !hex(digest)
                        || size<0 || size>LIBRARY_LIMIT || (expanded+=size)>EXPANDED_LIMIT)throw invalid();
                if(!filename.endsWith(".so") && size>(filename.endsWith(".json")?JSON_LIMIT:1024*1024))throw invalid();
                File f=child(stage,filename);regular(f);
                if(f.length()!=size || !hash(f,size,check).equals(digest))throw invalid();
                if(filename.equals(library))actualLibrary=digest;
            }
            File[] contents=stage.listFiles();if(contents==null || contents.length!=files.size()+2)throw invalid();
            for(File f:contents)if(!f.getName().equals(PACKAGE) && !f.getName().equals(RECORD) && !files.contains(f.getName()))throw invalid();
            Meta meta=metadata(child(stage,"meta.json"),androidApi);
            if(!meta.name.equals(name) || !meta.library.equals(library))throw invalid();
            checkFiles(files,library);validateProfile(stage,files,false);
            File binary=child(stage,library);elf(binary,pageBytes,check);
            if(!expectedLibrary.equals(actualLibrary) || !hash(child(stage,PACKAGE),PACKAGE_LIMIT,check).equals(expectedPackage))throw invalid();
            return new Descriptor(name,library,expectedLibrary,expectedPackage);
        } catch(Failure failure){throw failure;}catch(InterruptedIOException interrupted){throw interrupted;}catch(Exception failure){throw invalid();}
    }
    private static final class Check {
        final BooleanSupplier cancelled;final long start=System.nanoTime();
        Check(BooleanSupplier cancelled){this.cancelled=cancelled;}
        void run()throws IOException {
            if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())throw new InterruptedIOException("Driver import cancelled.");
            if(System.nanoTime()-start>120000000000L)throw invalid();
        }
    }
    private static File directory(File f)throws IOException {
        if(f==null || Files.isSymbolicLink(f.toPath()) || !Files.isDirectory(f.toPath(),LinkOption.NOFOLLOW_LINKS))throw invalid();
        return f.getCanonicalFile();
    }
    private static File child(File parent,String name)throws IOException {
        File file=new File(parent,name);
        if(Files.isSymbolicLink(file.toPath()) || !file.getCanonicalFile().getParentFile().equals(parent.getCanonicalFile()))throw invalid();
        return file;
    }
    private static void regular(File file)throws IOException {if(Files.isSymbolicLink(file.toPath()) || !Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS))throw invalid();}
    private static boolean basename(String name){return name!=null && name.matches("[A-Za-z0-9][A-Za-z0-9._+ -]{0,159}") && !name.equals(".") && !name.equals("..");}
    private static boolean libraryName(String name){return name!=null && name.matches("[A-Za-z0-9][A-Za-z0-9_+.-]{0,155}\\.so");}
    private static boolean hex(String value){return value.matches("[a-f0-9]{64}");}
    private static long copy(InputStream input,OutputStream output,long maximum,Check check,CRC32 crc)throws IOException {
        check.run();
        byte[] buffer=new byte[65536];long total=0;int count;
        while((count=input.read(buffer))!=-1){check.run();if(count==0)continue;if(count>maximum-total)throw invalid();output.write(buffer,0,count);if(crc!=null)crc.update(buffer,0,count);total+=count;}
        return total;
    }
    private static String hash(File file,long maximum,Check check)throws IOException {
        regular(file);if(file.length()>maximum)throw invalid();
        try(InputStream input=new FileInputStream(file)) {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[65536];long read=0;int n;
            while((n=input.read(buffer))!=-1){check.run();read+=n;if(read>maximum)throw invalid();digest.update(buffer,0,n);}
            StringBuilder out=new StringBuilder();for(byte value:digest.digest())out.append(String.format(Locale.ROOT,"%02x",value&255));return out.toString();
        }catch(NoSuchAlgorithmException impossible){throw invalid();}
    }
    private static final class Extract {
        final File stage;final Check check;final LinkedHashSet<String> files=new LinkedHashSet<>();
        final Set<String> paths=new HashSet<>(),caseNames=new HashSet<>();String prefix;long expanded;int entries;
        Extract(File stage,Check check){this.stage=stage;this.check=check;}
        String entry(String path,boolean directory,long size)throws IOException {
            check.run();if(++entries>FILE_LIMIT+2 || path==null || path.length()>320 || path.indexOf('\\')>=0 || path.startsWith("/") || path.indexOf(':')>=0 || path.indexOf('\0')>=0)throw invalid();
            if(directory && path.endsWith("/"))path=path.substring(0,path.length()-1);
            String[] parts=path.split("/",-1);if(parts.length<1 || parts.length>2)throw invalid();
            for(String part:parts)if(!basename(part))throw invalid();
            if(!paths.add(path.toLowerCase(Locale.ROOT)))throw invalid();
            if(directory){if(parts.length!=1 || size!=0)throw invalid();return null;}
            String chosen=parts.length==1?"":parts[0]+"/",name=parts[parts.length-1];
            if(prefix==null)prefix=chosen;else if(!prefix.equals(chosen))throw invalid();
            if(!caseNames.add(name.toLowerCase(Locale.ROOT)) || name.equals(PACKAGE) || name.equals(RECORD))throw invalid();
            if(size<0 || size>LIBRARY_LIMIT || (expanded+=size)>EXPANDED_LIMIT || files.size()>=FILE_LIMIT)throw invalid();
            if(!allowedFile(name))throw component();
            if(!name.endsWith(".so") && size>(name.endsWith(".json")?JSON_LIMIT:1024*1024))throw invalid();
            files.add(name);return name;
        }
    }
    private static boolean allowedFile(String name) {
        String lower=name.toLowerCase(Locale.ROOT);
        return libraryName(name) || name.equals("meta.json") || name.equals("profile.json") || lower.endsWith(".txt") || lower.endsWith(".md")
                || lower.equals("license") || lower.equals("copying") || lower.equals("notice") || lower.equals("authors");
    }
    private static void checkFiles(Set<String> files,String library)throws IOException {
        if(!files.contains("meta.json") || !files.contains(library))throw component();
        int libraries=0;for(String name:files){if(!allowedFile(name))throw invalid();if(name.endsWith(".so"))libraries++;}
        if(libraries!=1)throw component();
    }
    private static void readZip(File archive,Extract extract)throws IOException {
        // Bound entry metadata before Commons loads the central directory.
        int expected=zipCount(archive);
        try(ZipFile zip=new ZipFile(archive)) {
            Enumeration<ZipArchiveEntry> entries=zip.getEntries();int count=0;
            while(entries.hasMoreElements()) {
                ZipArchiveEntry entry=entries.nextElement();count++;
                int type=entry.getUnixMode()&0170000;
                if(entry.isUnixSymlink() || type!=0 && type!=(entry.isDirectory()?0040000:0100000)
                        || entry.getGeneralPurposeBit().usesEncryption() || entry.getMethod()!=0 && entry.getMethod()!=8
                        || entry.getCompressedSize()<0 || entry.getCompressedSize()>PACKAGE_LIMIT)throw invalid();
                String name=extract.entry(entry.getName(),entry.isDirectory(),entry.getSize());if(name==null)continue;
                CRC32 crc=new CRC32();long size;
                try(InputStream input=zip.getInputStream(entry);OutputStream output=Files.newOutputStream(child(extract.stage,name).toPath(),StandardOpenOption.CREATE_NEW)) {
                    size=copy(input,output,entry.getSize(),extract.check,crc);
                }
                if(size!=entry.getSize() || crc.getValue()!=entry.getCrc())throw invalid();
            }
            if(count!=expected)throw invalid();
        }
    }
    private static int zipCount(File archive)throws IOException {
        try(RandomAccessFile input=new RandomAccessFile(archive,"r")) {
            long length=input.length();int size=(int)Math.min(length,65557);byte[] tail=new byte[size];input.seek(length-size);input.readFully(tail);
            ByteBuffer b=ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN);
            for(int i=size-22;i>=0;i--)if(b.getInt(i)==0x06054b50 && i+22+(b.getShort(i+20)&65535)==size) {
                int count=b.getShort(i+10)&65535;long centralSize=Integer.toUnsignedLong(b.getInt(i+12)),offset=Integer.toUnsignedLong(b.getInt(i+16));
                if(b.getShort(i+4)!=0 || b.getShort(i+6)!=0 || (b.getShort(i+8)&65535)!=count || count<2 || count>FILE_LIMIT+2
                        || centralSize>4*1024*1024 || offset+centralSize!=length-size+i)throw invalid();
                // EOCD's claimed count is untrusted. Bound actual records before
                // ZipFile allocates names, extras and per-entry metadata objects.
                byte[] central=new byte[46];ByteBuffer entry=ByteBuffer.wrap(central).order(ByteOrder.LITTLE_ENDIAN);
                long at=offset,end=offset+centralSize;int actual=0;
                while(at<end) {
                    if(++actual>FILE_LIMIT+2 || end-at<46)throw invalid();input.seek(at);input.readFully(central);
                    int filename=entry.getShort(28)&65535,extra=entry.getShort(30)&65535,comment=entry.getShort(32)&65535;
                    long recordBytes=46L+filename+extra+comment;
                    if(entry.getInt(0)!=0x02014b50 || filename<1 || filename>320 || extra>4096 || comment>4096
                            || entry.getShort(34)!=0 || entry.getInt(20)==-1 || entry.getInt(24)==-1 || entry.getInt(42)==-1
                            || recordBytes>end-at)throw invalid();
                    at+=recordBytes;
                }
                if(actual!=count || at!=end)throw invalid();
                return count;
            }
            throw invalid();
        }
    }
    private static void readTar(InputStream decoded,Extract extract)throws IOException {
        // Read only ordinary ustar files ourselves: a generic tar reader may allocate
        // unbounded GNU/PAX metadata before the caller can inspect an entry's size.
        byte[] header=new byte[512],buffer=new byte[65536];
        while(true) {
            readExact(decoded,header,512,extract.check);
            boolean zero=true;for(byte b:header)if(b!=0){zero=false;break;}
            if(zero) {
                readExact(decoded,header,512,extract.check);for(byte b:header)if(b!=0)throw invalid();
                int n,total=0;while((n=decoded.read(buffer))!=-1){extract.check.run();if((total+=n)>65536)throw invalid();for(int i=0;i<n;i++)if(buffer[i]!=0)throw invalid();}
                return;
            }
            long sum=0;for(int i=0;i<512;i++)sum+=i>=148 && i<156?32:header[i]&255;
            if(sum!=tarNumber(header,148,8))throw invalid();
            int type=header[156]&255;if(type!=0 && type!='0' && type!='5')throw component();
            String path=tarString(header,0,100),prefix=tarString(header,345,155);
            if(!prefix.isEmpty())path=prefix+"/"+path;
            if(!tarString(header,157,100).isEmpty())throw invalid();
            long size=tarNumber(header,124,12);String name=extract.entry(path,type=='5',size);
            if(name!=null)try(OutputStream out=Files.newOutputStream(child(extract.stage,name).toPath(),StandardOpenOption.CREATE_NEW)) {
                long left=size;while(left>0){int n=(int)Math.min(left,buffer.length);readExact(decoded,buffer,n,extract.check);out.write(buffer,0,n);left-=n;}
            }
            int padding=(int)((512-size%512)%512);readExact(decoded,header,padding,extract.check);
        }
    }
    /** This bundled JNI version has no window-limit setter. Bound the single
     * standard frame before native allocation; reject dictionaries/concatenation.
     * https://github.com/facebook/zstd/blob/v1.5.2/doc/zstd_compression_format.md */
    private static void zstdFrame(File archive,Check check)throws IOException {
        try(RandomAccessFile in=new RandomAccessFile(archive,"r")) {
            if(Integer.reverseBytes(in.readInt())!=0xfd2fb528)throw invalid();
            int flags=in.readUnsignedByte();if((flags&0x18)!=0)throw invalid();
            boolean single=(flags&32)!=0;long window=0;
            if(!single){int descriptor=in.readUnsignedByte();long base=1L<<(10+(descriptor>>>3));window=base+(base/8)*(descriptor&7);}
            int dictionaryBytes=new int[]{0,1,2,4}[flags&3];if(little(in,dictionaryBytes)!=0)throw component();
            int sizeBytes=(flags>>>6)==0?(single?1:0):1<<(flags>>>6);long size=little(in,sizeBytes);if(sizeBytes==2)size+=256;
            if(size<0 || size>EXPANDED_LIMIT+65536)throw invalid();if(single)window=size;
            if(window>PACKAGE_LIMIT)throw invalid();
            boolean last=false;int blocks=0;
            while(!last){check.run();if(++blocks>1048576)throw invalid();int header=(int)little(in,3);last=(header&1)!=0;
                int type=(header>>>1)&3,length=header>>>3;if(type==3 || length>131072 || length>window)throw invalid();
                long skip=type==1?1:length;if(skip>in.length()-in.getFilePointer())throw invalid();in.seek(in.getFilePointer()+skip);}
            if((flags&4)!=0)little(in,4);if(in.getFilePointer()!=in.length())throw invalid();
        }
    }
    private static long little(RandomAccessFile in,int count)throws IOException {
        long result=0;for(int i=0;i<count;i++)result|=(long)in.readUnsignedByte()<<(i*8);return result;
    }
    private static void readExact(InputStream input,byte[] buffer,int size,Check check)throws IOException {
        int at=0;while(at<size){check.run();int n=input.read(buffer,at,size-at);if(n<0)throw invalid();at+=n;}
    }
    private static String tarString(byte[] bytes,int start,int size)throws IOException {
        int end=start;while(end<start+size && bytes[end]!=0){if(bytes[end]<32 || bytes[end]>126)throw invalid();end++;}
        for(int i=end;i<start+size;i++)if(bytes[i]!=0)throw invalid();
        return new String(bytes,start,end-start,StandardCharsets.US_ASCII);
    }
    private static long tarNumber(byte[] bytes,int start,int size)throws IOException {
        long value=0;boolean ended=false;
        for(int i=start;i<start+size;i++){int c=bytes[i]&255;if(c==0 || c==' '){if(value!=0 || c==0)ended=true;continue;}
            if(ended || c<'0' || c>'7' || value>EXPANDED_LIMIT)throw invalid();value=value*8+c-'0';}
        return value;
    }
    private static void validateProfile(File stage,Set<String> files,boolean required)throws IOException {
        if(!files.contains("profile.json")){if(required)throw component();return;}
        Map<String,Object> profile=json(child(stage,"profile.json"),JSON_LIMIT);String type=string(profile,"type");
        if(!type.equalsIgnoreCase("Turnip") && !type.equalsIgnoreCase("PanVK") && !type.equalsIgnoreCase("Vulkan"))throw component();
        for(String field:Arrays.asList("wine","binPath","libPath","prefixPack"))if(profile.containsKey(field))throw component();
        if(profile.containsKey("files")) {
            Object list=profile.get("files");if(!(list instanceof List) || ((List<?>)list).size()>FILE_LIMIT)throw component();
            for(Object item:(List<?>)list) {
                if(!(item instanceof Map))throw component();Map<String,Object> row=cast(item);
                String source=string(row,"source"),target=string(row,"target");
                if(!basename(source) || !source.equals(target) || !files.contains(source))throw component();
            }
        }
    }
    private static final class Meta {final String name,library;Meta(String n,String l){name=n;library=l;}}
    private static Meta metadata(File file,int api)throws IOException {
        if(!file.isFile())throw component();Map<String,Object> meta=json(file,JSON_LIMIT);
        if(number(meta,"schemaVersion")!=1)throw invalid();
        String name=string(meta,"name"),library=string(meta,"libraryName");long min=number(meta,"minApi");
        if(name.trim().isEmpty() || name.length()>96 || !libraryName(library) || min<21 || min>100)throw invalid();
        for(int i=0;i<name.length();i++){char c=name.charAt(i);if(Character.isISOControl(c) || Character.getType(c)==Character.FORMAT)throw invalid();}
        if(api<31 || min>api)throw incompatible();return new Meta(name,library);
    }

    private static Map<String,Object> json(File file,int maximum)throws IOException {
        regular(file);if(file.length()<2 || file.length()>maximum)throw invalid();byte[] bytes=Files.readAllBytes(file.toPath());if(bytes.length>maximum)throw invalid();
        try {String value=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
            Json parser=new Json(value);Object parsed=parser.value(0);parser.ws();if(parser.pos!=value.length() || !(parsed instanceof Map))throw invalid();return cast(parsed);
        }catch(CharacterCodingException malformed){throw invalid();}
    }
    @SuppressWarnings("unchecked") private static Map<String,Object> cast(Object object){return (Map<String,Object>)object;}
    private static String string(Map<String,Object> map,String key)throws IOException {Object value=map.get(key);if(!(value instanceof String))throw invalid();return (String)value;}
    private static long number(Map<String,Object> map,String key)throws IOException {Object value=map.get(key);if(!(value instanceof Long))throw invalid();return (Long)value;}
    /** Small strict JSON reader: rejects duplicate keys and Android's lenient syntax. */
    private static final class Json {
        final String text;int pos,nodes;Json(String t){text=t;}
        void ws(){while(pos<text.length() && " \t\r\n".indexOf(text.charAt(pos))>=0)pos++;}
        char take()throws IOException {if(pos==text.length())throw invalid();return text.charAt(pos++);}
        Object value(int depth)throws IOException {
            ws();if(depth>10 || ++nodes>4096)throw invalid();char c=take();
            if(c=='"')return quoted();
            if(c=='{'){Map<String,Object> out=new LinkedHashMap<>();ws();if(pos<text.length() && text.charAt(pos)=='}'){pos++;return out;}
                while(true){ws();if(take()!='"')throw invalid();String key=quoted();ws();if(take()!=':' || out.containsKey(key))throw invalid();out.put(key,value(depth+1));ws();char end=take();if(end=='}')return out;if(end!=',')throw invalid();}}
            if(c=='['){List<Object> out=new ArrayList<>();ws();if(pos<text.length() && text.charAt(pos)==']'){pos++;return out;}
                while(true){out.add(value(depth+1));ws();char end=take();if(end==']')return out;if(end!=',')throw invalid();}}
            int start=pos-1;while(pos<text.length() && ",]} \t\r\n".indexOf(text.charAt(pos))<0)pos++;String token=text.substring(start,pos);
            if(token.equals("null"))return null;if(token.equals("true"))return Boolean.TRUE;if(token.equals("false"))return Boolean.FALSE;
            if(!token.matches("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?"))throw invalid();
            try {if(token.indexOf('.')<0 && token.indexOf('e')<0 && token.indexOf('E')<0)return Long.valueOf(token);double d=Double.parseDouble(token);if(!Double.isFinite(d))throw invalid();return d;}catch(NumberFormatException bad){throw invalid();}
        }
        String quoted()throws IOException {
            StringBuilder out=new StringBuilder();
            while(true){char c=take();if(c=='"')break;if(c<32)throw invalid();if(c=='\\'){c=take();switch(c){case '"':case '\\':case '/':break;case 'b':c='\b';break;case 'f':c='\f';break;case 'n':c='\n';break;case 'r':c='\r';break;case 't':c='\t';break;case 'u':int n=0;for(int i=0;i<4;i++){int d=Character.digit(take(),16);if(d<0)throw invalid();n=n*16+d;}c=(char)n;break;default:throw invalid();}}out.append(c);}
            String value=out.toString();for(int i=0;i<value.length();i++){char c=value.charAt(i);if(Character.isHighSurrogate(c)){if(++i>=value.length() || !Character.isLowSurrogate(value.charAt(i)))throw invalid();}else if(Character.isLowSurrogate(c))throw invalid();}return value;
        }
    }

    private static void elf(File file,long pages,Check check)throws IOException {
        regular(file);if(file.length()<64 || file.length()>LIBRARY_LIMIT)throw invalid();
        if(!NativePageLayout.supported(pages))throw incompatible();
        try {NativePageLayout.verify(file,pages);}catch(IOException bad){throw incompatible();}
        try(RandomAccessFile input=new RandomAccessFile(file,"r")) {
            Elf elf=new Elf(input,file,check);elf.validate();
        }
    }
    private static final class Segment {long offset,address,size;Segment(long o,long a,long s){offset=o;address=a;size=s;}}
    private static final class Elf {
        final RandomAccessFile in;final File file;final Check check;final long length;final List<Segment> loads=new ArrayList<>();final Map<Long,Long> tags=new HashMap<>();
        final List<Long> needed=new ArrayList<>();byte[] strings;
        Elf(RandomAccessFile in,File file,Check check)throws IOException{this.in=in;this.file=file;this.check=check;length=in.length();}
        ByteBuffer bytes(long offset,int size)throws IOException {check.run();if(offset<0 || size<0 || offset>length-size)throw invalid();byte[] data=new byte[size];in.seek(offset);in.readFully(data);return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);}
        long fileOffset(long address,long size)throws IOException {
            if(address<0 || size<0)throw invalid();long found=-1;
            for(Segment s:loads)if(address>=s.address && address-s.address<=s.size && size<=s.size-(address-s.address)) {
                long offset=s.offset+(address-s.address);if(found!=-1 && found!=offset)throw invalid();found=offset;
            }
            if(found<0)throw invalid();return found;
        }
        long tag(long key)throws IOException {Long value=tags.get(key);if(value==null || value<0)throw invalid();return value;}
        String str(long offset)throws IOException {
            if(offset<0 || offset>=strings.length)throw invalid();int start=(int)offset,end=start;
            while(end<strings.length && strings[end]!=0){if(end-start>512 || strings[end]<32 || strings[end]>126)throw invalid();end++;}
            if(end==strings.length)throw invalid();return new String(strings,start,end-start,StandardCharsets.US_ASCII);
        }
        void validate()throws IOException {
            ByteBuffer h=bytes(0,64);if(h.getShort(16)!=3)throw incompatible();long table=h.getLong(32);int step=h.getShort(54)&65535,count=h.getShort(56)&65535;
            if(count>512)throw invalid();long dynamic=-1,dynamicSize=0;
            for(int i=0;i<count;i++){ByteBuffer p=bytes(table+(long)i*step,56);int type=p.getInt(0);long offset=p.getLong(8),address=p.getLong(16),size=p.getLong(32);
                if(type==3)throw component();if(type==1)loads.add(new Segment(offset,address,size));
                if(type==2){if(dynamic!=-1 || size<16 || size>65536 || size%16!=0)throw invalid();dynamic=offset;dynamicSize=size;}}
            if(dynamic<0)throw component();boolean end=false;
            for(long offset=0;offset<dynamicSize;offset+=16){ByteBuffer d=bytes(dynamic+offset,16);long key=d.getLong(),value=d.getLong();if(key==0){end=true;break;}
                if(key==1){if(needed.size()>=64)throw invalid();needed.add(value);}
                else if(Arrays.asList(4L,5L,6L,10L,11L,15L,29L,0x6ffffef5L,0x6ffffffeL,0x6fffffffL).contains(key)) {if(tags.put(key,value)!=null)throw invalid();}}
            if(!end || tags.containsKey(15L))throw component();
            long stringSize=tag(10);if(stringSize<1 || stringSize>4*1024*1024 || tag(11)!=24)throw invalid();
            strings=bytes(fileOffset(tag(5),stringSize),(int)stringSize).array();
            if(tags.containsKey(29L))inertBuildRunpath(str(tag(29)));
            for(long offset:needed)if(!DEPENDENCIES.contains(str(offset)))throw component();
            versions();
            long index=tags.containsKey(0x6ffffef5L)?gnu():sysv();
            if(index<0 || !symbol(index))throw component();
        }
        void inertBuildRunpath(String path)throws IOException {
            // Upstream PanVK packages retain unused Meson/Termux build paths.
            // Android isolates com.termux's private files from this app UID;
            // it is not a dependency source for an imported driver. Accept only
            // these exact published forms, never general absolute/search paths.
            // Preserve the original ELF and its hash. Every dependency must
            // still be an allowlisted Android library, and activation must pass
            // the disposable-process Vulkan/display probe.
            if(!path.equals("$ORIGIN/../../android_stub") &&
                    !path.equals("/data/data/com.termux/files/usr/bin/../../usr/lib:$ORIGIN/../../android_stub"))throw component();
            Path directory=file.getParentFile().toPath().toAbsolutePath().normalize();
            // Caller owns a private registry root: package -> registry -> files.
            // Reject changed managed ancestors, including symlinks, on every verify.
            for(int i=0;i<3;i++) {
                if(directory==null || Files.isSymbolicLink(directory) || !Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS)
                        || !directory.toFile().getCanonicalFile().toPath().equals(directory))throw component();
                if(i<2)directory=directory.getParent();
            }
            // notExists fails closed for access errors and detects dangling links.
            // The registry is app-private, not a sandbox against trusted native code
            // intentionally racing this check. Native identity/probe remains required.
            if(!Files.notExists(directory.resolve("android_stub"),LinkOption.NOFOLLOW_LINKS))throw component();
        }
        void versions()throws IOException {
            if(!tags.containsKey(0x6ffffffeL) && !tags.containsKey(0x6fffffffL))return;
            long address=tag(0x6ffffffeL),count=tag(0x6fffffffL);if(count>64)throw invalid();
            for(long i=0;i<count;i++) {ByteBuffer need=bytes(fileOffset(address,16),16);int n=need.getShort(2)&65535;long aux=Integer.toUnsignedLong(need.getInt(8));if(n>256)throw invalid();
                long at=address+aux;for(int j=0;j<n;j++){ByteBuffer a=bytes(fileOffset(at,16),16);String version=str(Integer.toUnsignedLong(a.getInt(8)));
                    if(version.startsWith("GLIBC_") || version.startsWith("GLIBCXX_"))throw component();long next=Integer.toUnsignedLong(a.getInt(12));if(j+1<n && next<16)throw invalid();at+=next;}
                long next=Integer.toUnsignedLong(need.getInt(12));if(i+1<count && next<16)throw invalid();address+=next;
            }
        }
        boolean symbol(long index)throws IOException {
            if(index<0 || index>262144)throw invalid();ByteBuffer s=bytes(fileOffset(tag(6)+index*24,24),24);
            if(!str(Integer.toUnsignedLong(s.getInt(0))).equals("HMI"))return false;
            int info=s.get(4)&255,visibility=s.get(5)&3;long value=s.getLong(8),size=s.getLong(16);
            if((info&15)!=1 || (info>>>4)!=1 && (info>>>4)!=2 || visibility!=0 && visibility!=3 || (s.getShort(6)&65535)==0 || size<248 || size>4096)throw component();
            return bytes(fileOffset(value,248),4).getInt()==0x48574d54;
        }
        long gnu()throws IOException {
            long address=tag(0x6ffffef5L);ByteBuffer header=bytes(fileOffset(address,16),16);
            long buckets=Integer.toUnsignedLong(header.getInt(0)),first=Integer.toUnsignedLong(header.getInt(4)),bloom=Integer.toUnsignedLong(header.getInt(8));
            if(buckets<1 || buckets>262144 || first>262144 || bloom<1 || bloom>262144)throw invalid();
            long hash=5381;for(char c:"HMI".toCharArray())hash=(hash*33+c)&0xffffffffL;
            long bucketAddress=address+16+bloom*8;long index=Integer.toUnsignedLong(bytes(fileOffset(bucketAddress+(hash%buckets)*4,4),4).getInt());
            if(index==0)return -1;if(index<first || index>262144)throw invalid();long chains=bucketAddress+buckets*4;
            for(int i=0;i<262144 && index<=262144;i++,index++) {long value=Integer.toUnsignedLong(bytes(fileOffset(chains+(index-first)*4,4),4).getInt());
                if((value&0xfffffffeL)==(hash&0xfffffffeL) && symbol(index))return index;if((value&1)!=0)return -1;}
            throw invalid();
        }
        long sysv()throws IOException {
            if(!tags.containsKey(4L))throw component();long address=tag(4);ByteBuffer header=bytes(fileOffset(address,8),8);
            long buckets=Integer.toUnsignedLong(header.getInt()),count=Integer.toUnsignedLong(header.getInt());if(buckets<1 || buckets>262144 || count<1 || count>262144)throw invalid();
            long hash=0;for(char c:"HMI".toCharArray()){hash=(hash<<4)+c;long high=hash&0xf0000000L;if(high!=0)hash^=high>>>24;hash&=~high;}
            long index=Integer.toUnsignedLong(bytes(fileOffset(address+8+(hash%buckets)*4,4),4).getInt());
            for(int i=0;i<count && index!=0;i++){if(index>=count)throw invalid();if(symbol(index))return index;
                index=Integer.toUnsignedLong(bytes(fileOffset(address+8+buckets*4+index*4,4),4).getInt());}
            return -1;
        }
    }
}
