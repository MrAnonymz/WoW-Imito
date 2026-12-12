package com.winlator.wowmobile;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fixed startup labels only: never retains paths, arguments or exception text. */
public final class RuntimePreparationFailure {
    private static final Pattern ERRNO = Pattern.compile("(?:^|\\b)error=([0-9]{1,4})(?:[, :]|$)");
    private static final String VALID = "(?:environment|spawn|identity|output|watch|initialize)\\|(?:io|security|reflection|argument|state|other)\\|[0-9]{1,4}";
    private RuntimePreparationFailure() { }

    public static String encode(String stage, Throwable failure) {
        if (stage == null || !stage.matches("environment|spawn|identity|output|watch|initialize")) return "";
        String kind = "other"; int errno = 0;
        for (int depth=0; failure!=null && depth<8; depth++, failure=failure.getCause()) {
            if (failure instanceof ReflectiveOperationException) kind="reflection";
            else if (failure instanceof SecurityException) kind="security";
            else if (failure instanceof IllegalArgumentException) kind="argument";
            else if (failure instanceof IllegalStateException) kind="state";
            else if (failure instanceof IOException) {
                kind="io";
                String message=failure.getMessage();
                if (message!=null) {
                    Matcher match=ERRNO.matcher(message.substring(0, Math.min(message.length(), 4096)));
                    if (match.find()) {
                        int value=Integer.parseInt(match.group(1));
                        if (value>0 && value<=4095) errno=value;
                    }
                }
            }
        }
        return stage+"|"+kind+"|"+errno;
    }
    public static String safe(String value) {
        if (value == null || value.length() > 48 || !value.matches(VALID)) return "";
        int errno = Integer.parseInt(value.substring(value.lastIndexOf('|') + 1));
        return errno <= 4095 ? value : "";
    }
    public static String summary(String value) {
        value=safe(value);
        if(value.isEmpty())return "";
        String[] parts=value.split("\\|");
        return "Runtime preparation: "+parts[0]+", "+parts[1]+", errno "+parts[2]+".\n\n";
    }
}
