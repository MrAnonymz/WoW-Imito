package com.winlator.wowmobile;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Provider-specific, data-only plans. Never execute instructions from a manifest. */
public final class ClientUpdateManifest {
    public static final String EPOCH="epoch-reborn", COA="coa-community", PRIVATE="private";
    public static final long MAX_FILE=16L*1024*1024*1024;
    public final String provider, version, fingerprint, json;
    public final List<Entry> files;
    public final Set<String> hosts;
    public static final class Chunk {
        public final long offset,size; public final String hash;
        Chunk(long offset,long size,String hash){this.offset=offset;this.size=size;this.hash=hash;}
    }
    public static final class Entry {
        public final String path,hash; public final long size; public final URL url;
        public final List<Chunk> chunks;
        final OctoClient.Verification octo;
        Entry(String p,String h,long s,URL u,List<Chunk> c){this(p,h,s,u,c,null);}
        Entry(String p,String h,long s,URL u,List<Chunk> c,OctoClient.Verification v){path=p;hash=h;size=s;url=u;chunks=Collections.unmodifiableList(c);octo=v;}
    }
    ClientUpdateManifest(String provider,String version,String json,List<Entry> files,Set<String> hosts)throws IOException{
        this.provider=provider;this.version=version;this.json=json;this.files=Collections.unmodifiableList(files);
        this.hosts=Collections.unmodifiableSet(hosts);fingerprint=digest(json.getBytes(StandardCharsets.UTF_8));
    }
    public static ClientUpdateManifest parse(String provider,String json,URL source)throws IOException{
        if(GrimfallClient.PROVIDER.equals(provider))return GrimfallClient.parse(json,source);
        if(OctoClient.PROVIDER.equals(provider))return OctoClient.parse(json,source);
        if(TriumvirateClient.PROVIDER.equals(provider))return TriumvirateClient.parse(json,source);
        try {
            if(json.length()>4*1024*1024)throw new IOException("Update list is too large.");
            JSONObject root=new JSONObject(json);
            boolean epoch=EPOCH.equals(provider),coa=COA.equals(provider),priv=PRIVATE.equals(provider);
            if(!epoch&&!coa&&!priv)throw new IOException("Unknown update provider.");
            if(root.getInt(epoch?"formatVersion":"schema")!=1)throw new IOException("This update format needs a newer app.");
            String version=root.getString(epoch?"contentVersion":priv?"clientVersion":"version");
            if(version.isEmpty()||version.length()>128)throw new IOException("Invalid update version.");
            Set<String> hosts=new HashSet<>();hosts.add(source.getHost().toLowerCase(Locale.ROOT));
            if(epoch&&!source.toString().equals("https://updates.project-epoch.org/api/manifest"))throw new IOException("Unexpected Epoch update source.");
            if(coa&&!source.toString().equals("https://launcher-api.coa-development.org/downloads/client/latest.json"))throw new IOException("Unexpected CoA update source.");
            String base=epoch?root.getString("filesBaseUrl"):"";
            if(epoch&&!base.equals("https://updates.project-epoch.org/files/"))throw new IOException("Unexpected Epoch file source.");
            JSONArray list=root.getJSONArray("files");
            if(list.length()<1||list.length()>20000)throw new IOException("Invalid update file count.");
            Set<String> seen=new HashSet<>();List<Entry> files=new ArrayList<>();long total=0;int chunks=0;
            for(int i=0;i<list.length();i++){
                JSONObject item=list.getJSONObject(i);String path=item.getString("path");validatePath(path);
                if(!seen.add(path.toLowerCase(Locale.ROOT)))throw new IOException("Duplicate update path.");
                long size=item.getLong("size");String hash=validHash(item.getString("sha256"));
                if(size<0||size>MAX_FILE||(total+=size)>128L*1024*1024*1024)throw new IOException("Invalid update size.");
                // A provider cannot overwrite user settings, input addons or our renderer.
                if(!managedPath(provider,path))continue;
                URL url;
                if(epoch)url=new URL(base+new URI(null,null,path,null).toASCIIString());
                else if(coa)url=new URL("https://launcher-api.coa-development.org/downloads/client/objects/"+hash);
                else {
                    String relative=item.getString("url");
                    if(!relative.startsWith("files/")||!URLDecoder.decode(relative.replace("+","%2B"),"UTF-8").equals("files/"+path))throw new IOException("Invalid update URL.");
                    url=new URL(source,relative);
                }
                validateUrl(url,hosts);
                List<Chunk> parts=new ArrayList<>();JSONArray input=item.optJSONArray("chunks");long end=0;
                if(input!=null){
                    if((chunks+=input.length())>100000)throw new IOException("Too many update parts.");
                    for(int j=0;j<input.length();j++){
                        JSONObject c=input.getJSONObject(j);long offset=c.getLong("offset"),length=c.getLong("size");
                        if(offset!=end||length<=0||length>64L*1024*1024||length>size-end)throw new IOException("Invalid update part layout.");
                        parts.add(new Chunk(offset,length,validHash(c.getString("sha256"))));end+=length;
                    }
                    if(end!=size)throw new IOException("Incomplete update parts.");
                }
                files.add(new Entry(path,hash,size,url,parts));
            }
            if(files.isEmpty()|| (epoch&&!seen.contains("epochconnection.dll")) || (coa&&!seen.contains("ascension.exe")))throw new IOException("Wrong or empty client update.");
            return new ClientUpdateManifest(provider,version,json,files,hosts);
        }catch(JSONException|URISyntaxException|IllegalArgumentException ex){throw new IOException("Invalid client update list.",ex);}
    }
    public static boolean managedPath(String provider,String path){
        String p=path.toLowerCase(Locale.ROOT),name=p.substring(p.lastIndexOf('/')+1);
        if(p.startsWith("wtf/")||p.startsWith("cache/")||p.startsWith("logs/")||p.startsWith("errors/")||p.startsWith("interface/addons/")||p.startsWith(".")||
            name.endsWith(".log")||name.endsWith(".wtf")||name.endsWith(".ini")||name.endsWith(".conf")||name.endsWith(".cfg")||
            Arrays.asList("d3d8.dll","d3d9.dll","d3d10.dll","d3d10core.dll","d3d11.dll","d3d12.dll","dxgi.dll","opengl32.dll","vulkan-1.dll").contains(name))return false;
        if(p.startsWith("data/"))return p.endsWith(".mpq")||name.equals("listarchive")||
                GrimfallClient.PROVIDER.equals(provider)&&Arrays.asList("data/extensions/clientextensions.dll","data/extensions/discord_game_sdk.dll").contains(p)||
                p.startsWith("data/content/")&&(name.endsWith(".json")||name.endsWith(".loc"))||
                p.matches("data/[a-z]{4}/interface/cinematics/[^/]+\\.avi");
        if(p.startsWith("interface/"))return p.startsWith("interface/glues/")||p.startsWith("interface/gluexml/");
        if(p.startsWith("fonts/"))return name.endsWith(".ttf");
        if(p.indexOf('/')>=0)return false;
        if(EPOCH.equals(provider))return p.equals("wow.exe")||p.equals("epochconnection.dll");
        if(GrimfallClient.PROVIDER.equals(provider))return p.equals("wow.exe");
        if(TriumvirateClient.PROVIDER.equals(provider))return Arrays.asList("wow.exe","awesomewotlklib.dll","skia.dll","clientext.dll","questlogext.dll").contains(p);
        if(COA.equals(provider))return Arrays.asList("ascension.exe","extensions.dll","mmgr64.exe","ascension.ok","client-release.json","discord_game_sdk.dll","divxdecoder.dll","divxtac.dll","wowerror.exe").contains(p);
        return p.endsWith(".exe")||p.endsWith(".dll");
    }
    public static void validateUrl(URL url,Set<String> hosts)throws IOException{
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||url.getRef()!=null||url.getPort()!=-1&&url.getPort()!=443||
                !hosts.contains(url.getHost().toLowerCase(Locale.ROOT)))throw new IOException("Untrusted update address.");
    }
    public static void validatePath(String path)throws IOException{
        if(path.isEmpty()||path.length()>240||path.startsWith("/")||path.contains("\\")||path.contains(":")||path.contains("%")||path.contains("?")||path.contains("#"))throw new IOException("Unsafe update path.");
        for(String part:path.split("/",-1))if(part.isEmpty()||part.equals(".")||part.equals("..")||part.endsWith(".")||part.endsWith(" ")||part.chars().anyMatch(c->c<32||c==127))throw new IOException("Unsafe update path.");
    }
    /** Case-insensitive WoW paths; ambiguous duplicates and links fail closed. */
    public static File resolve(File root,String relative)throws IOException{
        return new Resolver(root).resolve(relative);
    }
    /** One inventory per scan/apply under the client update lease. A full client
     * can contain thousands of files in one folder: listing that folder for
     * every file turns preparation into quadratic work on Android shared storage.
     * Only names are cached; links/containment are checked on every resolution.
     * A new operation always inventories the actual filesystem again. */
    static final class Resolver {
        private final File root;private final String prefix;
        private final Map<String,Map<String,String>> directories=new HashMap<>();
        Resolver(File root)throws IOException {
            if(Files.isSymbolicLink(root.toPath()))throw new IOException("Unsafe linked client path.");
            this.root=root.getCanonicalFile();prefix=this.root.getPath()+File.separator;
        }
        File resolve(String relative)throws IOException {
            validatePath(relative);File cursor=root;
            if(Files.isSymbolicLink(root.toPath())||!root.equals(root.getCanonicalFile()))throw new IOException("Unsafe linked client path.");
            for(String part:relative.split("/")){
                Map<String,String> names=directories.get(cursor.getPath());
                if(names==null){
                    names=new HashMap<>();String[] siblings=cursor.list();
                    if(siblings==null&&cursor.exists())throw new IOException("Cannot read client folder.");
                    if(siblings!=null)for(String name:siblings){String key=name.toLowerCase(Locale.ROOT);names.put(key,names.containsKey(key)?null:name);}
                    directories.put(cursor.getPath(),names);
                }
                String key=part.toLowerCase(Locale.ROOT);
                if(!names.containsKey(key))names.put(key,part);
                String actual=names.get(key);
                if(actual==null)throw new IOException("Ambiguous client file names.");
                cursor=new File(cursor,actual);
                if(Files.isSymbolicLink(cursor.toPath())||!cursor.getCanonicalPath().startsWith(prefix))throw new IOException("Unsafe linked client path.");
            }
            return cursor;
        }
    }
    static String validHash(String hash)throws IOException{if(!hash.matches("[a-fA-F0-9]{64}"))throw new IOException("Invalid update checksum.");return hash.toLowerCase(Locale.ROOT);}
    public static String digest(byte[] bytes)throws IOException{try{return hex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IOException(e);}}
    static String hex(byte[] bytes){char[] out=new char[bytes.length*2],digits="0123456789abcdef".toCharArray();for(int i=0;i<bytes.length;i++){out[i*2]=digits[(bytes[i]>>>4)&15];out[i*2+1]=digits[bytes[i]&15];}return new String(out);}
}
