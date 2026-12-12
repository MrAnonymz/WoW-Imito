package com.winlator.wowmobile;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import com.winlator.core.NativeRuntime;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Optional classic-client ICDs. Imports never replace runtime/system components. */
public final class ClassicVulkanDrivers {
    static final String PREFS="imito_classic_vulkan_drivers";
    static final String ROOT="imito-classic-vulkan";
    static final String CLIENT_EXTRA="imito_custom_driver_client";
    static final String HASH_EXTRA="imito_custom_driver_hash";
    public static final String AUTOMATIC="Automatic";
    static final String COMPATIBILITY_STARTUP="Compatibility graphics";
    public static final String UNSUPPORTED="Custom Vulkan drivers are available only for classic clients.";
    public static final String BUSY="Close the game or wait for the current task before changing its graphics driver.";
    public static final String INVALID="This is not a valid Android Vulkan driver package.";
    public static final String COMPONENT="This package contains a runtime component, not a compatible Android Vulkan driver.";
    public static final String INCOMPATIBLE="This driver is not compatible with this Android version, processor or memory page size.";
    public static final String PROBE_FAILED="This driver did not pass the Vulkan and display checks. Your previous driver is unchanged.";
    public static final String IMPORT_FAILED="Could not import the graphics driver. Check storage access and try again.";
    public static final String STALE="The selected driver needs to be imported and checked again, or reset to Automatic.";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r -> new Thread(r,"ImitoDriverImport"));
    private static final ExecutorService CANCEL=Executors.newFixedThreadPool(2,r -> new Thread(r,"ImitoDriverCancel"));
    private static Task current;
    private ClassicVulkanDrivers() {}

    public static final class SelectionException extends IllegalStateException {
        SelectionException(String message) { super(message); }
    }

    /** UI cancellation and commit share this monitor; a cancelled import cannot select a driver. */
    public static final class Task {
        private boolean cancelled, finished;
        private Runnable stopProbe,stopInput;
        public synchronized void cancel() {
            if(finished || cancelled)return;
            cancelled=true;
            if(stopProbe!=null)MAIN.post(stopProbe);
            if(stopInput!=null)cancelInput(stopInput);
        }
        synchronized boolean cancelled() { return cancelled; }
        synchronized void probeStop(Runnable stop) {
            stopProbe=stop;
            if(cancelled && stop!=null)MAIN.post(stop);
        }
        synchronized void inputStop(Runnable stop) {
            stopInput=stop;
            if(cancelled && stop!=null)cancelInput(stop);
        }
        private static void cancelInput(Runnable callback) {
            CANCEL.execute(() -> {try {callback.run();}catch(RuntimeException ignored){}});
        }
    }

    /** Immutable measured choice, passed unchanged from preparation to the renderer. */
    public static final class Selection {
        public final String clientKey, packageHash, libraryHash, name;
        public final File directory, library;
        public final int api, flags;
        public final long driver;
        Selection(Context context,String clientKey,JSONObject value,boolean verify) throws Exception {
            this.clientKey=clientKey;
            packageHash=value.getString("packageHash");libraryHash=value.getString("libraryHash");
            name=value.getString("name");
            if(!packageHash.matches("[a-f0-9]{64}") || !libraryHash.matches("[a-f0-9]{64}") ||
                    !safeName(name) || !validationKey(context).equals(value.getString("validation")))throw new IOException();
            directory=child(root(context),packageHash);
            String file=value.getString("library");
            if(!file.matches("[A-Za-z0-9_.+-]{1,160}\\.so"))throw new IOException();
            library=child(directory,file);
            api=value.getInt("api");flags=value.getInt("flags");driver=value.getLong("driver");
            if(!WrathRTVulkanDriver.usableVortek(api,flags))throw new IOException();
            if(verify) {
                ClassicVulkanPackage.Descriptor actual=ClassicVulkanPackage.verify(directory,Build.VERSION.SDK_INT,NativeRuntime.pageSize());
                if(!packageHash.equals(actual.packageSha256) || !libraryHash.equals(actual.librarySha256) || !file.equals(actual.libraryName) || !name.equals(actual.name))throw new IOException();
            }
        }
        public WrathRTGraphicsProfile profile(Context context) {
            JSONObject h=WrathRTHardware.facts(context);
            long ram=WrathRTPerformanceProfile.memoryBudgetBytes(h.optLong("ramBytes"),h.optBoolean("lowRamDevice"));
            boolean legacyDxvk=NativeRuntime.pageSize()==4096 && WrathRTVulkanDriver.classicImportedPanvkLegacyDxvk(
                    Build.MODEL,Build.VERSION.SDK_INT,h.optLong("vkVendor"),h.optLong("vkDevice"),
                    h.optInt("vkDriver"),libraryHash,driver,api,flags);
            WrathRTGraphicsProfile profile=WrathRTGraphicsProfile.selectCapabilities(Build.SUPPORTED_ABIS,
                    h.optString("renderer"),ram,api,flags,legacyDxvk?1:0);
            if(profile.legacyGlsl)throw new SelectionException(STALE);
            return profile.withDriverIdentity("import-"+libraryHash.substring(0,24));
        }
        public void put(Intent intent) { intent.putExtra(CLIENT_EXTRA,clientKey).putExtra(HASH_EXTRA,packageHash); }
        public void verify() {
            try {
                ClassicVulkanPackage.Descriptor actual=ClassicVulkanPackage.verify(directory,Build.VERSION.SDK_INT,NativeRuntime.pageSize());
                if(!packageHash.equals(actual.packageSha256) || !libraryHash.equals(actual.librarySha256) || !library.getName().equals(actual.libraryName) || !name.equals(actual.name))throw new IOException();
            } catch(Exception invalid) { throw new SelectionException(STALE); }
        }
    }

    public static String selectedLabel(Context context,File clientRoot) {
        try {
            String raw=prefs(context).getString(key(clientRoot),"");
            if(raw.isEmpty()) {
                if (WrathRTHardware.classicStartupCompatibilityMatches(context)
                        && WrathRTHardware.classicStartupFallbackLevel(context, clientRoot) == 4)
                    return COMPATIBILITY_STARTUP;
                return AUTOMATIC;
            }
            String name=new JSONObject(raw).optString("name");
            return safeName(name)?name:"Custom driver";
        } catch(Exception invalid) { return "Custom driver"; }
    }

    public static void reset(Context context,File clientRoot) {
        synchronized(ClassicVulkanDrivers.class) {
            if(current!=null)throw new SelectionException(BUSY);
            try { requireClassic(clientRoot); }catch(IOException error) { throw new SelectionException(UNSUPPORTED); }
            try(ClientUpdateLease ignored=ClientUpdateLease.update(clientRoot)) {
                writeSelection(context,key(clientRoot),null);
                if (!WrathRTHardware.resetClassicStartupCompatibility(context, clientRoot)) throw new IOException();
                pruneUnused(context);
            } catch(IOException error) { throw new SelectionException(BUSY); }
        }
    }

    public static Task importAndProbe(Context context,File clientRoot,Uri uri,Consumer<String> complete) {
        Context app=context.getApplicationContext();
        Task task=new Task();
        synchronized(ClassicVulkanDrivers.class) {
            if(current!=null) {
                MAIN.post(() -> {synchronized(task) {task.finished=true;if(!task.cancelled)complete.accept(BUSY);}});
                return task;
            }
            current=task;
        }
        IO.execute(() -> prepare(app,clientRoot,uri,task,complete));
        return task;
    }

    private static void prepare(Context app,File clientRoot,Uri uri,Task task,Consumer<String> complete) {
        File staging=null;ClientUpdateLease lease=null;
        boolean probing=false;String failure=IMPORT_FAILED;
        try {
            if(task.cancelled())return;
            requireClassic(clientRoot);
            String clientKey=key(clientRoot);
            if(Build.SUPPORTED_ABIS.length==0 || !"arm64-v8a".equals(Build.SUPPORTED_ABIS[0]))throw new SelectionException(INCOMPATIBLE);
            try { lease=ClientUpdateLease.update(clientRoot); }
            catch(IOException busy) { throw new SelectionException(BUSY); }
            File base=root(app);
            if(!base.isDirectory() && !base.mkdirs())throw new IOException();
            staging=child(base,"stage-"+UUID.randomUUID().toString().replace("-",""));
            if(!staging.mkdir())throw new IOException();
            ClassicVulkanPackage.Descriptor descriptor;
            try(InputStream input=ClassicVulkanInput.open(app,uri,task::cancelled,task::inputStop)) {
                if(input==null)throw new IOException();
                descriptor=ClassicVulkanPackage.unpack(input,staging,Build.VERSION.SDK_INT,NativeRuntime.pageSize(),task::cancelled);
            } finally {task.inputStop(null);}
            if(task.cancelled())throw new IOException();
            File heldStaging=staging;ClientUpdateLease heldLease=lease;
            MAIN.post(() -> ClassicVulkanProbe.run(app,heldStaging,descriptor,task,result ->
                    IO.execute(() -> commit(app,clientKey,heldStaging,descriptor,result,heldLease,task,complete))));
            staging=null;lease=null;probing=true;
        } catch(SelectionException error) { failure=error.getMessage(); }
        catch(ClassicVulkanPackage.Failure error) { failure=
                error.reason==ClassicVulkanPackage.Reason.COMPONENT?COMPONENT:
                error.reason==ClassicVulkanPackage.Reason.INCOMPATIBLE?INCOMPATIBLE:INVALID; }
        catch(Exception error) { failure=IMPORT_FAILED; }
        catch(LinkageError | OutOfMemoryError error) { failure=IMPORT_FAILED; }
        finally {
            if(staging!=null)cleanStage(app,staging);if(lease!=null)lease.close();
            if(!probing)finish(task,complete,failure);
        }
    }

    private static void commit(Context app,String clientKey,File stage,ClassicVulkanPackage.Descriptor descriptor,
            long[] result,ClientUpdateLease lease,Task task,Consumer<String> complete) {
        String error=IMPORT_FAILED;
        try {
            if(result==null || result.length!=5 || !WrathRTVulkanDriver.usableVortek((int)result[0],(int)result[4]))
                throw new SelectionException(PROBE_FAILED);
            if(task.cancelled())return;
            ClassicVulkanPackage.Descriptor checked=ClassicVulkanPackage.verify(stage,Build.VERSION.SDK_INT,NativeRuntime.pageSize());
            if(!samePackage(descriptor,checked))throw new IOException();
            File target=child(root(app),descriptor.packageSha256);
            if(target.exists()) {
                ClassicVulkanPackage.Descriptor existing=ClassicVulkanPackage.verify(target,Build.VERSION.SDK_INT,NativeRuntime.pageSize());
                if(!samePackage(descriptor,existing))throw new IOException();
            } else Files.move(stage.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);
            JSONObject value=new JSONObject().put("name",descriptor.name).put("library",descriptor.libraryName)
                    .put("packageHash",descriptor.packageSha256).put("libraryHash",descriptor.librarySha256)
                    .put("validation",validationKey(app)).put("api",result[0]).put("driver",result[1])
                    .put("vendor",result[2]).put("device",result[3]).put("flags",result[4]);
            synchronized(task) {
                if(task.cancelled)return;
                writeSelection(app,clientKey,value.toString());
                // This is the selection commit point. Cancel after it cannot
                // pretend that the completed choice remained unchanged.
                task.finished=true;
            }
            error=null;
        } catch(SelectionException failure) { error=failure.getMessage(); }
        catch(Exception failure) { error=IMPORT_FAILED; }
        catch(LinkageError | OutOfMemoryError failure) { error=IMPORT_FAILED; }
        finally { cleanStage(app,stage);pruneUnused(app);lease.close();finish(task,complete,error); }
    }

    private static void finish(Task task,Consumer<String> complete,String error) {
        MAIN.post(() -> {
            synchronized(ClassicVulkanDrivers.class) { if(current==task)current=null; }
            synchronized(task) {
                task.stopProbe=null;task.finished=true;
                if(!task.cancelled)complete.accept(error);
            }
        });
    }

    public static Selection selection(Context context,File clientRoot,boolean verify) {
        try { return selection(context,key(clientRoot),verify); }
        catch(SelectionException error) { throw error; }
        catch(Exception error) { throw new SelectionException(STALE); }
    }
    private static Selection selection(Context context,String clientKey,boolean verify) {
        try {
            String raw=prefs(context).getString(clientKey,"");
            if(raw.isEmpty())return null;
            return new Selection(context,clientKey,new JSONObject(raw),verify);
        } catch(Exception invalid) { throw new SelectionException(STALE); }
    }
    public static WrathRTGraphicsProfile profile(Context context,File clientRoot) {
        Selection chosen=selection(context,clientRoot,false);
        return chosen==null?WrathRTHardware.profile(context, clientRoot):chosen.profile(context);
    }
    public static Selection fromIntent(Context context,Intent intent,File leasedClient) {
        String client=intent.getStringExtra(CLIENT_EXTRA),hash=intent.getStringExtra(HASH_EXTRA);
        if(client==null && hash==null)return null;
        if(client==null || !client.matches("[a-f0-9]{64}") || hash==null)throw new SelectionException(STALE);
        try { if(leasedClient==null || !client.equals(key(leasedClient)))throw new IOException(); }
        catch(IOException invalid) { throw new SelectionException(STALE); }
        // Full file verification runs on the preparation worker immediately
        // before the native loader. The UI handoff only reads this small record.
        Selection chosen=selection(context,client,false);
        if(chosen==null || !hash.equals(chosen.packageHash))throw new SelectionException(STALE);
        return chosen;
    }

    static File root(Context context) throws IOException {
        File root=new File(context.getFilesDir(),ROOT);
        if(Files.isSymbolicLink(root.toPath()) || !root.getCanonicalFile().getParentFile().equals(context.getFilesDir().getCanonicalFile()))throw new IOException();
        return root;
    }
    static File child(File parent,String name) throws IOException {
        File path=new File(parent,name);
        if(Files.isSymbolicLink(path.toPath()) || !path.getCanonicalFile().getParentFile().equals(parent.getCanonicalFile()))throw new IOException();
        return path;
    }
    static void cleanStage(Context context,File stage) {
        if(stage==null || !stage.getName().matches("stage-[a-f0-9]{32}"))return;
        try {
            if(!child(root(context),stage.getName()).getCanonicalFile().equals(stage.getCanonicalFile()) || Files.isSymbolicLink(stage.toPath()))return;
            try(java.util.stream.Stream<java.nio.file.Path> paths=Files.walk(stage.toPath())) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {try {Files.deleteIfExists(path);}catch(IOException ignored){}});
            }
        } catch(IOException ignored) {}
    }
    /** Keep only packages selected by a client; never touch user-provided files. */
    private static void pruneUnused(Context context) {
        try {
            java.util.Set<String> used=new java.util.HashSet<>();
            for(Object value:prefs(context).getAll().values()) {
                if(!(value instanceof String))return;
                String hash=new JSONObject((String)value).getString("packageHash");
                if(!hash.matches("[a-f0-9]{64}"))return;
                used.add(hash);
            }
            File base=root(context);File[] entries=base.listFiles();
            if(entries==null)return;
            for(File entry:entries) {
                if(!entry.getName().matches("[a-f0-9]{64}") || used.contains(entry.getName()))continue;
                File owned=child(base,entry.getName());
                try(java.util.stream.Stream<java.nio.file.Path> paths=Files.walk(owned.toPath())) {
                    paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {try {Files.deleteIfExists(path);}catch(IOException ignored){}});
                }
            }
        } catch(Exception ignored) { /* Cache cleanup cannot change a selected driver. */ }
    }
    static boolean safeName(String name) {
        if(name==null || name.isEmpty() || name.length()>96)return false;
        for(int i=0;i<name.length();i++)if(Character.isISOControl(name.charAt(i)) || Character.getType(name.charAt(i))==Character.FORMAT)return false;
        return true;
    }
    static String key(File root) throws IOException {
        if(root==null)throw new IOException();
        return hash(root.getCanonicalPath());
    }
    static String validationKey(Context context) {
        return hash(Build.FINGERPRINT+"|"+Build.VERSION.SDK_INT+"|"+String.join(",",Build.SUPPORTED_ABIS)+"|"+
                NativeRuntime.pageSize()+"|"+com.winlator.core.DefaultVersion.VORTEK+"|custom-vulkan-probe-1");
    }
    static String hash(String text) {
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            return out.toString();
        } catch(Exception impossible) { throw new IllegalStateException(impossible); }
    }
    private static void requireClassic(File root) throws IOException {
        WowClientVersion.Family family=PublicClientValidator.clientFamily(new GameFolder(root).getWowExe());
        if(family==WowClientVersion.Family.UNKNOWN)throw new SelectionException(UNSUPPORTED);
    }
    private static SharedPreferences prefs(Context context) { return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE); }
    private static boolean samePackage(ClassicVulkanPackage.Descriptor expected,ClassicVulkanPackage.Descriptor actual) {
        return expected.packageSha256.equals(actual.packageSha256) && expected.librarySha256.equals(actual.librarySha256)
                && expected.libraryName.equals(actual.libraryName) && expected.name.equals(actual.name);
    }
    private static void writeSelection(Context context,String key,String value) throws IOException {
        SharedPreferences store=prefs(context);String previous=store.getString(key,null);
        SharedPreferences.Editor change=store.edit();
        if(value==null)change.remove(key);else change.putString(key,value);
        if(change.commit())return;
        // Android applies preferences in memory before attempting the disk
        // write. Restore that state too when persistence fails.
        SharedPreferences.Editor rollback=store.edit();
        if(previous==null)rollback.remove(key);else rollback.putString(key,previous);
        rollback.commit();
        throw new IOException();
    }
}
