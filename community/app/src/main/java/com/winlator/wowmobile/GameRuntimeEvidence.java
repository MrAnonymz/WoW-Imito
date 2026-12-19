package com.winlator.wowmobile;

import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.*;
import org.json.*;

/** Bounded tokens from existing runtime pipes, never raw logs or command lines. */
public final class GameRuntimeEvidence {
    private static final String[] STARTUP_NOTICE_CHOICES = {"none", "wait", "cancel"};
    private static final String[] RUNTIME_PIPE_STATUS = {
            "open-empty", "open-with-output", "eof-empty", "eof-with-output", "read-error-empty", "read-error-with-output"
    };
    private static final Pattern BOX64_STARTUP_FAILURE = Pattern.compile(
            "executable_missing|executable_invalid|file_open|elf_header|elf_layout|elf_load|elf_dependencies|elf_relocation|stack_allocate|elf_mapping");
    private static final Pattern BOX64_LOG_PREFIX = Pattern.compile(
            "^\\[(?:BOX(?:64|32)|\\x1b\\[31mBOX(?:64|32)\\x1b\\[0m)\\] ");
    private static int runtimePipe = -1;
    private static String box64StartupFailure = "";
    private static final LinkedHashSet<String> failures = new LinkedHashSet<>(), libraries = new LinkedHashSet<>();
    private static final LinkedHashSet<String> moduleFailures = new LinkedHashSet<>();
    private static final LinkedHashSet<String> startupFailures = new LinkedHashSet<>();
    private static final LinkedHashSet<String> classicWineLoaderFailures = new LinkedHashSet<>();
    private static final LinkedHashSet<String> wineExceptions = new LinkedHashSet<>();
    // Error channels only. The reader retains fixed categories/numbers, never
    // desktop names, DISPLAY addresses, paths, command lines or trace output.
    public static final String WINE_STARTUP_CHANNELS = "-all,err+module,err+explorer,err+winediag,err+x11drv";
    private static final Pattern DESKTOP_FAILURE = Pattern.compile(
        "(?:^|:)err:explorer:manage_desktop failed to create desktop [^\\r\\n]{1,400} error ([0-9]{1,10})\\s*$");
    // Bundled Wine 10.10 loader stderr formats. Only the NTSTATUS is retained.
    private static final Pattern CLASSIC_WINE_LOADER_STATUS = Pattern.compile(
        "^wine: failed to (load start\\.exe|map the shared user data|open .+): ([89a-f][0-9a-f]{7})$");
    private static final Pattern CLASSIC_WINE_LOADER_TOKEN_WITH_STATUS = Pattern.compile(
        "(?:start_exe_load|shared_user_data_map|image_open)\\|[89a-f][0-9a-f]{7}");
    private static long generation;
    private static long[] vortekStartup, vortekFailure;
    private static boolean lostPresentWait;
    private static boolean classicReadyWithoutPresentExit;
    private static boolean classicCompatibilitySurfaceRetired;
    private static long lastReadyWindow;
    private static int sameWindowReady;
    private static JSONObject launcherStartup;
    private static long startupClockNanos;
    private static final LinkedHashMap<String,Long> launcherPhaseFirstMs = new LinkedHashMap<>();
    private static final ArrayList<long[]> viewportStates = new ArrayList<>();
    private static long[] worldViewport;
    private static long[] classicHostViewport;
    private static long worldViewportNanos;
    private static int swapchainRequests, swapchainsReady, swapchainsPresented;
    // Wine 10.10 ntdll/loader.c: only fixed import/initialisation errors, never
    // loaddll traces. Parent paths are inspected transiently and not retained.
    private static final Pattern PE_MISSING = Pattern.compile(
        "(?:^|:)err:module:import_dll Library ([A-Za-z0-9_.+\\-]{1,64}\\.dll) \\(which is needed by L?\"[^\"\\r\\n]{1,400}\"\\) not found\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PE_IMPORT = Pattern.compile(
        "(?:^|:)err:module:import_dll Loading library ([A-Za-z0-9_.+\\-]{1,64}\\.dll) \\(which is needed by L?\"[^\"\\r\\n]{1,400}\"\\) failed \\(error ([0-9a-f]{8})\\)\\.\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PE_FATAL = Pattern.compile(
        "(?:^|:)err:module:loader_init (?:Importing dlls for|Initializing dlls for|Initializing system dll for|TLS init  failed when loading) L?\"([^\"\\r\\n]{1,400})\"(?: failed)?, status ([0-9a-f]{8})\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PE_KERNEL = Pattern.compile(
        "^wine: could not load (kernel32\\.dll), status ([0-9a-f]{8})\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MISSING = Pattern.compile(
        "(?:error while loading shared libraries: |library \\\")([A-Za-z0-9_.+\\-]{1,100}\\.so(?:\\.[0-9]{1,3}){0,3})(?::|\\\" not found)");
    // DXVK 1.10.3 dxvk_queue.cpp prints VkResult as a number rather than
    // its symbolic name. Match only these exact native error messages.
    private static final Pattern QUEUE_ERROR = Pattern.compile(
        "DxvkSubmissionQueue: (?:Command submission failed|Failed to sync fence): (-[124])\\s*$");
    // Wine 10.10 kernelbase/debug.c emits these even with tracing disabled.
    private static final Pattern WINE_EXCEPTION = Pattern.compile(
        "^wine: Unhandled (?:privileged instruction|page fault on (read|write|execute) access to (?:0x)?([0-9a-fA-F]{1,16})) at address (?:0x)?([0-9a-fA-F]{1,16}) \\(thread [0-9a-fA-F]{4,8}\\), starting debugger\\.\\.\\.\\s*$");
    private static boolean classicWineFaultsEnabled;
    private static String classicWineInstruction;
    private static long classicWineFaultAtMs;
    private static final String[][] TOKENS = {{"vk_error_device_lost","vulkan_device_lost"},
            {"vk_error_out_of_device_memory","vulkan_device_memory"},
            {"vk_error_out_of_host_memory","vulkan_host_memory"},
            {"vk_error_incompatible_driver","vulkan_incompatible_driver"},
            {"vk_error_feature_not_present","vulkan_feature_missing"},
            {"vk_error_extension_not_present","vulkan_extension_missing"},
            {"error while loading shared libraries","native_library_missing"},
            {"failed to load ntdll.so","ntdll_load_failed"},
            {"failed to load l_intl.nls","nls_load_failed"},
            {"unhandled page fault","guest_page_fault"},
            {"unhandled exception: page fault","guest_page_fault"},
            {"unhandled exception: illegal instruction","guest_illegal_instruction"},
            {"permission denied","runtime_permission"},
            {"operation not permitted","runtime_permission"},
            {"egl_bad_alloc","egl_allocation_failed"},
            {"egl_context_lost","egl_context_lost"}};
    private GameRuntimeEvidence() {}
    public static synchronized void reset() {
        failures.clear(); libraries.clear(); moduleFailures.clear(); startupFailures.clear(); wineExceptions.clear(); generation++;
        clearRuntimePipe();
        viewportStates.clear();
        worldViewport=null;
        classicHostViewport=null;
        classicWineFaultsEnabled=false;
        classicWineInstruction=null;
        vortekStartup=vortekFailure=null; swapchainRequests=swapchainsReady=swapchainsPresented=0;
        lostPresentWait=false;
        classicReadyWithoutPresentExit=false;
        classicCompatibilitySurfaceRetired=false;
        lastReadyWindow=0; sameWindowReady=0;
        launcherStartup=null;
        startupClockNanos=System.nanoTime();
        launcherPhaseFirstMs.clear();
    }
    public static synchronized long generation() { return generation; }
    public static synchronized void enableClassicWineFaults(long sourceGeneration) {
        if (sourceGeneration == generation) classicWineFaultsEnabled = true;
    }
    public static synchronized void classicHostViewport(long sourceGeneration, int x, int y, int width, int height,
                                                         int surfaceWidth, int surfaceHeight) {
        if (sourceGeneration != generation) return;
        classicHostViewport = new long[]{1, x, y, width, height, surfaceWidth, surfaceHeight};
    }
    static synchronized void clearRuntimePipe() {
        runtimePipe = -1;
        box64StartupFailure = "";
        classicWineLoaderFailures.clear();
    }
    static synchronized void runtimePipe(int status) {
        runtimePipe = status;
    }
    static synchronized boolean acceptBox64(String line) {
        // Match Box64's startup error formats. File names, paths, mappings and
        // library arguments are never copied into the diagnostic.
        if (line.startsWith("[")) {
            Matcher prefix = BOX64_LOG_PREFIX.matcher(line);
            if (prefix.find()) line = line.substring(prefix.end());
        }
        String failure;
        if (line.startsWith("Error: File is not found. (")) failure = "executable_missing";
        else if (line.startsWith("Error: ") && line.endsWith(" is not an executable file.")) failure = "executable_invalid";
        else if (line.startsWith("Error: Cannot open ")) failure = "file_open";
        else if (line.startsWith("Error: Reading elf header of ")) {
            if (line.endsWith(", Try to launch natively instead") || line.endsWith(", Try to launch using box86 instead")
                    || line.endsWith(", Try to launch using bash instead")) return true;
            failure = "elf_header";
        }
        else if (line.equals("Error: v/p Addr for Elf Load not set")) failure = "elf_layout";
        else if (line.startsWith("Error: Loading elf ")) failure = "elf_load";
        else if (line.startsWith("Error: Loading needed libs in elf ")) failure = "elf_dependencies";
        else if (line.startsWith("Error: Relocating symbols in elf ")) failure = "elf_relocation";
        else if (line.equals("Error: Allocating stack")) failure = "stack_allocate";
        else if (line.startsWith("Error: cannot create memory map (@") ||
                line.startsWith("Cannot create memory map (@")) failure = "elf_mapping";
        else return false;
        if (box64StartupFailure.isEmpty() || box64StartupFailure.equals("file_open")) box64StartupFailure = failure;
        return true;
    }
    static synchronized boolean acceptClassicWineLoader(String line) {
        // A helper process can emit these too. Keep them as observations for
        // reports, outside the decision to retry with another graphics path.
        if (!line.startsWith("wine: ")) return false;
        String failure;
        if (line.startsWith("wine: could not load ntdll.so: ")) {
            failure = "ntdll_load";
        } else if (line.equals("wine: __wine_main function not found in ntdll.so")) {
            failure = "ntdll_entry";
        } else {
            Matcher status = CLASSIC_WINE_LOADER_STATUS.matcher(line);
            if (!status.matches()) return false;
            String operation;
            switch (status.group(1)) {
                case "load start.exe": operation = "start_exe_load"; break;
                case "map the shared user data": operation = "shared_user_data_map"; break;
                default: operation = "image_open";
            }
            failure = operation + "|" + status.group(2);
        }
        if (classicWineLoaderFailures.size() < 4) classicWineLoaderFailures.add(failure);
        return true;
    }
    /** Startup-only status from the existing launcher health reader, no new
     * polling. Keep fixed stages/error tokens, never account text or log lines. */
    public static synchronized void launcherStartup(String phase,boolean alive,boolean installed,String health,String launchState) {
        launcherStartupAt(phase,alive,installed,health,launchState,(System.nanoTime()-startupClockNanos)/1_000_000L);
    }

    public static synchronized void launcherStartup(String phase,boolean alive,boolean installed,String health,
                                                    String launchState,String launcherSurface) {
        launcherStartupAt(phase,alive,installed,health,launchState,launcherSurface,
                (System.nanoTime()-startupClockNanos)/1_000_000L);
    }
    // First observations only: repeated health checks must not add disk writes.
    // Timings include time spent waiting for user input; they are not CPU timings.
    static synchronized void launcherStartupAt(String phase,boolean alive,boolean installed,String health,long elapsedMs) {
        launcherStartupAt(phase,alive,installed,health,"",elapsedMs);
    }
    static synchronized void launcherStartupAt(String phase,boolean alive,boolean installed,String health,String launchState,long elapsedMs) {
        launcherStartupAt(phase,alive,installed,health,launchState,"",elapsedMs);
    }

    private static void launcherStartupAt(String phase,boolean alive,boolean installed,String health,String launchState,
                                          String launcherSurface,long elapsedMs) {
        try {
            JSONObject value=new JSONObject().put("phase",phase).put("alive",alive).put("installed",installed)
                    .put("launchState",launchState).put("launcherSurface",launcherSurface);
            if(phase!=null && phase.matches("setup|loading|login|signed_in") && elapsedMs>=0 && elapsedMs<=86_400_000L
                    && !launcherPhaseFirstMs.containsKey(phase))launcherPhaseFirstMs.put(phase,elapsedMs);
            value.put("phaseFirstMs",new JSONObject(launcherPhaseFirstMs));
            Matcher header=Pattern.compile("^launcher-logs=([0-9]{1,2}|none)(?:,events=(.*))?$").matcher(health==null?"":health);
            if(header.matches()) {
                value.put("logs",header.group(1).equals("none")?0:Integer.parseInt(header.group(1)));
                JSONArray events=new JSONArray();
                if(header.group(2)!=null)for(String event:header.group(2).split(";"))
                    if(events.length()<4 && validLauncherEvent(event))events.put(event);
                value.put("events",events);
            }
            launcherStartup=filterLauncherStartup(value);
        }catch(JSONException ignored) { }
    }
    private static boolean validLauncherEvent(String value) {
        return value.matches("signed-in|web-login-complete|page-loading|google-page-loading|login-url-missing|login-recovery-offered|renderer-failure|network-service-failure|gpu-process-failure|tls-handshake-failure|browser-state=Error|geoip-failed|agent-connect-failed|(?:initialization-timeout|retry-after)=(?:wineboot|wineserver-stop|wineserver-wait)|page-loaded=[0-9]{3},state=(?:LoginCredential|Login|Challenge|Done|None)|browser-error=-?[0-9]{1,6}|network=ERR_(?:CONNECTION_REFUSED|CONNECTION_RESET|NAME_NOT_RESOLVED|TIMED_OUT|CONNECTION_TIMED_OUT|CERT_AUTHORITY_INVALID|CERT_DATE_INVALID|SSL_PROTOCOL_ERROR)");
    }
    private static JSONObject filterLauncherStartup(JSONObject value) throws JSONException {
        if(value==null || !value.optString("phase").matches("setup|loading|login|signed_in")
                || !(value.opt("alive") instanceof Boolean) || !(value.opt("installed") instanceof Boolean))return null;
        JSONObject out=new JSONObject().put("phase",value.getString("phase")).put("alive",value.getBoolean("alive"))
                .put("installed",value.getBoolean("installed"));
        String launchState=value.optString("launchState");
        if(launchState.matches("waiting|reloading|driver-waiting|driver-write-failed|login-retry-available|waiting-for-main-window|playable|play-dispatched|play-unanswered|play-dispatch-failed"))
            out.put("launchState",launchState);
        String surface=value.optString("launcherSurface");
        if(surface.matches("no-viewport|not-viewable|undersized|viewable-covered|visible"))
            out.put("launcherSurface",surface);
        Object count=value.opt("logs");
        if(count instanceof Integer && (Integer)count>=0 && (Integer)count<=64)out.put("logs",count);
        JSONObject times=value.optJSONObject("phaseFirstMs"),safeTimes=new JSONObject();
        if(times!=null)for(String phase:new String[]{"setup","loading","login","signed_in"}) {
            Object time=times.opt(phase);
            if((time instanceof Integer || time instanceof Long) && ((Number)time).longValue()>=0
                    && ((Number)time).longValue()<=86_400_000L)safeTimes.put(phase,time);
        }
        if(safeTimes.length()>0)out.put("phaseFirstMs",safeTimes);
        JSONArray events=value.optJSONArray("events"),safe=new JSONArray();
        if(events!=null)for(int i=0;i<Math.min(events.length(),16)&&safe.length()<4;i++) {
            Object event=events.opt(i);if(event instanceof String && validLauncherEvent((String)event))safe.put(event);
        }
        out.put("events",safe);
        return out;
    }
    /** Layout-event evidence only: last eight distinct numeric states, never pixels,
     * paths, titles or a frame-time logger. Old renderer callbacks cannot cross sessions. */
    public static synchronized void viewport(long sourceGeneration,long[] state) {
        if(sourceGeneration!=generation || !validViewport(state))return;
        for(int i=0;i<viewportStates.size();i++) {
            if(Arrays.equals(viewportStates.get(i),state)) {
                if(i==viewportStates.size()-1)return;
                viewportStates.remove(i);break;
            }
        }
        if(viewportStates.size()==8)viewportStates.remove(0);
        viewportStates.add(state.clone());
    }
    /** One bounded size sample from an active world, independently of layout events. */
    public static synchronized void worldViewport(long sourceGeneration,long[] scene,long sceneAgeMs) {
        if(sourceGeneration!=generation || !validViewport(scene) || scene[1]!=1 || scene[11]==0 ||
                sceneAgeMs<0 || sceneAgeMs>86400000)return;
        long[] size={scene[5],scene[6],scene[9],scene[10],scene[18],scene[19],scene[25],scene[26],sceneAgeMs,0};
        for(int i=0;i<8;i++)if(size[i]<=0)return;
        worldViewport=size;
        worldViewportNanos=System.nanoTime();
    }
    private static boolean validViewport(long[] v) {
        if(v==null || v.length!=27 || v[0]!=1 || v[1]<1 || v[1]>3 ||
                v[2]<0 || v[2]>0xffffffffL || v[11]<0 || v[11]>2 || v[20]<0 || v[20]>1)return false;
        for(int i=3;i<v.length;i++) {
            if(i==11 || i==20)continue;
            boolean coordinate=i==3 || i==4 || i==12 || i==13 || i==16 || i==17 || i==21 || i==22;
            if(v[i]<(coordinate?-65535:0) || v[i]>(coordinate?65535:32768))return false;
        }
        return v[5]>0 && v[6]>0 && v[14]>0 && v[15]>0 && v[18]>0 && v[19]>0;
    }
    /** At most one callback per create/first-present milestone, not per frame.
     * This evidence never changes the selected GPU or requests a restart. */
    public static synchronized void vortekStartup(long sourceGeneration,int stage,int result,
            int format,int width,int height,long windowId) {
        if(sourceGeneration!=generation)return;
        long[] event={1,stage,result,format,width,height,windowId,0,0,0};
        if(!validVortek(event))return;
        if(stage==1)swapchainRequests=Math.min(65535,swapchainRequests+1);
        if(stage==8) {
            swapchainsReady=Math.min(65535,swapchainsReady+1);
            sameWindowReady = lastReadyWindow == windowId ? Math.min(65535, sameWindowReady + 1) : 1;
            lastReadyWindow = windowId;
        }
        if(stage==9)swapchainsPresented=Math.min(65535,swapchainsPresented+1);
        event[7]=swapchainRequests;event[8]=swapchainsReady;event[9]=swapchainsPresented;
        vortekStartup=event;
        if(result<0)vortekFailure=event.clone();
        if (stage == 14 && result == -4 && format == 37 && swapchainsPresented > 0) lostPresentWait=true;
    }
    public static synchronized boolean lostRgbaPresentWait() { return lostPresentWait; }

    public static synchronized long classicWindowAwaitingFirstPresent(long sourceGeneration) {
        return sourceGeneration == generation && !classicCompatibilitySurfaceRetired && swapchainsPresented == 0
                ? lastReadyWindow : 0;
    }

    public static synchronized void classicCompatibilitySurfaceRetired(long sourceGeneration, long windowId) {
        // A reused XID cannot safely inherit this launch's native READY events.
        if (sourceGeneration == generation && windowId != 0 && windowId == lastReadyWindow)
            classicCompatibilitySurfaceRetired = true;
    }

    public static synchronized boolean classicReadyWithoutPresent(long sourceGeneration, long gameWindowId) {
        return sourceGeneration == generation && vortekStartup != null && vortekFailure == null && vortekStartup[1] == 8
                && vortekStartup[2] == 0 && vortekStartup[3] == 37 && gameWindowId != 0
                && lastReadyWindow == gameWindowId && sameWindowReady >= 2
                && swapchainsReady == swapchainRequests && swapchainsPresented == 0
                && failures.isEmpty() && moduleFailures.isEmpty() && startupFailures.isEmpty()
                && wineExceptions.isEmpty() && box64StartupFailure.isEmpty();
    }

    /** The caller has observed the current game exit on the affected DXVK path. */
    static synchronized boolean recordClassicReadyWithoutPresentExit(long gameWindowId) {
        if (!classicReadyWithoutPresent(generation, gameWindowId)) return false;
        classicReadyWithoutPresentExit = true;
        return true;
    }
    static synchronized boolean classicReadyWithoutPresentExit() { return classicReadyWithoutPresentExit; }

    /** Forever's pipe avoids serializing unchanged evidence for every output line. */
    public static synchronized boolean acceptChanged(String line) {
        if (line == null) return false;
        int before = failures.size() + libraries.size() + moduleFailures.size() + startupFailures.size() + wineExceptions.size();
        accept(line);
        return before != failures.size() + libraries.size() + moduleFailures.size() + startupFailures.size() + wineExceptions.size();
    }
    public static synchronized void accept(String line) {
        if (line == null) return;
        if (wineExceptions.size() < 4 && line.startsWith("wine: Unhandled ")) {
            Matcher exception = WINE_EXCEPTION.matcher(line);
            if (exception.matches()) {
                if (classicWineFaultsEnabled && classicWineInstruction == null) {
                    classicWineInstruction = exception.group(3).toLowerCase(Locale.ROOT);
                    classicWineFaultAtMs = (System.nanoTime() - startupClockNanos) / 1_000_000L;
                }
                String access = exception.group(1);
                if (access == null) wineExceptions.add("privileged-instruction");
                else {
                    long target = Long.parseUnsignedLong(exception.group(2), 16);
                    String region = target == 0 ? "null" : Long.compareUnsigned(target, 0x10000) < 0 ? "low-address" : "other-address";
                    wineExceptions.add(access + "-" + region);
                }
            }
        }
        if (startupFailures.size()<4) {
            String token=startupFailure(line);
            if(!token.isEmpty())startupFailures.add(token);
        }
        if (moduleFailures.size()<4) {
            String token=moduleFailure(line,false);
            if (!token.isEmpty()) moduleFailures.add(token);
        }
        String s = line.toLowerCase(Locale.ROOT);
        for (String[] pair : TOKENS) if (s.contains(pair[0]) && failures.size()<16) failures.add(pair[1]);
        Matcher queue=QUEUE_ERROR.matcher(line);
        if(queue.find()) {
            String code=queue.group(1);
            failures.add(code.equals("-4")?"vulkan_device_lost":code.equals("-2")?"vulkan_device_memory":"vulkan_host_memory");
        }
        Matcher m=MISSING.matcher(line);
        while(m.find() && libraries.size()<8) {
            String name=m.group(1);
            if (!name.contains("..")) {libraries.add(name);failures.add("native_library_missing");}
        }
    }
    public static synchronized JSONObject snapshot() {
        JSONObject out=new JSONObject();
        try {out.put("runtimeFailures",new JSONArray(failures));out.put("missingLibraries",new JSONArray(libraries));
            if(runtimePipe>=0)out.put("runtimePipe",runtimePipe);
            if(classicReadyWithoutPresentExit)out.put("classicReadyWithoutPresentExit",true);
            if(!box64StartupFailure.isEmpty())out.put("box64StartupFailure",box64StartupFailure);
            out.put("wineModuleFailures",new JSONArray(moduleFailures));
            if (!startupFailures.isEmpty() || !classicWineLoaderFailures.isEmpty()) {
                JSONArray startup = new JSONArray(startupFailures);
                for (String token : classicWineLoaderFailures) {
                    if (startup.length() >= 4) break;
                    startup.put(token);
                }
                out.put("wineStartupFailures", startup);
            }
            if (!wineExceptions.isEmpty()) out.put("wineExceptions", new JSONArray(wineExceptions));
            if (classicWineInstruction != null) out.put("classicWineFault", new JSONArray()
                    .put(classicWineInstruction).put(classicWineFaultAtMs));
            if(!viewportStates.isEmpty()) {
                JSONArray views=new JSONArray();for(long[] state:viewportStates)views.put(new JSONArray(state));
                out.put("viewportStates",views);
            }
            if(worldViewport!=null) {
                long[] sample=worldViewport.clone();
                sample[9]=java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-worldViewportNanos);
                out.put("worldViewport",new JSONArray(sample));
            }
            if (classicHostViewport != null) out.put("classicHostViewport", new JSONArray(classicHostViewport));
            if(vortekStartup!=null)out.put("vortekStartup",new JSONArray(vortekStartup));
            if(vortekFailure!=null)out.put("vortekFailure",new JSONArray(vortekFailure));}
        catch(JSONException ignored) {}
        try {if(launcherStartup!=null)out.put("launcherStartup",filterLauncherStartup(launcherStartup));}
        catch(JSONException ignored) {}
        return out;
    }
    private static String startupFailure(String line) {
        // The relay accepts only the original runtimeFailures enum. Keep Wine
        // assertions in the bounded startup note, without the path or text.
        if (line.contains("err:msvcrt:_wassert") && line.contains("winevulkan")
                && line.contains("!status")) return "winevulkan_assert";
        Matcher desktop=DESKTOP_FAILURE.matcher(line);
        if(desktop.find()) {
            String token="desktop_create|"+Long.parseLong(desktop.group(1));
            return validStartupToken(token)?token:"";
        }
        String prefixed=":"+line;
        if(prefixed.contains(":err:winediag:x11drv_init_thread_data x11drv: Can't open display:"))return "x11_display_open";
        if(line.trim().equals("x11drv: Can't allocate handle for display fd"))return "x11_display_handle_alloc";
        if(line.trim().equals("x11drv: Can't store handle for display fd"))return "x11_display_handle_store";
        if(prefixed.contains(":err:x11drv:x11drv_init_thread_data could not create data"))return "x11_thread_memory";
        if(prefixed.contains(":err:winediag:nodrv_CreateWindow Application tried to create a window, but no driver could be loaded."))return "window_driver_missing";
        return "";
    }
    private static boolean validStartupToken(String token) {
        if (token.equals("winevulkan_assert")) return true;
        if(token.matches("x11_display_open|x11_display_handle_alloc|x11_display_handle_store|x11_thread_memory|window_driver_missing"))return true;
        if (token.equals("ntdll_load") || token.equals("ntdll_entry")
                || CLASSIC_WINE_LOADER_TOKEN_WITH_STATUS.matcher(token).matches()) return true;
        return token.matches("desktop_create\\|(?:0|[1-9][0-9]{0,9})") &&
                Long.parseLong(token.substring(token.indexOf('|')+1))<=0xffffffffL;
    }
    public static boolean fatalModuleLoad(String line) { return !moduleFailure(line,true).isEmpty(); }
    /** An executable's loader_init failure is terminal for that executable.
     * Optional import errors and Wine helper/system DLL failures are not enough. */
    static String fatalExecutableLoad(String line) {
        if (line == null) return "";
        Matcher match=PE_FATAL.matcher(line);
        if (!match.find()) return "";
        String token=moduleToken(match.group(1),match.group(2));
        int separator=token.indexOf('|');
        return separator>0 && token.substring(0,separator).endsWith(".exe")
                ? token.substring(0,separator) : "";
    }
    private static String moduleFailure(String line,boolean fatalOnly) {
        if(line==null)return "";
        Matcher match=PE_FATAL.matcher(line);
        if(!match.find()) {match=PE_KERNEL.matcher(line);if(!match.find())match=null;}
        if(match!=null)return moduleToken(match.group(1),match.group(2));
        if(fatalOnly)return "";
        match=PE_MISSING.matcher(line);
        if(match.find())return moduleToken(match.group(1),"c0000135"); // STATUS_DLL_NOT_FOUND
        match=PE_IMPORT.matcher(line);
        return match.find()?moduleToken(match.group(1),match.group(2)):"";
    }
    private static String moduleToken(String path,String status) {
        int cut=Math.max(path.lastIndexOf('/'),path.lastIndexOf('\\'));
        String token=path.substring(cut+1).toLowerCase(Locale.ROOT)+"|"+status.toLowerCase(Locale.ROOT);
        return validModuleToken(token)?token:"";
    }
    private static boolean validModuleToken(String token) {
        return token.matches("[a-z0-9_.+\\-]{1,64}\\.(?:dll|exe)\\|[89abcdef][0-9a-f]{7}")&&!token.contains("..");
    }
    /** Deployed schema 6 is a strict allowlist. Local counters may evolve
     * independently; adding them to filter() must never break report delivery. */
    public static JSONObject forReport(JSONObject raw) throws JSONException {
        JSONObject local=filter(raw), out=new JSONObject();
        for(String key:new String[]{"sampleAtMs","bridgeFlags","viewportWidth","viewportHeight",
                "bridgeValid","controlsReady","movementReady","tutorialActive","layoutEditing",
                "windowFocused","cursorVisible","runtimeFailures","missingLibraries"})
            if(local.has(key))out.put(key,local.get(key));
        return out;
    }
    private static final String[] CLASSIC_WATCHER_STATES={"","matching-process-not-observed","running",
            "process-state-unreadable","exit-status-observed","exited-without-wait-status"};
    /** Fixed numeric milestones fit the existing report note without changing
     * the deployed strict JSON schema or disclosing window titles/arguments. */
    public static String startupSummary(JSONObject raw) throws JSONException {
        JSONObject clean=filter(raw);
        JSONArray stage=clean.optJSONArray("startupProgress");
        String summary=stage==null?"":"Startup: stage="+stage.getLong(1)+"/4, elapsedMs="+stage.getLong(2)
                +", stageAgeMs="+stage.getLong(3)+", noticeShown="+stage.getLong(4)
                +(stage.length()==6 && stage.getInt(4)==1?", noticeChoice="+STARTUP_NOTICE_CHOICES[stage.getInt(5)]:"")
                +".\n\n";
        if(clean.has("runtimePipe"))summary+="Runtime output: "+RUNTIME_PIPE_STATUS[clean.getInt("runtimePipe")]+".\n\n";
        if(clean.has("classicReadyWithoutPresentExit"))
            summary+="Classic DXVK game exited before the first present after repeated swapchains became ready.\n\n";
        if (clean.has("classicExitBeforeWorld"))
            summary += "Classic game process ended after displaying a frame, before a world session was observed.\n\n";
        if(clean.has("box64StartupFailure"))summary+="Box64 startup: "+clean.getString("box64StartupFailure")+".\n\n";
        JSONArray memory = clean.optJSONArray("gameProcessMemory");
        if (memory != null) summary += "Last game process RSS: " + memory.getLong(1) + " MiB, ageMs=" + memory.getLong(2) + ".\n\n";
        JSONObject signal = clean.optJSONObject("gameSignalContext");
        if (signal != null) {
            summary += "When game SIGKILL was observed:";
            if (signal.has("activityResumed"))
                summary += " activity=" + (signal.getBoolean("activityResumed") ? "resumed" : "paused");
            if (signal.has("sampleAgeMs"))
                summary += " availableRAM=" + signal.getLong("availableRamMiB") + " MiB, memoryPressure="
                        + signal.getBoolean("memoryPressure") + ", sampleAgeMs=" + signal.getLong("sampleAgeMs");
            if (signal.has("memoryThresholdMiB"))
                summary += " threshold=" + signal.getLong("memoryThresholdMiB") + " MiB";
            if (signal.has("launcherStopKillAttempted"))
                summary += " launcher stop kill attempted=" + (signal.getBoolean("launcherStopKillAttempted") ? "yes" : "no");
            summary += ".\n\n";
        }
        JSONObject launcher=clean.optJSONObject("launcherStartup");
        if(launcher!=null) {
            summary+="Battle.net: stage="+launcher.getString("phase")+", processAlive="+launcher.getBoolean("alive")
                    +", launcherInstalled="+launcher.getBoolean("installed")+", logs="+launcher.optInt("logs",-1);
            if(launcher.has("launchState"))summary+=", launch="+launcher.getString("launchState");
            if(launcher.has("launcherSurface"))summary+=", launcher-surface="+launcher.getString("launcherSurface");
            JSONObject times=launcher.optJSONObject("phaseFirstMs");
            if(times!=null)for(String phase:new String[]{"setup","loading","login","signed_in"})
                if(times.has(phase))summary+=", first-"+phase+"-ms="+times.getLong(phase);
            JSONArray events=launcher.getJSONArray("events");
            for(int i=0;i<events.length();i++)summary+="; "+events.getString(i);
            summary+=".\n\n";
        }
        if(clean.has("previousForeverClose"))
            summary+="Previous Forever session when closed by the app: "+clean.getString("previousForeverClose")+".\n\n";
        if(clean.optBoolean("classicCoa64"))summary+="CoA launch executable: CoA64.exe (Box64).\n\n";
        JSONArray watch=clean.optJSONArray("classicGameWatch");
        if(watch!=null)summary+="Classic game process watcher: "+CLASSIC_WATCHER_STATES[watch.getInt(0)]
                +" at "+watch.getLong(1)+" ms into the session.\n\n";
        JSONArray vk=clean.optJSONArray("vortekStartup"), failure=clean.optJSONArray("vortekFailure");
        if(vk!=null)summary+=vortekSummary("Vortek startup",vk);
        if(failure!=null && (vk==null || !failure.toString().equals(vk.toString())))summary+=vortekSummary("Vortek failure",failure);
        JSONArray modules=clean.optJSONArray("wineModuleFailures");
        if(modules!=null && modules.length()>0) {
            summary+="Wine module errors: ";
            for(int i=0;i<modules.length();i++)summary+=(i==0?"":"; ")+modules.getString(i).replace("|"," status=0x");
            summary+=".\n\n";
        }
        JSONArray startupErrors=clean.optJSONArray("wineStartupFailures");
        if(startupErrors!=null && startupErrors.length()>0) {
            String line="Wine startup errors: ";
            for (int i = 0; i < startupErrors.length(); i++) {
                String token = startupErrors.getString(i);
                String separator = CLASSIC_WINE_LOADER_TOKEN_WITH_STATUS.matcher(token).matches() ? " status=0x" : " error=";
                line += (i == 0 ? "" : "; ") + token.replace("|", separator);
            }
            line+=".\n\n";
            if(summary.length()+line.length()<=700)summary+=line;
        }
        JSONArray exceptions = clean.optJSONArray("wineExceptions");
        if (exceptions != null) {
            StringBuilder line = new StringBuilder("Wine unhandled exceptions: ");
            for (int i = 0; i < exceptions.length(); i++) {
                if (i > 0) line.append("; ");
                line.append(exceptions.getString(i));
            }
            line.append(".\n\n");
            if (summary.length() + line.length() <= 700) summary += line;
        }
        JSONArray fault = clean.optJSONArray("classicWineFault");
        if (fault != null) {
            String line = "First Wine exception: guest instruction=0x" + fault.getString(0)
                    + ", runtime t=" + fault.getLong(1) + " ms.\n\n";
            if (summary.length() + line.length() <= 700) summary += line;
        }
        String presentSummary = "";
        JSONArray present = clean.optJSONArray("nativePresent");
        if (present != null) {
            String line = "Game Present: foregroundMs=" + present.getLong(1) + ", active=" + present.getInt(2)
                    + ", queued=" + present.getLong(3) + ", started=" + present.getLong(4)
                    + ", COPY=" + present.getLong(5) + ", SKIP=" + present.getLong(6)
                    + ", queueAgeMs=" + presentAge(present.getLong(3), present.getLong(7))
                    + ", startAgeMs=" + presentAge(present.getLong(4), present.getLong(8))
                    + ", finishAgeMs=" + presentAge(present.getLong(5) + present.getLong(6), present.getLong(9))
                    + ", maxQueueMs=" + present.getLong(10) + ", maxHandleMs=" + present.getLong(11);
            if (present.length() >= 15) line += ", selectionChanges=" + present.getLong(12)
                    + ", selectedQueuedTotal=" + present.getLong(13) + ", otherQueuedTotal=" + present.getLong(14);
            if (present.length() == 18) line += ", selectedStartedTotal=" + present.getLong(15)
                    + ", selectedCopyTotal=" + present.getLong(16) + ", selectedSkipTotal=" + present.getLong(17);
            // The note is the only place where the deployed relay accepts
            // these counters. Preserve the full trace ahead of other details.
            presentSummary = line + ".\n\n";
        } else if (clean.optBoolean("nativePresentWindowUnobserved")) {
            presentSummary = "Game Present: no foreground game window observed.\n\n";
        }
        JSONArray presentSignals = clean.optJSONArray("nativePresentSignals");
        if (presentSignals != null) {
            presentSummary += "Present sync: queuedWithoutSelection=" + presentSignals.getLong(1)
                    + ", idleUnsubscribed=" + presentSignals.getLong(2)
                    + ", completeUnsubscribed=" + presentSignals.getLong(3) + ".\n\n";
        }
        JSONArray prior = clean.optJSONArray("nativePresentPrior");
        if (prior != null) {
            String cause = prior.getInt(1) == 1 ? "pause" : prior.getInt(1) == 2 ? "selection-cleared" : "window-change";
            String detail = "Previous Present before " + cause + ": queued=" + prior.getLong(2) +
                    ", started=" + prior.getLong(3) + ", COPY=" + prior.getLong(4) + ", SKIP=" + prior.getLong(5) +
                    ", finishAgeMs=" + (prior.getLong(6) < 0 ? "unobserved" : prior.getLong(6)) + ".\n\n";
            if (presentSummary.length() + detail.length() <= 700) presentSummary += detail;
        }
        if (present != null && present.length() == 18 && presentSummary.length() + summary.length() > 700) {
            StringBuilder limited = new StringBuilder(presentSummary);
            for (String paragraph : summary.split("\n\n")) {
                if (limited.length() + paragraph.length() + 2 <= 700) limited.append(paragraph).append("\n\n");
            }
            summary = limited.toString();
        } else {
            summary = presentSummary + summary;
        }
        JSONArray gap = clean.optJSONArray("classicFrameGap");
        if (gap != null) {
            String line = "Renderer frame gap while game process was running: t=" + gap.getLong(1)
                    + " ms, frameAgeMs=" + gap.getLong(2)
                    + ", bridgeAgeMs=" + (gap.getLong(3) < 0 ? "unobserved" : gap.getLong(3))
                    + (gap.getLong(4) < 0 ? "" : ", gameCPU=" + gap.getLong(4) / 10.0 + "% over " + gap.getLong(5) + " ms")
                    + ".\n\n";
            if (summary.length() + line.length() <= 700) summary += line;
        }
        // Reuse counters already collected by the touch bridge. A frame is a
        // compositor callback, not proof of changing game pixels or login.
        // No new readback, per-frame logger or rendering timer is introduced.
        JSONArray bridge=clean.optJSONArray("bridgeMetrics");
        if(bridge!=null) {
            String line="Render/bridge: frames="+bridge.getLong(1)+", frameAgeMs="+bridge.getLong(2)
                    +", decoded="+bridge.getLong(11)+", invalid="+bridge.getLong(12)
                    +", readErrors="+bridge.getLong(17)+", timeouts="+bridge.getLong(7)
                    +", lastFailure="+bridge.getLong(13)+", failureAgeMs="+bridge.getLong(14)
                    +", decodeReason="+bridge.getLong(26)+", maxFrameGapMs="+bridge.getLong(3)
                    +(bridge.getLong(21)==0?", uiDelay=unmeasured":
                       ", maxUiDelayMs="+bridge.getLong(22)+", uiDelayMs="+bridge.getLong(23))+".\n\n";
            // Use the existing note contract: older report servers strip new
            // context fields. Without these already-collected counters a
            // transient missing joystick looked identical to a loading screen.
            if(summary.length()+line.length()<=700)summary+=line;
        }
        // Critical errors and transient bridge failures take priority over
        // viewport geometry. Keep the existing bound for the player's note.
        JSONArray world=clean.optJSONArray("worldViewport");
        JSONArray views=clean.optJSONArray("viewportStates");
        JSONArray host = clean.optJSONArray("classicHostViewport");
        if (host != null && world == null) {
            String line = "Android game viewport: " + rect(host, 1) + ", surface=" + size(host, 5) + ".\n\n";
            if (summary.length() + line.length() <= 700) summary += line;
        }
        if(world!=null) {
            String line="World X viewport: window="+size(world,0)+", textureOwner="+size(world,2)
                    +", shown="+size(world,4)+", desktop="+size(world,6);
            String ages = ", sceneAgeMs="+world.getLong(8)+", sampleAgeAtCaptureMs="+world.getLong(9);
            if (host != null) line += ", Android=" + rect(host, 1) + "/" + size(host, 5);
            if (host == null || summary.length() + line.length() + ages.length() + 3 <= 700) line += ages;
            line += ".\n\n";
            if(summary.length()+line.length()<=700)summary+=line;
        } else if(views!=null && views.length()>0) {
            JSONArray v=views.getJSONArray(views.length()-1);
            String line="Viewport v1: event="+v.getLong(1)+", window="+v.getLong(2)
                    +", windowRect="+rect(v,3)+", drawable="+size(v,7)+", textureOwner="+size(v,9)
                    +", textureKind="+v.getLong(11)+", full="+rect(v,12)+", shown="+rect(v,16)
                    +", crop="+v.getLong(20)+", transform="+rect(v,21)+", desktop="+size(v,25)+".\n\n";
            if(summary.length()+line.length()<=700)summary+=line;
        }
        JSONObject input = clean.optJSONObject("lastFocusedWorldInput");
        if (input != null) {
            String line = "Last focused world input: t=" + input.getLong("atMs") + " ms, flags=" + input.getInt("flags")
                    + ", controlsReady=" + input.getBoolean("controlsReady") + ", movementAllowed="
                    + input.getBoolean("movementAllowed") + ".\n\n";
            if (summary.length() + line.length() <= 700) summary += line;
        }
        return summary;
    }
    private static String presentAge(long observations, long ageMs) {
        return observations == 0 ? "unobserved" : Long.toString(ageMs);
    }
    private static String size(JSONArray v,int start) throws JSONException {
        return v.getLong(start)+"x"+v.getLong(start+1);
    }
    private static String rect(JSONArray v,int start) throws JSONException {
        return v.getLong(start)+","+v.getLong(start+1)+","+size(v,start+2);
    }
    private static boolean validVortek(long[] v) {
        return v.length==10 && v[0]==1 && v[1]>=1 && v[1]<=20
                &&v[2]>=Integer.MIN_VALUE&&v[2]<=0 &&v[3]>=0&&v[3]<=Integer.MAX_VALUE
                &&v[4]>=0&&v[4]<=16384 &&v[5]>=0&&v[5]<=16384 &&v[6]>=0&&v[6]<=0xffffffffL
                &&v[7]>=0&&v[7]<=65535 &&v[8]>=0&&v[8]<=65535 &&v[9]>=0&&v[9]<=65535
                // Device creation precedes a swapchain/window. Keep its exact
                // failure code without inventing a format or viewport identity.
                &&(v[1]!=18 || (v[2]<0 && v[3]==0 && v[4]==0 && v[5]==0 && v[6]==0));
    }
    /** This diagnostic uses the already deployed note field. It never consumes
     * space reserved for the player's description and never uploads a PID. */
    public static String appendGameCpuComment(String comment,JSONObject raw) throws JSONException {
        JSONArray cpu=filter(raw).optJSONArray("gameProcessCpu");
        String line="Game process CPU: unavailable (no valid world interval).";
        if(cpu!=null)line=String.format(Locale.ROOT,
                "Game process CPU: mean %.1f%%, peak %.1f%%, covered %d ms, sample age %d ms, %d world intervals (100%% = one core).",
                cpu.getLong(1)/10.0,cpu.getLong(2)/10.0,cpu.getLong(3),cpu.getLong(4),cpu.getLong(5));
        String suffix=(comment.isEmpty()?"":"\n\n")+line;
        return comment.length()+suffix.length()<=1000?comment+suffix:comment;
    }
    private static String vortekSummary(String label,JSONArray v) throws JSONException {
        String[] stages={"","request","ahb","image","ahb_properties","memory_type","memory_allocate",
                "memory_bind","ready","first_present_callback","extent","java_ahb","acquire_submit",
                "present_submit","present_wait","present_index","present_fence","present_timeout","device_create","present_copy","present_gles"};
        long result=v.getLong(2);
        return label+": stage="+stages[v.getInt(1)]+", vkResult="+(result==Integer.MIN_VALUE?"unavailable":result)
                +", format="+v.getLong(3)+", extent="+v.getLong(4)+"x"+v.getLong(5)+", window="+v.getLong(6)
                +", create/ready/present="+v.getLong(7)+"/"+v.getLong(8)+"/"+v.getLong(9)+".\n\n";
    }
    public static String foreverCloseOutcome(Object value) {
        if(!(value instanceof String))return null;
        switch((String)value) {
            case "no-running-game": case "process-exited": case "close-timeout":
            case "close-unavailable": case "close-interrupted": return (String)value;
            default: return null;
        }
    }

    private static boolean boundedIntegers(JSONArray array, long[] minimum, long[] maximum) {
        if (array == null || array.length() != minimum.length) return false;
        for (int i = 0; i < minimum.length; i++) {
            Object value = array.opt(i);
            if (!(value instanceof Long || value instanceof Integer)) return false;
            long number = ((Number) value).longValue();
            if (number < minimum[i] || number > maximum[i]) return false;
        }
        return true;
    }

    public static JSONObject filter(JSONObject raw) throws JSONException {
        JSONObject out=new JSONObject(); if(raw==null)return out;
        out.put("previousForeverClose",foreverCloseOutcome(raw.opt("previousForeverClose")));
        if(Boolean.TRUE.equals(raw.opt("classicCoa64")))out.put("classicCoa64",true);
        JSONArray watch=raw.optJSONArray("classicGameWatch");
        if(watch!=null && watch.length()==2 && (watch.opt(0) instanceof Integer || watch.opt(0) instanceof Long)
                && (watch.opt(1) instanceof Integer || watch.opt(1) instanceof Long)) {
            long state=watch.getLong(0),time=watch.getLong(1);
            if(state>0 && state<CLASSIC_WATCHER_STATES.length && time>=0 && time<=86400000L)
                out.put("classicGameWatch",new JSONArray(new long[]{state,time}));
        }
        if(Boolean.TRUE.equals(raw.opt("classicReadyWithoutPresentExit")))
            out.put("classicReadyWithoutPresentExit",true);
        if (Boolean.TRUE.equals(raw.opt("classicExitBeforeWorld")))
            out.put("classicExitBeforeWorld",true);
        Object pipe = raw.opt("runtimePipe");
        if (pipe instanceof Integer && (Integer)pipe >= 0 && (Integer)pipe < RUNTIME_PIPE_STATUS.length)
            out.put("runtimePipe", pipe);
        Object box64 = raw.opt("box64StartupFailure");
        if (box64 instanceof String && BOX64_STARTUP_FAILURE.matcher((String)box64).matches())
            out.put("box64StartupFailure", box64);
        JSONObject launcher=filterLauncherStartup(raw.optJSONObject("launcherStartup"));
        if(launcher!=null)out.put("launcherStartup",launcher);
        JSONArray views=raw.optJSONArray("viewportStates"),safeViews=new JSONArray();
        if(views!=null)for(int row=Math.max(0,views.length()-8);row<views.length();row++) {
            JSONArray input=views.optJSONArray(row);
            if(input==null || input.length()!=27)continue;
            long[] v=new long[27];boolean valid=true;
            for(int i=0;i<v.length;i++) {
                Object value=input.opt(i);
                if(!(value instanceof Integer || value instanceof Long)){valid=false;break;}
                v[i]=((Number)value).longValue();
            }
            if(valid && validViewport(v))safeViews.put(new JSONArray(v));
        }
        if(safeViews.length()>0)out.put("viewportStates",safeViews);
        JSONArray world=raw.optJSONArray("worldViewport");
        if(world!=null && world.length()==10) {
            boolean valid=true;
            for(int i=0;i<10;i++) {
                Object value=world.opt(i);
                long n=value instanceof Long || value instanceof Integer ? ((Number)value).longValue() : -1;
                if(n<(i>=8?0:1) || n>(i>=8?86400000:32768)) {valid=false;break;}
            }
            if(valid)out.put("worldViewport",world);
        }
        JSONArray host = raw.optJSONArray("classicHostViewport");
        if (boundedIntegers(host, new long[]{1, 0, 0, 1, 1, 1, 1},
                new long[]{1, 32768, 32768, 32768, 32768, 32768, 32768})
                && host.getLong(1) + host.getLong(3) <= host.getLong(5)
                && host.getLong(2) + host.getLong(4) <= host.getLong(6))
            out.put("classicHostViewport", host);
        JSONArray gap = raw.optJSONArray("classicFrameGap");
        if (boundedIntegers(gap, new long[]{1, 0, 5000, -1, -1, 0},
                new long[]{1, 86400000, 86400000, 86400000, 64000, 240000})
                && (gap.getLong(4) < 0) == (gap.getLong(5) == 0))
            out.put("classicFrameGap", gap);
        JSONArray memory = raw.optJSONArray("gameProcessMemory");
        if (memory != null && memory.length() == 3 && memory.optLong(0) == 1
                && (memory.opt(0) instanceof Integer || memory.opt(0) instanceof Long)
                && (memory.opt(1) instanceof Integer || memory.opt(1) instanceof Long)
                && (memory.opt(2) instanceof Integer || memory.opt(2) instanceof Long)) {
            long residentMiB = memory.optLong(1, -1), ageMs = memory.optLong(2, -1);
            if (residentMiB >= 0 && residentMiB <= 1048576 && ageMs >= 0 && ageMs <= 86400000)
                out.put("gameProcessMemory", new JSONArray(new long[]{1, residentMiB, ageMs}));
        }
        JSONObject signal = raw.optJSONObject("gameSignalContext");
        if (signal != null) {
            JSONObject safe = new JSONObject();
            if (signal.opt("activityResumed") instanceof Boolean)
                safe.put("activityResumed", signal.getBoolean("activityResumed"));
            if (signal.opt("launcherStopKillAttempted") instanceof Boolean)
                safe.put("launcherStopKillAttempted", signal.getBoolean("launcherStopKillAttempted"));
            Object ram = signal.opt("availableRamMiB"), age = signal.opt("sampleAgeMs");
            if ((ram instanceof Integer || ram instanceof Long) && signal.optLong("availableRamMiB") >= 0
                    && signal.optLong("availableRamMiB") <= 1048576 && (age instanceof Integer || age instanceof Long)
                    && signal.optLong("sampleAgeMs") >= 0 && signal.optLong("sampleAgeMs") <= 86400000
                    && signal.opt("memoryPressure") instanceof Boolean) {
                safe.put("availableRamMiB", ram).put("sampleAgeMs", age)
                        .put("memoryPressure", signal.getBoolean("memoryPressure"));
                Object threshold = signal.opt("memoryThresholdMiB");
                if ((threshold instanceof Integer || threshold instanceof Long)
                        && signal.optLong("memoryThresholdMiB") > 0 && signal.optLong("memoryThresholdMiB") <= 1048576)
                    safe.put("memoryThresholdMiB", threshold);
            }
            if (safe.length() > 0) out.put("gameSignalContext", safe);
        }
        JSONArray cpu=raw.optJSONArray("gameProcessCpu");
        if(cpu!=null && cpu.length()==7) {
            long[] maximum={1,64000,64000,240000,86400000,24,64};
            boolean valid=true;
            for(int i=0;i<maximum.length;i++) {
                Object value=cpu.opt(i);
                long minimum=(i==0 || i==3 || i==5 || i==6)?1:0;
                if(!(value instanceof Integer||value instanceof Long)
                        ||((Number)value).longValue()<minimum||((Number)value).longValue()>maximum[i])valid=false;
            }
            if(valid && cpu.getLong(1)<=cpu.getLong(2) && cpu.getLong(2)<=cpu.getLong(6)*1000
                    && cpu.getLong(3)>=cpu.getLong(5) && cpu.getLong(3)<=cpu.getLong(5)*10000)
                out.put("gameProcessCpu",cpu);
        }
        for(String key:new String[]{"vortekStartup","vortekFailure"}) {
            JSONArray input=raw.optJSONArray(key);
            if(input==null||input.length()!=10)continue;
            long[] v=new long[10];boolean valid=true;
            for(int i=0;i<v.length;i++) {
                Object value=input.opt(i);
                if(!(value instanceof Integer||value instanceof Long)){valid=false;break;}
                v[i]=((Number)value).longValue();
            }
            if(valid&&validVortek(v)&&(!key.equals("vortekFailure")||v[2]<0))out.put(key,new JSONArray(v));
        }
        JSONArray startup=raw.optJSONArray("startupProgress");
        if(startup!=null && (startup.length()==5 && startup.optInt(0)==1 || startup.length()==6 && startup.optInt(0)==2)) {
            long[] bounds={startup.optInt(0),4,86400000,86400000,1,STARTUP_NOTICE_CHOICES.length-1};
            boolean valid=true;
            for(int i=0;i<startup.length();i++) {
                Object value=startup.opt(i);
                if(!(value instanceof Integer||value instanceof Long)
                        ||((Number)value).longValue()<(i<2?1:0)
                        ||((Number)value).longValue()>bounds[i])valid=false;
            }
            if(valid && startup.optLong(3)<=startup.optLong(2) && (startup.optLong(5,0)==0 || startup.optLong(4)==1))
                out.put("startupProgress",startup);
        }
        JSONArray metrics=raw.optJSONArray("bridgeMetrics");
        if(metrics!=null && metrics.length()==27 && metrics.optInt(0)==1) {
            boolean valid=true;
            for(int i=0;i<metrics.length();i++) {
                Object v=metrics.opt(i);
                if(!(v instanceof Integer||v instanceof Long)||((Number)v).longValue()<0||((Number)v).longValue()>1000000000000L)valid=false;
            }
            if(valid)out.put("bridgeMetrics",metrics);
        }
        JSONArray present = raw.optJSONArray("nativePresent");
        if (present != null && ((present.length() == 12 && present.optLong(0) == 1)
                || (present.length() == 15 && present.optLong(0) == 2)
                || (present.length() == 18 && present.optLong(0) == 3))) {
            boolean valid = present.optLong(2) <= 1;
            for (int i = 0; i < present.length(); i++) {
                Object value = present.opt(i);
                if (!(value instanceof Integer || value instanceof Long)
                        || ((Number)value).longValue() < 0 || ((Number)value).longValue() > 1000000000000L) valid = false;
            }
            if (valid && present.getLong(3) >= present.getLong(4)
                    && present.getLong(4) >= present.getLong(5) + present.getLong(6)
                    && (present.length() == 12 || present.getLong(13) >= present.getLong(3))
                    && (present.length() != 18 || (present.getLong(15) <= present.getLong(13)
                            && present.getLong(16) + present.getLong(17) <= present.getLong(15)
                            && present.getLong(15) >= present.getLong(4)
                            && present.getLong(16) >= present.getLong(5)
                            && present.getLong(17) >= present.getLong(6))))
                out.put("nativePresent", present);
        }
        if (Boolean.TRUE.equals(raw.opt("nativePresentWindowUnobserved"))) out.put("nativePresentWindowUnobserved", true);
        JSONArray prior = raw.optJSONArray("nativePresentPrior");
        if (out.has("nativePresent") && present.optLong(3) == 0 &&
                boundedIntegers(prior, new long[]{1,1,1,0,0,0,-1},
                        new long[]{1,3,1000000000,1000000000,1000000000,1000000000,604800000}) &&
                prior.getLong(2) >= prior.getLong(3) && prior.getLong(3) >= prior.getLong(4) + prior.getLong(5) &&
                (prior.getLong(4) + prior.getLong(5) == 0) == (prior.getLong(6) == -1))
            out.put("nativePresentPrior", prior);
        JSONArray presentSignals = raw.optJSONArray("nativePresentSignals");
        if (presentSignals != null && presentSignals.length() == 4 && presentSignals.optLong(0) == 1) {
            boolean valid = true;
            for (int i = 0; i < presentSignals.length(); i++) {
                Object value = presentSignals.opt(i);
                if (!(value instanceof Integer || value instanceof Long)
                        || ((Number)value).longValue() < 0 || ((Number)value).longValue() > 1000000000000L) valid = false;
            }
            if (valid) out.put("nativePresentSignals", presentSignals);
        }
        for(String k:new String[]{"sampleAtMs","bridgeFlags","viewportWidth","viewportHeight"}) {
            Object n=raw.opt(k);
            if((n instanceof Integer||n instanceof Long)&&((Number)n).longValue()>=0&&((Number)n).longValue()<=1000000000000L)out.put(k,n);
        }
        for(String k:new String[]{"bridgeValid","controlsReady","movementReady","tutorialActive","layoutEditing","windowFocused","cursorVisible"})
            if(raw.opt(k) instanceof Boolean)out.put(k,raw.get(k));
        JSONObject input = raw.optJSONObject("lastFocusedWorldInput");
        if (input != null) {
            Object at = input.opt("atMs"), flags = input.opt("flags");
            Object ready = input.opt("controlsReady"), allowed = input.opt("movementAllowed");
            // V11 uses bits 0 through 13, with WORLD at bit 0.
            if ((at instanceof Integer || at instanceof Long) && (flags instanceof Integer || flags instanceof Long)
                    && ready instanceof Boolean && allowed instanceof Boolean) {
                long timestamp = ((Number) at).longValue(), worldFlags = ((Number) flags).longValue();
                if (timestamp >= 0 && timestamp <= 1000000000000L && worldFlags >= 1 && worldFlags <= 0x3fff
                        && (worldFlags & 1) != 0) {
                    out.put("lastFocusedWorldInput", new JSONObject().put("atMs", timestamp).put("flags", worldFlags)
                            .put("controlsReady", ready).put("movementAllowed", allowed));
                }
            }
        }
        JSONArray modules=raw.optJSONArray("wineModuleFailures"), safeModules=new JSONArray();
        LinkedHashSet<String> seenModules=new LinkedHashSet<>();
        if(modules!=null)for(int i=0;i<Math.min(modules.length(),16)&&safeModules.length()<4;i++) {
            Object token=modules.opt(i);
            if(token instanceof String && validModuleToken((String)token) && seenModules.add((String)token))safeModules.put(token);
        }
        if(safeModules.length()>0)out.put("wineModuleFailures",safeModules);
        JSONArray startupErrors=raw.optJSONArray("wineStartupFailures"),safeStartupErrors=new JSONArray();
        LinkedHashSet<String> seenStartupErrors=new LinkedHashSet<>();
        if(startupErrors!=null)for(int i=0;i<Math.min(startupErrors.length(),16)&&safeStartupErrors.length()<4;i++) {
            Object token=startupErrors.opt(i);
            if(token instanceof String && validStartupToken((String)token) && seenStartupErrors.add((String)token))safeStartupErrors.put(token);
        }
        if(safeStartupErrors.length()>0)out.put("wineStartupFailures",safeStartupErrors);
        JSONArray exceptions = raw.optJSONArray("wineExceptions");
        if (exceptions != null) {
            LinkedHashSet<String> safeExceptions = new LinkedHashSet<>();
            for (int i = 0; i < Math.min(exceptions.length(), 16) && safeExceptions.size() < 4; i++) {
                Object token = exceptions.opt(i);
                if (token instanceof String && ((String) token).matches("privileged-instruction|(?:read|write|execute)-(?:null|low-address|other-address)"))
                    safeExceptions.add((String) token);
            }
            if (!safeExceptions.isEmpty()) out.put("wineExceptions", new JSONArray(safeExceptions));
        }
        JSONArray fault = raw.optJSONArray("classicWineFault");
        if (out.has("wineExceptions") && fault != null && fault.length() == 2
                && fault.opt(0) instanceof String && fault.getString(0).matches("[0-9a-f]{1,16}")
                && (fault.opt(1) instanceof Long || fault.opt(1) instanceof Integer)
                && fault.getLong(1) >= 0 && fault.getLong(1) <= 86400000)
            out.put("classicWineFault", fault);
        for(String k:new String[]{"runtimeFailures","missingLibraries"}) {
            JSONArray src=raw.optJSONArray(k),dest=new JSONArray(); LinkedHashSet<String> unique=new LinkedHashSet<>();
            if(src!=null)for(int i=0;i<Math.min(src.length(),64)&&dest.length()<(k.equals("runtimeFailures")?16:8);i++) {
                Object item=src.opt(i); if(!(item instanceof String))continue; String s=(String)item;
                boolean valid=k.equals("runtimeFailures")
                    ?s.matches("vulkan_device_lost|vulkan_device_memory|vulkan_host_memory|vulkan_incompatible_driver|vulkan_feature_missing|vulkan_extension_missing|native_library_missing|ntdll_load_failed|nls_load_failed|guest_page_fault|guest_illegal_instruction|runtime_permission|egl_allocation_failed|egl_context_lost")
                    :s.matches("[A-Za-z0-9_.+\\-]{1,100}\\.so(?:\\.[0-9]{1,3}){0,3}")&&!s.contains("..");
                if(valid&&unique.add(s))dest.put(s);
            }
            out.put(k,dest);
        }
        return out;
    }
}
