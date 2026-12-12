package com.winlator.wowmobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.view.View;
import android.view.ViewGroup;
import java.util.concurrent.Executor;

/** A separate, client-owned preference; graphics presets never change it. */
public final class PublicTextRendering {
    private PublicTextRendering() {}
    public static void show(Activity activity, Executor worker, GameFolder folder) {
        if (folder == null || !PublicClientValidator.isRebuffed(folder.root)) return;
        Provisioner provisioner = new Provisioner(activity.getApplicationContext(), folder);
        String value = provisioner.getConfigValue("MSDFMode");
        int current = "0".equals(value) ? 0 : "1".equals(value) ? 1 : 2;
        int[] selected = {current};
        AlertDialog.Builder builder = PublicTheme.dialog(activity);
        ScrollView scroll = new ScrollView(builder.getContext());
        LinearLayout content = new LinearLayout(builder.getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        RadioGroup choices = new RadioGroup(builder.getContext());
        String[] names = {"Original WoW", "Rebuffed: safe", "Rebuffed: full"};
        int p = (int)(18 * activity.getResources().getDisplayMetrics().density);
        choices.setPadding(p,0,p,0);
        for (int i=0;i<names.length;i++) {
            RadioButton option = new RadioButton(builder.getContext());
            option.setId(View.generateViewId());
            PublicTheme.text(option);ImitoLanguage.set(option,names[i]);option.setTextSize(16);
            option.setMinHeight((int)(48 * activity.getResources().getDisplayMetrics().density));
            choices.addView(option,new RadioGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
            option.setChecked(i==current);
            final int mode=i;
            option.setOnClickListener(v -> selected[0]=mode);
        }
        content.addView(choices);
        TextView description = new TextView(activity);
        PublicTheme.text(description);
        com.winlator.wowmobile.ImitoLanguage.set(description,"Original WoW uses the classic text renderer. Rebuffed offers its enhanced renderer in safe or full mode.\n\nApplies the next time you start the game. Defaults and Low specs leave this choice unchanged.");
        description.setTextSize(15);
        description.setPadding(p,p,p,p);
        content.addView(description);
        AlertDialog box = builder.setTitle("Text rendering").setView(scroll)
                .setPositiveButton("Save", null).setNegativeButton("Cancel", null).create();
        box.setOnShowListener(ignored -> box.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            box.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            box.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            box.setCancelable(false);
            worker.execute(() -> {
                boolean success = provisioner.setTextRendererMode(selected[0]);
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (success) box.dismiss();
                    else {
                        box.setCancelable(true);
                        box.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        box.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                    }
                    Toast.makeText(activity, ImitoLanguage.text(activity, success ? "Text rendering saved for the next game start."
                            : provisioner.getLastError()), Toast.LENGTH_LONG).show();
                });
            });
        }));
        box.show();
    }
}
