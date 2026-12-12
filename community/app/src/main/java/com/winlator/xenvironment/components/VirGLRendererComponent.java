package com.winlator.xenvironment.components;

import android.opengl.GLES20;

import androidx.annotation.Keep;

import com.winlator.xconnector.ConnectedClient;
import com.winlator.xconnector.ConnectionHandler;
import com.winlator.xconnector.RequestHandler;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xconnector.XConnectorEpoll;
import com.winlator.xenvironment.EnvironmentComponent;
import com.winlator.xserver.Drawable;
import com.winlator.xserver.XServer;

import java.io.IOException;

public class VirGLRendererComponent extends EnvironmentComponent implements ConnectionHandler, RequestHandler {
    private final XServer xServer;
    private final UnixSocketConfig socketConfig;
    private XConnectorEpoll connector;

    static {
        System.loadLibrary("virglrenderer");
    }

    public VirGLRendererComponent(XServer xServer, UnixSocketConfig socketConfig) {
        this.xServer = xServer;
        this.socketConfig = socketConfig;
    }

    @Override
    public void start() {
        if (connector != null) return;
        connector = new XConnectorEpoll(socketConfig, this, this);
        connector.setInitialInputBufferCapacity(0);
        connector.setInitialOutputBufferCapacity(0);
        connector.start();
    }

    @Override
    public void stop() {
        if (connector != null) {
            connector.destroy();
            connector = null;
        }
    }

    @Keep
    private void killConnection(int fd) {
        connector.killConnection(connector.getClientWidthFd(fd));
    }

    @Override
    public void handleConnectionShutdown(ConnectedClient client) {
        long clientPtr = (long)client.getTag();
        destroyClient(clientPtr);
    }

    @Override
    public void handleNewConnection(ConnectedClient client) {
        long clientPtr = handleNewConnection(client.fd);
        client.setTag(clientPtr);
    }

    @Override
    public boolean handleRequest(ConnectedClient client) throws IOException {
        long clientPtr = (long)client.getTag();
        handleRequest(clientPtr);
        return true;
    }

    @Keep
    private int flushFrontbuffer(int drawableId, int framebuffer) {
        Drawable drawable = xServer.drawableManager.getDrawable(drawableId);
        if (drawable == null) return FRONTBUFFER_SKIPPED;

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
        try {
            if (!drawable.presentSharedFramebuffer(xServer, false)) {
                if (xServer.drawableManager.getDrawable(drawableId) != drawable) return FRONTBUFFER_SKIPPED;
                int status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
                return status == GLES20.GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT ||
                        status == GLES20.GL_FRAMEBUFFER_INCOMPLETE_MISSING_ATTACHMENT ||
                        status == GLES20.GL_FRAMEBUFFER_INCOMPLETE_DIMENSIONS
                        ? FRONTBUFFER_INVALID : FRONTBUFFER_SKIPPED;
            }
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        }

        Runnable onDrawListener = drawable.getOnDrawListener();
        if (onDrawListener != null) onDrawListener.run();
        return FRONTBUFFER_PRESENTED;
    }

    // Must match the result values in virgl_server.h.
    private static final int FRONTBUFFER_SKIPPED = 0;
    private static final int FRONTBUFFER_PRESENTED = 1;
    private static final int FRONTBUFFER_INVALID = 2;

    private native long handleNewConnection(int fd);

    private native void handleRequest(long clientPtr);

    private native long getCurrentEGLContextPtr();

    private native void destroyClient(long clientPtr);

    private native void destroyRenderer(long clientPtr);
}
