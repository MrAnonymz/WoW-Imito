package com.winlator.wowmobile;

import android.app.Activity;
import android.content.Context;
import com.winlator.container.Container;
import com.winlator.core.EnvVars;
import java.io.IOException;

/** Production builds contain no benchmark UI, collector or report exporter. */
public final class BenchmarkSupport {
    private BenchmarkSupport() {}
    public static boolean enabled() { return false; }
    public static void attach(Activity activity) {}
    public static void prepare(Context context, GameFolder folder) throws IOException {}
    public static void runtime(Context context, Container container) {}
    public static String dxvkConfig(Context context, String content) { return content; }
    public static void environment(Context context, EnvVars environment) {}
    public static void finished(Context context, int status) {}
    public static void background(Context context) {}
}
