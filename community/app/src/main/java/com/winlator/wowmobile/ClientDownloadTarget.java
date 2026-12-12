package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Explicit fresh installs only. A copied client is never adopted as a download target. */
public final class ClientDownloadTarget {
    private static final String RECORD="fresh-install.properties";
    private static final long RESERVE=2L*1024*1024*1024;
    private ClientDownloadTarget() {}

    public static boolean owned(File root,File state,String provider)throws IOException {
        if(!root.exists())return false;
        File marker=ClientUpdateManifest.resolve(root,".imito-update/"+RECORD);
        File record=new File(state,RECORD);
        if(!marker.isFile()||!record.isFile())return false;
        Properties own=ClientUpdateEngine.load(record), shared=ClientUpdateEngine.load(marker);
        String token=own.getProperty("token","");
        return token.matches("[a-f0-9-]{36}") && token.equals(shared.getProperty("token")) &&
                provider.equals(own.getProperty("provider")) && provider.equals(shared.getProperty("provider")) &&
                root.getCanonicalPath().equals(own.getProperty("root"));
    }

    public static void claim(File root,File state,String provider)throws IOException {
        if(owned(root,state,provider))return;
        // Do not even adopt an empty pre-existing directory. This prevents a
        // stale button/resume operation from overwriting a newly copied client.
        if(root.exists())throw new IOException("This folder already exists. Use Game files to select your existing client.");
        if(!root.getAbsoluteFile().equals(root.getCanonicalFile()))throw new IOException("Unsafe download folder.");
        ClientUpdateEngine.mkdir(root.getParentFile());
        Files.createDirectory(root.toPath());
        ClientUpdateEngine.mkdir(state);
        ClientUpdateEngine.mkdir(new File(root,".imito-update"));
        Properties owner=new Properties();
        owner.setProperty("token",UUID.randomUUID().toString());
        owner.setProperty("provider",provider);owner.setProperty("root",root.getCanonicalPath());
        ClientUpdateEngine.save(new File(state,RECORD),owner);
        ClientUpdateEngine.save(new File(root,".imito-update/"+RECORD),owner);
        // Block Play even if the process stops after Wow.exe but before MPQs.
        Properties pending=new Properties();pending.setProperty("provider",provider);
        ClientUpdateEngine.save(new File(root,".imito-update/pending.properties"),pending);
    }

    public static boolean complete(File root,File state,String provider)throws IOException {
        return owned(root,state,provider) && new File(state,"fresh-complete").isFile() &&
                !ClientUpdateEngine.incomplete(root);
    }

    public static void requireSpace(File root,ClientUpdateEngine.Plan plan,long available)throws IOException {
        // New files accumulate; checking just the largest file (sufficient for
        // replacement updates) can strand a fresh install halfway through.
        long growth=0,peak=0;
        ClientUpdateManifest.Resolver paths=new ClientUpdateManifest.Resolver(root);
        for(ClientUpdateManifest.Entry entry:plan.changed) {
            File target=paths.resolve(entry.path);
            File part=paths.resolve(".imito-update/"+entry.hash+".part");
            long staged=part.isFile()?Math.min(entry.size,part.length()):0;
            long adding=entry.size-staged;
            peak=Math.max(peak,Math.addExact(growth,adding));
            growth=Math.max(0,Math.addExact(growth,adding)-(target.isFile()?target.length():0));
        }
        long need=Math.addExact(peak,RESERVE);
        if(available<need)throw new IOException(String.format(Locale.ROOT,
                "This download needs %.2f GiB of free space, including installation space.",need/1073741824.0));
    }

    public static void finish(File root,File state,String provider)throws IOException {
        if(!owned(root,state,provider)||ClientUpdateEngine.incomplete(root))throw new IOException("The client download is not complete.");
        ClientUpdateEngine.write(new File(state,"fresh-complete"),provider.getBytes(StandardCharsets.UTF_8));
    }
}
