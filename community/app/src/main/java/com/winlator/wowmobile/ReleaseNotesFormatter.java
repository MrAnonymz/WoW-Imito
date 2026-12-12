package com.winlator.wowmobile;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The bundled notes use headings, lists, bold and inline code only.
 * Escaped text is rendered by Android's native Html-to-Spanned converter. */
public final class ReleaseNotesFormatter {
    private static final Pattern INLINE = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`]+)`");
    private ReleaseNotesFormatter() {}

    public static String toHtml(String markdown) {
        StringBuilder out = new StringBuilder();
        boolean list = false;
        for (String line : markdown.split("\\r?\\n", -1)) {
            boolean bullet = line.startsWith("- ");
            if (list && !bullet) { out.append("</ul>"); list = false; }
            if (line.isEmpty()) continue;
            if (bullet) {
                if (!list) { out.append("<ul>"); list = true; }
                out.append("<li>").append(inline(line.substring(2))).append("</li>");
            } else if (line.startsWith("## ")) {
                out.append("<h2>").append(inline(line.substring(3))).append("</h2>");
            } else if (line.startsWith("# ")) {
                out.append("<h1>").append(inline(line.substring(2))).append("</h1>");
            } else {
                out.append("<p>").append(inline(line)).append("</p>");
            }
        }
        if (list) out.append("</ul>");
        return out.toString();
    }

    static String inline(String text) {
        Matcher matcher = INLINE.matcher(text);
        StringBuilder out = new StringBuilder();
        int end = 0;
        while (matcher.find()) {
            out.append(escape(text.substring(end, matcher.start())));
            boolean bold = matcher.group(1) != null;
            out.append(bold ? "<b>" : "<tt>");
            out.append(escape(matcher.group(bold ? 1 : 2)));
            out.append(bold ? "</b>" : "</tt>");
            end = matcher.end();
        }
        return out.append(escape(text.substring(end))).toString();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
