package com.winlator.wowmobile;

import com.winlator.wowmobile.CommunityReportPreview.Issue;
import com.winlator.wowmobile.CommunityReportPreview.Section;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

public final class CommunityReportPreviewTest {
    public static void main(String[] args) {
        Map<String, String> facts = new HashMap<>();
        facts.put("clientKind", "WotLK 3.3.5a based");
        facts.put("apkVersionCode", "161");
        facts.put("androidApi", "34");
        facts.put("runtime", "fex");
        facts.put("cvar.gxApi", "d3d9");
        facts.put("customDriver", "false");
        facts.put("graphicsFallbackLevel", "2");
        facts.put("eco", "true");
        facts.put("fpsLimit", "40");
        facts.put("lowRam", "false");

        assertPreview("Game crashed", Issue.CRASH, EnumSet.noneOf(Section.class), facts);
        assertPreview("Game froze\nClient: WotLK 3.3.5a based\nApp build: 161\nAndroid API: 34",
                Issue.FREEZE, EnumSet.of(Section.CLIENT), facts);
        assertPreview("Addon error\nRuntime: fex\nGraphics API: d3d9\nCustom graphics driver: false"
                        + "\nGraphics fallback level: 2",
                Issue.ADDON, EnumSet.of(Section.GRAPHICS), facts);
        assertPreview("Low FPS / stuttering\nEco mode: true\nFrame limit (FPS): 40\nLow-RAM device: false",
                Issue.PERFORMANCE, EnumSet.of(Section.PERFORMANCE), facts);

        Map<String, String> untrusted = new HashMap<>(facts);
        untrusted.put("clientKind", "PRIVATE_MARKER");
        untrusted.put("apkVersionCode", "161\nPRIVATE_MARKER");
        untrusted.put("androidApi", "1234");
        untrusted.put("runtime", "fex PRIVATE_MARKER");
        untrusted.put("cvar.gxApi", "d3d9\nPRIVATE_MARKER");
        untrusted.put("customDriver", "false;");
        untrusted.put("graphicsFallbackLevel", "5");
        untrusted.put("fpsLimit", "10000");
        untrusted.put("soc", "PRIVATE_MARKER");
        untrusted.put("comment", "PRIVATE_MARKER");
        assertPreview("Other\nEco mode: true\nLow-RAM device: false",
                Issue.OTHER, EnumSet.allOf(Section.class), untrusted);
        assertPreview("Other", Issue.OTHER, EnumSet.allOf(Section.class), new HashMap<>());
    }

    private static void assertPreview(String expected, Issue issue, EnumSet<Section> sections,
                                      Map<String, String> facts) {
        String actual = CommunityReportPreview.render(issue, sections, facts);
        if (!expected.equals(actual)) {
            throw new AssertionError("Unexpected preview for " + issue + " and " + sections + "\n" + actual);
        }
    }
}
