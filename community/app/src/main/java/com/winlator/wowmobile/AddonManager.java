package com.winlator.wowmobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.provider.DocumentsContract;
import android.widget.TextView;
import com.winlator.wowmobile.official.ForeverStorage;
import java.io.File;
import java.util.*;
import java.util.concurrent.Executor;

final class AddonManager {
    private AddonManager() { }
    static void show(Activity activity, Executor worker, GameFolder folder, boolean forever) {
        if (forever) {
            if (!ForeverStorage.hasGameFiles(activity.getFilesDir())) {
                message(activity, "Install WoW Forever before managing its add-ons."); return;
            }
            PublicTheme.dialog(activity).setTitle("Forever add-ons")
                .setMessage("Open WoW Imito in Android Files to copy, edit or remove your own add-on folders. Close the game and Battle.net before editing. Use add-ons made for this client.\n\nWoW Imito's control addons are maintained by the app. Account and login files are not shared.")
                .setPositiveButton("Open add-on folder", (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(DocumentsContract.buildRootUri(activity.getPackageName()+".addons", "forever"), DocumentsContract.Root.MIME_TYPE_ITEM)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    try { activity.startActivity(intent); }
                    catch (android.content.ActivityNotFoundException missing) {
                        message(activity, "Open an Android Files app that supports storage providers, then select WoW Imito from its locations.");
                    }
                }).setNegativeButton("Close", null).show();
            return;
        }
        if (folder == null) { message(activity, "Select a game client first."); return; }
        worker.execute(() -> {
            try {
                WowClientVersion.Family family = PublicClientValidator.clientFamily(folder.getWowExe());
                String[] addons = family == WowClientVersion.Family.VANILLA ? TouchAddonInstaller.VANILLA_ADDONS :
                    family == WowClientVersion.Family.TBC ? TouchAddonInstaller.TBC_ADDONS : TouchAddonInstaller.BUNDLED_ADDONS;
                String assets = family == WowClientVersion.Family.VANILLA ? "wrathrt/legacy/vanilla/" :
                    family == WowClientVersion.Family.TBC ? "wrathrt/legacy/tbc/" : "wrathrt/addons/";
                File cache = new File(activity.getCacheDir(), "verified-addons");
                File receipts = new File(activity.getFilesDir(), TouchAddonInstaller.OPTIONAL_RECEIPTS);
                OptionalAddons.DisableBundle disable = addon -> new TouchAddonInstaller(folder.root,
                    path -> activity.getAssets().open(assets + addon + "/" + path), addon).disableBundledDefault(receipts, cache);
                OptionalAddons policy = new OptionalAddons(folder.root);
                activity.runOnUiThread(() -> { if (!activity.isFinishing() && !activity.isDestroyed()) choose(activity, worker, policy, addons, disable); });
            } catch (Exception error) { activity.runOnUiThread(() -> message(activity, "Could not read this client's addon settings.")); }
        });
    }
    private static void choose(Activity activity, Executor worker, OptionalAddons policy, String[] addons, OptionalAddons.DisableBundle disable) {
        String[] groups = OptionalAddons.groups(addons);
        boolean[] checks = new boolean[groups.length]; Set<String> selected = new HashSet<>();
        for (int i=0;i<groups.length;i++) if (checks[i]=policy.includes(groups[i])) selected.add(groups[i]);
        AlertDialog.Builder builder = PublicTheme.dialog(activity).setTitle("Optional add-ons");
        TextView heading = new TextView(builder.getContext()); PublicTheme.text(heading);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        heading.setPadding(pad,pad,pad,pad/2); heading.setTextSize(18);
        com.winlator.wowmobile.ImitoLanguage.set(heading,"Optional add-ons\n\nUnchecking a bundled add-on disables it and keeps your add-on files.");
        builder.setCustomTitle(heading).setMultiChoiceItems(groups, checks, (d,index,checked) -> {
            if (checked) selected.add(groups[index]); else selected.remove(groups[index]);
        }).setNegativeButton("Cancel",null).setPositiveButton("Apply", (d,w) -> worker.execute(() -> {
            try {
                policy.apply(addons, selected, disable);
                activity.runOnUiThread(() -> message(activity, "Addon choices saved. Selected bundles will be prepared when you next press Play."));
            } catch (Exception error) { activity.runOnUiThread(() -> message(activity, "Could not finish updating addon choices. Check storage access and try again.")); }
        }));
        builder.setNeutralButton("Install other add-ons",null);
        AlertDialog dialog=builder.create(); dialog.show(); LauncherOptions.size(dialog);
        // Keep this dialog and the user's unapplied bundle choices open behind the instructions.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> message(activity,
                "Exit the game. Unzip an add-on for your client version into that client's Interface/AddOns folder. Check for Interface/AddOns/MyAddon/MyAddon.toc without an extra folder. Restart the game and enable it under AddOns on the character screen."));
    }
    private static void message(Activity activity, String text) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        PublicTheme.dialog(activity).setTitle("Add-ons").setMessage(text).setPositiveButton("OK",null).show();
    }
}
