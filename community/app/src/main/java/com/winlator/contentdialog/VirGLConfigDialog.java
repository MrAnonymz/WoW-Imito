package com.winlator.contentdialog;

import android.content.Context;
import android.view.View;
import android.widget.CheckBox;
import android.widget.Spinner;

import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.EnvVars;
import com.winlator.core.KeyValueSet;
import com.winlator.core.StringUtils;

import java.util.ArrayList;

public class VirGLConfigDialog extends ContentDialog {
    public static final String DEFAULT_GL_VERSION = "3.1";

    public VirGLConfigDialog(final View anchor) {
        super(anchor.getContext(), R.layout.virgl_config_dialog);
        Context context = anchor.getContext();
        setIcon(R.drawable.icon_settings);
        setTitle("VirGL "+context.getString(R.string.configuration));

        final Spinner sGLVersion = findViewById(R.id.SVersion);
        final CheckBox cbDisableVertexArrayBGRA = findViewById(R.id.CBDisableVertexArrayBGRA);
        final CheckBox cbDisableBaseVertex = findViewById(R.id.CBDisableBaseVertex);

        KeyValueSet config = new KeyValueSet(anchor.getTag());
        AppUtils.setSpinnerSelectionFromIdentifier(sGLVersion, config.get("glVersion", DEFAULT_GL_VERSION));
        cbDisableVertexArrayBGRA.setChecked(config.getBoolean("disableVertexArrayBGRA", true));
        cbDisableBaseVertex.setChecked(config.getBoolean("disableBaseVertex", false));

        setOnConfirmCallback(() -> {
            // Keep options not exposed in this dialog, including future additions.
            KeyValueSet newConfig = new KeyValueSet(config.toString());
            newConfig.put("glVersion", StringUtils.parseIdentifier(sGLVersion.getSelectedItem()));
            newConfig.put("disableVertexArrayBGRA", cbDisableVertexArrayBGRA.isChecked() ? "1" : "0");
            newConfig.put("disableBaseVertex", cbDisableBaseVertex.isChecked() ? "1" : "0");
            anchor.setTag(newConfig.toString());
        });
    }

    public static void setEnvVars(KeyValueSet config, EnvVars envVars) {
        setEnvVars(config, envVars, false);
    }

    /** Restore capabilities only after the matching managed Wine filter is ready. */
    public static void setEnvVars(KeyValueSet config, EnvVars envVars, boolean restoreCoreCaps) {
        ArrayList<String> disabledExtensions = new ArrayList<>();
        // Mesa 23.1.9 shares KHR_debug's dummy_true flag with core capabilities.
        // Keep the old profile outside the verified classic stack. Removing this
        // token without its Wine copy-buffer filter corrupts textures there.
        // Advertising debug support itself does not enable debug logging.
        if (!restoreCoreCaps) disabledExtensions.add("GL_KHR_debug");
        if (config.getBoolean("disableVertexArrayBGRA", true)) disabledExtensions.add("GL_EXT_vertex_array_bgra");
        if (config.getBoolean("disableMapBufferRange", false)) disabledExtensions.add("GL_ARB_map_buffer_range");
        if (config.getBoolean("disableBaseVertex", false)) disabledExtensions.add("GL_ARB_draw_elements_base_vertex");

        String mesaExtensionOverride = "";
        for (String disabledExtension : disabledExtensions) {
            mesaExtensionOverride += (!mesaExtensionOverride.isEmpty() ? " " : "")+"-"+disabledExtension;
        }

        if (!mesaExtensionOverride.isEmpty()) envVars.put("MESA_EXTENSION_OVERRIDE", mesaExtensionOverride);
        else envVars.remove("MESA_EXTENSION_OVERRIDE");
        // WineD3D 10.10 promotes copy-buffer support to core again at GL 3.1,
        // bypassing DisabledExtensions. The verified managed stack therefore
        // uses GL 2.1 for this launch; the player's saved profile is untouched.
        String glVersion = restoreCoreCaps ? "2.1" : config.get("glVersion", DEFAULT_GL_VERSION);
        if ("auto".equals(glVersion)) {
            // Use Mesa's actual supported version instead of advertising a forced one.
            envVars.remove("MESA_GL_VERSION_OVERRIDE");
        }
        else envVars.put("MESA_GL_VERSION_OVERRIDE", glVersion);
    }
}
