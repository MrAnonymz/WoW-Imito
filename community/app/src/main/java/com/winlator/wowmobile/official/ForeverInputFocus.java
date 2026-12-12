package com.winlator.wowmobile.official;

import com.winlator.xserver.Window;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;
import com.winlator.xserver.events.Event;
import com.winlator.xserver.events.FocusNotify;

/** Keep keyboard-based touch controls attached to the displayed game. */
public final class ForeverInputFocus {
    private ForeverInputFocus() {}

    public static void restore(XServer server, Window surface) {
        if (server == null || surface == null) return;
        try (XLock ignored = server.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
            if (surface.getMapState() != Window.MapState.VIEWABLE) return;
            Window owner = surface;
            while (owner.getClassName().isEmpty() && owner.getParent() != null &&
                    owner.getParent() != server.windowManager.rootWindow) owner = owner.getParent();
            Window previous = server.windowManager.getFocusedWindow();
            // Native children and modal dialogs within the game keep focus.
            // In particular, do not dismiss a native edit box or error dialog.
            if (belongsTo(server, previous, owner)) return;
            Window target = surface.getAncestorWithEventId(Event.KEY_PRESS);
            if (target == null || !belongsTo(server, target, owner) || !target.attributes.isEnabled()) return;
            if (previous != null) previous.sendEvent(Event.FOCUS_CHANGE, new FocusNotify(false, previous.id));
            server.windowManager.setFocus(target, WindowManager.FocusRevertTo.PARENT);
            target.sendEvent(Event.FOCUS_CHANGE, new FocusNotify(true, target.id));
        }
    }

    private static boolean belongsTo(XServer server, Window window, Window owner) {
        // Modal ownership can be WM_TRANSIENT_FOR rather than a tree parent.
        for (int depth = 0; window != null && depth < 16; depth++) {
            if (window.getMapState() != Window.MapState.VIEWABLE) return false;
            if (window == owner || owner.isAncestorOf(window)) return true;
            Window modalOwner = window.getTransientFor() > 0
                    ? server.windowManager.getWindow(window.getTransientFor()) : null;
            window = modalOwner != null ? modalOwner : window.getParent();
        }
        return false;
    }
}
