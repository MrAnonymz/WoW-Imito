package com.winlator.wowmobile;

import java.io.IOException;
import java.net.URL;
import java.util.*;
import org.json.*;

/** A direct, exact-base patch. No version chaining or best-effort patching. */
public final class AppUpdateDelta {
    public final String baseSha256, sha256, signerSha256;
    public final long baseBytes, baseCode, bytes;
    public final URL url;

    public AppUpdateDelta(JSONObject json, AppUpdateRelease target) throws IOException {
        if (!"imito-copy-v1".equals(json.optString("format"))) throw new IOException("Unknown patch format.");
        baseSha256=digest(json.optString("baseSha256"));
        sha256=digest(json.optString("sha256"));
        signerSha256=digest(json.optString("signerSha256"));
        baseBytes=json.optLong("baseBytes",-1); baseCode=json.optLong("baseCode",-1);
        bytes=json.optLong("bytes",-1); url=AppUpdateRelease.https(json.optString("url"));
        if (baseBytes<1024 || baseBytes>AppUpdateRelease.MAX_APK_BYTES || baseCode<1 ||
                target.versionCode<1 || baseCode>=target.versionCode || bytes<64 || bytes>=target.bytes)
            throw new IOException("Invalid patch bounds.");
    }

    public JSONObject json() {
        JSONObject value=new JSONObject();
        try { value.put("format","imito-copy-v1").put("baseSha256",baseSha256).put("baseBytes",baseBytes)
                .put("baseCode",baseCode).put("sha256",sha256).put("bytes",bytes)
                .put("signerSha256",signerSha256).put("url",url.toString()); }
        catch(JSONException impossible) {throw new IllegalStateException(impossible);}
        return value;
    }

    public static String digest(String value) throws IOException {
        if(value==null || !value.matches("[a-fA-F0-9]{64}"))throw new IOException("Invalid SHA-256.");
        return value.toLowerCase(Locale.ROOT);
    }

    public static List<AppUpdateDelta> parse(JSONObject json,AppUpdateRelease release) {
        List<AppUpdateDelta> result=new ArrayList<>();
        JSONArray array=json.optJSONArray("deltas");
        if(array==null || array.length()>64)return result;
        for(int i=0;i<array.length();i++)try {
            JSONObject entry=array.optJSONObject(i);
            if(entry!=null)result.add(new AppUpdateDelta(entry,release));
        }catch(IOException ignored) { /* Optional optimization: full APK remains available. */ }
        return result;
    }

    public static AppUpdateDelta select(List<AppUpdateDelta> options,long code,long size,
                                        String hash,Set<String> signers) {
        AppUpdateDelta best=null;
        if(signers.size()!=1)return null;
        for(AppUpdateDelta option:options)if(option.baseCode==code && option.baseBytes==size &&
                option.baseSha256.equals(hash) && signers.contains(option.signerSha256) &&
                (best==null || option.bytes<best.bytes))best=option;
        return best;
    }
}
