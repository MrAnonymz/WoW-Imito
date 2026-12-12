package com.winlator.xserver;

import androidx.collection.ArrayMap;

import com.winlator.winhandler.WinHandler;

import java.util.ArrayList;
import java.util.Map;

public abstract class DesktopHelper {
    /** Resume the game without a synthetic click (which could cast/use an item).
     * Existing native modal dialogs retain priority in setFocusedWindow. */
    public static void restoreApplicationFocus(XServer xServer, java.util.function.Predicate<Window> application) {
        if(xServer.getWinHandler()==null)return;
        try(XLock lock=xServer.lock(XServer.Lockable.WINDOW_MANAGER,XServer.Lockable.INPUT_DEVICE)) {
            Window target=findApplication(xServer.windowManager.rootWindow,application);
            if(target!=null)setFocusedWindow(xServer,target,true);
        }
    }
    private static Window findApplication(Window parent,java.util.function.Predicate<Window> application) {
        if(!parent.attributes.isMapped())return null;
        for(Window child:parent.getChildren()) {
            Window target=findApplication(child,application);
            if(target!=null)return target;
        }
        return parent.isApplicationWindow() && application.test(parent)?parent:null;
    }
    public static void attachTo(final XServer xServer) {
        setupXResources(xServer);

        xServer.pointer.addOnPointerMotionListener(new Pointer.OnPointerMotionListener() {
            @Override
            public void onPointerButtonPress(Pointer.Button button) {
                updateFocusedWindow(xServer);
            }
        });

        xServer.windowManager.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onMapWindow(Window window) {
                setFocusedWindow(xServer, window);
            }
        });
    }

    private static void updateFocusedWindow(XServer xServer) {
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.INPUT_DEVICE)) {
            Window focusedWindow = xServer.windowManager.getFocusedWindow();
            // Match InputDeviceManager's transformed hit-test. The game may
            // render at 800x450 while its surface fills a larger X desktop.
            // Testing unscaled bounds focused the desktop/another window when
            // clicking or scrolling the displayed game's right/bottom area.
            Window child = xServer.windowManager.findPointWindow(xServer.pointer.getClampedX(), xServer.pointer.getClampedY(), true);
            // D3D/GL can present into an unnamed child. Focus belongs to its
            // application/dialog owner; the child has no HWND/class to activate.
            child = focusOwner(child);
            if (child == null && focusedWindow != xServer.windowManager.rootWindow) {
                xServer.windowManager.setFocus(xServer.windowManager.rootWindow, WindowManager.FocusRevertTo.NONE);
            }
            else if (child != null && child != focusedWindow) {
                setFocusedWindow(xServer, child, true);
            }
        }
    }

    private static void setFocusedWindow(XServer xServer, Window window) {
        setFocusedWindow(xServer,window,false);
    }

    private static Window focusOwner(Window hit) {
        for(Window owner=hit;owner!=null;owner=owner.getParent())
            if(owner.isDialogBox() || owner.isApplicationWindow())return owner;
        return hit;
    }

    private static void setFocusedWindow(XServer xServer, Window window, boolean activateNative) {
        WinHandler winHandler = xServer.getWinHandler();
        if (window.isApplicationWindow()) {
            boolean parentIsRoot = window.getParent() == xServer.windowManager.rootWindow;
            xServer.windowManager.setFocus(window, parentIsRoot ? WindowManager.FocusRevertTo.POINTER_ROOT : WindowManager.FocusRevertTo.PARENT);

            // A separate rendering child does not mark its parent as a surface.
            // Explicit resume/recovery must still activate the Windows HWND;
            // setting X input focus alone leaves WoW in maxFPSBk/no-input mode.
            if (winHandler != null && (window.isSurface() || activateNative)) {
                ArrayList<Window> dialogWindows = xServer.windowManager.findDialogWindows(window.id);
                if (!dialogWindows.isEmpty()) {
                    for (Window dialogWindow : dialogWindows) winHandler.bringToFront(dialogWindow.getClassName(), dialogWindow.getHandle());
                }
                else winHandler.bringToFront(window.getClassName(), window.getHandle());
            }
        }
        else if (window.isDialogBox()) {
            if (winHandler != null) winHandler.bringToFront(window.getClassName(), window.getHandle());
            else xServer.windowManager.setFocus(window, WindowManager.FocusRevertTo.PARENT);
        }
    }

    private static void setupXResources(XServer xServer) {
        ArrayMap<String, String> values = new ArrayMap<>();
        values.put("size", "20");
        values.put("theme", "dmz");
        values.put("theme_core", "true");

        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            sb.append("Xcursor")
              .append('.')
              .append(entry.getKey())
              .append(':')
              .append('\t')
              .append(entry.getValue())
              .append('\n');
        }

        byte[] data = sb.toString().getBytes(XServer.LATIN1_CHARSET);
        xServer.windowManager.rootWindow.modifyProperty(Atom.RESOURCE_MANAGER, Atom.STRING, Property.Format.BYTE_ARRAY, Property.Mode.APPEND, data);
    }
}
