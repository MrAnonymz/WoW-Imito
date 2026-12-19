package com.winlator.xenvironment.components;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.Build;

import androidx.preference.PreferenceManager;

import com.winlator.box64.Box64Preset;
import com.winlator.BuildConfig;
import com.winlator.box64.Box64PresetManager;
import com.winlator.core.Callback;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.core.LocaleHelper;
import com.winlator.core.ProcessHelper;
import com.winlator.core.RuntimeDns;
import com.winlator.widget.LogView;
import com.winlator.wowmobile.WrathRTLaunchOptions;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.EnvironmentComponent;
import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.util.List;

public class GuestProgramLauncherComponent extends EnvironmentComponent {
    private String guestExecutable;
    private String preparationExecutable;
    private com.winlator.wowmobile.WrathRTGuestSequence sequence;
    private static int pid = -1;
    private static Runnable pidStopMarker;
    private EnvVars envVars;
    private String box64Preset = Box64Preset.CONSERVATIVE;
    private Callback<Integer> terminationCallback;
    private Runnable runtimeStartedCallback;
    private boolean wrathrtLaunch;
    private String customShaderCacheIdentity;
    private com.winlator.wowmobile.FexRuntime fexRuntime;
    private final Runnable launcherStopMarker;
    private static final Object lock = new Object();

    public GuestProgramLauncherComponent() {
        this(null);
    }

    public GuestProgramLauncherComponent(Runnable launcherStopMarker) {
        this.launcherStopMarker = launcherStopMarker;
    }

    @Override
    public void start() {
        synchronized (lock) {
            stop();
            if (fexRuntime != null) {
                try { fexRuntime.initialize(); }
                catch (java.io.IOException error) {
                    com.winlator.wowmobile.WrathRTRuntimeFailure.nativePreparationFailed("initialize", error);
                    fexRuntime.stop();
                    throw new IllegalStateException("Native runtime preparation failed.", error);
                }
                sequence = new com.winlator.wowmobile.WrathRTGuestSequence(
                        (command, done) -> {
                            try {
                                int launched = ProcessHelper.exec(command, fexRuntime.env, fexRuntime.root, done::accept);
                                if (launched <= 0) com.winlator.wowmobile.WrathRTRuntimeFailure.nativePreparationFailed();
                                else if (runtimeStartedCallback != null) runtimeStartedCallback.run();
                                return launched;
                            } catch (RuntimeException failure) {
                                com.winlator.wowmobile.WrathRTRuntimeFailure.nativePreparationFailed("spawn", failure);
                                throw failure;
                            }
                        },
                        this::killProcess, status -> {
                            synchronized (lock) { trackPid(-1); }
                            fexRuntime.stop();
                            if (terminationCallback != null) terminationCallback.call(status);
                        });
                sequence.start(fexRuntime.command(preparationExecutable), fexRuntime.command(guestExecutable));
                trackPid(sequence.pid());
                return;
            }
            if (wrathrtLaunch) android.util.Log.i("WrathRTStartup", "stage=guest_prepare_begin elapsedRealtimeMs=" + android.os.SystemClock.elapsedRealtime());
            RuntimeDns.update(environment.getContext(), environment.getRootFS().getRootDir());
            extractBox64File();
            if (wrathrtLaunch) {
                try {
                    com.winlator.core.NativeRuntime.verifyPages(new File(environment.getRootFS().getRootDir(), "usr/local/bin/box64"));
                    com.winlator.core.NativeRuntime.verifyPages(new File(environment.getRootFS().getRootDir(), "lib/ld-linux-aarch64.so.1"));
                } catch (java.io.IOException error) {
                    throw new IllegalStateException("The game runtime is incompatible with this Android memory layout.", error);
                }
            }
            copyDefaultBox64RCFile();
            execGuestProgram();
        }
    }

    @Override
    public void stop() {
        synchronized (lock) {
            if (sequence != null) {
                sequence.stop();
                sequence = null;
                trackPid(-1);
            } else if (pid != -1) {
                if (wrathrtLaunch) android.util.Log.i("WrathRTStartup", "stage=guest_stop_requested pid=" + pid);
                killProcess(pid,pidStopMarker);
                trackPid(-1);
            }
            if (fexRuntime != null) fexRuntime.stop();
        }
    }

    private void killProcess(int target) {
        killProcess(target,launcherStopMarker);
    }

    private static void killProcess(int target,Runnable marker) {
        if (target > 0 && marker != null) marker.run();
        Process.killProcess(target);
    }

    // Called with lock held. The static fallback PID belongs to the component
    // that published it, which can differ from the component now being started.
    private void trackPid(int target) {
        pid=target;
        pidStopMarker=target>0 ? launcherStopMarker : null;
    }

    public Callback<Integer> getTerminationCallback() {
        return terminationCallback;
    }

    public void setTerminationCallback(Callback<Integer> terminationCallback) {
        this.terminationCallback = terminationCallback;
    }

    public void setRuntimeStartedCallback(Runnable callback) { runtimeStartedCallback = callback; }

    public String getGuestExecutable() {
        return guestExecutable;
    }

    public void setGuestExecutable(String guestExecutable) {
        this.guestExecutable = guestExecutable;
    }

    public void setPreparationExecutable(String executable) {
        preparationExecutable = executable;
    }

    public void setWrathRTLaunch(boolean wrathrtLaunch) {
        this.wrathrtLaunch = wrathrtLaunch;
    }
    public void setCustomShaderCacheIdentity(String hash) {
        if(hash!=null && !hash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid driver identity.");
        customShaderCacheIdentity=hash;
    }

    public void setFexRuntime(com.winlator.wowmobile.FexRuntime runtime) { fexRuntime = runtime; }

    public EnvVars getEnvVars() {
        return envVars;
    }

    public void setEnvVars(EnvVars envVars) {
        this.envVars = envVars;
    }

    public String getBox64Preset() {
        return box64Preset;
    }

    public void setBox64Preset(String box64Preset) {
        this.box64Preset = box64Preset;
    }

    private void execGuestProgram() {
        RootFS rootFS = environment.getRootFS();
        File rootDir = rootFS.getRootDir();

        EnvVars envVars = new EnvVars();
        addBox64EnvVars(envVars);
        LocaleHelper.setEnvVars(envVars);

        envVars.put("HOME", rootDir+RootFS.HOME_PATH);
        envVars.put("USER", RootFS.USER);
        envVars.put("TMPDIR", rootDir+"/tmp");
        envVars.put("DISPLAY", ":0");
        envVars.put("PATH", rootDir+rootFS.getWinePath()+"/bin:"+rootDir+"/usr/local/bin:"+rootDir+"/usr/bin");
        envVars.put("LD_LIBRARY_PATH", rootFS.getLibDir().getPath());
        envVars.put("BOX64_LD_LIBRARY_PATH", rootDir+"/lib/x86_64-linux-gnu");
        envVars.put("ANDROID_SYSVSHM_SERVER", rootDir+UnixSocketConfig.SYSVSHM_SERVER_PATH);

        if (this.envVars != null) envVars.putAll(this.envVars);
        if (wrathrtLaunch && com.winlator.wowmobile.ImitoHardwareCompatibility.disableBox64LowMappings(
                com.winlator.wowmobile.WrathRTHardware.facts(environment.getContext()).optString("renderer"),
                envVars.get("GALLIUM_DRIVER")))
            envVars.put("BOX64_MMAP32", "0");
        if (wrathrtLaunch) {
            Context context = environment.getContext();
            com.winlator.wowmobile.WrathRTPerformanceProfile performance =
                    com.winlator.wowmobile.WrathRTHardware.performance(context);
            File shaderCache = com.winlator.wowmobile.WrathRTShaderCache.prepareOptional(context, rootDir,customShaderCacheIdentity);
            if (!com.winlator.wowmobile.WrathRTShaderCachePaths.applyClassic(
                    envVars, rootDir, shaderCache, performance.cacheMb))
                android.util.Log.w("WrathRTStartup", "stage=shader_cache_unavailable");
        }
        if (wrathrtLaunch) envVars.put("WINEDLLOVERRIDES",
                WrathRTLaunchOptions.disableUnusedMenuBuilder(envVars.get("WINEDLLOVERRIDES")));
        // Keep only fatal PE module-load errors for the bounded in-memory
        // classifier. Relay/crypt/loaddll traces may expose login payloads.
        if (wrathrtLaunch) envVars.put("WINEDEBUG", com.winlator.wowmobile.GameRuntimeEvidence.WINE_STARTUP_CHANNELS);

        File shmDir = new File(rootDir, "/tmp/shm");
        if (!shmDir.isDirectory()) shmDir.mkdirs();

        String launcher = rootDir+"/usr/local/bin/box64 ";
        if (wrathrtLaunch && !(BuildConfig.WRATHRT_LOCAL_TEST && Build.SUPPORTED_ABIS.length > 0 &&
                Build.SUPPORTED_ABIS[0].startsWith("x86"))) {
            try {
                Context launchContext=environment.getContext();
                if (!android.os.Process.myUserHandle().equals(android.os.UserHandle.getUserHandleForUid(0))) {
                    com.winlator.core.WineProfilePaths.prepare(launchContext.getDataDir(),rootDir,launchContext.getPackageName());
                }
                File nativeDirectory = new File(launchContext.getApplicationInfo().nativeLibraryDir);
                com.winlator.core.NativeRuntime.verifyPages(new File(nativeDirectory,
                        com.winlator.core.Box64Launcher.LIBRARY));
                launcher = com.winlator.core.Box64Launcher.prepare(nativeDirectory, rootDir, envVars);
            } catch (java.io.IOException failure) {
                com.winlator.wowmobile.WrathRTRuntimeFailure.nativePreparationFailed("initialize", failure);
                throw new IllegalStateException("The packaged game launcher could not be prepared.", failure);
            }
        }
        // The x86 PC emulator's ARM bridge starts through Android's Bionic
        // loader. Keep glibc's library path out of that loader's environment.
        // An explicit glibc loader then starts the same bundled ARM64 runtime.
        if (BuildConfig.WRATHRT_LOCAL_TEST && Build.SUPPORTED_ABIS.length > 0 &&
                Build.SUPPORTED_ABIS[0].startsWith("x86")) {
            envVars.put("LD_LIBRARY_PATH", "");
            File wrapper = new File(environment.getContext().getFilesDir(), "wrathrt-box64-emulator.sh");
            // Optional host-side diagnostic shim, supplied only to the local
            // x86 emulator after its standalone compatibility checks pass.
            // Set it inside the script so Android's shell does not consume it.
            File hostShim = new File(environment.getContext().getFilesDir(),
                    "wrathrt-emulator-syscall.so");
            String hostPreload = hostShim.isFile()
                    ? "export LD_PRELOAD=\""+hostShim.getPath()+"\"\n" : "";
            String script = "#!/system/bin/sh\nunset LD_LIBRARY_PATH\n"+hostPreload+"exec \""+
                    rootDir+"/lib/ld-linux-aarch64.so.1\" --library-path \""+
                    rootFS.getLibDir().getPath()+"\" --argv0 \""+wrapper.getPath()+"\" \""+
                    rootDir+"/usr/local/bin/box64\" \"$@\"\n";
            if (!FileUtils.writeString(wrapper, script))
                throw new IllegalStateException("Unable to prepare the emulator runtime launcher.");
            FileUtils.chmod(wrapper, 0755);
            launcher = wrapper.getPath()+" ";
            // The emulator bridge rejects reserved FPCR bits encountered with
            // the bundled runtime's precise-rounding path. This setting has
            // been tested past game initialization on this x86 emulator only.
            envVars.put("BOX64_DYNAREC_FASTROUND", "1");
            // The emulator's native bridge allocates executable code below 2 GiB
            // outside Box64's cached map tree. Native Mesa low-address retries
            // can otherwise replace that live code with a VirGL data buffer.
            // Only the exact reviewed atomic allocator may use low mappings.
            // Unknown/original runtimes retain the safe high-map copy path.
            // Physical ARM64 devices do not have this outer translation layer.
            boolean safeLowMap = com.winlator.wowmobile.WrathRTEmulatorAllocator.verified(
                    new File(rootDir, "usr/local/bin/box64"));
            envVars.put("BOX64_MMAP32", safeLowMap ? "1" : "0");
            android.util.Log.i("WrathRTStartup", "stage=emulator_allocator safeLowMap=" + safeLowMap);
        }

        // Keep the numeric Android milestones; verbose Box64 logs include argv
        // and add thousands of lines while starting the compatibility runtime.
        if (wrathrtLaunch) {
            envVars.put("BOX64_LOG", "0");
            envVars.put("BOX64_NOBANNER", "1");
            if (!BuildConfig.WRATHRT_DIAGNOSTICS) {
                envVars.put("WINEDEBUG", com.winlator.wowmobile.GameRuntimeEvidence.WINE_STARTUP_CHANNELS);
                // An upgraded container can retain old diagnostic preferences.
                // Production policy applies after all preset/container merges.
                for (String key : new String[]{"BOX64_TRACE", "BOX64_TRACE_INIT",
                        "BOX64_TRACE_START", "BOX64_TRACE_FILE", "BOX64_SHOWSEGV",
                        "BOX64_DLSYM_ERROR", "BOX64_DYNAREC_MISSING", "BOX64_DYNAREC_LOG",
                        "BOX64_DYNAREC_DUMP", "BOX64_DYNAREC_TEST", "BOX64_ROLLING_LOG"})
                    envVars.remove(key);
                envVars.put("DXVK_HUD", "0");
                // DXVK reports "No adapters found" as WARN, even though D3D9
                // cannot start afterwards. Preserve that startup signal for
                // the bounded classifier; never retain raw output/log files
                // or enable HUD, info/debug traces in production.
                envVars.put("DXVK_LOG_LEVEL", "warn");
                envVars.put("DXVK_LOG_PATH", "none");
                envVars.remove("MESA_DEBUG");
                envVars.remove("MESA_LOG_FILE");
            }
            if (BuildConfig.WRATHRT_DIAGNOSTICS && new File(environment.getContext().getFilesDir(),
                    "wrathrt-exception-metadata").isFile()) {
                // Metadata callback discards debug strings, register/context dumps
                // and all exception payloads other than AV access mode/address.
                String diagnostics = "-all,err+heap,trace+seh,err+d3d,err+opengl,err+module,err+process,err+wineboot,err+win32u,err+winediag";
                if (new File(environment.getContext().getFilesDir(), "wrathrt-heap-validation").isFile())
                    diagnostics += ",warn+heap";
                envVars.put("WINEDEBUG", diagnostics);
            }
        }

        if (wrathrtLaunch) com.winlator.wowmobile.BenchmarkSupport.environment(environment.getContext(), envVars);
        if (wrathrtLaunch) android.util.Log.i("WrathRTStartup", "stage=guest_exec elapsedRealtimeMs=" + android.os.SystemClock.elapsedRealtime());
        String game = launcher + guestExecutable;
        sequence = new com.winlator.wowmobile.WrathRTGuestSequence(
                (command, done) -> {
                    EnvVars processEnv = box64GameEnvironment(envVars, wrathrtLaunch && command.equals(game));
                    int launched = ProcessHelper.exec(command, processEnv, rootDir, done::accept);
                    if (launched > 0 && runtimeStartedCallback != null) runtimeStartedCallback.run();
                    return launched;
                },
                this::killProcess, (status) -> {
            if (wrathrtLaunch) com.winlator.wowmobile.BenchmarkSupport.finished(environment.getContext(), status);
            if (wrathrtLaunch) android.util.Log.i("WrathRTStartup", "stage=guest_termination status=" + status);
            synchronized (lock) {
                trackPid(-1);
            }
            if (terminationCallback != null) terminationCallback.call(status);
        });
        sequence.start(preparationExecutable == null ? null : launcher + preparationExecutable, game);
        trackPid(sequence.pid());
    }

    private static EnvVars box64GameEnvironment(EnvVars environment, boolean game) {
        if (!game) return environment;
        // The bundled Box64 writes new translations on its clean exit and bounds its own cache.
        EnvVars result = new EnvVars();
        result.putAll(environment);
        if (!result.has("BOX64_DYNACACHE")) result.put("BOX64_DYNACACHE", "1");
        if (!result.has("BOX64_DYNACACHE_LIMIT")) result.put("BOX64_DYNACACHE_LIMIT", "512");
        return result;
    }

    private void extractBox64File() {
        Context context = environment.getContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        String box64Version = DefaultVersion.BOX64;
        String installedVersion = "apk:" + box64Version;
        if (!installedVersion.equals(preferences.getString("current_box64_version", "")) ||
                !new File(environment.getRootFS().getRootDir(), "usr/local/bin/box64").isFile()) {
            if (!com.winlator.core.TarCompressorUtils.extract(
                    com.winlator.core.TarCompressorUtils.Type.ZSTD, context,
                    "box64/box64-" + box64Version + ".tzst", environment.getRootFS().getRootDir()) ||
                    !new File(environment.getRootFS().getRootDir(), "usr/local/bin/box64").isFile())
                throw new IllegalStateException("The packaged game runtime could not be prepared.");
            preferences.edit().putString("box64_version", box64Version)
                    .putString("current_box64_version", installedVersion).apply();
        }
    }

    private void copyDefaultBox64RCFile() {
        Context context = environment.getContext();
        RootFS rootFS = environment.getRootFS();
        FileUtils.copy(context, "box64/default.box64rc", new File(rootFS.getRootDir(), "/etc/config.box64rc"));
    }

    private void addBox64EnvVars(EnvVars envVars) {
        Context context = environment.getContext();
        RootFS rootFS = environment.getRootFS();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        int box64Logs = preferences.getInt("box64_logs", 0);
        boolean saveToFile = preferences.getBoolean("save_logs_to_file", false);

        envVars.put("BOX64_NOBANNER", box64Logs >= 1 ? "0" : "1");
        envVars.put("BOX64_DYNAREC", "1");
        envVars.put("BOX64_UNITYPLAYER", "0");

        if (box64Logs >= 1) {
            envVars.put("BOX64_LOG", "1");
            envVars.put("BOX64_DYNAREC_MISSING", "1");

            if (box64Logs == 2) {
                envVars.put("BOX64_SHOWSEGV", "1");
                envVars.put("BOX64_DLSYM_ERROR", "1");
                envVars.put("BOX64_TRACE_FILE", "stderr");

                if (saveToFile) {
                    File parent = (new File(preferences.getString("log_file", LogView.getLogFile().getPath()))).getParentFile();
                    if (parent != null && parent.isDirectory()) {
                        File traceDir = new File(parent, "trace");
                        if (!traceDir.isDirectory()) traceDir.mkdirs();
                        FileUtils.clear(traceDir);

                        envVars.put("BOX64_TRACE_FILE", traceDir+"/box64-%pid.txt");
                    }
                }
            }
        }

        envVars.putAll(Box64PresetManager.getEnvVars(context, box64Preset));

        File box64RCFile = new File(rootFS.getRootDir(), "/etc/config.box64rc");
        envVars.put("BOX64_RCFILE", box64RCFile.getPath());
    }

    @Override
    public void onPause() {
        // An online world cannot be suspended like an offline desktop app:
        // SIGSTOP also freezes its network heartbeat and the server disconnects.
        if (wrathrtLaunch) return;
        synchronized (lock) {
            if (pid != -1) {
                List<ProcessHelper.PStat> processes = ProcessHelper.getChildProcesses();
                for (int i = processes.size()-1; i >= 0; i--) {
                    ProcessHelper.PStat process = processes.get(i);
                    if (process.guestProcess && process.state != ProcessHelper.PState.STOPPED) {
                        ProcessHelper.suspendProcess(process.pid);
                    }
                }
            }
        }
    }

    @Override
    public void onResume() {
        if (wrathrtLaunch) return;
        synchronized (lock) {
            if (pid != -1) {
                List<ProcessHelper.PStat> processes = ProcessHelper.getChildProcesses();
                for (int i = 0; i < processes.size(); i++) {
                    ProcessHelper.PStat process = processes.get(i);
                    if (process.guestProcess && process.state == ProcessHelper.PState.STOPPED) {
                        ProcessHelper.resumeProcess(process.pid);
                    }
                }
            }
        }
    }
}
