package com.winlator.wowmobile.official;

import android.content.Context;
import android.app.ActivityManager;
import com.winlator.BuildConfig;
import com.winlator.wowmobile.GameReportRecords;
import com.winlator.wowmobile.GameRuntimeEvidence;
import java.io.File;
import org.json.JSONArray;
import org.json.JSONObject;

/** One bounded, filtered record for this runtime; never records Battle.net account output. */
public final class ForeverReports {
    private static long active;
    private static String previous="";
    private ForeverReports() { }
    private static File file(Context context) {return new File(context.getFilesDir(),GameReportRecords.FOREVER);}
    public static long generation(Context context) {
        JSONObject record=GameReportRecords.read(file(context));
        return GameReportRecords.matches(record,BuildConfig.VERSION_CODE,null,0,System.currentTimeMillis())?record.optLong("started"):0;
    }
    public static synchronized void begin(Context context,long started) {
        active=started;previous="";GameRuntimeEvidence.reset();
        try {
            File path=file(context);
            JSONObject prior=GameReportRecords.read(path);
            JSONObject next=new JSONObject().put("started",started).put("versionCode",BuildConfig.VERSION_CODE);
            long ended=prior.optLong("ended");
            if(GameReportRecords.matches(prior,BuildConfig.VERSION_CODE,null,0,started)
                    && ended>=prior.optLong("started") && ended<=started && prior.optLong("started")<started) {
                next.put("previousForeverClose",GameRuntimeEvidence.foreverCloseOutcome(prior.opt("closeOutcome")));
            }
            GameReportRecords.write(path,next);
        }catch(Exception ignored){}
    }
    static synchronized void finish(Context context, long generation, String closeOutcome) {
        if (generation <= 0 || generation != active) return;
        try {
            File path = file(context);
            JSONObject record = GameReportRecords.read(path);
            if (record.optLong("started") == generation)
                GameReportRecords.write(path, record.put("ended", System.currentTimeMillis())
                        .put("closeOutcome", GameRuntimeEvidence.foreverCloseOutcome(closeOutcome)));
        } catch (Exception ignored) { }
    }
    public static synchronized void accept(Context context,long generation,String line) {
        if(generation<=0 || generation!=active || line==null || line.length()>2048)return;
        if (!GameRuntimeEvidence.acceptChanged(line)) return;
        persist(context,generation);
    }
    static synchronized void launcher(Context context,long generation,String phase,boolean alive,boolean installed,String health) {
        launcher(context,generation,phase,alive,installed,health,"","");
    }
    static synchronized void launcher(Context context,long generation,String phase,boolean alive,boolean installed,
                                      String health,String launchState,String launcherSurface) {
        if(generation<=0 || generation!=active)return;
        GameRuntimeEvidence.launcherStartup(phase,alive,installed,health,launchState,launcherSurface);
        persist(context,generation);
    }
    private static void persist(Context context,long generation) {
        String filtered=GameRuntimeEvidence.snapshot().toString();
        if(filtered.equals(previous))return;
        // Existing startup health/pipe readers only. Persist changed allowlisted
        // state, never raw logs, URLs, tokens or account fields.
        try {
            JSONObject record=GameReportRecords.read(file(context));
            if(!GameReportRecords.matches(record,BuildConfig.VERSION_CODE,null,generation,System.currentTimeMillis()))return;
            record.put("evidence",new JSONObject(filtered));
            GameReportRecords.write(file(context),record);previous=filtered;
        } catch(Exception ignored) { }
    }
    public static JSONObject session(Context context) {
        return session(context,0);
    }
    public static JSONObject session(Context context,long generation) {
        JSONObject out=new JSONObject();
        try {
            JSONObject record=GameReportRecords.read(file(context));
            long started=record.optLong("started"),now=System.currentTimeMillis(),age=now-started;
            if(!GameReportRecords.matches(record,BuildConfig.VERSION_CODE,null,generation,now))return out;
            JSONObject evidence=GameRuntimeEvidence.filter(record.optJSONObject("evidence"));
            evidence.put("previousForeverClose",GameRuntimeEvidence.foreverCloseOutcome(record.opt("previousForeverClose")));
            out.put("ageMs",age).put("context",evidence);
            JSONArray exits=new JSONArray();
            ActivityManager am=context.getSystemService(ActivityManager.class);
            String packageName = context.getPackageName();
            String gameProcess = packageName + ":forever";
            for(android.app.ApplicationExitInfo e:am.getHistoricalProcessExitReasons(packageName,0,16)) {
                String process = e.getProcessName();
                // Android can stop the menu process while the Forever process is still playing.
                if(e.getTimestamp()<started || e.getTimestamp()>now || e.getRealUid()!=android.os.Process.myUid() ||
                        process == null || process.isEmpty() || process.equals(packageName) ||
                        (process.startsWith(packageName + ":") && !process.equals(gameProcess)))continue;
                exits.put(new JSONObject().put("ageMs",now-e.getTimestamp()).put("reason",e.getReason())
                        .put("status",Math.max(0,e.getStatus())).put("pssKiB",Math.max(0,e.getPss()))
                        .put("rssKiB",Math.max(0,e.getRss())));
                if(exits.length()==8)break;
            }
            out.put("androidExits",exits);
        } catch(Exception ignored) { }
        return out;
    }
}
