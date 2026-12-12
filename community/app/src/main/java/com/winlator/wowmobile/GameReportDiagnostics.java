package com.winlator.wowmobile;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.view.InputDevice;
import androidx.preference.PreferenceManager;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;

/** Bounded technical snapshot, taken off the UI thread, never a frame-time logger.
 * No account/realm/path/chat, hardware serial, advertising ID, raw log or custom addon names. */
public final class GameReportDiagnostics {
    private GameReportDiagnostics() {}
    public static final String[] CVARS=GameReportDiagnosticsFilter.CVARS;
    private static final String[] ADDONS=GameReportDiagnosticsFilter.ADDONS;
    public static JSONObject filter(JSONObject raw) throws Exception {return GameReportDiagnosticsFilter.filter(raw);}
    public static JSONObject capture(Context context,GameFolder folder,String phase) throws Exception {
        return capture(context,folder,phase,false);
    }
    static JSONObject capture(Context context,GameFolder folder,String phase,boolean coa64) throws Exception {
        JSONObject d=new JSONObject().put("context",phase);
        try {collect(context,folder,null,d,coa64);d.put("captureStatus",d.optBoolean("readFailed")?"partial":"complete");}
        catch(Exception unavailable) { d.put("captureStatus","partial"); }
        JSONObject local = filter(d);
        if (d.has("classicDriverSource")) local.put("classicDriverSource", d.getString("classicDriverSource"));
        if (d.has("classicStartupRetry")) local.put("classicStartupRetry", d.getInt("classicStartupRetry"));
        return local;
    }
    public static JSONObject captureForever(Context context,File root,String phase) throws Exception {
        JSONObject d=new JSONObject().put("context",phase);
        try {collect(context,null,root,d,false);d.put("captureStatus",d.optBoolean("readFailed")?"partial":"complete");}
        catch(Exception unavailable) {d.put("captureStatus","partial");}
        return filter(d);
    }
    private static void collect(Context context,GameFolder folder,File foreverRoot,JSONObject d,boolean coa64) throws Exception {
        JSONObject h=WrathRTHardware.facts(context);
        for(String k:new String[]{"cpuCount","performanceCores","vkApi","vkDriver","vkVendor","vkDevice","vkFlags"})if(h.has(k))d.put(k,h.opt(k));
        JSONObject probe=WrathRTHardware.probeObservations(context);
        for(String k:new String[]{"systemProbeState","alternativeProbeState","alternativeCandidate",
                "systemProbeStartFailure","systemProbeBindFailure","alternativeProbeStartFailure","alternativeProbeBindFailure"})
            if(probe.has(k))d.put(k,probe.opt(k));
        for(String suffix:new String[]{"Api","Driver","Flags"})
            if(h.has("alternative"+suffix))d.put("alternativeVk"+suffix,h.opt("alternative"+suffix));
        int fallback=WrathRTHardware.graphicsFallbackLevel(context, folder==null?null:folder.root);
        d.put("graphicsFallbackLevel",fallback);
        d.put("abi",Build.SUPPORTED_ABIS.length==0?"unknown":Build.SUPPORTED_ABIS[0]);
        d.put("soc",GameReportDelivery.field(Build.SOC_MODEL));
        d.put("apkVersionCode",com.winlator.BuildConfig.VERSION_CODE);
        d.put("osBuild",GameReportDelivery.field(Build.ID));
        d.put("securityPatch",Build.VERSION.SECURITY_PATCH);
        d.put("pageBytes",com.winlator.core.NativeRuntime.pageSize());
        ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();
        ActivityManager am=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);am.getMemoryInfo(m);
        d.put("ramMiB",m.totalMem/1048576).put("availableRamMiB",m.availMem/1048576).put("lowRam",am.isLowRamDevice());
        boolean forever=foreverRoot!=null;
        ClassicVulkanDrivers.Selection imported=null;
        if(!forever && folder!=null)try { imported=ClassicVulkanDrivers.selection(context,folder.root,false); }
        catch(ClassicVulkanDrivers.SelectionException invalid) { d.put("readFailed",true); }
        boolean fex=forever || !coa64 && imported==null && WrathRTHardware.useFex(context);
        d.put("runtime",fex?"fex":"box64");
        boolean custom=forever ? WrathRTHardware.usesAlternativeForForever(context) :
                (fex?WrathRTHardware.fexVulkanPath(context):fallback<4?WrathRTHardware.selectedVulkanPath(context):null)!=null;
        d.put("customDriver",custom);
        d.put("selectedVkApi",h.optLong(custom?"alternativeApi":"vkApi"))
            .put("selectedVkDriver",h.optLong(custom?"alternativeDriver":"vkDriver"))
            .put("selectedVkFlags",h.optLong(custom?"alternativeFlags":"vkFlags"));
        if(custom)d.put("selectedDriverSha256",h.optString("alternativeHash"));
        if(imported!=null)d.put("customDriver",true).put("selectedVkApi",imported.api)
                .put("selectedVkDriver",imported.driver).put("selectedVkFlags",imported.flags)
                .put("selectedDriverSha256",imported.libraryHash);
        if (!forever && !d.optBoolean("readFailed"))
            d.put("classicDriverSource", imported != null ? "imported" : (custom ? "bundled" : "system"));
        if (!forever && !fex && imported == null && folder != null && !d.optBoolean("readFailed")) {
            int classicRetry = WrathRTHardware.classicStartupFallbackLevel(context, folder.root);
            if (classicRetry != 0) d.put("classicStartupRetry", classicRetry);
        }
        if(fex&&!forever)try(InputStream in=context.getAssets().open("wrathrt/fex/manifest.json")) {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] block=new byte[8192];int n;
            // The packaged manifest includes the runtime's file index (~426
            // KiB), not only its version fields. The old 256-KiB limit silently
            // omitted every FEX identity from otherwise valid launch reports.
            while((n=in.read(block))!=-1){if(bytes.size()+n>1048576)throw new IOException("Manifest size");bytes.write(block,0,n);}
            JSONObject manifest=new JSONObject(bytes.toString("UTF-8"));
            d.put("runtimeBundleSha256",manifest.optString("id"));
            d.put("runtimeVersion",manifest.optString("fex")).put("wineVersion",manifest.optString("proton"));
        }catch(IOException unavailable){d.put("readFailed",true);}
        if(!fex) {
            d.put("runtimeVersion",com.winlator.core.DefaultVersion.BOX64.replace("-wrathrt", "-imito"));
            d.put("wineVersion",com.winlator.core.WineInfo.MAIN_WINE_VERSION);
        }
        if(forever) {
            d.put("runtimeVersion","FEX-2601-116-g1268a39").put("wineVersion","proton-10.0-34-arm64ec");
            try(InputStream input=context.getAssets().open("wrathrt/forever/manifest.json")) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
                while((n=input.read(buffer))!=-1){if(bytes.size()+n>65536)throw new IOException("Manifest size");bytes.write(buffer,0,n);}
                JSONObject bundle=new JSONObject(bytes.toString("UTF-8"));
                d.put("runtimeVersion",bundle.optString("fexVersion","FEX-2601-116-g1268a39"));
                // Identify the pinned runtime without hashing large installed files.
                d.put("runtimeBundleSha256",bundle.optString("wineArchiveSha256"));
            }catch(IOException unavailable){d.put("readFailed",true);}
            collectForeverFiles(foreverRoot,d);
        } else {
            d.put("compilerThreads",WrathRTHardware.compilerThreads(context));
            d.put("cacheMiB",WrathRTHardware.performance(context).cacheMb).put("videoMemoryMiB",WrathRTHardware.performance(context).videoMemoryMb);
        }
        android.content.SharedPreferences p=PreferenceManager.getDefaultSharedPreferences(context);
        boolean eco=EcoModeSettings.enabled(p,forever);
        int frameLimit=forever||folder==null?(eco?EcoModeSettings.selected(p,forever):FramePacingPolicy.DEFAULT_FPS):new Provisioner(context,folder).preparedFrameLimit();
        d.put("eco",eco).put("fpsLimit",frameLimit);
        d.put("controllerEnabled",p.getBoolean(com.winlator.wowmobile.touch.WowGamepadController.PREF_ENABLED,true));
        int pads=0;for(int id:InputDevice.getDeviceIds()) {
            InputDevice pad=InputDevice.getDevice(id);
            if(com.winlator.wowmobile.touch.WowGamepadController.isController(pad)) {
                pads++;if(pads==1)d.put("controllerVendor",pad.getVendorId()).put("controllerProduct",pad.getProductId()).put("controllerSources",pad.getSources());
            }
        } d.put("controllerCount",pads);
        Intent battery=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(battery!=null) {
            int level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
            if(level>=0&&scale>0)d.put("batteryPercent",100L*level/scale);
            d.put("batteryTenthsC",battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1));
            d.put("charging",battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0);
        }
        android.os.PowerManager power=(android.os.PowerManager)context.getSystemService(Context.POWER_SERVICE);
        d.put("thermalStatus",power.getCurrentThermalStatus());
        if(folder!=null) {
            for(String name:new String[]{"Extensions.dll","rebuffed.dll","EpochConnection.dll","d3d9.dll","MMgr64.exe"}) {
                File module=PublicClientValidator.child(folder.root,name);
                String digest="absent";
                try { if(module.isFile()&&!Files.isSymbolicLink(module.toPath())&&module.length()<=128L*1048576) {
                    MessageDigest md=MessageDigest.getInstance("SHA-256");
                    try(InputStream input=new FileInputStream(module)){byte[] block=new byte[65536];int n;while((n=input.read(block))!=-1)md.update(block,0,n);}
                    StringBuilder hex=new StringBuilder();for(byte b:md.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));digest=hex.toString();
                }else if(module.exists())digest="unavailable";
                }catch(IOException unavailable){digest="unavailable";d.put("readFailed",true);}
                d.put("module."+name,digest);
            }
            d.put("freeStorageMiB",folder.root.getUsableSpace()/1048576);
            String config="";try{config=readSmall(folder.getConfigWtf(),262144);}catch(IOException unavailable){d.put("readFailed",true);}
            Matcher c=Pattern.compile("(?im)^SET\\s+(\\w+)\\s+\"([^\"\\r\\n]*)\"").matcher(config);
            while(c.find())for(String key:CVARS)if(key.equalsIgnoreCase(c.group(1)))d.put("cvar."+key,c.group(2));
            // Hash the executable only, never the multi-GB game archives.
            File exe=folder.getLaunchExe(WrathRTRealmSettings.selected(context));
            if(exe.isFile()&&exe.length()<=128L*1048576) {
                MessageDigest md=MessageDigest.getInstance("SHA-256");
                try(InputStream in=new FileInputStream(exe)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}
                StringBuilder hex=new StringBuilder();for(byte b:md.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));d.put("executableSha256",hex.toString());
            }
            Map<String,Set<String>> selections=new HashMap<>();
            // Configured selections across characters, not an assertion that an addon actually loaded.
            File wtf=new File(folder.root,"WTF");
            if(wtf.isDirectory())try(java.util.stream.Stream<Path> paths=Files.walk(wtf.toPath(),6)) {
                Iterator<Path> it=paths.limit(4096).iterator();int count=0;
                while(it.hasNext()&&count<128) {
                    Path f=it.next();if(!f.getFileName().toString().equalsIgnoreCase("AddOns.txt")||Files.isSymbolicLink(f))continue;
                    count++;String text;try{text=readSmall(f.toFile(),65536);}catch(IOException unavailable){d.put("readFailed",true);continue;}
                    for(String name:ADDONS) {
                        Matcher a=Pattern.compile("(?im)^"+Pattern.quote(name)+":\\s*(enabled|disabled)\\s*$").matcher(text);
                        if(a.find())selections.computeIfAbsent(name,k->new HashSet<>()).add(a.group(1).toLowerCase(Locale.ROOT));
                    }
                }
            }
            for(String name:ADDONS) {
                Set<String> states=selections.get(name);
                boolean present=new File(folder.root,"Interface/AddOns/"+name).isDirectory();
                d.put("addon."+name,!present?"absent":states==null?"default":states.size()>1?"mixed":states.iterator().next());
            }
            // Keep the deployed core-UI wire key for the isolated legacy UI too.
            // Only the active executable generation decides which UI is relevant.
            String kind=GameClientIdentity.detect(folder.root);
            if(GameClientIdentity.legacy(kind))d.put("addon.WoWImito",d.optString("addon.ImitoLegacy","absent"));
            d.remove("addon.ImitoLegacy");
        }
    }
    private static void collectForeverFiles(File root,JSONObject d) throws Exception {
        File storage=root;while(storage!=null&&!storage.exists())storage=storage.getParentFile();
        if(storage!=null)d.put("freeStorageMiB",storage.getUsableSpace()/1048576);
        File config=new File(root,"WTF/Config.wtf");
        if(!config.getCanonicalFile().toPath().startsWith(root.getCanonicalFile().toPath()))throw new IOException("Unsafe config path");
        String text=readSmall(config,262144);
        Matcher m=Pattern.compile("(?im)^SET\\s+(\\w+)\\s+\"([^\"\\r\\n]*)\"").matcher(text);
        while(m.find())for(String key:CVARS)if(key.equalsIgnoreCase(m.group(1)))
            d.put("cvar."+key,key.equals("gxApi")?m.group(2).toLowerCase(Locale.ROOT):m.group(2));
        // Same report schema: publish the effective window resolution/VSync
        // using their existing wire keys, not obsolete modern-client defaults.
        Matcher modern=Pattern.compile("(?im)^SET\\s+(gxWindowedResolution|vsync)\\s+\"([^\"\\r\\n]*)\"").matcher(text);
        while(modern.find())d.put(modern.group(1).equalsIgnoreCase("vsync")?"cvar.gxVSync":"cvar.gxResolution",modern.group(2));
        for(String addon:new String[]{"WoWImito","ImitoTouchUI","ConsolePort"})
            d.put("addon."+addon,new File(root,"Interface/AddOns/"+addon).isDirectory()?"default":"absent");
    }
    private static String readSmall(File file,long max) throws IOException {
        if(!file.isFile()||file.length()>max||Files.isSymbolicLink(file.toPath()))return "";
        return new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);
    }
}
