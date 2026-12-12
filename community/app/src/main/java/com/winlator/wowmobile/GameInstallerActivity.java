package com.winlator.wowmobile;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Compatibility destination for existing notifications; one download screen. */
public class GameInstallerActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startActivity(new Intent(this, WowMobileActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
