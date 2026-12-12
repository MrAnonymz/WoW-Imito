package com.winlator.wowmobile;

import java.util.Locale;
import java.util.regex.Pattern;

/** Realmlist input is a network endpoint, never a URL, command or file path. */
public final class WrathRTRealm {
    public static final String DEFAULT = "localhost";
    private static final Pattern REALMLIST = Pattern.compile("^\\s*set\\s+realmlist(?:\\s+.*)?$", Pattern.CASE_INSENSITIVE);
    private WrathRTRealm() {}

    public static String normalize(String input) {
        if (input == null || input.length() > 300) throw invalid();
        for (int i = 0; i < input.length(); i++)
            if (Character.isISOControl(input.charAt(i))) throw invalid();
        String value = input.trim();
        if (value.matches("(?i)^set\\s+realmlist\\s+.*"))
            value = value.replaceFirst("(?i)^set\\s+realmlist\\s+", "").trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\""))
            value = value.substring(1, value.length() - 1);
        value = value.toLowerCase(Locale.ROOT);
        String host = value;
        int colon = value.indexOf(':');
        if (colon >= 0) {
            host = value.substring(0, colon);
            String port = value.substring(colon + 1);
            if (!port.matches("[0-9]{1,5}")) throw invalid();
            int number = Integer.parseInt(port);
            if (number < 1 || number > 65535) throw invalid();
            value = host + ":" + number;
        }
        if (host.isEmpty() || host.length() > 253) throw invalid();
        for (String label : host.split("\\.", -1))
            if (!label.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")) throw invalid();
        if (host.matches("[0-9.]+")) {
            String[] octets = host.split("\\.");
            if (octets.length != 4) throw invalid();
            for (String octet : octets)
                if (octet.length() > 3 || Integer.parseInt(octet) > 255) throw invalid();
        }
        return value;
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Enter a server hostname or IPv4 address, optionally with a port. Do not enter a website URL.");
    }

    public static String executable(String host) {
        return GameFolder.STANDARD_EXECUTABLE_NAME;
    }

    public static String rewriteRealmlist(String original, String host) {
        host = normalize(host);
        StringBuilder result = new StringBuilder();
        for (String line : original.split("\\r?\\n", -1))
            if (!REALMLIST.matcher(line).matches()) result.append(line).append('\n');
        while (result.length() > 0 && result.charAt(result.length() - 1) == '\n')
            result.setLength(result.length() - 1);
        if (result.length() > 0) result.append('\n');
        return result.append("set realmlist ").append(host).append('\n').toString();
    }
}
