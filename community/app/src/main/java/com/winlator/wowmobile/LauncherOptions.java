package com.winlator.wowmobile;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import com.winlator.R;

/** Presentation only: existing listeners and preference keys remain in the launcher. */
final class LauncherOptions {
    private LauncherOptions() {}

    static void bindPages(View content) {
        int[] tabs = {R.id.ImitoSettingsGameTab, R.id.ImitoSettingsGraphicsTab,
                R.id.ImitoSettingsKeyboardTab, R.id.ImitoSettingsControllerTab, R.id.ImitoSettingsSupportTab};
        int[] pages = {R.id.ImitoSettingsGamePage, R.id.ImitoSettingsGraphicsPage,
                R.id.ImitoSettingsKeyboardPage, R.id.ImitoSettingsControllerPage, R.id.ImitoSettingsSupportPage};
        ScrollView scroll = content.findViewById(R.id.ImitoSettingsScroll);
        for (int index = 0; index < tabs.length; index++) {
            final int selected = index;
            View tab = content.findViewById(tabs[index]);
            tab.setSelected(index == 0);
            tab.setOnClickListener(v -> {
                for (int item = 0; item < tabs.length; item++) {
                    content.findViewById(tabs[item]).setSelected(item == selected);
                    content.findViewById(pages[item]).setVisibility(item == selected ? View.VISIBLE : View.GONE);
                }
                scroll.post(() -> scroll.scrollTo(0, 0));
            });
        }
    }

    static void size(AlertDialog dialog) {
        if (dialog.getWindow() == null) return;
        android.util.DisplayMetrics metrics = dialog.getContext().getResources().getDisplayMetrics();
        dialog.getWindow().setLayout(Math.min(dp(dialog.getContext(), 880), metrics.widthPixels - dp(dialog.getContext(), 32)),
                Math.min(dp(dialog.getContext(), 600), metrics.heightPixels - dp(dialog.getContext(), 16)));
    }

    static void showControllerGuide(Context context, Runnable showOptionalAddons) {
        AlertDialog.Builder builder = PublicTheme.dialog(context).setTitle(ImitoLanguage.label(context, "Controller guide"));
        if (showOptionalAddons != null) {
            builder.setNeutralButton("Optional add-ons", (dialog, which) -> showOptionalAddons.run());
        }
        Context themed = builder.getContext();
        LinearLayout header = new LinearLayout(themed);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        header.setPadding(dp(themed, 20), dp(themed, 6), dp(themed, 20), dp(themed, 8));
        android.widget.TextView title = new android.widget.TextView(themed);
        PublicTheme.text(title);
        com.winlator.wowmobile.ImitoLanguage.set(title,"Controller guide");
        title.setTextSize(23);
        title.setTextColor(0xffe7c77e);
        title.setAccessibilityHeading(true);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button close = new Button(themed, null, 0, R.style.ImitoSettingsAction);
        com.winlator.wowmobile.ImitoLanguage.set(close,"Close");
        close.setMinHeight(dp(themed, 48));
        header.addView(close, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout root = new LinearLayout(themed);
        root.setOrientation(LinearLayout.VERTICAL);
        HorizontalScrollView navigation = new HorizontalScrollView(themed);
        navigation.setHorizontalScrollBarEnabled(false);
        navigation.setPadding(dp(themed, 20), 0, dp(themed, 12), dp(themed, 12));
        LinearLayout tabs = new LinearLayout(themed);
        navigation.addView(tabs);
        root.addView(navigation, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        android.widget.FrameLayout body = new android.widget.FrameLayout(themed);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        String[] names = {"Getting started", "Buttons", "Device tips"};
        Button[] buttons = new Button[names.length];
        for (int index = 0; index < names.length; index++) {
            final int selected = index;
            Button button = new Button(themed, null, 0, R.style.ImitoSettingsTab);
            ImitoLanguage.set(button, names[index]);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(dp(themed, 8));
            tabs.addView(button, params);
            buttons[index] = button;
            button.setOnClickListener(v -> {
                for (int item = 0; item < buttons.length; item++) buttons[item].setSelected(item == selected);
                body.removeAllViews();
                body.addView(new ReleaseNotesView(themed, localizedGuide(themed, controllerGuidePage(selected, showOptionalAddons != null)),
                        ImitoLanguage.label(themed, "Controller guide")),
                        new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            });
        }
        buttons[0].performClick();
        AlertDialog dialog = builder.setCustomTitle(header).setView(root).create();
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        size(dialog);
    }

    static String controllerGuidePage(int index, boolean classic) {
        if (!classic && index < FOREVER_GUIDE.length) return FOREVER_GUIDE[index];
        String page = GUIDE[index];
        return index == 0 && classic ? page.replace(
                "**3. Open AddOns** in game with /imito, or at character selection. Enable **ConsolePort** and reload.",
                "**3. Select ConsolePort** in **Optional add-ons**, tap **Apply**, then press **Play** to install it. At character selection, open **AddOns** and enable ConsolePort.") : page;
    }

    /** Translate only our static guide text; the offline release-note renderer
     * continues to display its already localized document without rewriting it. */
    static String localizedGuide(Context context, String markdown) {
        String[] lines = markdown.split("\\r?\\n", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            int prefix = line.startsWith("## ") ? 3 :
                    line.startsWith("# ") || line.startsWith("- ") ? 2 : 0;
            if (line.length() > prefix)
                lines[index] = line.substring(0, prefix) + ImitoLanguage.label(context, line.substring(prefix));
        }
        return String.join("\n", lines);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final String[] FOREVER_GUIDE = {
        "## Set up once\n\n"
        + "- **1. Connect** your controller to Android by Bluetooth or USB.\n"
        + "- **2. Enable controller input** in Options > Controller.\n"
        + "- **3.** Enable WoW Imito Input and WoW Imito Touch UI in the game's AddOns menu.\n\n"
        + "## Match the button labels\n\n"
        + "Use **Automatic** in Options > Controller > Controller labels. Select your controller if the labels differ.\n",

        "## Movement & actions\n\n"
        + "- **Left stick:** move. **Right stick:** turn the camera.\n"
        + "- **Face buttons:** use the actions shown on WoW Imito Touch UI. **LT / L2:** jump.\n"
        + "- **View / Share / Create:** toggle the cursor. **Menu / Options:** game menu.\n\n"
        + "## Windows & free cursor\n\n"
        + "- **A:** click or drag. **X:** right-click.\n"
        + "- **B:** go back. **Y:** Android keyboard.\n"
        + "- **Left stick:** scroll in free-cursor mode.\n"
        + "- **DualSense touchpad:** move the cursor, or turn the camera during gameplay. Tap or press clicks only in cursor mode.\n"
    };

    private static final String[] GUIDE = {
        "## Set up once\n\n"
        + "- **1. Connect** your controller to Android by Bluetooth or USB.\n"
        + "- **2. Enable controller input** in Options > Controller.\n"
        + "- **3. Open AddOns** in game with /imito, or at character selection. Enable **ConsolePort** and reload.\n"
        + "- **4. Keep WoW Imito Input enabled** for shared controller and keyboard support. On original Vanilla and TBC, keep **WoW Imito Touch UI / ImitoLegacy** enabled; ConsolePort Legacy uses its input bridge.\n\n"
        + "## Choose your interface\n\n"
        + "ConsolePort and WoW Imito Touch UI are alternative interfaces. On Vanilla and TBC, enabling ConsolePort hides the touch action bars; disable ConsolePort and reload to restore them.\n\n"
        + "ConsolePort is optional and off by default. Connecting or disconnecting a controller never changes your addon selection. Your spell assignments and settings are retained when reloading.\n\n"
        + "## Match the button labels\n\n"
        + "Start with **Automatic** in Options > Controller > Controller labels. Choose your device manually if the labels differ from its buttons. Change action assignments in ConsolePort **Bindings**.\n\n"
        + "On original **Vanilla 1.12.1 / TBC 2.4.3**, drag spells, items or macros onto the controller slots outside combat. Hold a modifier to assign that layer. These slots use the game's native action bars. Open **ConsolePort** on the action bar, or type **/cp**, for the legacy guide.\n",

        "## Movement & actions\n\n"
        + "- **Left stick:** move. **Right stick:** turn the camera.\n"
        + "- **A / Cross:** jump on the base layer.\n"
        + "- **LT / L2 and RT / R2:** hold either trigger, or both, to select another action layer.\n"
        + "- **Face buttons, bumpers and D-pad:** use the actions shown on ConsolePort.\n\n"
        + "## Shortcuts\n\n"
        + "The combinations below use Xbox button names.\n\n"
        + "- **View / Share / Create:** bags. **Menu / Options:** game menu.\n"
        + "- **LT + LB:** next enemy.\n"
        + "- **LT + Menu:** autorun. **RT + Menu:** party or raid selection.\n"
        + "- **Both triggers + Menu:** chat.\n"
        + "- **Both triggers + A:** utility ring. Move the left stick, then release A to select.\n\n"
        + "The party-selection and utility-ring shortcuts above belong to the Wrath/Forever addons. **ConsolePort Legacy** uses those positions as ordinary action slots.\n\n"
        + "## Windows & free cursor\n\n"
        + "In windows, the left stick navigates and the right stick moves the cursor. Press **R3** to toggle the free cursor.\n\n"
        + "On original **Vanilla and TBC**, windows use the cursor directly: left stick scrolls, right stick points, A clicks and B closes.\n\n"
        + "- **A:** click or drag. **X:** right-click.\n"
        + "- **B:** go back. **Y:** Android keyboard.\n"
        + "- **Left stick:** scroll in free-cursor mode.\n"
        + "- **DualSense touchpad:** move the cursor, or turn the camera during gameplay. Tap or press clicks only in cursor mode.\n\n"
        + "## Gems & modified clicks\n\n"
        + "With ConsolePort, press **R3** for the free cursor. Point at the socketed item, hold **LT / L2 (Shift)** and press **X / Square (right-click)**. Release X before LT. If you changed ConsolePort modifiers to LB/LT or LB/RB, hold **LB / L1** instead.\n\n"
        + "Without ConsolePort, open your bags or press **View / Share / Create** for the cursor, then hold **LT / L2** and press **X / Square**. LT remains Jump during gameplay.\n\n"
        + "With Touch UI, tap the item and choose **Socket gems**. For equipped gear, tap its equipment slot, then **Socket gems**. In the socket window, pick up a gem from your bag, place it into a socket and confirm with the game's button.\n",

        "## Odin 2\n\n"
        + "Native Odin and Xbox firmware modes are supported. Analog, Digital and Both trigger modes are accepted.\n\n"
        + "The face-button letters differ in Xbox mode. Choose the matching **Odin 2** label option if Automatic cannot identify the firmware mode. M1/M2 follow your firmware mapping.\n\n"
        + "## Razer Kishi V2 for Android\n\n"
        + "Connect directly by USB-C. ABXY, L1/R1, L2/R2 and L3/R3 use native Android input.\n\n"
        + "Nexus is optional for M1/M2 remapping. Keep its **Virtual Controller mode off** for WoW Imito. Nexus/Share may be reserved by Android. Choose Kishi labels manually if needed.\n\n"
        + "## Other Android controllers\n\n"
        + "Xbox, DualShock, DualSense, Backbone, GameSir, 8BitDo and other Android HID gamepads use standard buttons and axes.\n\n"
        + "Use **Android/HID** or a compatible **X-input** mode. Disable screen-touch mapping and virtual mouse overlays. For remapped buttons or third-party PlayStation editions, choose the labels manually.\n\n"
        + "Guide/Home, extra paddles and vibration depend on what Android exposes.\n"
    };
}
