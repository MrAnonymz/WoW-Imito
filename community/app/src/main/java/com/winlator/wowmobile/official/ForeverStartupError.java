package com.winlator.wowmobile.official;

/** Error categories and bounded DLL basenames only; no paths, account details or URLs. */
public final class ForeverStartupError {
    private static final java.util.regex.Pattern MISSING_DLL = java.util.regex.Pattern.compile(
            "err:module:import_dll Library ([A-Za-z0-9_.-]{1,64}\\.dll) ");
    private ForeverStartupError() { }
    public static String classify(String line) {
        if (line == null) return null;
        if (line.contains("err:module:import_dll")) {
            java.util.regex.Matcher missing = MISSING_DLL.matcher(line);
            return missing.find() ? "A required Windows library is missing: " + missing.group(1) :
                    "A required Windows library is missing.";
        }
        if (line.contains("err:winediag:gnutls_process_attach")) return "Wine could not initialize TLS support.";
        if (line.contains("err:seh:")) return "A Windows process reported an exception.";
        if (line.contains("err:font:")) return "Wine reported a font initialization error.";
        if (line.contains("CANNOT LINK EXECUTABLE")) return "The native Wine loader could not link its libraries.";
        if (line.startsWith("wine:") && line.contains("ntdll.so")) return "Wine could not load its native runtime library.";
        if (line.startsWith("wine:") && line.contains("kernel32.dll")) return "Wine could not load its Windows system libraries.";
        if (line.startsWith("wine:") && line.contains("Permission denied")) return "Android denied access to a Wine runtime file.";
        if (line.startsWith("wineserver:") && line.contains("Permission denied")) return "Android denied access to the Forever session socket.";
        if (line.startsWith("wine:") && line.contains("could not load")) return "Wine could not load a required component.";
        if (line.startsWith("wine:") && line.contains("could not exec")) return "Wine could not start its server.";
        if (line.startsWith("Application could not be started")) return "Wine could not start the official installer.";
        return null;
    }
}
