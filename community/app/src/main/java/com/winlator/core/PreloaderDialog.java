package com.winlator.core;

import android.app.Activity;
import android.app.Dialog;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Button;
import android.widget.LinearLayout;

import com.winlator.R;
import com.winlator.wowmobile.ImitoLanguage;

public class PreloaderDialog {
    private final Activity activity;
    private Dialog dialog;
    private boolean slowStartupShown;
    private Button compatibility;

    public PreloaderDialog(Activity activity) {
        this.activity = activity;
    }

    private void create() {
        if (dialog != null) return;
        dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setContentView(R.layout.preloader_dialog);
        com.winlator.wowmobile.LauncherScene.applySelected(activity,
                dialog.findViewById(R.id.ImitoLoadingHero), dialog.findViewById(R.id.ImitoLoadingSubtitle));

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.black);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.getDecorView().setSystemUiVisibility(
                activity.getWindow().getDecorView().getSystemUiVisibility());
        }
    }

    public synchronized void show(int textResId) {
        if (isShowing()) return;
        close();
        if (dialog == null) create();
        ImitoLanguage.set((TextView)dialog.findViewById(R.id.TextView), textResId);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null)
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
    }

    public void showOnUiThread(final int textResId) {
        activity.runOnUiThread(() -> show(textResId));
    }

    /** UI-thread only. Waiting keeps cancellation available. */
    public synchronized void showSlowStartup(String stage, Runnable keepWaiting, Runnable cancelStartup,
                                             java.util.function.BooleanSupplier retryWithCompatibility) {
        if (!isShowing()) return;
        if (slowStartupShown) {
            if (retryWithCompatibility != null) addCompatibilityAction(retryWithCompatibility);
            return;
        }
        slowStartupShown = true;
        final Dialog owner = dialog;
        TextView message = owner.findViewById(R.id.TextView);
        ImitoLanguage.set(message, ImitoLanguage.label(activity, "The game is taking longer than usual.")
                + "\n" + ImitoLanguage.label(activity, stage) + ".\n"
                + ImitoLanguage.label(activity, "You can keep waiting or cancel startup and use Report problem in Settings."));
        LinearLayout choices = new LinearLayout(activity);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        Button wait = new Button(activity), cancel = new Button(activity);
        ImitoLanguage.set(wait,"Keep waiting");
        ImitoLanguage.set(cancel,"Cancel startup");
        wait.setTextSize(12); cancel.setTextSize(12);
        wait.setAllCaps(false); cancel.setAllCaps(false);
        choices.addView(wait, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        choices.addView(cancel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout content = (LinearLayout) message.getParent();
        content.addView(choices);
        if (retryWithCompatibility != null) addCompatibilityAction(retryWithCompatibility);
        wait.setOnClickListener(view -> {
            if (dialog != owner) return;
            wait.setEnabled(false);
            keepWaiting.run();
            ImitoLanguage.set(message,"Still waiting for the game. You can cancel startup at any time.");
        });
        cancel.setOnClickListener(view -> {
            if (dialog != owner || !cancel.isEnabled()) return;
            cancel.setEnabled(false);
            wait.setEnabled(false);
            if (compatibility != null) compatibility.setEnabled(false);
            ImitoLanguage.set(message,"Cancelling startup...");
            cancelStartup.run();
        });
    }

    private void addCompatibilityAction(java.util.function.BooleanSupplier retry) {
        if (compatibility != null) return;
        Dialog owner = dialog;
        TextView message = owner.findViewById(R.id.TextView);
        LinearLayout content = (LinearLayout) message.getParent();
        Button action = new Button(activity);
        ImitoLanguage.set(action, R.string.classic_startup_try_compatibility);
        action.setTextSize(12);
        action.setAllCaps(false);
        content.addView(action, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        action.setOnClickListener(view -> {
            if (dialog == owner && action.isEnabled() && retry.getAsBoolean()) action.setEnabled(false);
        });
        compatibility = action;
    }

    public synchronized void close() {
        Dialog previous = dialog;
        dialog = null;
        slowStartupShown = false;
        compatibility = null;
        try {
            if (previous != null) {
                previous.dismiss();
            }
        }
        catch (Exception e) {}
    }

    public void closeOnUiThread() {
        activity.runOnUiThread(this::close);
    }

    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }
}
