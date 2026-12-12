package com.winlator.wowmobile;

import java.io.IOException;
import java.net.URL;
import java.util.Locale;
import java.util.List;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONObject;

/** Untrusted update metadata. APK identity/signature is checked separately. */
public final class AppUpdateRelease {
    public static final long MAX_APK_BYTES = 1024L * 1024 * 1024;
    public final String version, packageName, sha256;
    public final URL url;
    public final long bytes, versionCode;
    public List<AppUpdateDelta> deltas=Collections.emptyList();
    public URL deltaIndexUrl;
    public String deltaIndexSha256;
    public long deltaIndexBytes;

    private AppUpdateRelease(String version, String packageName, String url, long bytes,
                             String sha256, long versionCode) throws IOException {
        if (!version.matches("[0-9]{1,5}(\\.[0-9]{1,5}){2,3}") ||
                !packageName.matches("[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+") ||
                bytes < 1024 || bytes > MAX_APK_BYTES || versionCode < 0 ||
                !sha256.matches("[0-9a-fA-F]{64}")) throw new IOException("Invalid app update information.");
        this.version=version; this.packageName=packageName; this.url=https(url);
        this.bytes=bytes; this.sha256=sha256.toLowerCase(Locale.ROOT); this.versionCode=versionCode;
    }

    public static URL https(String value) throws IOException {
        URL url=new URL(value);
        if (!"https".equals(url.getProtocol()) || url.getHost().isEmpty() || url.getUserInfo()!=null ||
                url.getRef()!=null || (url.getPort()!=-1 && url.getPort()!=443))
            throw new IOException("An HTTPS update address is required.");
        return url;
    }

    public static AppUpdateRelease github(JSONObject release, String packageName) throws IOException {
        if (release.optBoolean("draft",true) || release.optBoolean("prerelease",true)) return null;
        String tag=release.optString("tag_name","");
        if (!tag.matches("v[0-9]{1,5}(\\.[0-9]{1,5}){2,3}")) return null;
        JSONArray assets=release.optJSONArray("assets");
        if (assets==null || assets.length()>100) throw new IOException("App update has no APK.");
        AppUpdateRelease found=null;
        for (int i=0;i<assets.length();i++) {
            JSONObject asset=assets.optJSONObject(i);
            if (asset==null || !"WoW-Imito-Public.apk".equals(asset.optString("name"))) continue;
            String address=asset.optString("browser_download_url","");
            String expected="https://github.com/MrAnonymz/WoW-Imito/releases/download/"+tag+"/WoW-Imito-Public.apk";
            String digest=asset.optString("digest","");
            if (found!=null || !expected.equals(address) || !"uploaded".equals(asset.optString("state")) ||
                    !digest.startsWith("sha256:")) throw new IOException("Incomplete app update.");
            found=new AppUpdateRelease(tag.substring(1),packageName,address,asset.optLong("size",-1),digest.substring(7),0);
        }
        if (found==null) throw new IOException("App update has no APK.");
        // Optional sidecar is pinned by GitHub's digest just like the full APK.
        // A missing or malformed sidecar never makes the full update unavailable.
        for(int i=0;i<assets.length();i++)try {
            JSONObject asset=assets.optJSONObject(i);
            if(asset==null || !"WoW-Imito-Updates.json".equals(asset.optString("name")))continue;
            String expected="https://github.com/MrAnonymz/WoW-Imito/releases/download/"+tag+"/WoW-Imito-Updates.json";
            String digest=asset.optString("digest","");long size=asset.optLong("size",-1);
            if(!expected.equals(asset.optString("browser_download_url")) || !"uploaded".equals(asset.optString("state")) ||
                    !digest.startsWith("sha256:") || size<2 || size>256*1024)continue;
            found.deltaIndexSha256=AppUpdateDelta.digest(digest.substring(7));
            found.deltaIndexUrl=https(expected);found.deltaIndexBytes=size;
        }catch(IOException ignored) {}
        return found;
    }

    public static AppUpdateRelease manifest(JSONObject value, String expectedPackage) throws IOException {
        if (value.optInt("schema",0)!=1 || !expectedPackage.equals(value.optString("package")))
            throw new IOException("This update belongs to a different app.");
        AppUpdateRelease result=new AppUpdateRelease(value.optString("version",""),expectedPackage,value.optString("url",""),
                value.optLong("bytes",-1),value.optString("sha256",""),value.optLong("versionCode",-1));
        result.deltas=AppUpdateDelta.parse(value,result);
        JSONObject index=value.optJSONObject("deltaIndex");
        if(index!=null)try {
            long size=index.optLong("bytes",-1);
            if(size>=2 && size<=256*1024) {
                result.deltaIndexSha256=AppUpdateDelta.digest(index.optString("sha256"));
                result.deltaIndexUrl=https(index.optString("url"));result.deltaIndexBytes=size;
            }
        }catch(IOException ignored) {}
        return result;
    }

    public AppUpdateRelease withDeltaIndex(JSONObject index)throws IOException {
        AppUpdateRelease next=manifest(index,packageName);
        if(!version.equals(next.version) || !sha256.equals(next.sha256) || bytes!=next.bytes ||
                !url.toString().equals(next.url.toString()) || (versionCode>0 && versionCode!=next.versionCode))
            throw new IOException("Patch index targets a different APK.");
        return next;
    }

    public JSONObject json() {
        JSONObject result=new JSONObject();
        try {result.put("schema",1).put("package",packageName).put("version",version).put("url",url.toString())
                .put("bytes",bytes).put("sha256",sha256).put("versionCode",versionCode);
            JSONArray patches=new JSONArray();for(AppUpdateDelta delta:deltas)patches.put(delta.json());
            result.put("deltas",patches);
            if(deltaIndexUrl!=null)result.put("deltaIndex",new JSONObject().put("url",deltaIndexUrl.toString())
                    .put("bytes",deltaIndexBytes).put("sha256",deltaIndexSha256));}
        catch (org.json.JSONException impossible) {throw new IllegalStateException(impossible);}
        return result;
    }

    public boolean newerThan(String installed, long installedCode) {
        if (versionCode>0 && versionCode<=installedCode) return false;
        String base=installed.split("-",2)[0];
        if (!base.matches("[0-9]{1,5}(\\.[0-9]{1,5}){2,3}")) return false;
        String[] a=version.split("\\."), b=base.split("\\.");
        for (int i=0;i<Math.max(a.length,b.length);i++) {
            int x=i<a.length?Integer.parseInt(a[i]):0, y=i<b.length?Integer.parseInt(b[i]):0;
            if (x!=y) return x>y;
        }
        return false;
    }
    public String patchNotesUrl() {
        // Version has already passed strict numeric validation. Never open a
        // latest-release URL, which could show notes for a different offer.
        return "https://github.com/MrAnonymz/WoW-Imito/releases/tag/v"+version;
    }
}
