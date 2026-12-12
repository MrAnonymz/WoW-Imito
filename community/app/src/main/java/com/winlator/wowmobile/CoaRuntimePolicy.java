package com.winlator.wowmobile;

import com.winlator.core.EnvVars;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;

/** Per-launch Box64 choice for the identified CoA/Descension distribution. */
public final class CoaRuntimePolicy {
    public static final String INTENT_EXTRA = "coa_native_flags";
    private static final int MARKER_LIMIT = 65536;

    private CoaRuntimePolicy() {}

    /** Family must come from the version resource of this actual launch executable. */
    public static boolean recognizes(File root, File executable, WowClientVersion.Family family) {
        if (root == null || executable == null || family != WowClientVersion.Family.WOTLK ||
                !executable.isFile() || !executable.getName().equalsIgnoreCase(PublicClientValidator.ASCENSION))
            return false;
        try {
            if (!executable.getCanonicalFile().equals(
                    PublicClientValidator.child(root, executable.getName()).getCanonicalFile()))
                return false;
            File marker = PublicClientValidator.child(root, "CLIENT-RELEASE.json");
            if (!marker.isFile() || marker.length() == 0 || marker.length() > MARKER_LIMIT) return false;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (FileInputStream input = new FileInputStream(marker)) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() > MARKER_LIMIT - count) return false;
                    bytes.write(buffer, 0, count);
                }
            }
            JSONObject release = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            // Same explicit distribution marker used by ClientUpdateSources;
            // an executable name or a realm/address alone does not opt in.
            return release.optString("releaseId").startsWith("descension-") &&
                    release.optInt("clientRevision", 0) > 0;
        } catch (IOException | JSONException | SecurityException unavailable) {
            return false;
        }
    }

    public static void apply(EnvVars envVars, boolean box64GameLaunch, boolean recognized) {
        // CoA first-target input stalls with native flags enabled. Keep the
        // conservative flag path; graphics, x87 and player FPS settings are separate.
        if (box64GameLaunch && recognized) envVars.put("BOX64_DYNAREC_NATIVEFLAGS", "0");
    }
}
