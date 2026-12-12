package com.winlator.wowmobile;

import android.app.Activity;
import android.content.Context;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.preference.PreferenceManager;
import com.winlator.R;
import com.winlator.wowmobile.official.ForeverClient;
import java.io.File;
import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.Executor;

/** Static launcher artwork only; never changes game files or runtime settings. */
public final class LauncherScene {
    private static String selectedPath;
    private static WowClientVersion.Family selectedFamily = WowClientVersion.Family.UNKNOWN;
    private final Activity activity;
    private final ImageView image;
    private final TextView subtitle;
    private final Executor worker;
    private final Runnable reposition;
    private String inspected;
    private int request;
    private boolean disposed;
    private WowClientVersion.Family displayed;

    public LauncherScene(Activity activity, ImageView image, TextView subtitle,
                         Executor worker, Runnable reposition) {
        this.activity = activity; this.image = image; this.subtitle = subtitle;
        this.worker = worker; this.reposition = reposition;
    }

    /** Called on selection/foreground/download completion, not on every rendered frame. */
    public void refresh(GameFolder folder) {
        if (disposed) return;
        if (ForeverClient.selected(activity)) {
            if (ForeverClient.ID.equals(inspected)) return;
            inspected = ForeverClient.ID; ++request; displayed = null;
            applyForever(image, subtitle); reposition.run(); return;
        }
        final String path = folder == null ? "" : folder.root.getAbsolutePath();
        File candidate = null;
        String fingerprint = path;
        try {
            candidate = folder == null ? null : folder.getWowExe();
            if (candidate != null)
                fingerprint += "\n" + candidate.getAbsolutePath() + "\n" + candidate.length() + "\n" + candidate.lastModified();
        } catch (SecurityException inaccessible) { candidate = null; }
        if (Objects.equals(inspected, fingerprint)) return;
        inspected = fingerprint;
        final int ticket = ++request;
        final File executable = candidate;
        worker.execute(() -> {
            WowClientVersion.Family found = WowClientVersion.Family.UNKNOWN;
            try { if (executable != null) found = PublicClientValidator.clientFamily(executable); }
            catch (IOException | SecurityException unavailable) { /* Keep the default scene until a client is available. */ }
            final WowClientVersion.Family family = found;
            activity.runOnUiThread(() -> {
                if (disposed || ticket != request || activity.isFinishing() || activity.isDestroyed()) return;
                selectedPath = path;
                selectedFamily = family;
                if (displayed == family) return;
                displayed = family;
                apply(image, subtitle, family);
                reposition.run();
            });
        });
    }

    public void dispose() { disposed = true; ++request; }

    /** Loading windows reuse the selection already inspected by the launcher; no extra EXE read. */
    public static void applySelected(Context context, ImageView image, TextView subtitle) {
        if (ForeverClient.selected(context)) { applyForever(image, subtitle); return; }
        String path = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(WowMobileActivity.PREF_GAME_FOLDER, "");
        if (!path.isEmpty()) path = new File(path).getAbsolutePath();
        apply(image, subtitle, Objects.equals(path, selectedPath)
                ? selectedFamily : WowClientVersion.Family.UNKNOWN);
    }

    private static void applyForever(ImageView image, TextView subtitle) {
        image.setImageResource(R.drawable.imito_hero_forever);
        com.winlator.wowmobile.ImitoLanguage.set(subtitle,"World of Warcraft - Forever"); subtitle.setTextColor(0xffb5e6d5);
    }

    private static void apply(ImageView image, TextView subtitle, WowClientVersion.Family family) {
        int artwork = R.drawable.wrathrt_hero;
        int title = R.string.imito_scene_wotlk;
        int color = 0xffc4e5f5;
        if (family == WowClientVersion.Family.TBC) {
            artwork = R.drawable.imito_hero_tbc;
            title = R.string.imito_scene_tbc;
            color = 0xffc8e7a5;
        } else if (family == WowClientVersion.Family.VANILLA) {
            artwork = R.drawable.imito_hero_vanilla;
            title = R.string.imito_scene_vanilla;
            color = 0xffeddaa9;
        }
        image.setImageResource(artwork);
        subtitle.setText(title);
        subtitle.setTextColor(color);
    }
}
