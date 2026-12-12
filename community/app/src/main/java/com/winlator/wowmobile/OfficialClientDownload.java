package com.winlator.wowmobile;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Official complete-client sources are separate from in-place update lists. */
public final class OfficialClientDownload {
    private static final String EN_US_REALMLIST="Data/enUS/realmlist.wtf";
    public enum Provider {
        TRIUMVIRATE(TriumvirateClient.PROVIDER,"Triumvirate",TriumvirateClient.FULL_MANIFEST),
        OCTO(OctoClient.PROVIDER,"OctoWoW",OctoClient.MANIFEST),
        GRIMFALL(GrimfallClient.PROVIDER,"Grimfall",GrimfallClient.MANIFEST);
        public final String id,title,manifest;
        Provider(String id,String title,String manifest){this.id=id;this.title=title;this.manifest=manifest;}
        public boolean matches(File root)throws IOException {
            return this==TRIUMVIRATE?TriumvirateClient.matches(root):this==OCTO?OctoClient.matches(root):GrimfallClient.matches(root);
        }
        public ClientUpdateManifest parse(String json)throws IOException {
            if(this==GRIMFALL)try {
                org.json.JSONObject bundle=new org.json.JSONObject(json);
                return GrimfallClient.parseFull(bundle.getString("base"),bundle.getString("patch"));
            }catch(org.json.JSONException e){throw new IOException("Invalid Grimfall client list.",e);}
            return this==TRIUMVIRATE?TriumvirateClient.parseFull(json,new URL(manifest)):OctoClient.parseFull(json,new URL(manifest));
        }
        ClientUpdateManifest fetch(ClientUpdateEngine engine)throws IOException {
            if(this==GRIMFALL) {
                Set<String> hosts=new HashSet<>(Arrays.asList("patch.grimfallwow.com","grimfallcdn.grimfallwow.com"));
                String base=engine.fetch(new URL(GrimfallClient.BASE_MANIFEST),hosts,4*1024*1024);
                String patch=engine.fetch(new URL(manifest),hosts,4*1024*1024);
                return GrimfallClient.parseFull(base,patch);
            }
            URL source=new URL(manifest);
            return parse(engine.fetch(source,Collections.singleton(source.getHost()),2*1024*1024));
        }
    }
    private OfficialClientDownload() {}
    public static Provider provider(String id)throws IOException {
        for(Provider provider:Provider.values())if(provider.id.equals(id))return provider;
        throw new IOException("Choose a supported client under Game files.");
    }
    /** Read-only, offline search, including remembered and SD-card paths. Do not
     * require a fully updated client: a copied older version can be updated in place. */
    public static ClientDiscovery.Result existing(Provider provider,List<File> roots,List<File> saved,
                                                  File freshRoot,File state,BooleanSupplier cancelled) {
        return ClientDiscovery.refresh(roots,saved,root->{
            if(root.getCanonicalFile().equals(freshRoot.getCanonicalFile()) &&
                    ClientDownloadTarget.owned(root,state,provider.id) &&
                    !ClientDownloadTarget.complete(root,state,provider.id))return false;
            return provider.matches(root);
        },cancelled);
    }
    public static File install(Provider provider,File root,File state,ClientUpdateEngine.Cancel cancel,
            ClientUpdateEngine.Progress progress,ClientUpdateEngine.Connections connections,ClientUpdateEngine.Space space)throws IOException {
        if(cancel.cancelled())throw new InterruptedIOException("Paused.");
        ClientDownloadTarget.claim(root,state,provider.id);
        try(ClientUpdateLease ignored=ClientUpdateLease.update(root)) {
            // A stale Resume after completion never switches back to the full list.
            if(ClientDownloadTarget.complete(root,state,provider.id))return root;
            ClientUpdateEngine engine=new ClientUpdateEngine(root,state,cancel,progress,connections,space,ClientUpdateSources::equivalent);
            progress.report("checking",0,0,"Checking the official download list...");
            ClientUpdateManifest manifest=provider.fetch(engine);
            ClientUpdateEngine.Plan plan=engine.scan(manifest);
            ClientDownloadTarget.requireSpace(root,plan,space.available(root));
            // Finish local setup before the engine clears its pending marker.
            if(provider==Provider.TRIUMVIRATE && manifest.files.stream().noneMatch(entry->EN_US_REALMLIST.equalsIgnoreCase(entry.path)))
                initializeTriumvirateRealm(root);
            engine.apply(plan);
            if(provider==Provider.GRIMFALL)GrimfallClient.initializeRealm(root);
            ClientDownloadTarget.finish(root,state,provider.id);
            return root;
        }
    }

    /** Seed only an owned installation, preserving a verified download or a user's file. */
    private static void initializeTriumvirateRealm(File root)throws IOException {
        Path realm=ClientUpdateManifest.resolve(root,EN_US_REALMLIST).toPath();
        if(Files.exists(realm)) {
            requireRealmFile(realm);
            return;
        }
        Files.createDirectories(realm.getParent());
        byte[] contents=("set realmlist "+TriumvirateClient.DEFAULT_REALM+"\r\n").getBytes(StandardCharsets.US_ASCII);
        try(FileChannel output=FileChannel.open(realm,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)) {
            ByteBuffer data=ByteBuffer.wrap(contents);
            while(data.hasRemaining())output.write(data);
            output.force(true);
        }catch(FileAlreadyExistsException ignored) {
            requireRealmFile(realm);
        }
    }

    private static void requireRealmFile(Path realm)throws IOException {
        String address=ClientRealmFile.realm(realm.toFile());
        if(address.isEmpty() || (!address.equals(TriumvirateClient.DEFAULT_REALM) && TriumvirateClient.DEFAULT_REALM.startsWith(address)))
            throw new IOException("Triumvirate realmlist is empty or invalid. Fix Data/enUS/realmlist.wtf and resume setup.");
    }
}
