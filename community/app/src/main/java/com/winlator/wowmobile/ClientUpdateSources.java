package com.winlator.wowmobile;

import java.io.*;
import java.net.URL;
import java.util.*;
import org.json.*;

/** Explicit client identities: a realm name or Ascension.exe alone is not enough. */
public final class ClientUpdateSources {
    public static final String REBUFFED = "wrath-rebuffed";
    public static final class Source {
        public final String id, title;
        public final URL url;
        Source(String id, String title, String url) throws IOException {
            this.id=id; this.title=title; this.url=new URL(url);
        }
    }

    public static Source detect(File root) throws IOException {
        if (OctoClient.matches(root))
            return new Source(OctoClient.PROVIDER,"OctoWoW",OctoClient.MANIFEST);
        if (TriumvirateClient.matches(root))
            return new Source(TriumvirateClient.PROVIDER,"Triumvirate",TriumvirateClient.MANIFEST);
        if (GrimfallClient.matches(root))
            return new Source(GrimfallClient.PROVIDER,"Grimfall",GrimfallClient.MANIFEST);
        if (ClientUpdateManifest.resolve(root,"rebuffed.dll").isFile() || ClientUpdateManifest.resolve(root,"rebuffed-ptr.dll").isFile())
            return new Source(REBUFFED,"Wrath Rebuffed","https://rebuffed.gamefreedom.org/.version");
        if (ClientUpdateManifest.resolve(root,"EpochConnection.dll").isFile() &&
                ClientUpdateManifest.resolve(root,"Data/enUS").isDirectory())
            return new Source(ClientUpdateManifest.EPOCH,"Project Epoch Reborn","https://updates.project-epoch.org/api/manifest");
        File marker=ClientUpdateManifest.resolve(root,"CLIENT-RELEASE.json");
        if (marker.isFile() && ClientUpdateManifest.resolve(root,"Ascension.exe").isFile()) {
            try {
                JSONObject release=new JSONObject(ClientUpdateEngine.read(marker,65536));
                // The tested community distribution. Never substitute its files
                // into the official Ascension/CoA client, which has a separate updater.
                if (release.optString("releaseId").startsWith("descension-") && release.optInt("clientRevision",0)>0)
                    return new Source(ClientUpdateManifest.COA,"CoA / Descension (community)","https://launcher-api.coa-development.org/downloads/client/latest.json");
            } catch (JSONException e) { throw new IOException("Cannot identify this client's update source.",e); }
        }
        return privateSource(root);
    }

    private static Source privateSource(File root) throws IOException { return null; }

    public static ClientUpdateManifest parse(Source source,String json)throws IOException {
        validatePrivate(source,json);
        return ClientUpdateManifest.parse(source.id,json,source.url);
    }
    private static void validatePrivate(Source source,String json) throws IOException {}
    public static void seedPrivateCache(ClientUpdateEngine engine,File root,File appFiles) throws IOException {}

    public static boolean equivalent(String path,String expected,String actual) {
        return path.equalsIgnoreCase("Extensions.dll") &&
                expected.equals("3451a91b6b68980ab895a63bc6f121c312023c3698310a33d2a6878adbae9a2e") &&
                actual.equals("d9de5b8ecb3a31dc7356bd1461f19f0b4ec894534561a40c521f319d49b5d890");
    }

    public static boolean rebuffedCurrent(File root,String online) throws IOException {
        File local=ClientUpdateManifest.resolve(root,".version");
        if (!local.isFile()) return false;
        String installed=ClientUpdateEngine.read(local,16384).trim();
        String[] own=installed.split("\\|",-1);
        if (own.length<2 || !own[1].matches("[a-fA-F0-9]{32}")) throw new IOException("Unrecognized Wrath Rebuffed version file.");
        for (String line:online.split("\\r?\\n")) {
            String[] remote=line.trim().split("\\|",-1);
            if (remote.length>=2 && own[0].equals(remote[0]) && remote[1].matches("[a-fA-F0-9]{32}"))
                return own[1].equalsIgnoreCase(remote[1]);
        }
        throw new IOException("The update server did not list this Wrath Rebuffed channel.");
    }
}
