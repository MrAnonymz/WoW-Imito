package com.winlator.wowmobile;

import android.app.Activity;
import android.content.Intent;
import java.util.concurrent.Executor;

/** The community preview creates no activity result to handle. */
final class GameCrashReport {
    private GameCrashReport() {}

    static boolean saveResult(Activity activity, int request, int result, Intent data, Executor executor) {
        return false;
    }
}
