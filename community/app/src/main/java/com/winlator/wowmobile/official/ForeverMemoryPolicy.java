package com.winlator.wowmobile.official;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Process;
import com.winlator.wowmobile.GameReportRecords;
import java.io.File;
import org.json.JSONObject;

final class ForeverMemoryPolicy {
    private ForeverMemoryPolicy() {}

    static boolean reduceWorkingSet(Context context) {
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        if (manager == null) return false;
        try {
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(memory);
            if (memory.lowMemory || (memory.availMem > 0 && memory.availMem <= memory.threshold))
                return true;

            // Read the previous launch before recordForeverLaunch replaces it.
            File record = new File(context.getFilesDir(), GameReportRecords.FOREVER);
            JSONObject previous = GameReportRecords.read(record);
            long started = previous.optLong("started");
            long now = System.currentTimeMillis();
            if (started <= 0 || started > now) return false;
            // #393: Android kept lowMemory=false while available RAM fell to
            // 318 MiB and the game/launcher stalled. A guest process can die
            // without a :forever low-memory exit. Use the previous session's
            // sustained pressure too, before the new launch replaces it.
            JSONObject session = GameReportRecords.read(new File(context.getFilesDir(),
                    "support/forever-session.json"));
            if (ForeverMemoryEvidence.sustainedPressure(previous, session,
                    com.winlator.wowmobile.GameReportTarget.forever(context.getFilesDir()).scope(), now))
                return true;
            long ended = Math.min(previous.optLong("ended", now), now);
            String name = context.getPackageName() + ":forever";
            for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 16)) {
                if (exit.getTimestamp() < started) break; // Android returns newest first.
                if (exit.getTimestamp() <= ended && exit.getRealUid() == Process.myUid() && name.equals(exit.getProcessName()))
                    return exit.getReason() == ApplicationExitInfo.REASON_LOW_MEMORY;
            }
        } catch (Exception unavailable) {
            // Missing system history must not prevent startup.
        }
        return false;
    }
}
