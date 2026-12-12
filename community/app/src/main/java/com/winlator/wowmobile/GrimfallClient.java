package com.winlator.wowmobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.math.BigInteger;
import java.util.*;
import org.json.*;

/** Protocol from the official Grimfall Launcher 4.1.50. Never run its launcher. */
public final class GrimfallClient {
    public static final String PROVIDER="grimfall", MANIFEST="https://patch.grimfallwow.com/api/patching/1/manifest";
    public static final String BASE_MANIFEST="https://patch.grimfallwow.com/api/patching/1/manifest/baseclient";
    private static final String EXTENSION="data/extensions/clientextensions.dll";
    // Official patch-o GlueStrings.lua SERVER_REALMLIST_IP (build 10).
    // The generic base CDN serves a retail realmlist that also disagrees with
    // its manifest. Realm settings are local configuration, not base payload.
    static final String DEFAULT_REALM="151.80.21.213";
    public static boolean matches(File root)throws IOException {
        File dll=ClientUpdateManifest.resolve(root,EXTENSION);
        if(!dll.isFile()||dll.length()<4096||dll.length()>32L*1024*1024)return false;
        // The PE product-version resource is at the end of this module. Read
        // a bounded tail, not all client MPQs, on each launcher check.
        try(RandomAccessFile in=new RandomAccessFile(dll,"r")) {
            int n=(int)Math.min(in.length(),512*1024);byte[] tail=new byte[n];in.seek(in.length()-n);in.readFully(tail);
            byte[] marker="GrimfallWoW Client Extensions".getBytes(StandardCharsets.UTF_16LE);
            outer:for(int i=0;i<=tail.length-marker.length;i++) {
                for(int j=0;j<marker.length;j++)if(tail[i+j]!=marker[j])continue outer;
                return true;
            }
            return false;
        }
    }
    static ClientUpdateManifest parse(String json,URL source)throws IOException {
        return parsePatch(json,source,false);
    }
    private static ClientUpdateManifest parsePatch(String json,URL source,boolean fresh)throws IOException {
        if(!MANIFEST.equals(source.toString())||json.length()>4*1024*1024)throw new IOException("Unexpected Grimfall update source.");
        try {
            // JSON implementations may round unsigned 64-bit numeric values.
            // Preserve the exact decimal digits before parsing, like the launcher.
            JSONObject root=new JSONObject(json.replaceAll("(?i)(\"fileHash\"\\s*:\\s*)(-?\\d+)","$1\"$2\""));
            String build=value(root,"buildHash","BuildHash").toString();
            if(!build.matches("[a-fA-F0-9]{64}"))throw new IOException("Invalid Grimfall build.");
            JSONObject entries=root.getJSONObject("Files");
            if(entries.length()<2||entries.length()>20000)throw new IOException("Invalid Grimfall file count.");
            List<ClientUpdateManifest.Entry> files=new ArrayList<>();Set<String> seen=new HashSet<>();long total=0;
            Iterator<String> keys=entries.keys();
            while(keys.hasNext()) {
                String key=keys.next();
                JSONObject row=entries.getJSONObject(key);
                String path=value(row,"relativePath","RelativePath").toString().replace('\\','/');
                ClientUpdateManifest.validatePath(path);
                if(!key.replace('\\','/').equalsIgnoreCase(path)||!seen.add(path.toLowerCase(Locale.ROOT)))throw new IOException("Ambiguous Grimfall update path.");
                long size=Long.parseLong(value(row,"length","Length").toString());
                if(size<0||size>ClientUpdateManifest.MAX_FILE||(total+=size)>128L*1024*1024*1024)throw new IOException("Invalid Grimfall file size.");
                String decimal=value(row,"fileHash","FileHash").toString();
                if(!decimal.matches("[0-9]{1,20}"))throw new IOException("Invalid Grimfall checksum.");
                BigInteger hash=new BigInteger(decimal);
                if(hash.bitLength()>64)throw new IOException("Invalid Grimfall checksum.");
                if(!(fresh?freshPath(path):ClientUpdateManifest.managedPath(PROVIDER,path)))continue;
                String checksum=String.format(Locale.ROOT,"%016x",hash.longValue());
                String encoded=Base64.getUrlEncoder().withoutPadding().encodeToString(path.getBytes(StandardCharsets.UTF_8));
                URL url=new URL("https://patch.grimfallwow.com/api/Patching/1/download/file/"+build+"/"+encoded);
                files.add(new ClientUpdateManifest.Entry(path,"xxh64-"+checksum,size,url,Collections.emptyList()));
            }
            if(!seen.contains("wow.exe")||!seen.contains(EXTENSION))throw new IOException("Wrong Grimfall client manifest.");
            return new ClientUpdateManifest(PROVIDER,build,json,files,new HashSet<>(Arrays.asList("patch.grimfallwow.com","patchr2.grimfallwow.com")));
        } catch(JSONException|IllegalArgumentException e){throw new IOException("Invalid Grimfall update list.",e);}
    }
    public static ClientUpdateManifest parseFull(String baseJson,String patchJson)throws IOException {
        if(baseJson.length()>4*1024*1024)throw new IOException("Grimfall base list is too large.");
        try {
            JSONObject base=new JSONObject(baseJson.replaceAll("(?i)(\"fileHash\"\\s*:\\s*)([0-9]+)","$1\"$2\""));
            JSONObject entries=base.getJSONObject("Files");
            if(entries.length()<2||entries.length()>20000)throw new IOException("Invalid Grimfall base file count.");
            Map<String,ClientUpdateManifest.Entry> files=new LinkedHashMap<>();Set<String> seen=new HashSet<>();long total=0;
            Iterator<String> keys=entries.keys();
            while(keys.hasNext()) {
                String key=keys.next();JSONObject row=entries.getJSONObject(key);
                String path=value(row,"relativePath","RelativePath").toString().replace('\\','/');
                ClientUpdateManifest.validatePath(path);
                String lower=path.toLowerCase(Locale.ROOT);
                if(!key.replace('\\','/').equalsIgnoreCase(path)||!seen.add(lower))throw new IOException("Ambiguous Grimfall base path.");
                long size=Long.parseLong(value(row,"length","Length").toString());
                if(size<0||size>ClientUpdateManifest.MAX_FILE||(total+=size)>128L*1024*1024*1024)throw new IOException("Invalid Grimfall base size.");
                String decimal=value(row,"fileHash","FileHash").toString();
                if(!decimal.matches("[0-9]{1,20}")||new BigInteger(decimal).bitLength()>64)throw new IOException("Invalid Grimfall base checksum.");
                if(!freshPath(path)||lower.equals("realmlist.wtf")||lower.matches("data/[a-z]{4}/realmlist\\.wtf"))continue;
                // This legacy base manifest was serialized through JavaScript
                // Number and has rounded uint64 digits. Compare the full local
                // XXH64 after the same double conversion, never size alone.
                String hash="xxh64f-"+String.format(Locale.ROOT,"%016x",Double.doubleToLongBits(Double.parseDouble(decimal)));
                URL url=new URL("https://baseclient-r2.grimfallwow.com/"+new URI(null,null,path,null).toASCIIString());
                files.put(lower,new ClientUpdateManifest.Entry(path,hash,size,url,Collections.emptyList()));
            }
            ClientUpdateManifest patch=parsePatch(patchJson,new URL(MANIFEST),true);
            for(ClientUpdateManifest.Entry entry:patch.files)files.put(entry.path.toLowerCase(Locale.ROOT),entry);
            if(!files.containsKey("wow.exe")||!files.containsKey("data/common.mpq")||!files.containsKey("data/lichking.mpq"))
                throw new IOException("Incomplete Grimfall client list.");
            String json=new JSONObject().put("base",baseJson).put("patch",patchJson).toString();
            Set<String> hosts=new HashSet<>(patch.hosts);hosts.add("baseclient-r2.grimfallwow.com");
            return new ClientUpdateManifest(PROVIDER,patch.version,json,new ArrayList<>(files.values()),hosts);
        }catch(JSONException|IllegalArgumentException|URISyntaxException e){throw new IOException("Invalid Grimfall base list.",e);}
    }
    /** Called only for an owned fresh install after every game file verifies. */
    static void initializeRealm(File root)throws IOException {
        File realm=ClientUpdateManifest.resolve(root,"Data/enUS/realmlist.wtf");
        if(realm.exists())return;
        java.nio.file.Files.createDirectories(realm.getParentFile().toPath());
        try {
            java.nio.file.Files.write(realm.toPath(),("set realmlist "+DEFAULT_REALM+"\r\n").getBytes(StandardCharsets.US_ASCII),
                    java.nio.file.StandardOpenOption.CREATE_NEW,java.nio.file.StandardOpenOption.WRITE);
        }catch(java.nio.file.FileAlreadyExistsException ignored){} // Preserve a concurrent user choice.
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
    private static Object value(JSONObject row,String lower,String upper)throws IOException,JSONException {
        if(row.has(lower)==row.has(upper))throw new IOException("Missing or ambiguous Grimfall field.");
        return row.get(row.has(lower)?lower:upper);
    }
}
