package com.winlator.xenvironment.components;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.Keep;

import com.winlator.contentdialog.VortekConfigDialog;
import com.winlator.core.GPUHelper;
import com.winlator.core.GeneralComponents;
import com.winlator.core.KeyValueSet;
import com.winlator.renderer.GPUImage;
import com.winlator.renderer.Texture;
import com.winlator.xconnector.ConnectedClient;
import com.winlator.xconnector.ConnectionHandler;
import com.winlator.xconnector.RequestHandler;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xconnector.XConnectorEpoll;
import com.winlator.xconnector.XInputStream;
import com.winlator.xenvironment.EnvironmentComponent;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.Window;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class VortekRendererComponent extends EnvironmentComponent implements ConnectionHandler, RequestHandler {
    private static final byte REQUEST_CODE_CREATE_CONTEXT = 1;
    private static final byte REQUEST_CODE_SEND_EXTRA_DATA = 2;
    public static final short IMAGE_CACHE_SIZE = 256;
    public static final int VK_MAX_VERSION = GPUHelper.vkMakeVersion(1, 3, 128);
    private final XServer xServer;
    private final UnixSocketConfig socketConfig;
    private XConnectorEpoll connector;
    private final Options options;
    private volatile boolean stopping;
    private PanvkTextureSettings textureSettings;
    private com.winlator.wowmobile.ImitoDriverEnvironment driverSettings;
    private final java.util.concurrent.ConcurrentHashMap<Long, PresentationBuffer> presentationBuffers = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int SURFACE_LOST = -1000000000, OUT_OF_DATE = -1000001004, DEVICE_LOST = -4;
    private static final int INITIALIZATION_FAILED = -3;
    private static final long BACKGROUND_GRACE_NANOS = TimeUnit.SECONDS.toNanos(120);
    private static final long BACKGROUND_FRAME_NANOS = TimeUnit.MILLISECONDS.toNanos(200);
    private static final long WAIT_SLICE_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    private SwapchainWindow presentedClassicChild;

    private static final class SwapchainWindow {
        final Window window, parent;
        final Drawable content;
        final int width, height, ownerPid;
        final boolean resize;
        final long parentRevision;
        volatile long revision;

        SwapchainWindow(Window window, Drawable content, int width, int height, int ownerPid, boolean resize) {
            this.window = window;
            this.parent = window.getParent();
            this.content = content;
            this.width = width;
            this.height = height;
            this.ownerPid = ownerPid;
            this.resize = resize;
            this.parentRevision = parent != null ? parent.getGeometryRevision() : 0;
            this.revision = window.getGeometryRevision();
        }
    }

    private static final class PresentationBuffer {
        final SwapchainWindow snapshot;
        final Window window; final Drawable content; final GPUImage image; final int format;
        volatile PresentationFrame pending;
        boolean firstPresented;
        PresentationBuffer(SwapchainWindow snapshot, GPUImage image, int format) {
            this.snapshot=snapshot;this.window=snapshot.window;this.content=snapshot.content;this.image=image;this.format=format;
        }
    }
    private static final class PresentationFrame {
        enum State { QUEUED, READING, SKIPPED }
        final AtomicReference<State> state = new AtomicReference<>(State.QUEUED);
        final java.util.concurrent.CountDownLatch finished=new java.util.concurrent.CountDownLatch(1);
        volatile boolean cancelled;
        volatile int result=DEVICE_LOST;
        long activeWaitRemaining=TimeUnit.SECONDS.toNanos(5);
        BackgroundPause skippedPause;
        long skippedAtNanos;

        void finishSkip(BackgroundPause pause, long now, int result) {
            this.skippedPause = pause;
            this.skippedAtNanos = now;
            this.result = result;
            finished.countDown();
        }
    }
    private final long evidenceGeneration = com.winlator.wowmobile.GameRuntimeEvidence.generation();

    static {
        System.loadLibrary("vortekrenderer");
    }

    private static final class BackgroundPause {
        final long startedNanos;

        BackgroundPause(long startedNanos) {
            this.startedNanos = startedNanos;
        }
    }

    public static final class BackgroundPresentation {
        private volatile BackgroundPause pause;

        public synchronized void beginPause(long now) {
            if (pause == null) pause = new BackgroundPause(now);
        }

        public synchronized void endPause() {
            pause = null;
        }
    }

    public static class Options {
        public int vkMaxVersion = VK_MAX_VERSION;
        public short maxDeviceMemory = 0;
        public boolean respectNativeMemoryBudget;
        public short imageCacheSize = IMAGE_CACHE_SIZE;
        public byte resourceMemoryType = 0;
        public String[] exposedDeviceExtensions = null;
        public String libvulkanPath = null;
        public boolean linearDmaPresentation = false;
        public String classicResizeGameExecutable;
        public boolean recoverAutomaticPresentation;
        public boolean exactPanvkTextures;
        public BackgroundPresentation backgroundPresentation;
        public String measuredRenderer = "";
        public int compilerThreads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));

        public static Options fromKeyValueSet(Context context, KeyValueSet config) {
            if (config == null || config.isEmpty()) return new Options();

            Options options = new Options();
            String exposedDeviceExtensions = config.get("exposedDeviceExtensions", "all");
            if (!exposedDeviceExtensions.isEmpty() && !exposedDeviceExtensions.equals("all")) {
                options.exposedDeviceExtensions = exposedDeviceExtensions.split("\\|");
            }

            String vkMaxVersion = config.get("vkMaxVersion", VortekConfigDialog.DEFAULT_VK_MAX_VERSION);
            if (!vkMaxVersion.equals(VortekConfigDialog.DEFAULT_VK_MAX_VERSION)) {
                String[] parts = vkMaxVersion.split("\\.");
                options.vkMaxVersion = GPUHelper.vkMakeVersion(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), 128);
            }

            options.maxDeviceMemory = (short)config.getInt("maxDeviceMemory");
            options.imageCacheSize = (short)config.getInt("imageCacheSize", VortekRendererComponent.IMAGE_CACHE_SIZE);
            options.resourceMemoryType = (byte)config.getInt("resourceMemoryType");

            String adrenotoolsDriver = config.get("adrenotoolsDriver");
            options.libvulkanPath = GeneralComponents.getDefinitivePath(GeneralComponents.Type.ADRENOTOOLS_DRIVER, context, adrenotoolsDriver);
            return options;
        }
    }

    public VortekRendererComponent(XServer xServer, UnixSocketConfig socketConfig, Options options) {
        this.xServer = xServer;
        this.socketConfig = socketConfig;
        this.options = options;
        xServer.getRenderer().xServerView.enableVortekFrameQueue();

        String nativeLibraryDir = xServer.activity.getApplicationInfo().nativeLibraryDir;
        driverSettings = com.winlator.wowmobile.ImitoDriverEnvironment.open(
                options.measuredRenderer, android.os.Build.MANUFACTURER, options.libvulkanPath);
        boolean loaded = false;
        try {
            loaded = initVulkanWrapper(nativeLibraryDir, options.libvulkanPath);
        } finally {
            if (!loaded) { driverSettings.close(); driverSettings = null; }
        }
        if (!loaded) {
            com.winlator.wowmobile.WrathRTRuntimeFailure.graphicsContextFailed();
            throw new IllegalStateException("The selected Vulkan driver could not be loaded.");
        }
    }

    @Override
    public void start() {
        if (connector != null) return;
        stopping = false;
        // The ICD reads these options at physical device / image creation. Set them
        // before opening the socket that accepts the guest's first Vulkan request.
        if (options.exactPanvkTextures) textureSettings = PanvkTextureSettings.enable();
        connector = new XConnectorEpoll(socketConfig, this, this);
        connector.setInitialInputBufferCapacity(8);
        connector.setInitialOutputBufferCapacity(0);
        connector.start();
    }

    @Override
    public void stop() {
        stopping = true;
        if (connector != null) {
            connector.destroy();
            connector = null;
        }
        if (textureSettings != null) {
            textureSettings.restore();
            textureSettings = null;
        }
        if (driverSettings != null) {
            driverSettings.close();
            driverSettings = null;
        }
    }

    @Keep
    private int getWindowWidth(int windowId) {
        Window window = xServer.windowManager.getWindow(windowId);
        return window != null ? window.getWidth() : 0;
    }

    @Keep
    private int getWindowHeight(int windowId) {
        Window window = xServer.windowManager.getWindow(windowId);
        return window != null ? window.getHeight() : 0;
    }

    private int classicResizeOwner(Window window, Window parent) {
        return options.classicResizeGameExecutable != null && !stopping
                && parent != null && parent != xServer.windowManager.rootWindow
                && xServer.windowManager.getWindow(parent.id) == parent
                && window.getMapState() == Window.MapState.VIEWABLE && window.attributes.isViewable() && window.isInputOutput()
                && window.getX() == 0 && window.getY() == 0 && window.getBorderWidth() == 0
                && options.classicResizeGameExecutable.equalsIgnoreCase(parent.getClassName())
                ? parent.getProcessId() : 0;
    }

    @Keep
    private Object prepareSwapchainWindow(int windowId, int width, int height) {
        if (stopping || width <= 0 || height <= 0 || width > Short.MAX_VALUE || height > Short.MAX_VALUE) return null;
        try (XLock ignored = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
            Window window = xServer.windowManager.getWindow(windowId);
            if (window == null || !window.isInputOutput()) return null;
            Window parent = window.getParent();
            int ownerPid = classicResizeOwner(window, parent);
            Drawable content = window.getContent();
            if (content.width != window.getWidth() || content.height != window.getHeight()) return null;
            if (window.getWidth() != width || window.getHeight() != height) {
                SwapchainWindow previous = presentedClassicChild;
                if (ownerPid <= 0 || previous == null || previous.ownerPid != ownerPid || previous.window != window
                        || previous.parent != parent || previous.content != content
                        || window.getWidth() != previous.width || window.getHeight() != previous.height) return null;
                if (!xServer.windowManager.canResizePresentedRenderChild(window, parent, content, previous.revision, width, height)) return null;
                return new SwapchainWindow(window, content, width, height, ownerPid, true);
            }
            if (parent == null || parent.getWidth() != width || parent.getHeight() != height) ownerPid = 0;
            return new SwapchainWindow(window, content, width, height, ownerPid, false);
        }
    }

    private boolean currentSwapchainWindow(SwapchainWindow snapshot) {
        Window window = snapshot.window;
        return xServer.windowManager.getWindow(window.id) == window
                && window.getContent() == snapshot.content && window.getWidth() == snapshot.width
                && window.getHeight() == snapshot.height;
    }

    private void rememberClassicResizePresentation(SwapchainWindow snapshot) {
        if (snapshot.ownerPid <= 0) return;
        try (XLock ignored = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
            if (currentSwapchainWindow(snapshot)
                    && snapshot.window.getParent() == snapshot.parent && snapshot.window.getGeometryRevision() == snapshot.revision
                    && classicResizeOwner(snapshot.window, snapshot.parent) == snapshot.ownerPid
                    && snapshot.parent.getWidth() == snapshot.width && snapshot.parent.getHeight() == snapshot.height)
                presentedClassicChild = snapshot;
        }
    }

    @Keep
    private int attachWindowHardwareBuffer(int windowId, int format, long buffer, Object prepared) {
        if (!(prepared instanceof SwapchainWindow) || buffer == 0) return INITIALIZATION_FAILED;
        SwapchainWindow plan = (SwapchainWindow)prepared;
        try (XLock ignored = xServer.lock(XServer.Lockable.WINDOW_MANAGER, XServer.Lockable.DRAWABLE_MANAGER)) {
            if (stopping || windowId != plan.window.id) return SURFACE_LOST;
            SwapchainWindow snapshot = plan;
            boolean commitResize = false;
            if (plan.resize) {
                if (xServer.windowManager.getWindow(windowId) != plan.window || plan.window.getParent() != plan.parent
                        || plan.parent.getGeometryRevision() != plan.parentRevision
                        || classicResizeOwner(plan.window, plan.parent) != plan.ownerPid
                        || plan.parent.getWidth() != plan.width || plan.parent.getHeight() != plan.height) return SURFACE_LOST;
                Drawable target = plan.window.getContent();
                if (plan.window.getWidth() != plan.width || plan.window.getHeight() != plan.height
                        || target.width != plan.width || target.height != plan.height) {
                    if (!xServer.windowManager.canResizePresentedRenderChild(plan.window, plan.parent, plan.content,
                            plan.revision, plan.width, plan.height)) return SURFACE_LOST;
                    target = new Drawable(plan.content.id, plan.width, plan.height, plan.content.visual);
                    commitResize = true;
                }
                snapshot = new SwapchainWindow(plan.window, target, plan.width, plan.height, plan.ownerPid, false);
            } else if (!currentSwapchainWindow(plan)) return SURFACE_LOST;

            GPUImage image = new GPUImage(snapshot.content, buffer);
            PresentationBuffer value = null;
            boolean committed = false;
            try {
                value = new PresentationBuffer(snapshot, image, format);
                if (presentationBuffers.putIfAbsent(buffer, value) != null) return INITIALIZATION_FAILED;
                if (commitResize) {
                    if (!xServer.windowManager.commitPresentedRenderChildResize(plan.window, plan.parent, plan.content,
                            plan.revision, snapshot.content)) return SURFACE_LOST;
                    snapshot.revision = snapshot.window.getGeometryRevision();
                }
                committed = true;
                if (commitResize) {
                    try {
                        xServer.windowManager.notifyPresentedRenderChildResize(plan.window, plan.parent, plan.content);
                    } catch (RuntimeException | Error failure) {
                        android.util.Log.e("VortekResize", "Reporting committed resize", failure);
                    }
                }
                return 0;
            } finally {
                if (!committed) {
                    if (value != null) presentationBuffers.remove(buffer, value);
                    // This image never reached the renderer or acquired GL resources.
                    image.destroy();
                }
            }
        }
    }

    @Keep
    private void releaseWindowHardwareBuffer(long buffer) {
        PresentationBuffer value=presentationBuffers.remove(buffer);
        if(value!=null)xServer.getRenderer().xServerView.queueEvent(value.image::destroy);
    }

    @Keep
    private int updateWindowContent(int windowId, long buffer) {
        PresentationBuffer value=presentationBuffers.get(buffer);
        Window window=xServer.windowManager.getWindow(windowId);
        if(window==null)return SURFACE_LOST;
        if(value==null || value.window!=window || value.content!=window.getContent())return OUT_OF_DATE;
        PresentationFrame previous=value.pending;
        if(stopping || (previous!=null && (previous.finished.getCount()!=0 || previous.cancelled || previous.result!=0)))
            return DEVICE_LOST;
        PresentationFrame frame = new PresentationFrame();
        BackgroundPause pause = backgroundPause();
        if (pause != null && backgroundGraceRemaining(pause, SystemClock.elapsedRealtimeNanos()) > 0 &&
                trySkipBackgroundFrame(frame, pause, 0)) {
            value.pending = frame;
            return 0;
        }
        if (stopping) return DEVICE_LOST;
        value.pending = frame;
        xServer.getRenderer().xServerView.queueNativeFrame(() -> {
            if (!frame.state.compareAndSet(PresentationFrame.State.QUEUED, PresentationFrame.State.READING)) return;
            try {
                if(frame.cancelled || stopping)return;
                if(xServer.windowManager.getWindow(windowId)!=window || window.getContent()!=value.content) {
                    frame.result=OUT_OF_DATE;return;
                }
                Drawable content=value.content;
                Texture previousTexture=content.getTexture();
                boolean replace=previousTexture==null || content.getData()!=null || previousTexture instanceof GPUImage || previousTexture.getOwner()!=content;
                Texture target=replace ? new Texture(content) : previousTexture;
                if (replace) {
                    boolean installed=false;
                    try {
                        if(!value.image.copyToTexture(target,content.width,content.height) || frame.cancelled || stopping)return;
                        installed=content.installFrameTexture(xServer,previousTexture,target,
                                () -> !frame.cancelled && !stopping && xServer.windowManager.getWindow(windowId)==window && window.getContent()==content);
                        if(!installed){
                            if(!frame.cancelled && !stopping)frame.result=OUT_OF_DATE;
                            return;
                        }
                    } finally {
                        if(!installed)target.destroy();
                    }
                    if(previousTexture!=null && previousTexture.getOwner()==content)previousTexture.destroy();
                }
                boolean first = false;
                synchronized(content.renderLock) {
                    if (content.getTexture()!=target || window.getContent()!=content || xServer.windowManager.getWindow(windowId)!=window) {
                        frame.result=OUT_OF_DATE;return;
                    }
                    if(!replace && !value.image.copyToTexture(target,content.width,content.height))return;
                    if(frame.cancelled || stopping)return;
                    if (!window.markNativeFramePresented(content)) { frame.result=OUT_OF_DATE; return; }
                    content.forceUpdate();target.setNeedsUpdate(false);
                    if(!value.firstPresented) {
                        value.firstPresented=true;
                        first = true;
                        recordSwapchainStartup(9,0,value.format,content.width,content.height,windowId);
                    }
                }
                if (first) rememberClassicResizePresentation(value.snapshot);
                frame.result=0;
            } catch(RuntimeException failure) {
                frame.result=DEVICE_LOST;
            } finally {
                if(frame.result==DEVICE_LOST && !frame.cancelled && !stopping)
                    recordSwapchainStartup(20,DEVICE_LOST,value.format,value.content.width,value.content.height,windowId);
                frame.finished.countDown();
            }
        });
        // The private VkImage is already copied and may render the next frame.
        // The next native copy must await this GL read before reusing the AHB.
        return 0;
    }

    private static long backgroundGraceRemaining(BackgroundPause pause, long now) {
        return BACKGROUND_GRACE_NANOS - (now - pause.startedNanos);
    }

    private BackgroundPause backgroundPause() {
        BackgroundPresentation background = options.backgroundPresentation;
        return background == null ? null : background.pause;
    }

    private boolean trySkipBackgroundFrame(PresentationFrame frame, BackgroundPause pause, int result) {
        BackgroundPresentation background = options.backgroundPresentation;
        synchronized (background) {
            // Lifecycle revocation and the frame claim share this section.
            // The GL reader competes for the same frame without taking this lock.
            if (background.pause != pause) return false;
            long now = SystemClock.elapsedRealtimeNanos();
            if (backgroundGraceRemaining(pause, now) <= 0 || stopping || frame.cancelled ||
                    !frame.state.compareAndSet(PresentationFrame.State.QUEUED, PresentationFrame.State.SKIPPED)) return false;
            frame.finishSkip(pause, now, result);
            return true;
        }
    }

    @Keep
    private int awaitWindowContent(long buffer, boolean contextCancelled) {
        PresentationBuffer value=presentationBuffers.get(buffer);
        if(value==null)return OUT_OF_DATE;
        PresentationFrame frame=value.pending;
        if(frame==null)return 0;
        if(contextCancelled || stopping){frame.cancelled=true;return DEVICE_LOST;}
        try {
            BackgroundPause pause = backgroundPause();
            if (pause != null) {
                long now = SystemClock.elapsedRealtimeNanos();
                long graceRemaining = backgroundGraceRemaining(pause, now);
                if (graceRemaining > 0) {
                    // Whichever thread claims QUEUED owns completion. A GL read
                    // already in progress must finish before Vulkan reuses the AHB.
                    if (frame.state.get() == PresentationFrame.State.QUEUED) {
                        Window window = xServer.windowManager.getWindow(value.window.id);
                        int result = window == value.window && window.getContent() == value.content ? 0 : OUT_OF_DATE;
                        trySkipBackgroundFrame(frame, pause, result);
                    }
                    if (frame.finished.getCount() == 0 && !frame.cancelled && frame.result == 0 &&
                            frame.skippedPause == pause && backgroundPause() == pause) {
                        long pacingRemaining = BACKGROUND_FRAME_NANOS - (now - frame.skippedAtNanos);
                        if (pacingRemaining > 0) {
                            TimeUnit.NANOSECONDS.sleep(Math.min(WAIT_SLICE_NANOS, Math.min(graceRemaining, pacingRemaining)));
                            return 1; // VK_NOT_READY, so native can recheck disconnection.
                        }
                    }
                }
            }
            if(frame.finished.getCount()!=0) {
                boolean paused=xServer.getRenderer().xServerView.isPresentationPaused();
                long before=System.nanoTime();
                if(frame.finished.await(WAIT_SLICE_NANOS,TimeUnit.NANOSECONDS))
                    return frame.cancelled?DEVICE_LOST:frame.result;
                // A paused GL consumer must not masquerade as a failed GPU.
                if(!paused && !xServer.getRenderer().xServerView.isPresentationPaused())frame.activeWaitRemaining-=System.nanoTime()-before;
                if(frame.activeWaitRemaining<=0){frame.cancelled=true;return DEVICE_LOST;}
                // Return to native every slice so a disconnected guest can
                // interrupt this wait even while the GL view remains paused.
                return 1; // VK_NOT_READY
            }
        } catch(InterruptedException interrupted) {
            frame.cancelled=true;Thread.currentThread().interrupt();return DEVICE_LOST;
        }
        return frame.cancelled?DEVICE_LOST:frame.result;
    }

    @Keep
    private void recordSwapchainStartup(int stage,int result,int format,int width,int height,int windowId) {
        com.winlator.wowmobile.GameRuntimeEvidence.vortekStartup(evidenceGeneration,
                stage,result,format,width,height,windowId & 0xffffffffL);
        com.winlator.wowmobile.WrathRTRuntimeFailure.vulkanRenderFailure(evidenceGeneration,stage,result);
        if (options.recoverAutomaticPresentation && !stopping && stage == 14 && result == DEVICE_LOST && format == 37)
            com.winlator.wowmobile.WrathRTGraphicsRecovery.presentWaitLost(environment.getContext(), evidenceGeneration, options.linearDmaPresentation);
    }

    @Override
    public void handleConnectionShutdown(ConnectedClient client) {
        if (client.getTag() != null) {
            long contextPtr = (long)client.getTag();
            destroyVkContext(contextPtr);
        }
    }

    @Override
    public void handleNewConnection(ConnectedClient client) {}

    @Override
    public boolean handleRequest(ConnectedClient client) throws IOException {
        XInputStream inputStream = client.getInputStream();
        if (client.isClosed() || inputStream == null) return false;
        if (inputStream.available() < 8) return false;
        int requestCode = inputStream.readInt();
        int requestLength = inputStream.readInt();

        if (requestCode == REQUEST_CODE_CREATE_CONTEXT) {
            long contextPtr = createVkContext(client.fd, options);
            // Android heap tags occupy the top byte. A valid native pointer can
            // therefore be negative as a Java long; only zero means failure.
            if (com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS)
                android.util.Log.i("WrathRTVortek", "context_created=" + (contextPtr != 0)
                        + " signed_high_bit=" + (contextPtr < 0));
            if (contextPtr != 0) {
                client.setTag(contextPtr);
            }
            else {
                com.winlator.wowmobile.WrathRTRuntimeFailure.graphicsContextFailed();
                throw new IOException("The graphics connection could not be prepared.");
            }
        }
        else if (requestCode > Short.MAX_VALUE && (requestCode >> 16) == REQUEST_CODE_SEND_EXTRA_DATA) {
            int requestId = requestCode & 0xffff;
            if (!(client.getTag() instanceof Long)) throw new IOException("Graphics context is missing.");
            long contextPtr = (long)client.getTag();
            boolean success = handleExtraDataRequest(contextPtr, requestId, requestLength);
            if (!success) throw new IOException("Failed to handle extra data request.");
        }

        return true;
    }

    private native long createVkContext(int clientFd, Options options);

    private native void destroyVkContext(long contextPtr);

    private native boolean initVulkanWrapper(String nativeLibraryDir, String libvulkanPath);

    private native boolean handleExtraDataRequest(long contextPtr, int requestCode, int requestLength);
}
