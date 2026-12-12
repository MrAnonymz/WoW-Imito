package com.winlator.wowmobile;

import android.os.Environment;
import java.io.File;

/** Shared, PC-accessible destination. Runtime and download bookkeeping stay private. */
public final class PublicClientStorage {
    public static final String DISPLAY_PATH = "Internal storage/WoW-Imito/Client";
    private PublicClientStorage() {}
    public static File client() {
        return new File(Environment.getExternalStorageDirectory(), "WoW-Imito/Client");
    }
}
