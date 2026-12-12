package com.winlator.xserver.extensions;

import static com.winlator.xserver.XClientRequestHandler.RESPONSE_CODE_SUCCESS;

import android.util.SparseArray;

import com.winlator.renderer.GPUImage;
import com.winlator.renderer.Texture;
import com.winlator.xconnector.XInputStream;
import com.winlator.xconnector.XOutputStream;
import com.winlator.xconnector.XStreamLock;
import com.winlator.core.Bitmask;
import com.winlator.core.Callback;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.Pixmap;
import com.winlator.xserver.Window;
import com.winlator.xserver.XClient;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;
import com.winlator.xserver.XResource;
import com.winlator.xserver.XResourceManager;
import com.winlator.xserver.errors.BadImplementation;
import com.winlator.xserver.errors.BadMatch;
import com.winlator.xserver.errors.BadWindow;
import com.winlator.xserver.errors.XRequestError;
import com.winlator.xserver.events.PresentCompleteNotify;
import com.winlator.xserver.events.PresentIdleNotify;

import java.io.IOException;

public class PresentExtension extends Extension implements XResourceManager.OnResourceLifecycleListener {
    public static final byte MAJOR_VERSION = 1;
    public static final byte MINOR_VERSION = 0;
    private static final int FAKE_INTERVAL = 1000000 / 60;

    public enum Kind {PIXMAP, MSC_NOTIFY}
    public enum Mode {COPY, FLIP, SKIP}
    private final SparseArray<Event> events = new SparseArray<>();
    private final Callback<XClient> onDestroyClient = client -> {
        synchronized (events) {
            for (int i = events.size() - 1; i >= 0; i--)
                if (events.valueAt(i).client == client) events.removeAt(i);
        }
    };
    private SyncExtension syncExtension;
    private volatile NativePresentTrace nativeTrace;

    public void setNativeTrace(NativePresentTrace trace) {
        nativeTrace = trace;
    }

    private static abstract class ClientOpcodes {
        private static final byte QUERY_VERSION = 0;
        private static final byte PRESENT_PIXMAP = 1;
        private static final byte SELECT_INPUT = 3;
    }

    private static class Event {
        private Window window;
        private XClient client;
        private int id;
        private Bitmask mask;
    }

    public PresentExtension(XServer xServer, byte majorOpcode) {
        super(xServer, majorOpcode);
        xServer.windowManager.addOnResourceLifecycleListener(this);
    }

    @Override
    public void onFreeResource(XResource resource) {
        if (!(resource instanceof Window)) return;
        synchronized (events) {
            for (int i = events.size() - 1; i >= 0; i--)
                if (events.valueAt(i).window == resource) events.removeAt(i);
        }
    }

    @Override
    public String getName() {
        return "Present";
    }

    private boolean sendIdleNotify(Window window, Pixmap pixmap, int serial, int idleFence) {
        if (idleFence != 0) syncExtension.setTriggered(idleFence);
        if (events.size() == 0) return false;
        boolean subscribed = false;

        synchronized (events) {
            for (int i = 0; i < events.size(); i++) {
                Event event = events.valueAt(i);
                if (event.window == window && event.mask.isSet(PresentIdleNotify.getEventMask())) {
                    subscribed = true;
                    event.client.sendEvent(new PresentIdleNotify(this, event.id, window, pixmap, serial, idleFence));
                }
            }
        }
        return subscribed;
    }

    private boolean sendCompleteNotify(Window window, int serial, Kind kind, Mode mode, long ust, long msc) {
        if (events.size() == 0) return false;

        if (ust == 0 && msc == 0) {
            ust = System.nanoTime() / 1000;
            msc = ust / FAKE_INTERVAL;
        }

        boolean subscribed = false;
        synchronized (events) {
            for (int i = 0; i < events.size(); i++) {
                Event event = events.valueAt(i);
                if (event.window == window && event.mask.isSet(PresentCompleteNotify.getEventMask())) {
                    subscribed = true;
                    event.client.sendEvent(new PresentCompleteNotify(this, event.id, window, serial, kind, mode, ust, msc));
                }
            }
        }
        return subscribed;
    }

    private void queryVersion(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        inputStream.skip(8);

        try (XStreamLock lock = outputStream.lock()) {
            outputStream.writeByte(RESPONSE_CODE_SUCCESS);
            outputStream.writeByte((byte)0);
            outputStream.writeShort(client.getSequenceNumber());
            outputStream.writeInt(0);
            outputStream.writeInt(MAJOR_VERSION);
            outputStream.writeInt(MINOR_VERSION);
            outputStream.writePad(16);
        }
    }

    private void presentPixmap(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int windowId = inputStream.readInt();
        int pixmapId = inputStream.readInt();
        int serial = inputStream.readInt();
        inputStream.skip(8);
        short xOff = inputStream.readShort();
        short yOff = inputStream.readShort();
        inputStream.skip(8);
        int idleFence = inputStream.readInt();
        inputStream.skip(client.getRemainingRequestLength());

        Window window = xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        Pixmap pixmap = xServer.pixmapManager.getPixmap(pixmapId);

        Drawable content = window.getContent();
        if (pixmap != null && content.visual.depth != pixmap.drawable.visual.depth) throw new BadMatch();

        if (pixmap != null && pixmap.drawable.getTexture() instanceof GPUImage &&
                ((GPUImage)pixmap.drawable.getTexture()).isImported()) {
            GPUImage source = (GPUImage)pixmap.drawable.getTexture();
            // Resize replaces Window.content without changing the Present
            // subscription. Recreate its destination on the first new frame;
            // requiring another SelectInput leaves Wine's swapchain waiting.
            if (!xServer.nativeHardwareBuffers) throw new BadMatch();
            if (!content.hasNativePresentation())
                content.beginNativePresentation(xServer.getRenderer().xServerView::queueEvent);
            // FIFO with drawable destruction on this GL thread; no CPU pixel
            // readback or incorrectly early IdleNotify for Vulkan's buffers.
            queuePresent(window, pixmap, serial, idleFence, content,
                    () -> {
                        try {
                            return content.presentHardwareImage(xServer, source,
                                    pixmap.drawable.width, pixmap.drawable.height, xOff, yOff);
                        } finally {
                            if (xServer.refreshNativeImports) source.retireImportedTexture();
                        }
                    });
            return;
        }

        if (pixmap == null) {
            synchronized (content.renderLock) { content.forceUpdate(); }
            sendCompleteNotify(window, serial, Kind.PIXMAP, Mode.COPY, 0, 0);
            return;
        }
        int x = Math.max(0, xOff), y = Math.max(0, yOff);
        int srcX = x - xOff, srcY = y - yOff;
        int width = Math.min(content.width - x, pixmap.drawable.width - srcX);
        int height = Math.min(content.height - y, pixmap.drawable.height - srcY);
        boolean visible = width > 0 && height > 0 && pixmap.drawable.getData() != null;
        if (xServer.nativeHardwareBuffers && (content.hasNativePresentation() ||
                (content.getTexture() instanceof GPUImage && content.getData() == null))) {
            // The SHM pixmap can be released as soon as the client disconnects.
            // Take an owned copy while its X resource is locked. Upload it after
            // preceding Presents, including partial updates to the current frame.
            java.nio.ByteBuffer pixels = visible ? pixmap.drawable.getImage(
                    (short)srcX, (short)srcY, (short)width, (short)height) : null;
            queuePresent(window, pixmap, serial, idleFence, content, () -> pixels != null &&
                    content.uploadPresentPixels(pixels, width, height, x, y));
            return;
        }

        synchronized (content.renderLock) {
            boolean displayed = visible && content.getData() != null;
            if (displayed) {
                content.copyArea((short)srcX, (short)srcY, (short)x, (short)y,
                        (short)width, (short)height, pixmap.drawable);
                if (xServer.nativeHardwareBuffers && !window.isSurface()) {
                    // Modern Wine can use an unnamed child for software Present too.
                    // Let the viewport selector see it after the first real copy.
                    window.markNativeFramePresented(content);
                    content.forceUpdate();
                }
            }
            sendIdleNotify(window, pixmap, serial, idleFence);
            sendCompleteNotify(window, serial, Kind.PIXMAP, displayed ? Mode.COPY : Mode.SKIP, 0, 0);
        }
    }

    private void queuePresent(Window window, Pixmap pixmap, int serial, int idleFence, Drawable content,
                              java.util.function.BooleanSupplier copy) {
        NativePresentTrace trace = nativeTrace;
        long queuedAt = trace == null ? 0 : android.os.SystemClock.elapsedRealtime();
        NativePresentTrace.Interval interval = trace == null ? null : trace.queued(window, queuedAt);
        xServer.getRenderer().xServerView.queueNativeFrame(() -> {
            long startedAt = interval == null ? 0 : android.os.SystemClock.elapsedRealtime();
            boolean tracingInterval = interval != null && trace.started(interval, queuedAt, startedAt);
            boolean displayed = false;
            try {
                displayed = copy.getAsBoolean();
                if (displayed) {
                    displayed = window.markNativeFramePresented(content);
                    if (displayed) content.forceUpdate();
                }
            } catch (IllegalStateException unavailable) {
                // A retired or temporarily unimportable EGL buffer must not
                // kill the compositor thread or leave Wine waiting for its fence.
                android.util.Log.w("ImitoPresent", "Could not present graphics buffer", unavailable);
            } finally {
                boolean idleSubscribed = sendIdleNotify(window, pixmap, serial, idleFence);
                boolean completeSubscribed = sendCompleteNotify(window, serial, Kind.PIXMAP, displayed ? Mode.COPY : Mode.SKIP, 0, 0);
                // A retired interval still contributes to the queue-time window's totals.
                if (interval != null) trace.finished(interval, startedAt,
                        tracingInterval ? android.os.SystemClock.elapsedRealtime() : 0,
                        displayed, idleSubscribed, completeSubscribed);
            }
        });
    }

    private void selectInput(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int eventId = inputStream.readInt();
        int windowId = inputStream.readInt();
        Bitmask mask = new Bitmask(inputStream.readInt());

        Window window = xServer.windowManager.getWindow(windowId);
        if (window == null) throw new BadWindow(windowId);

        Drawable content = window.getContent();
        final Texture texture = content.getTexture();

        // SelectInput subscribes to notifications. Forever may still draw this
        // window with XPutImage, MIT-SHM or a CPU-backed Present pixmap. Keep
        // its existing pixels until presentPixmap actually receives an AHB.
        if (!xServer.nativeHardwareBuffers && !(texture instanceof GPUImage)) {
            xServer.getRenderer().xServerView.queueEvent(texture::destroy);
            content.setTexture(new GPUImage(content));
        }

        if (eventId > 0) {
            synchronized (events) {
                Event event = events.get(eventId);
                if (event != null) {
                    if (event.window != window || event.client != client) throw new BadMatch();

                    if (!mask.isEmpty()) {
                        event.mask = mask;
                    }
                    else events.remove(eventId);
                }
                else {
                    event = new Event();
                    event.id = eventId;
                    event.window = window;
                    event.client = client;
                    event.mask = mask;
                    events.put(eventId, event);
                    client.addOnDestroyListener(onDestroyClient);
                }
            }
        }
    }

    @Override
    public void handleRequest(XClient client, XInputStream inputStream, XOutputStream outputStream) throws IOException, XRequestError {
        int opcode = client.getRequestData();
        if (syncExtension == null) syncExtension = (SyncExtension)xServer.getExtensionByName("SYNC");

        switch (opcode) {
            case ClientOpcodes.QUERY_VERSION :
                queryVersion(client, inputStream, outputStream);
                break;
            case ClientOpcodes.PRESENT_PIXMAP:
                try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.PIXMAP_MANAGER)) {
                    presentPixmap(client, inputStream, outputStream);
                }
                break;
            case ClientOpcodes.SELECT_INPUT:
                try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
                    selectInput(client, inputStream, outputStream);
                }
                break;
            default:
                throw new BadImplementation();
        }
    }
}
