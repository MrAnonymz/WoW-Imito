package com.winlator.wowmobile.touch;

import java.util.Locale;
import com.winlator.xserver.XKeycode;

/** Glyph selection only. Android's normalized input codes remain authoritative. */
public final class WowControllerStyle {
    private WowControllerStyle() { }
    public static XKeycode statusKey(int profile) {
        switch (profile) {
            case 1: return XKeycode.KEY_F2;
            case 2: return XKeycode.KEY_F3;
            case 3: return XKeycode.KEY_F11;
            case 4: return XKeycode.KEY_F5;
            case 5: return XKeycode.KEY_F9;
            case 6: return XKeycode.KEY_F10;
            default: return XKeycode.KEY_F1;
        }
    }
    public static int choose(String override, int vendor, int product, String deviceName, boolean odinHost, int flippedLayout) {
        if ("xbox".equals(override)) return 1;
        if ("playstation".equals(override)) return 2;
        if ("dualsense".equals(override)) return 5;
        if ("generic".equals(override) || "odin_native".equals(override) || "kishi".equals(override)) return 3;
        if ("odin_xbox".equals(override)) return 4;
        if ("switch".equals(override)) return 6;
        String name = deviceName == null ? "" : deviceName.toLowerCase(Locale.ROOT);
        // Do not relabel a real external Xbox/PS pad just because the host is Odin.
        boolean knownOdinMode = vendor == 0x2020 && (product == 0x0111 || product == 0x0112);
        boolean odinPad = name.contains("odin") || knownOdinMode || (odinHost && vendor == 0x2020);
        if (odinPad) {
            // Original Odin caps are Nintendo-style. Xbox mode changes the
            // reported ABXY order, not the letters printed on those caps.
            // Published Odin profiles expose 0111=native, 0112=Xbox. Use this
            // fallback when firmware settings cannot be read; newer firmware
            // can change its key layout without recreating the device node.
            if (flippedLayout < 0 && knownOdinMode) return product == 0x0112 ? 4 : 3;
            return flippedLayout == 1 || (flippedLayout < 0 && name.contains("xbox")) ? 4 : 3;
        }
        if (name.contains("dualsense") || (vendor == 0x054c && (product == 0x0ce6 || product == 0x0df2))) return 5;
        if (vendor == 0x057e && product == 0x2009) return 6;
        if (vendor == 0x054c || name.contains("dualshock") || name.contains("playstation")) return 2;
        // Standard Android Kishi V2: ABXY with L1/R1/L2/R2, not PS face symbols.
        // Xbox editions keep Xbox shoulder labels. Never remap normalized keys.
        if (name.contains("kishi") && !name.contains("xbox")) return 3;
        if (vendor == 0x045e || name.contains("xbox")) return 1;
        return 3;
    }
}
