package com.winlator.wowmobile;

import android.content.Context;
import com.winlator.core.FileUtils;
import com.winlator.xenvironment.RootFS;
import java.io.File;
import java.io.IOException;

final public class WrathRTShaderCache {
    private WrathRTShaderCache() {}

    /** Turnip executes inside Android, not in the guest's environment. */
    public static void configureNative(Context context, File root) {
        configureNative(context,root,null);
    }
    public static void configureNative(Context context, File root,String customDriverHash) {
        File cache = prepareOptional(context, root,customDriverHash);
        int limit = WrathRTHardware.performance(context).cacheMb;
        try {
            if (cache == null) {
                android.system.Os.unsetenv("MESA_SHADER_CACHE_DIR");
                android.util.Log.w("WrathRTStartup", "stage=native_shader_cache_unavailable");
            } else android.system.Os.setenv("MESA_SHADER_CACHE_DIR", cache.getAbsolutePath(), true);
            android.system.Os.setenv("MESA_SHADER_CACHE_MAX_SIZE", limit + "M", true);
            android.system.Os.setenv("MESA_SHADER_CACHE_DISABLE", "false", true);
        } catch (android.system.ErrnoException error) {
            android.util.Log.w("WrathRTStartup", "stage=native_shader_cache_environment_unavailable");
        }
    }

    /** Cache persistence is optional; low storage must not stop the game. */
    public static File prepareOptional(Context context, File root) {
        return prepareOptional(context,root,null);
    }
    public static File prepareOptional(Context context,File root,String customDriverHash) {
        try { return prepare(context, root,customDriverHash); }
        catch (IllegalStateException failure) {
            if (!(failure.getCause() instanceof IOException)) throw failure;
            return null;
        }
    }

    public static File prepare(Context context, File root) {
        return prepare(context,root,null);
    }
    private static File prepare(Context context,File root,String customDriverHash) {
        if(customDriverHash!=null && !customDriverHash.matches("[a-f0-9]{64}"))
            throw new IllegalArgumentException("Invalid driver identity.");
        File base = new File(root, RootFS.USER_CACHE_PATH + "/wrathrt");
        String fingerprint = WrathRTHardware.fingerprint(context);
        File current = new File(base, fingerprint);
        try {
            if (!base.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator))
                throw new IOException("Invalid cache location.");
            File[] old = base.listFiles();
            if (old != null) for (File item : old) {
                if (item.getName().matches("[0-9a-f]{24}") && !fingerprint.equals(item.getName()))
                    FileUtils.delete(item); // Delete only obsolete cache generations; never follow links.
            }
            File cache = new File(current, customDriverHash==null?WrathRTHardware.profile(context).id:"import-"+customDriverHash);
            if (!cache.isDirectory() && !cache.mkdirs()) throw new IOException("Cannot create graphics cache.");
            return cache;
        } catch (IOException error) { throw new IllegalStateException("Cannot prepare the graphics cache.",error); }
    }
}
