package com.winlator.wowmobile;

import java.util.Map;
import java.util.Set;

/** Fields and values that can appear in the community diagnostic preview. */
final class CommunityReportPreview {
    enum Issue {
        CRASH("Game crashed"),
        FREEZE("Game froze"),
        PERFORMANCE("Low FPS / stuttering"),
        ADDON("Addon error"),
        OTHER("Other");

        final String label;

        Issue(String label) {
            this.label = label;
        }
    }

    enum Section {
        CLIENT("Client, app build and Android API"),
        GRAPHICS("Runtime and graphics settings"),
        PERFORMANCE("Eco mode, frame limit and low-RAM setting");

        final String label;

        Section(String label) {
            this.label = label;
        }
    }

    private CommunityReportPreview() {}

    static String render(Issue issue, Set<Section> sections, Map<String, String> facts) {
        StringBuilder text = new StringBuilder(issue.label);
        if (sections.contains(Section.CLIENT)) {
            append(text, "Client", GameClientIdentity.safe(facts.get("clientKind")));
            append(text, "App build", facts.get("apkVersionCode"), "[1-9][0-9]{0,9}");
            append(text, "Android API", facts.get("androidApi"), "[1-9][0-9]{0,2}");
        }
        if (sections.contains(Section.GRAPHICS)) {
            append(text, "Runtime", facts.get("runtime"), "box64|fex");
            append(text, "Graphics API", facts.get("cvar.gxApi"), "d3d9|d3d11|opengl");
            append(text, "Custom graphics driver", facts.get("customDriver"), "true|false");
            append(text, "Graphics fallback level", facts.get("graphicsFallbackLevel"), "[0-4]");
        }
        if (sections.contains(Section.PERFORMANCE)) {
            append(text, "Eco mode", facts.get("eco"), "true|false");
            append(text, "Frame limit (FPS)", facts.get("fpsLimit"), "0|[1-9][0-9]{0,3}");
            append(text, "Low-RAM device", facts.get("lowRam"), "true|false");
        }
        return text.toString();
    }

    private static void append(StringBuilder text, String label, String value, String pattern) {
        if (value != null && value.matches(pattern)) append(text, label, value);
    }

    private static void append(StringBuilder text, String label, String value) {
        if (!value.isEmpty()) text.append('\n').append(label).append(": ").append(value);
    }
}
