package com.winlator.wowmobile;

import java.io.File;
import java.io.IOException;

/** Local launch preference for one identified CoA or Descension installation. */
final class Coa64LaunchMode {
    private Coa64LaunchMode() {}

    static File select(File root, File standard, WowClientVersion.Family family, boolean requested) throws Invalid {
        if (!requested || !CoaRuntimePolicy.recognizes(root, standard, family)) return standard;
        String invalid = Coa64LaunchFiles.invalidComponent(root);
        if (GameFolder.COA64_EXECUTABLE_NAME.equals(invalid) && Coa64LaunchFiles.executableMissing(root)) return standard;
        if (invalid != null) throw new Invalid(invalid);
        File selected = Coa64LaunchFiles.executable(root);
        if (selected == null) throw new Invalid(GameFolder.COA64_EXECUTABLE_NAME);
        return selected;
    }

    static boolean usesCoa64(File executable) {
        return executable != null && GameFolder.COA64_EXECUTABLE_NAME.equalsIgnoreCase(executable.getName());
    }

    static final class Invalid extends IOException {
        final String component;
        Invalid(String component) { this.component = component; }
    }
}
