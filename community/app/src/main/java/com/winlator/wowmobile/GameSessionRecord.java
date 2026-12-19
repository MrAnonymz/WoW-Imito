package com.winlator.wowmobile;

import android.content.*;
import android.app.ActivityManager;
import android.os.*;
import com.winlator.wowmobile.touch.WrathRTGameState;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.util.stream.Stream;

/** One bounded local session. Reuses the input bridge: no extra GPU readback,
 * profiling, logcat, process polling or timer. Writes at most once per four seconds
 * while frames arrive. Missing/stale samples are not labelled as a proven crash. */
public final class GameSessionRecord {
    private static GameSessionRecord active;
    private final Context context;
    private final String scope;
    private final long started, clock=SystemClock.elapsedRealtime();
    private final String recordFile;
    private final boolean classic;
    private final long writeInterval;
    private final JSONArray samples=new JSONArray();
    private final ExecutorService writer=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"imito-session-summary");t.setPriority(Thread.MIN_PRIORITY);return t;});
    private volatile String pending;
    private volatile JSONObject resources;
    private volatile JSONObject watchedGameMemory;
    private long lastMemoryReadAttempt = -1;
    private boolean writing, bridgeStale, inWorld;
    private boolean observedWorld;
    private long lastWrite, lastHeartbeat, fpsAt;
    private int heartbeat=-1;
    private int[] fps, error;
    private String phase="starting";
    private StartupProgress startup;
    private final GameProcessCpu gameCpu=new GameProcessCpu(Runtime.getRuntime().availableProcessors());
    private final GameProcessCpu foregroundGameCpu;
    private boolean classicPresented;
    private long classicMonitorSinceUptime, lastCapturedClassicFrame;
    private long[] classicFrameGap;
    private long guestRssMiB = -1, guestRssAt;
    private int bridgeFlags, viewportWidth, viewportHeight;
    private boolean bridgeValid, controlsReady, movementReady, tutorialActive, layoutEditing, windowFocused, cursorVisible;
    private long focusedWorldInputAt = -1;
    private int focusedWorldInputFlags;
    private boolean focusedWorldControlsReady, focusedWorldMovementAllowed;
    private Boolean activityResumed;
    private volatile boolean launcherStopKillAttempted;
    private JSONObject gameSignalContext;
    private int gameWatcherState, queuedGameWatcherState;
    private long gameWatcherAt;
    private com.winlator.xserver.extensions.NativePresentTrace nativePresentTrace;
    private GameSessionRecord(Context c,String scope){this(c,scope,"support/session.json",4000,System.currentTimeMillis());}
    private GameSessionRecord(Context c,String scope,String file,long interval,long started) {
        context=c.getApplicationContext();this.scope=scope;recordFile=file;writeInterval=interval;this.started=started;
        classic = "support/session.json".equals(file);
        foregroundGameCpu = classic ? new GameProcessCpu(Runtime.getRuntime().availableProcessors()) : null;
    }
    public static synchronized void start(Context c,String scope) {
        start(c,scope,System.currentTimeMillis());
    }
    public static synchronized void start(Context c,String scope,long started) {
        if(active!=null)active.finish();
        com.winlator.wowmobile.touch.WrathRTBridgeDiagnostics.clear();
        active=new GameSessionRecord(c,scope,"support/session.json",4000,started);active.save(true);
    }
    /** Forever shares the existing touch-state packet, with a separate file and
     * one resource sample per 30 seconds. No extra readback or rendering timer. */
    public static synchronized void startForever(Context c,String scope,long started) {
        if(active!=null)active.finish();
        com.winlator.wowmobile.touch.WrathRTBridgeDiagnostics.clear();
        active=new GameSessionRecord(c,scope,"support/forever-session.json",30000,started);
        active.save(true);
    }
    public static synchronized void bindForeverPresent(long generation,
                                                       com.winlator.xserver.extensions.NativePresentTrace trace) {
        if (generation > 0 && active != null && active.started == generation
                && "support/forever-session.json".equals(active.recordFile)) active.nativePresentTrace = trace;
    }
    public static synchronized void observe(WrathRTGameState s, boolean focused, boolean cursor, int width, int height) {
        if(active==null)return;
        GameSessionRecord a=active;
        a.inWorld=s.world();
        a.observedWorld |= a.inWorld;
        a.bridgeFlags=s.flags;a.bridgeValid=s.valid;a.controlsReady=s.controlsReady;a.movementReady=s.movementReady;
        a.tutorialActive=s.tutorialActive;a.layoutEditing=s.layoutEditing;a.windowFocused=focused;a.cursorVisible=cursor;
        a.viewportWidth=width;a.viewportHeight=height;
        if ("support/session.json".equals(a.recordFile) && focused && a.inWorld && s.fresh(SystemClock.uptimeMillis())) {
            a.focusedWorldInputAt = SystemClock.elapsedRealtime() - a.clock;
            a.focusedWorldInputFlags = s.flags;
            a.focusedWorldControlsReady = s.controlsReady;
            a.focusedWorldMovementAllowed = s.movementControls();
        }
        if(s.valid && s.heartbeat!=a.heartbeat) {a.heartbeat=s.heartbeat;a.lastHeartbeat=SystemClock.elapsedRealtime();}
        if(s.valid && s.diagnosticValues!=null) {
            if(s.diagnosticKind==5){a.fps=s.diagnosticValues.clone();a.fpsAt=SystemClock.elapsedRealtime();}
            if(s.diagnosticKind==6)a.error=s.diagnosticValues.clone();
        }
        if(s.world()) {
            a.bridgeStale=false;
            a.phase=s.has(WrathRTGameState.CONSOLE_PORT)?"world-controller":"world-touch";
            a.save(false);
        } else {
            a.gameCpu.pause();
            if(a.lastHeartbeat!=0 && !a.bridgeStale && SystemClock.elapsedRealtime()-a.lastHeartbeat>1200) {
            // Preserve the last actual game samples. Login/character screens and
            // hangs both stop the bridge; do not overwrite useful history with
            // minutes of repeated stale FPS, or label either as a proven freeze.
            a.bridgeStale=true;a.phase="bridge-stale";a.save(true);
            }
        }
    }
    /** The lifetime watcher retains only this opaque session identity. Old
     * callbacks cannot populate a newly launched client's CPU history. */
    static synchronized Object cpuSource() { return active; }
    /** Capture this session before the launcher's asynchronous stop paths can run. */
    public static synchronized Runnable classicLauncherStopMarker() {
        GameSessionRecord source = active;
        if (source == null || !"support/session.json".equals(source.recordFile)) return null;
        return () -> source.launcherStopKillAttempted = true;
    }
    static synchronized void pauseGameCpu(Object source) {
        if(source==null || source!=active)return;
        active.gameCpu.pause();
        if (active.classic) active.foregroundGameCpu.pause();
    }
    static synchronized void observeGameWatcher(Object source,int state) {
        if(source==null || source!=active)return;
        active.gameWatcherState=state;
        active.gameWatcherAt=SystemClock.elapsedRealtime()-active.clock;
        if(active.queuedGameWatcherState!=state)active.save(false);
    }
    static synchronized void sampleGameProcess(Object source,int pid,long started,long ticks,long hz,
                                               long residentPages,long pageBytes,long now) {
        if(source==null || source!=active)return;
        boolean world=active.inWorld && (active.phase.equals("world-touch") || active.phase.equals("world-controller"))
                && active.lastHeartbeat>0 && now>=active.lastHeartbeat && now-active.lastHeartbeat<=1200;
        active.gameCpu.sample(pid,started,ticks,hz,now,world);
        if (residentPages >= 0 && pageBytes > 0 && residentPages <= Long.MAX_VALUE / pageBytes) {
            active.guestRssMiB = residentPages * pageBytes / 1048576;
            active.guestRssAt = now;
        } else active.guestRssMiB = -1;
        if (active.classic && active.classicPresented && Boolean.TRUE.equals(active.activityResumed)) {
            active.foregroundGameCpu.sample(pid, started, ticks, hz, now, true);
            active.observeClassicFrameGap(now, SystemClock.uptimeMillis());
        }
    }

    public static synchronized void classicPresented() {
        if (active == null || !active.classic) return;
        active.classicPresented = true;
        active.classicMonitorSinceUptime = SystemClock.uptimeMillis();
    }

    /** Retain one observation per gap even when the compositor never calls back. */
    private void observeClassicFrameGap(long now, long uptime) {
        long lastFrameAt = com.winlator.wowmobile.touch.WrathRTBridgeDiagnostics.lastFrameUptime();
        if (lastFrameAt <= 0 || lastFrameAt < classicMonitorSinceUptime || uptime - lastFrameAt < 5000
                || lastCapturedClassicFrame == lastFrameAt) return;
        long[] cpu = foregroundGameCpu.snapshot(now);
        long cpuRate = cpu == null || cpu[4] > 2000 ? -1 : cpu[1];
        long cpuWindow = cpuRate < 0 ? 0 : cpu[3];
        classicFrameGap = new long[]{1, now - clock, uptime - lastFrameAt,
                lastHeartbeat == 0 ? -1 : Math.max(0, now - lastHeartbeat), cpuRate, cpuWindow};
        lastCapturedClassicFrame = lastFrameAt;
        save(true);
    }

    /** The existing process watcher keeps memory evidence current when the
     * game stops updating the bridge. Do not write extra gameplay samples. */
    static void sampleGameResources(Object source, long now) {
        GameSessionRecord session;
        synchronized (GameSessionRecord.class) {
            session = active;
            if (source == null || source != session) return;
            long at = now - session.clock;
            JSONObject regular = session.resources;
            long lastRegularRead = regular == null ? -1 : regular.optLong("resourceAtMs", -1);
            long lastRead = Math.max(lastRegularRead, session.lastMemoryReadAttempt);
            if (at < 0 || lastRead >= 0 && at - lastRead < session.writeInterval) return;
            session.lastMemoryReadAttempt = at;
        }
        try {
            session.watchedGameMemory = session.readMemory();
        } catch (Exception ignored) { /* Resource diagnostics are optional. */ }
    }

    public static synchronized boolean gameEndedBeforeWorld(int status) {
        return status != 0 && active != null && !active.observedWorld;
    }

    /** A recent device-RAM sample can justify a suggestion after a watched SIGKILL. */
    public static synchronized boolean gameEndedWithLowAvailableMemory(int status) {
        if (status != 9 || active == null || !active.observedWorld) return false;
        JSONObject signal = active.gameSignalContext;
        if (signal == null || !Boolean.TRUE.equals(signal.opt("activityResumed"))
                || signal.optBoolean("launcherStopKillAttempted")) return false;
        long ageMs = signal.optLong("sampleAgeMs", -1);
        long availableMiB = signal.optLong("availableRamMiB", -1);
        return ageMs >= 0 && ageMs <= 5000 && availableMiB >= 0 && availableMiB <= 384;
    }

    private JSONObject readMemory() throws JSONException {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(memory);
        JSONObject sample = new JSONObject().put("resourceAtMs", SystemClock.elapsedRealtime() - clock)
                .put("availableRamMiB", memory.availMem / 1048576).put("memoryPressure", memory.lowMemory);
        if (classic) sample.put("memoryThresholdMiB", memory.threshold / 1048576);
        return sample;
    }

    /** Freeze the last observations before shutdown refreshes the resource counters. */
    static synchronized void recordGameSignal(Object source) {
        GameSessionRecord session = active;
        if (source == null || source != session) return;
        try {
            JSONObject detail = new JSONObject().put("activityResumed", session.activityResumed);
            if ("support/session.json".equals(session.recordFile))
                detail.put("launcherStopKillAttempted", session.launcherStopKillAttempted);
            long now = SystemClock.elapsedRealtime() - session.clock;
            JSONObject resource = session.resources, watched = session.watchedGameMemory;
            if (watched != null) {
                long watchedAt = watched.optLong("resourceAtMs", -1);
                long regularAt = resource == null ? -1 : resource.optLong("resourceAtMs", -1);
                if (watchedAt >= 0 && watchedAt <= now && (regularAt < watchedAt || regularAt > now)) resource = watched;
            }
            if (resource != null) {
                long sampleAt = resource.optLong("resourceAtMs", -1);
                long age = now - sampleAt;
                if (sampleAt >= 0 && age >= 0) {
                    detail.put("sampleAgeMs", age).put("availableRamMiB", resource.getLong("availableRamMiB"))
                            .put("memoryPressure", resource.getBoolean("memoryPressure"));
                    if (session.classic && resource.has("memoryThresholdMiB"))
                        detail.put("memoryThresholdMiB", resource.getLong("memoryThresholdMiB"));
                }
            }
            if (detail.length() > 0) session.gameSignalContext = detail;
        } catch (JSONException ignored) { /* Resource diagnostics are optional. */ }
    }
    public static synchronized void bindStartup(StartupProgress progress) {
        if(active!=null) active.startup=progress;
    }
    public static synchronized void phase(String value) {
        if(active==null)return;
        if ("foreground".equals(value)) {
            active.activityResumed = true;
            active.classicMonitorSinceUptime = SystemClock.uptimeMillis();
        }
        if ("background".equals(value)) {
            active.activityResumed = false;
            if (active.classic) active.foregroundGameCpu.pause();
        }
        active.phase=value;active.gameCpu.pause();active.save(true);
        if("activity-ended".equals(value)){active.finish();active=null;}
    }
    /** Reuse the existing startup check until the first presented frame. A
     * pre-frame runtime failure otherwise leaves only launch-time RAM, which
     * cannot describe pressure while Wine/the client is being loaded. The
     * same four-second limit and background writer apply; no new timer. */
    public static synchronized void sampleStartup() {
        if(active!=null && active.lastHeartbeat==0) active.save(false);
    }
    private void finish(){writer.shutdown();}
    /** Called on GameShutdown, before the host process exits. onDestroy is not
     * guaranteed when restarting the launcher. Capture final resources even if
     * the runtime died before rendering a frame, then finish the bounded write.
     * No waiting or additional sampling is added to the game/render threads. */
    public static void flushForExit() {
        GameSessionRecord closing;
        synchronized (GameSessionRecord.class) {
            closing=active;
            if(closing==null)return;
            closing.phase="activity-ended";
            closing.save(true);
            active=null;
            closing.finish();
        }
        try { closing.writer.awaitTermination(500,TimeUnit.MILLISECONDS); }
        catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); }
    }
    private void save(boolean force) {
        long now=SystemClock.elapsedRealtime();if(!force&&now-lastWrite<writeInterval)return;lastWrite=now;
        try {
            JSONObject sample=new JSONObject().put("atMs",now-clock).put("phase",phase)
                .put("appCpuMs",android.os.Process.getElapsedCpuTime())
                .put("heartbeatAgeMs",lastHeartbeat==0?0:now-lastHeartbeat).put("heartbeatSeen",lastHeartbeat!=0);
            long[] bridgeMetrics=com.winlator.wowmobile.touch.WrathRTBridgeDiagnostics.current(SystemClock.uptimeMillis());
            if(bridgeMetrics!=null)sample.put("bridgeMetrics",new JSONArray(bridgeMetrics));
            if(fps!=null)sample.put("fpsHalf",fps[0]).put("worstFrameMs",fps[1]).put("framesOver50",fps[2])
                .put("latency10Ms",fps[3]).put("frameSampleAgeMs",now-fpsAt);
            if(error!=null)sample.put("luaAddonId",error[0]).put("luaLine",error[1]+512*error[2]).put("luaCategory",error[3]);
            JSONObject r=resources;
            if(r!=null)for(java.util.Iterator<String> it=r.keys();it.hasNext();){String k=it.next();sample.put(k,r.get(k));}
            samples.put(sample);while(samples.length()>24)samples.remove(0);
            JSONObject root=new JSONObject().put("scope",scope).put("started",started)
                    .put("versionCode",com.winlator.BuildConfig.VERSION_CODE).put("samples",samples);
            JSONObject context=GameRuntimeEvidence.snapshot().put("sampleAtMs",now-clock)
                .put("bridgeFlags",bridgeFlags).put("bridgeValid",bridgeValid)
                .put("controlsReady",controlsReady).put("movementReady",movementReady)
                .put("tutorialActive",tutorialActive).put("layoutEditing",layoutEditing)
                .put("windowFocused",windowFocused).put("cursorVisible",cursorVisible)
                .put("viewportWidth",viewportWidth).put("viewportHeight",viewportHeight);
            if (focusedWorldInputAt >= 0) {
                context.put("lastFocusedWorldInput", new JSONObject().put("atMs", focusedWorldInputAt)
                        .put("flags", focusedWorldInputFlags).put("controlsReady", focusedWorldControlsReady)
                        .put("movementAllowed", focusedWorldMovementAllowed));
            }
            if(bridgeMetrics!=null)context.put("bridgeMetrics",new JSONArray(bridgeMetrics));
            if (nativePresentTrace != null) {
                com.winlator.xserver.extensions.NativePresentTrace.Snapshot present =
                        nativePresentTrace.capture(SystemClock.elapsedRealtime());
                if (present.window != null) context.put("nativePresent", new JSONArray(present.window));
                else context.put("nativePresentWindowUnobserved", true);
                context.put("nativePresentSignals", new JSONArray(present.signals));
                if (present.prior != null) context.put("nativePresentPrior", new JSONArray(present.prior));
            }
            long[] cpu=gameCpu.snapshot(now);
            if(cpu!=null)context.put("gameProcessCpu",new JSONArray(cpu));
            if (guestRssMiB >= 0 && now >= guestRssAt)
                context.put("gameProcessMemory", new JSONArray(new long[]{1, guestRssMiB, now - guestRssAt}));
            if (gameSignalContext != null) context.put("gameSignalContext", gameSignalContext);
            if (classicFrameGap != null) context.put("classicFrameGap", new JSONArray(classicFrameGap));
            if (gameWatcherState!=0)context.put("classicGameWatch",new JSONArray(new long[]{gameWatcherState,gameWatcherAt}));
            if(startup!=null)context.put("startupProgress",new JSONArray(startup.snapshot(now)));
            root.put("context",context);
            queue(root.toString());
            queuedGameWatcherState=gameWatcherState;
        } catch(Exception ignored) { /* Diagnostics never block input or game lifetime. */ }
    }
    private synchronized void queue(String value) {
        pending=value;if(writing)return;writing=true;
        writer.execute(()->{
            while(true){String next; synchronized(this){next=pending;pending=null;if(next==null){writing=false;return;}}
                try {
                    JSONObject root=new JSONObject(next), r=readMemory();
                    r.put("thermalStatus",((PowerManager)context.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus());
                    Intent b=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                    if(b!=null){int t=b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1);if(t>=0)r.put("batteryTenthsC",t);}
                    resources=r;
                    JSONArray history=root.getJSONArray("samples");JSONObject latest=history.getJSONObject(history.length()-1);
                    for(java.util.Iterator<String> it=r.keys();it.hasNext();){String k=it.next();latest.put(k,r.get(k));}
                    next=root.toString();
                    File file=new File(context.getFilesDir(),recordFile);file.getParentFile().mkdirs();
                    File temp=new File(file.getParentFile(),file.getName()+".tmp");Files.write(temp.toPath(),next.getBytes(StandardCharsets.UTF_8));
                    Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING);
                }catch(Exception ignored){}
            }
        });
    }
    public static JSONObject read(Context c,GameFolder folder,String scope) {
        return read(c,folder,scope,0);
    }
    public static JSONObject read(Context c,GameFolder folder,String scope,long generation) {
        JSONObject out=read(c,folder,scope,"support/session.json",generation);
        // A child can exit before the sampler writes a usable session file.
        // Its scoped startup record still supplies the same report evidence.
        if(!out.has("context"))try {
            JSONObject detail=mergeStartupEvidence(new JSONObject(),GameStartupRecord.evidence(c,scope,generation));
            if(detail.length()>0)out.put("context",detail);
        }catch(Exception ignored){}
        return out;
    }
    private static JSONObject mergeStartupEvidence(JSONObject detail,JSONObject ended) throws JSONException {
        if(ended!=null)for(String key:new String[]{"runtimeFailures","missingLibraries","wineModuleFailures",
                "wineStartupFailures","wineExceptions","classicWineFault","vortekStartup","vortekFailure","runtimePipe","box64StartupFailure",
                "classicReadyWithoutPresentExit","classicExitBeforeWorld"})
            if(ended.has(key))detail.put(key,ended.get(key));
        return detail;
    }
    public static JSONObject readForever(Context c,File game,String scope,long generation) {
        if(generation<=0)return new JSONObject();
        return read(c,new GameFolder(game.getPath()),scope,"support/forever-session.json",generation);
    }
    private static JSONObject read(Context c,GameFolder folder,String scope,String recordFile,long generation) {
        JSONObject out=new JSONObject();
        try {
            File file=new File(c.getFilesDir(),recordFile);
            if(file.length()>24576)return out;
            JSONObject saved=new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));
            long started=saved.optLong("started"),age=System.currentTimeMillis()-started;
            if(!GameReportRecords.matches(saved,com.winlator.BuildConfig.VERSION_CODE,scope,generation,System.currentTimeMillis()))return out;
            out.put("ageMs",age).put("samples",saved.getJSONArray("samples"));
            // The last child error can arrive after the final rendered frame.
            out.put("context",mergeStartupEvidence(GameRuntimeEvidence.filter(saved.optJSONObject("context")),
                    GameStartupRecord.evidence(c,scope,started)));
            JSONArray lua=new JSONArray();
            File wtf=new File(folder.root,"WTF");
            if(wtf.isDirectory())try(Stream<Path> paths=Files.walk(wtf.toPath(),5)) {
                Path[] matches=paths.limit(4096).filter(p->(p.getFileName().toString().equals("WoWImito.lua")
                    ||p.getFileName().toString().equals("ImitoLegacy.lua"))
                    &&Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).limit(32).toArray(Path[]::new);
                for(Path path:matches)if(Files.size(path)<=262144 && Files.getLastModifiedTime(path).toMillis()>=started) {
                    String text=new String(Files.readAllBytes(path),StandardCharsets.UTF_8);
                    Matcher line=Pattern.compile("\"((?:loaded\\|[A-Za-z0-9_.+\\-]{1,80}|error\\|Interface/AddOns/[A-Za-z0-9_./+\\-]{1,170}\\|[0-9]{1,6}\\|[1-6]))\"").matcher(text);
                    while(line.find()&&lua.length()<160)lua.put(line.group(1));
                }
            }
            out.put("savedLua",lua);
            JSONArray exits=new JSONArray();
            try {
                ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
                for(android.app.ApplicationExitInfo e:am.getHistoricalProcessExitReasons(c.getPackageName(),0,8)) {
                    // Isolated hardware-probe services deliberately terminate.
                    // Their SIGKILL is not a game/launcher crash.
                    if(e.getTimestamp()<started || !c.getPackageName().equals(e.getProcessName()))continue;
                    if (GameStartupRecord.isExpectedHostExit(c, scope, started, e.getPid(), e.getTimestamp(),
                            e.getReason(), e.getStatus())) continue;
                    exits.put(new JSONObject().put("ageMs",Math.max(0,System.currentTimeMillis()-e.getTimestamp()))
                        .put("reason",e.getReason()).put("status",Math.max(0,e.getStatus()))
                        .put("pssKiB",Math.max(0,e.getPss())).put("rssKiB",Math.max(0,e.getRss())));
                }
            }catch(RuntimeException unavailable){}
            out.put("androidExits",exits);
        }catch(Exception ignored){}
        return out;
    }
}
