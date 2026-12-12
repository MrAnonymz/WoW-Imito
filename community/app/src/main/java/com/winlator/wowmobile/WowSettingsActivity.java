package com.winlator.wowmobile;

import android.app.AlertDialog;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.winlator.R;
import com.winlator.core.AppUtils;

/** Edits game graphics while the game is closed; preserves the selected server. */
public class WowSettingsActivity extends AppCompatActivity {
    private static final String[] FARCLIP_VALUES = {"177", "400", "727"};

    private Provisioner provisioner;
    private String[] resolutions;
    private Spinner sResolution;
    private Spinner sFarclip;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.wow_settings_activity);
        setSupportActionBar(findViewById(R.id.Toolbar));
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.wow_settings);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        String path = PreferenceManager.getDefaultSharedPreferences(this)
            .getString(WowMobileActivity.PREF_GAME_FOLDER, null);
        GameFolder gameFolder = path != null ? new GameFolder(path) : null;
        if (gameFolder == null || !gameFolder.isValid()) {
            AppUtils.showToast(this, R.string.wow_status_select_folder);
            finish();
            return;
        }
        provisioner = new Provisioner(this, gameFolder);
        resolutions=WrathRTHardware.display(this).resolutions(gameFolder.isVanilla() ? 480 : 360);
        sResolution = findViewById(R.id.SResolution);
        sFarclip = findViewById(R.id.SFarclip);

        TextView tvLocale = findViewById(R.id.TVLocale);
        String locale = gameFolder.getLocale();
        tvLocale.setText(getString(R.string.wow_detected_locale) + ": " +
            (locale != null ? locale : "?"));
        loadGraphics();
        findViewById(R.id.BTSave).setOnClickListener((v) -> save());
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void loadGraphics() {
        String resolution = provisioner.getConfigValue("gxResolution");
        if (!WrathRTHardware.display(this).accepts(resolution))
            resolution = WrathRTHardware.display(this).defaultsResolution();
        if(WrathRTHardware.display(this).accepts(resolution) &&
                !java.util.Arrays.asList(resolutions).contains(resolution)) {
            resolutions=java.util.Arrays.copyOf(resolutions,resolutions.length+1);
            resolutions[resolutions.length-1]=resolution;
        }
        sResolution.setAdapter(new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item, resolutions));
        int resolutionIndex = 0;
        for (int i = 0; i < resolutions.length; i++) {
            if (resolutions[i].equals(resolution)) resolutionIndex = i;
        }
        sResolution.setSelection(resolutionIndex);

        String[] farclipLabels = {
            getString(R.string.wow_farclip_low),
            getString(R.string.wow_farclip_medium),
            getString(R.string.wow_farclip_high)
        };
        sFarclip.setAdapter(new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item, farclipLabels));
        String farclip = provisioner.getConfigValue("farclip");
        int farclipIndex = 0;
        for (int i = 0; i < FARCLIP_VALUES.length; i++) {
            if (FARCLIP_VALUES[i].equals(farclip)) farclipIndex = i;
        }
        sFarclip.setSelection(farclipIndex);
    }

    private void save() {
        boolean success = provisioner.ensureRealmlist(WrathRTRealmSettings.selected(this))
            && provisioner.setConfigValue("gxResolution", resolutions[sResolution.getSelectedItemPosition()])
            && provisioner.setConfigValue("farclip", FARCLIP_VALUES[sFarclip.getSelectedItemPosition()]);
        if (!success) {
            String message = getString(R.string.wow_settings_failed);
            String detail = provisioner.getLastError();
            if (detail != null && !detail.isEmpty()) message += "\n\n" + detail;
            PublicTheme.dialog(this)
                .setTitle(R.string.wow_error_title)
                .setMessage(message)
                .setPositiveButton(R.string.wow_close, null)
                .show();
            return;
        }
        AppUtils.showToast(this, R.string.wow_settings_saved);
        finish();
    }
}
