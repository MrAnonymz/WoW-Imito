package com.winlator.wowmobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Build;
import android.widget.Toast;

import com.winlator.BuildConfig;
import com.winlator.wowmobile.CommunityReportPreview.Issue;
import com.winlator.wowmobile.CommunityReportPreview.Section;
import com.winlator.wowmobile.official.ForeverClient;
import com.winlator.wowmobile.official.ForeverReports;

import org.json.JSONObject;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Optional on-device preview for the community build. */
public final class GameReportController {
    private final Activity activity;
    private final Supplier<AlertDialog.Builder> dialogs;
    private AlertDialog openDialog;
    private Thread previewWorker;

    public GameReportController(Activity activity, Supplier<AlertDialog.Builder> dialogs) {
        this.activity = activity;
        this.dialogs = dialogs;
    }

    public void resume(GameFolder folder) {
        // The launcher invokes this on return to the foreground.
    }

    public void pause() {
        if (openDialog != null) openDialog.dismiss();
        if (previewWorker != null) {
            previewWorker.interrupt();
            previewWorker = null;
        }
    }

    public void show(GameFolder folder) {
        pause();
        Issue[] issues = Issue.values();
        String[] labels = new String[issues.length];
        for (int i = 0; i < issues.length; i++) labels[i] = issues[i].label;
        open(dialogs.get().setTitle("What happened?")
                .setItems(labels, (dialog, which) -> chooseFields(folder, issues[which]))
                .setNegativeButton("Cancel", null));
    }

    private void chooseFields(GameFolder folder, Issue issue) {
        Section[] sections = Section.values();
        CharSequence[] labels = new CharSequence[sections.length];
        for (int i = 0; i < sections.length; i++) {
            labels[i] = ImitoLanguage.text(activity, sections[i].label);
        }
        EnumSet<Section> selected = EnumSet.noneOf(Section.class);
        open(dialogs.get().setTitle("Choose diagnostics for the local preview")
                .setMultiChoiceItems(labels, new boolean[sections.length], (dialog, which, checked) -> {
                    if (checked) selected.add(sections[which]);
                    else selected.remove(sections[which]);
                })
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Preview", (dialog, which) -> prepare(folder, issue, selected.clone())));
    }

    private void prepare(GameFolder folder, Issue issue, EnumSet<Section> selected) {
        if (selected.isEmpty()) {
            showPreview(issue.label);
            return;
        }
        Context context = activity.getApplicationContext();
        Toast.makeText(activity, ImitoLanguage.text(activity, "Preparing report..."), Toast.LENGTH_SHORT).show();
        previewWorker = new Thread(() -> {
            Map<String, String> facts = collect(context, folder, selected);
            String preview = CommunityReportPreview.render(issue, selected, facts);
            Thread worker = Thread.currentThread();
            activity.runOnUiThread(() -> {
                if (previewWorker != worker) return;
                previewWorker = null;
                if (!activity.isFinishing() && !activity.isDestroyed()) showPreview(preview);
            });
        }, "diagnostic-preview");
        previewWorker.start();
    }

    private static Map<String, String> collect(Context context, GameFolder folder, EnumSet<Section> selected) {
        Map<String, String> facts = new HashMap<>();
        if (selected.contains(Section.CLIENT)) {
            facts.put("apkVersionCode", Integer.toString(BuildConfig.VERSION_CODE));
            facts.put("androidApi", Integer.toString(Build.VERSION.SDK_INT));
        }
        try {
            boolean forever = ForeverClient.selected(context);
            if (selected.contains(Section.CLIENT)) {
                String client = forever ? GameReportTarget.FOREVER
                        : GameClientIdentity.detect(folder == null ? null : folder.root);
                facts.put("clientKind", client);
            }
            if (!selected.contains(Section.GRAPHICS) && !selected.contains(Section.PERFORMANCE)) return facts;
            String phase = "current-not-crash-time";
            JSONObject snapshot = forever
                    ? GameReportDiagnostics.captureForever(context, GameReportTarget.forever(context.getFilesDir()).root, phase)
                    : GameReportDiagnostics.capture(context, folder, phase);
            if (selected.contains(Section.GRAPHICS)) {
                copy(facts, snapshot, "runtime", "cvar.gxApi", "customDriver", "graphicsFallbackLevel");
            }
            if (selected.contains(Section.PERFORMANCE)) copy(facts, snapshot, "eco", "fpsLimit", "lowRam");
        } catch (Exception unavailable) {
            // The preview can still show the available fields.
        }
        return facts;
    }

    private static void copy(Map<String, String> facts, JSONObject snapshot, String... keys) {
        for (String key : keys) {
            if (snapshot.has(key)) facts.put(key, snapshot.optString(key));
        }
    }

    private void showPreview(String text) {
        open(dialogs.get().setTitle("Local diagnostic preview")
                .setMessage(text)
                .setPositiveButton("Close", null));
    }

    private void open(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        openDialog = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (openDialog == dialog) openDialog = null;
        });
        dialog.show();
    }

    /** Keeps the startup state used by crash recovery and the low-memory fallback. */
    public static void recordLaunch(Context context, GameFolder folder, boolean coa64) {
        try {
            String scope = GameReportTarget.legacy(folder.root).scope();
            long started = System.currentTimeMillis();
            GameSessionRecord.start(context, scope, started);
            GameStartupRecord.begin(context, scope, started);
        } catch (Exception unavailable) {
            // Startup can continue if local runtime state is unavailable.
        }
    }

    public static long recordForeverLaunch(Context context, boolean ecoEnabled, int ecoFps, long[] panvkR10) {
        try {
            String scope = GameReportTarget.forever(context.getFilesDir()).scope();
            long started = System.currentTimeMillis();
            GameStartupRecord.begin(context, scope, started);
            ForeverReports.begin(context, started);
            GameSessionRecord.startForever(context, scope, started);
            return started;
        } catch (Exception unavailable) {
            return 0;
        }
    }

    public static void confirmForeverPanvkR10(Context context, long started, long[] panvkR10) {
        // The runtime has already selected its driver before this callback.
    }
}
