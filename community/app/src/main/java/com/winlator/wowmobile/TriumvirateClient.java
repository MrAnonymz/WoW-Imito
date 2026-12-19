package com.winlator.wowmobile;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.json.*;

/** Official Triumvirate launcher metadata, HTTPS only; no launcher execution. */
public final class TriumvirateClient {
    public static final String PROVIDER="triumvirate";
    public static final String MANIFEST="https://triumvirate-wow.com/downloads/listfile-v2-lite.nv";
    public static final String FULL_MANIFEST="https://triumvirate-wow.com/downloads/listfile-v2.nv";
    static final String DEFAULT_REALM="triumvirate-wow.com";
    static final String LEGACY_MANIFEST="https://triumvirate-wow.com/downloads/listfile.nv";
    static final String BASE_HOST="triumvirate-client.s3.eu-west-par.io.cloud.ovh.net";
    // Public protocol constant from the official launcher, not an account key.
    private static final byte[] KEY="NextVisionGameUpdaterKey12345678".getBytes(StandardCharsets.US_ASCII);
    private static final String EXE_SHA="52873609db3e263135b8fdba413c74b62deee599c109b095f25c08cd8580a3c1";
    private TriumvirateClient() {}
    public static boolean matches(File root)throws IOException {
        if(!ClientUpdateManifest.resolve(root,"AwesomeWotlkLib.dll").isFile()||!ClientUpdateManifest.resolve(root,"skia.dll").isFile())return false;
        File exe=ClientUpdateManifest.resolve(root,"Wow.exe");
        if(!exe.isFile()||exe.length()<1024||exe.length()>32L*1024*1024)return false;
        byte[] bytes=java.nio.file.Files.readAllBytes(exe.toPath());
        String imports=new String(bytes,StandardCharsets.ISO_8859_1);
        if(!imports.contains("AwesomeWotlkLib.dll") &&
                !(imports.contains("ClientExt.dll") && ClientUpdateManifest.resolve(root,"ClientExt.dll").isFile()))return false;
        if(EXE_SHA.equals(ClientUpdateManifest.digest(bytes)))return true;
        Pattern realm=Pattern.compile("(?im)^\\s*set\\s+realmlist\\s+\"?triumvirate-wow\\.com\"?\\s*$");
        for(String path:new String[]{"realmlist.wtf","Data/enUS/realmlist.wtf","Data/enGB/realmlist.wtf","WTF/Config.wtf"}) {
            File file=ClientUpdateManifest.resolve(root,path);
            if(file.isFile()&&file.length()<=65536&&realm.matcher(ClientUpdateEngine.read(file,65536)).find())return true;
        }
        return false;
    }
    static String decode(byte[] bytes)throws IOException {
        if(bytes.length<32||bytes.length>2*1024*1024||bytes.length%16!=0)throw new IOException("Invalid Triumvirate update list.");
        try {
            Cipher cipher=Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(KEY,"AES"),new IvParameterSpec(bytes,0,16));
            byte[] json=cipher.doFinal(bytes,16,bytes.length-16);
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(json)).toString();
        }catch(GeneralSecurityException|CharacterCodingException e){throw new IOException("Cannot read the official Triumvirate update list.",e);}
    }
    public static ClientUpdateManifest parse(String json,URL source)throws IOException {
        return parse(json, source, false);
    }
    public static ClientUpdateManifest parseFull(String json,URL source)throws IOException {
        if(!FULL_MANIFEST.equals(source.toString()))throw new IOException("Unexpected Triumvirate download source.");
        return parse(json, source, true);
    }
    static boolean encryptedSource(URL source) {
        String value=source.toString();
        return MANIFEST.equals(value)||FULL_MANIFEST.equals(value)||LEGACY_MANIFEST.equals(value);
    }
    private static ClientUpdateManifest parse(String json,URL source,boolean full)throws IOException {
        if(!encryptedSource(source)||json.length()>2*1024*1024)throw new IOException("Unexpected Triumvirate update source.");
        try {
            JSONObject body=new JSONObject(json);
            boolean v2=body.has("shadowedGameFiles");
            if(full&&!v2)throw new IOException("A full Triumvirate download list is required.");
            Map<String,ClientUpdateManifest.Entry> files=new LinkedHashMap<>();Set<String> paths=new HashSet<>();long total=0;
            for(String group:new String[]{"gameFiles","updates"}) {
                JSONArray list=body.getJSONArray(group);if(list.length()>10000)throw new IOException("Too many Triumvirate update files.");
                boolean game=group.equals("gameFiles");String type=game?"game-file":"update",folder=game?"game-files/":"updates/";
                Set<String> groupPaths=new HashSet<>();
                for(int i=0;i<list.length();i++) {
                    JSONObject item=list.getJSONObject(i);String path=item.getString("path");ClientUpdateManifest.validatePath(path);
                    String checksum=item.getString("hash").toLowerCase(Locale.ROOT);long size=item.getLong("size");
                    String key=path.toLowerCase(Locale.ROOT);
                    if(!checksum.matches("[a-f0-9]{8}")||size<0||size>ClientUpdateManifest.MAX_FILE||(total+=size)>128L*1024*1024*1024||
                        !type.equals(item.getString("fileType"))||!groupPaths.add(key))throw new IOException("Invalid Triumvirate file entry.");
                    paths.add(key);
                    if(!(full ? freshPath(path) : ClientUpdateManifest.managedPath(PROVIDER,path)))continue;
                    if(!v2&&(game&&path.contains("/")||!game&&!key.startsWith("data/")))throw new IOException("Unexpected Triumvirate file location.");
                    // The v2 launcher serves BOTH base files and updates from
                    // its CDN. The old website still has some patches, but no
                    // longer has QuestLogExt.dll (404), stranding fresh installs.
                    String base=v2 ? "https://"+BASE_HOST+"/Triumvirate/"+folder : "https://triumvirate-wow.com/downloads/"+folder;
                    URL url=new URL(base+new URI(null,null,path,null).toASCIIString());
                    // Official v2 updates override older base entries. Never use
                    // shadowedGameFiles or optional HD packs as the default client.
                    files.put(key,new ClientUpdateManifest.Entry(path,"xxh32-"+checksum,size,url,Collections.emptyList()));
                }
            }
            List<String> missing=new ArrayList<>();
            missingFiles(missing,files.keySet(),"Wow.exe");
            // The official v2 lists retired QuestLogExt.dll in December 2026.
            // Older lists still download and verify it via the normal managed path.
            if(v2)missingFiles(missing,files.keySet(),"ClientExt.dll");
            if(!v2||full)missingFiles(missing,paths,"AwesomeWotlkLib.dll","skia.dll");
            if(full)missingFiles(missing,files.keySet(),"Data/common.MPQ","Data/lichking.MPQ");
            if(!missing.isEmpty())throw new IOException("Incomplete Triumvirate " + (full?"full":"update") +
                    " list. Missing required files: " + String.join(", ",missing) + ".");
            return new ClientUpdateManifest(PROVIDER,ClientUpdateManifest.digest(json.getBytes(StandardCharsets.UTF_8)),json,
                    new ArrayList<>(files.values()),new HashSet<>(Arrays.asList("triumvirate-wow.com",BASE_HOST)));
        }catch(JSONException|URISyntaxException|IllegalArgumentException e){throw new IOException("Invalid Triumvirate update list.",e);}
    }
    private static void missingFiles(List<String> missing,Set<String> paths,String... required) {
        for(String path:required)if(!paths.contains(path.toLowerCase(Locale.ROOT)))missing.add(path);
    }
    /** Seed original game data only into a newly owned installation. Updates
     * continue to protect player settings, addons and Imito's graphics DLLs. */
    private static boolean freshPath(String path) {
        String p=path.toLowerCase(Locale.ROOT),name=p.substring(p.lastIndexOf('/')+1);
        if(p.startsWith("wtf/")||p.startsWith("cache/")||p.startsWith("logs/")||p.startsWith("errors/")||p.startsWith("."))return false;
        if(Arrays.asList("d3d8.dll","d3d9.dll","d3d10.dll","d3d10core.dll","d3d11.dll","d3d12.dll","dxgi.dll","opengl32.dll","vulkan-1.dll","dbghelp.dll").contains(name))return false;
        if(ClientUpdateManifest.managedPath(PROVIDER,path))return true;
        if(p.equals("data/enus/realmlist.wtf"))return true;
        if(p.startsWith("interface/"))return !name.endsWith(".exe")&&!name.endsWith(".dll")&&!name.endsWith(".so");
        if(p.startsWith("fonts_awesomewotlk/"))return name.endsWith(".ttf");
        return p.indexOf('/')<0&&(name.endsWith(".dll")||p.equals("wowerror.exe"));
    }
}
