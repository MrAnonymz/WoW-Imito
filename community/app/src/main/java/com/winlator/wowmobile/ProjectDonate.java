package com.winlator.wowmobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.winlator.R;

/** Public project links only. Payment and account details stay in the browser. */
final class ProjectDonate {
    private ProjectDonate() {}

    static void show(Activity activity) {
        AlertDialog.Builder builder = PublicTheme.dialog(activity).setTitle("Donate");
        LinearLayout content = new LinearLayout(builder.getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        content.setPadding(padding, 0, padding, padding / 2);
        TextView description = new TextView(builder.getContext());
        PublicTheme.text(description);
        com.winlator.wowmobile.ImitoLanguage.set(description,"Help keep WoW Imito in active development. Thank you for your support!");
        description.setTextSize(16);
        description.setGravity(Gravity.CENTER);
        description.setPadding(0, 0, 0, padding);
        content.addView(description);
        add(activity, content, "Donate with Stripe", "https://buy.stripe.com/fZu7sM8Gm4UA2XGaOIbII01");
        add(activity, content, "Buy Me a Coffee", "https://buymeacoffee.com/mranonymz");
        AlertDialog dialog = builder.setView(content).setNegativeButton("Close", null).create();
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(
                Math.min(Math.round(420 * activity.getResources().getDisplayMetrics().density),
                        activity.getResources().getDisplayMetrics().widthPixels - 2 * padding),
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static void add(Activity activity, LinearLayout content, String label, String url) {
        Button button = new Button(content.getContext(), null, 0, R.style.ImitoSettingsAction);
        button.setText(label);
        button.setGravity(Gravity.CENTER);
        button.setOnClickListener(view -> {
            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)); }
            catch (ActivityNotFoundException unavailable) {
                Toast.makeText(activity, ImitoLanguage.label(activity,"No browser is available to open the donation page."), Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layout.bottomMargin = Math.round(8 * activity.getResources().getDisplayMetrics().density);
        content.addView(button, layout);
    }
}
