package com.winlator.xserver;

import com.winlator.XServerDisplayActivity;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.renderer.GLRenderer;
import com.winlator.winhandler.WinHandler;
import com.winlator.xserver.extensions.BigReqExtension;
import com.winlator.xserver.extensions.DRI3Extension;
import com.winlator.xserver.extensions.Extension;
import com.winlator.xserver.extensions.GLXExtension;
import com.winlator.xserver.extensions.MITSHMExtension;
import com.winlator.xserver.extensions.PresentExtension;
import com.winlator.xserver.extensions.SyncExtension;
import com.winlator.xserver.extensions.XComposite;

import java.nio.charset.Charset;
import java.util.EnumMap;
import java.util.concurrent.locks.ReentrantLock;

public class XServer {
    public enum Lockable {WINDOW_MANAGER, PIXMAP_MANAGER, DRAWABLE_MANAGER, GRAPHIC_CONTEXT_MANAGER, INPUT_DEVICE, CURSOR_MANAGER, SHMSEGMENT_MANAGER}
    public static final short VERSION = 11;
    public static final String VENDOR_NAME = "Elbrus Technologies, LLC";
    public static final Charset LATIN1_CHARSET = Charset.forName("latin1");
    public final android.app.Activity activity;
    private final Extension[] extensions;
    public final ScreenInfo screenInfo;
    public final PixmapManager pixmapManager;
    public final ResourceIDs resourceIDs = new ResourceIDs(128);
    public final GraphicsContextManager graphicsContextManager = new GraphicsContextManager();
    public final SelectionManager selectionManager;
    public final DrawableManager drawableManager;
    public final WindowManager windowManager;
    public final CursorManager cursorManager;
    public final Keyboard keyboard = Keyboard.createKeyboard(this);
    public final Pointer pointer = new Pointer(this);
    public final InputDeviceManager inputDeviceManager;
    public final GrabManager grabManager;
    private SHMSegmentManager shmSegmentManager;
    private GLRenderer renderer;
    private WinHandler winHandler;
    private final EnumMap<Lockable, ReentrantLock> locks = new EnumMap<>(Lockable.class);
    private boolean relativeMouseMovement = false;
    /** Per-session protocol: legacy mmap pixmaps and native AHB sockets differ. */
    public boolean nativeHardwareBuffers = false;
    public boolean refreshNativeImports = false;
    /** Opt-in window redraw protocol for the independent official launcher. */
    public boolean windowGraphicsCompatibility = false;

    public XServer(android.app.Activity activity, ScreenInfo screenInfo) {
        this.activity = activity;
        this.screenInfo = screenInfo;
        for (Lockable lockable : Lockable.values()) locks.put(lockable, new ReentrantLock());

        pixmapManager = new PixmapManager();
        drawableManager = new DrawableManager(this);
        cursorManager = new CursorManager(drawableManager);
        windowManager = new WindowManager(screenInfo, drawableManager);
        selectionManager = new SelectionManager(windowManager);
        inputDeviceManager = new InputDeviceManager(this);
        grabManager = new GrabManager(this);

        DesktopHelper.attachTo(this);
        extensions=setupExtensions();
    }

    public boolean isRelativeMouseMovement() {
        return relativeMouseMovement;
    }

    public void setRelativeMouseMovement(boolean relativeMouseMovement) {
        this.relativeMouseMovement = relativeMouseMovement;
    }

    public GLRenderer getRenderer() {
        return renderer;
    }

    public void setRenderer(GLRenderer renderer) {
        this.renderer = renderer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public void setWinHandler(WinHandler winHandler) {
        this.winHandler = winHandler;
    }

    public SHMSegmentManager getSHMSegmentManager() {
        return shmSegmentManager;
    }

    public void setSHMSegmentManager(SHMSegmentManager shmSegmentManager) {
        this.shmSegmentManager = shmSegmentManager;
    }

    private class SingleXLock implements XLock {
        private final ReentrantLock lock;

        private SingleXLock(Lockable lockable) {
            this.lock = locks.get(lockable);
            lock.lock();
        }

        @Override
        public void close() {
            lock.unlock();
        }
    }

    private class MultiXLock implements XLock {
        private final Lockable[] lockables;

        private MultiXLock(Lockable[] lockables) {
            this.lockables = lockables;
            for (Lockable lockable : lockables) locks.get(lockable).lock();
        }

        @Override
        public void close() {
            for (int i = lockables.length - 1; i >= 0; i--) {
                locks.get(lockables[i]).unlock();
            }
        }
    }

    public XLock lock(Lockable lockable) {
        return new SingleXLock(lockable);
    }

    public XLock lock(Lockable... lockables) {
        return new MultiXLock(lockables);
    }

    public XLock lockAll() {
        return new MultiXLock(Lockable.values());
    }

    public Extension getExtensionByName(String name) {
        for (Extension extension : extensions) if (extension.getName().equals(name)) return extension;
        return null;
    }

    public void injectPointerMove(int x, int y) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setPosition(x, y);
        }
    }

    public void injectPointerMoveDelta(int dx, int dy) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            pointer.setPosition(pointer.getX() + dx, pointer.getY() + dy);
        }
    }

    public void injectPointerButtonPress(Pointer.Button buttonCode) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            setPrimaryPointerButton(buttonCode, true);
        }
    }

    public void injectPointerButtonRelease(Pointer.Button buttonCode) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            setPrimaryPointerButton(buttonCode, false);
        }
    }

    public boolean tryPressPrimaryPointerButton(Pointer.Button button) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            boolean pressed = pointerButtons == null ? pointer.isButtonPressed(button) :
                    pointerButtons.isHeldBy("primary", button.ordinal());
            if (pressed) return false;
            setPrimaryPointerButton(button, true);
            return true;
        }
    }

    private void setPrimaryPointerButton(Pointer.Button button, boolean down) {
        if (pointerButtons == null) pointer.setButton(button, down);
        else pointerButtons.set("primary", button.ordinal(), down);
    }

    // Access only under the existing window/input lock, including seeding
    // any buttons that primary input pressed before a secondary owner arrived.
    private com.winlator.wowmobile.dualdisplay.OwnedInput pointerButtons;

    private void setOwnedPointerButton(String owner, Pointer.Button button, boolean down) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            if (pointerButtons == null) {
                if (!down) return;
                pointerButtons = new com.winlator.wowmobile.dualdisplay.OwnedInput(
                        (control, pressed) -> pointer.setButton(Pointer.Button.values()[control], pressed));
                for (Pointer.Button held : Pointer.Button.values())
                    if (pointer.isButtonPressed(held)) pointerButtons.set("primary", held.ordinal(), true);
            }
            pointerButtons.set(owner, button.ordinal(), down);
        }
    }

    private void releaseOwnedPointerButtons(String owner) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            if (pointerButtons != null) pointerButtons.release(owner);
        }
    }

    public void injectPanelButton(String owner, Pointer.Button button, boolean down) {
        setOwnedPointerButton("panel-" + owner, button, down);
    }

    public void releasePanelButton(String owner) {
        releaseOwnedPointerButtons("panel-" + owner);
    }

    public void injectExternalMouseButton(int deviceId, Pointer.Button button, boolean down) {
        setOwnedPointerButton("mouse-" + deviceId, button, down);
    }

    public void releaseExternalMouseButtons(int deviceId) {
        releaseOwnedPointerButtons("mouse-" + deviceId);
    }

    /** An atomic player tap; never releases a key/modifier held by another input. */
    public void injectPanelKey(XKeycode key, int keysym, XKeycode... modifiers) {
        tryInjectPanelKey(key, keysym, modifiers);
    }

    /** False when the requested key is already held; callers may defer a UI command. */
    public boolean tryInjectPanelKey(XKeycode key, int keysym, XKeycode... modifiers) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            if (keyboard.isKeyPressed(key)) return false;
            java.util.ArrayList<XKeycode> pressed = new java.util.ArrayList<>();
            try {
                for (XKeycode modifier : modifiers) if (!keyboard.isKeyPressed(modifier)) {
                    pressed.add(modifier); keyboard.setKeyPress(modifier.id, 0);
                }
                keyboard.setKeyPress(key.id, keysym);
            } finally {
                keyboard.setKeyRelease(key.id);
                for (int i=pressed.size()-1;i>=0;i--) keyboard.setKeyRelease(pressed.get(i).id);
            }
            return true;
        }
    }

    public void injectKeyPress(XKeycode xKeycode) {
        injectKeyPress(xKeycode, 0);
    }

    public void injectKeyPress(XKeycode xKeycode, int keysym) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            keyboard.setKeyPress(xKeycode.id, keysym);
        }
    }

    public void injectKeyRelease(XKeycode xKeycode) {
        try (XLock lock = lock(Lockable.WINDOW_MANAGER, Lockable.INPUT_DEVICE)) {
            keyboard.setKeyRelease(xKeycode.id);
        }
    }

    private Extension[] setupExtensions() {
        byte opcode = Extension.START_MAJOR_OPCODE;
        return new Extension[]{
            new BigReqExtension(this, opcode--),
            new MITSHMExtension(this, opcode--),
            new DRI3Extension(this, opcode--),
            new PresentExtension(this, opcode--),
            new SyncExtension(this, opcode--),
            new XComposite(this, opcode--),
            new GLXExtension(this, opcode--)
        };
    }

    public <T extends Extension> T getExtension(byte opcode) {
        int index = Extension.START_MAJOR_OPCODE - opcode;
        return (T)extensions[index];
    }

    public void debugPrint(String line) {
        DebugDialog debugDialog = activity instanceof XServerDisplayActivity
                ? ((XServerDisplayActivity) activity).getDebugDialog() : null;
        if (debugDialog != null) debugDialog.call("xserver:"+line);
    }
}
