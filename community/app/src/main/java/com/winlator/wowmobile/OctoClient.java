package com.winlator.wowmobile;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.*;
import java.util.*;

/** Current official OctoLauncher protocol: torrent metadata over HTTPS, no peers.
 * Each replaced file is verified against every intersecting torrent piece. A
 * boundary piece can include bytes from neighbouring files; these are fetched
 * separately and never written over the player's settings or addons. */
public final class OctoClient {
    public static final String PROVIDER="octowow", MANIFEST="https://dl.octowow.st/download/client.torrent";
    private static final String BASE="https://dl.octowow.st/client/client/";
    private static final Set<String> HOSTS=Collections.singleton("dl.octowow.st");
    static final int MAX_METADATA=2*1024*1024;
    private OctoClient() {}
    public static boolean matches(File root)throws IOException {
        File exe=ClientUpdateManifest.resolve(root,"WoW.exe");
        if(!exe.isFile()||exe.length()<1024||exe.length()>64L*1024*1024)return false;
        byte[] marker="OCTOWOW CLIENT BUILD".getBytes(StandardCharsets.US_ASCII);
        try(RandomAccessFile f=new RandomAccessFile(exe,"r")) {
            if(Short.reverseBytes(f.readShort())!=0x5a4d)return false;
            f.seek(60);long pe=Integer.toUnsignedLong(Integer.reverseBytes(f.readInt()));
            if(pe<64||pe>f.length()-24)return false;f.seek(pe);
            if(Integer.reverseBytes(f.readInt())!=0x4550||Short.reverseBytes(f.readShort())!=0x14c)return false;
            int sections=Short.toUnsignedInt(Short.reverseBytes(f.readShort()));f.seek(pe+20);
            int optional=Short.toUnsignedInt(Short.reverseBytes(f.readShort()));long table=pe+24+optional;
            if(sections>96||table>f.length()-40L*sections)return false;
            for(int s=0;s<sections;s++) {
                f.seek(table+40L*s);byte[] name=new byte[8];f.readFully(name);
                if(!new String(name,StandardCharsets.US_ASCII).startsWith(".octoql\0"))continue;
                f.seek(table+40L*s+16);long size=Integer.toUnsignedLong(Integer.reverseBytes(f.readInt()));
                long at=Integer.toUnsignedLong(Integer.reverseBytes(f.readInt()));
                if(size<marker.length||at>f.length()-size)return false;
                // Current launcher puts its build marker directly after this
                // section, before a large overlay; it is not at the end of EXE.
                for(long signatureAt:new long[]{at,at+size}) {
                    byte[] signature=new byte[(int)Math.min(f.length()-signatureAt,256)];
                    f.seek(signatureAt);f.readFully(signature);
                    outer:for(int i=0;i<=signature.length-marker.length;i++) {
                        for(int j=0;j<marker.length;j++)if(signature[i+j]!=marker[j])continue outer;
                        return true;
                    }
                }
            }
        }
        return false;
    }
    static String envelope(byte[] bytes)throws IOException {
        if(bytes.length>MAX_METADATA)throw new IOException("Octo update list is too large.");
        try{return new JSONObject().put("torrent",Base64.getEncoder().encodeToString(bytes)).toString();}
        catch(JSONException e){throw new IOException(e);}
    }
    public static ClientUpdateManifest parse(String json,URL source)throws IOException {
        return parse(json,source,false);
    }
    public static ClientUpdateManifest parseFull(String json,URL source)throws IOException {
        return parse(json,source,true);
    }
    private static ClientUpdateManifest parse(String json,URL source,boolean full)throws IOException {
        if(!MANIFEST.equals(source.toString())||json.length()>3*1024*1024)throw new IOException("Unexpected Octo update source.");
        try {
            byte[] data=Base64.getDecoder().decode(new JSONObject(json).getString("torrent"));
            Torrent t=new Torrent(data);List<ClientUpdateManifest.Entry> entries=new ArrayList<>();
            for(FilePart f:t.files) {
                if(!(full ? freshPath(f.path) : ClientUpdateManifest.managedPath(PROVIDER,f.path)))continue;
                Verification v=new Verification(t,f);
                entries.add(new ClientUpdateManifest.Entry(f.path,v.identity(),f.size,f.url,Collections.emptyList(),v));
            }
            if(entries.isEmpty())throw new IOException("Octo update list has no game files.");
            if(full && (!entries.stream().anyMatch(e->e.path.equalsIgnoreCase("WoW.exe")) ||
                    !entries.stream().anyMatch(e->e.path.toLowerCase(Locale.ROOT).startsWith("data/")&&e.path.toLowerCase(Locale.ROOT).endsWith(".mpq")) ||
                    !entries.stream().anyMatch(e->e.path.equalsIgnoreCase("realmlist.wtf"))))
                throw new IOException("Incomplete Octo client list.");
            return new ClientUpdateManifest(PROVIDER,ClientUpdateManifest.digest(data),json,entries,HOSTS);
        } catch(JSONException|IllegalArgumentException e){throw new IOException("Invalid Octo update list.",e);}
    }
    private static boolean freshPath(String path) {
        String p=path.toLowerCase(Locale.ROOT),name=p.substring(p.lastIndexOf('/')+1);
        if(p.startsWith("wtf/")||p.startsWith("cache/")||p.startsWith("logs/")||p.startsWith("errors/")||p.startsWith("."))return false;
        if(Arrays.asList("d3d8.dll","d3d9.dll","d3d10.dll","d3d10core.dll","d3d11.dll","d3d12.dll","dxgi.dll","opengl32.dll","vulkan-1.dll","dbghelp.dll").contains(name))return false;
        if(ClientUpdateManifest.managedPath(PROVIDER,path))return true;
        if(p.equals("realmlist.wtf")||p.matches("data/[a-z]{4}/realmlist\\.wtf"))return true;
        if(p.startsWith("interface/"))return !name.endsWith(".exe")&&!name.endsWith(".dll")&&!name.endsWith(".so");
        return p.indexOf('/')<0&&(name.endsWith(".dll")||p.equals("wowerror.exe"));
    }
    interface RangeReader {byte[] read(URL url,long start,int count,long size)throws IOException;}
    interface Check {void run(long verified)throws IOException;}
    static final class FilePart {
        final String path;final long offset,size;final URL url;
        FilePart(String path,long offset,long size)throws IOException {
            this.path=path;this.offset=offset;this.size=size;
            try{url=new URL(BASE+new URI(null,null,path,null).toASCIIString());}
            catch(URISyntaxException e){throw new IOException(e);}
        }
    }
    static final class Verification {
        final Torrent torrent;final FilePart file;
        Verification(Torrent t,FilePart f){torrent=t;file=f;}
        String identity()throws IOException {
            try {
                MessageDigest d=MessageDigest.getInstance("SHA-256");
                d.update((file.path+"\n"+file.offset+"\n"+file.size+"\n"+torrent.pieceSize+"\n").getBytes(StandardCharsets.UTF_8));
                int first=(int)(file.offset/torrent.pieceSize),last=(int)((file.offset+file.size+torrent.pieceSize-1)/torrent.pieceSize);
                if(file.size>0)d.update(torrent.hashes,first*20,(last-first)*20);
                return "octo-"+ClientUpdateManifest.hex(d.digest());
            }catch(NoSuchAlgorithmException e){throw new IOException(e);}
        }
        boolean verify(File candidate,RangeReader remote,Check check)throws IOException {
            if(!candidate.isFile()||candidate.length()!=file.size)return false;
            if(file.size==0)return true;
            long end=file.offset+file.size;
            try(RandomAccessFile own=new RandomAccessFile(candidate,"r")) {
                MessageDigest digest=MessageDigest.getInstance("SHA-1");
                byte[] buffer=new byte[256*1024];
                for(long index=file.offset/torrent.pieceSize;index<(end+torrent.pieceSize-1)/torrent.pieceSize;index++) {
                    check.run(Math.max(0,index*torrent.pieceSize-file.offset));digest.reset();
                    long first=index*torrent.pieceSize,last=Math.min(torrent.size,first+torrent.pieceSize),count=0;
                    for(FilePart part:torrent.files) {
                        long a=Math.max(first,part.offset),b=Math.min(last,part.offset+part.size);
                        if(a>=b)continue;
                        if(part==file) {
                            own.seek(a-file.offset);long remaining=b-a;
                            while(remaining>0){check.run(Math.max(0,a-file.offset));int n=own.read(buffer,0,(int)Math.min(buffer.length,remaining));
                                if(n<0)return false;digest.update(buffer,0,n);remaining-=n;}
                        } else {
                            // At most two piece-sized boundaries, no unbounded file download.
                            byte[] bytes=remote.read(part.url,a-part.offset,(int)(b-a),part.size);
                            if(bytes.length!=b-a)throw new EOFException("Incomplete Octo verification boundary.");
                            digest.update(bytes);
                        }
                        count+=b-a;
                    }
                    if(count!=last-first||!MessageDigest.isEqual(digest.digest(),Arrays.copyOfRange(torrent.hashes,(int)index*20,((int)index+1)*20)))return false;
                }
            }catch(NoSuchAlgorithmException e){throw new IOException(e);}
            check.run(file.size);return true;
        }
    }
    static final class Torrent {
        final List<FilePart> files=new ArrayList<>();final byte[] hashes;final int pieceSize;final long size;
        Torrent(byte[] data)throws IOException {
            Decoder decoder=new Decoder(data);Map<String,Object> root=map(decoder.read(0));
            if(decoder.at!=data.length)throw invalid();
            Object seeds=root.get("url-list");
            if(seeds instanceof List){List<?> list=(List<?>)seeds;if(list.size()!=1)throw invalid();seeds=list.get(0);}
            if(!"https://dl.octowow.st/client/".equals(text(seeds)))throw invalid();
            Map<String,Object> info=map(root.get("info"));if(!"client".equals(text(info.get("name"))))throw invalid();
            long length=number(info.get("piece length"));
            if(length<65536||length>8*1024*1024||(length&(length-1))!=0)throw invalid();pieceSize=(int)length;
            hashes=bytes(info.get("pieces"));List<?> items=list(info.get("files"));
            if(items.isEmpty()||items.size()>20000)throw invalid();
            Set<String> paths=new HashSet<>();long total=0;
            for(Object item:items) {
                Map<String,Object> f=map(item);List<?> parts=list(f.get("path"));
                if(parts.isEmpty()||parts.size()>16)throw invalid();StringBuilder path=new StringBuilder();
                for(Object part:parts){String p=text(part);if(p.indexOf('/')>=0||p.indexOf('\\')>=0)throw invalid();if(path.length()>0)path.append('/');path.append(p);}
                String p=path.toString();ClientUpdateManifest.validatePath(p);
                if(!paths.add(p.toLowerCase(Locale.ROOT)))throw invalid();
                long n=number(f.get("length"));if(n<0||n>ClientUpdateManifest.MAX_FILE||total>128L*1024*1024*1024-n)throw invalid();
                files.add(new FilePart(p,total,n));total+=n;
            }
            if(!paths.contains("wow.exe")||!paths.contains("data/patch-1.mpq")||!paths.contains("realmlist.wtf"))throw invalid();
            size=total;if(size==0||hashes.length!=((size+pieceSize-1)/pieceSize)*20)throw invalid();
        }
    }
    private static IOException invalid(){return new IOException("Invalid Octo torrent metadata.");}
    private static Map<String,Object> map(Object value)throws IOException {if(!(value instanceof Map))throw invalid();return (Map<String,Object>)value;}
    private static List<?> list(Object value)throws IOException {if(!(value instanceof List))throw invalid();return (List<?>)value;}
    private static byte[] bytes(Object value)throws IOException {if(!(value instanceof byte[]))throw invalid();return (byte[])value;}
    private static long number(Object value)throws IOException {if(!(value instanceof Long))throw invalid();return (Long)value;}
    private static String text(Object value)throws IOException {
        try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes(value))).toString();}
        catch(CharacterCodingException e){throw invalid();}
    }
    private static final class Decoder {
        final byte[] bytes;int at,items;
        Decoder(byte[] bytes)throws IOException{if(bytes.length<16||bytes.length>MAX_METADATA)throw invalid();this.bytes=bytes;}
        Object read(int depth)throws IOException {
            if(depth>16||at>=bytes.length||++items>160000)throw invalid();int c=bytes[at++];
            if(c=='i') {
                int start=at;while(at<bytes.length&&bytes[at]!='e')at++;
                if(at>=bytes.length||at-start>20)throw invalid();String n=new String(bytes,start,at++-start,StandardCharsets.US_ASCII);
                if(!n.matches("0|-?[1-9][0-9]*"))throw invalid();try{return Long.parseLong(n);}catch(NumberFormatException e){throw invalid();}
            }
            if(c=='l'||c=='d') {
                List<Object> l=new ArrayList<>();Map<String,Object> m=new LinkedHashMap<>();
                while(at<bytes.length&&bytes[at]!='e') {
                    Object v=read(depth+1);
                    if(c=='l')l.add(v);else{String k=text(v);if(m.containsKey(k))throw invalid();m.put(k,read(depth+1));}
                }
                if(at>=bytes.length)throw invalid();at++;return c=='l'?l:m;
            }
            if(c<'0'||c>'9')throw invalid();long n=c-'0';boolean zero=c=='0';int digits=1;
            while(at<bytes.length&&bytes[at]!=':') {
                c=bytes[at++];if(zero||c<'0'||c>'9'||++digits>8)throw invalid();n=n*10+c-'0';
            }
            if(at>=bytes.length||n>bytes.length-++at)throw invalid();byte[] result=Arrays.copyOfRange(bytes,at,at+(int)n);at+=(int)n;return result;
        }
    }
}
