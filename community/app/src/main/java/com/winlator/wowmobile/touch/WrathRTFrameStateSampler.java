package com.winlator.wowmobile.touch;

import android.opengl.GLES20;
import android.os.SystemClock;
import android.util.Log;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

/**
 * WrathRT-only final-frame observer. One short RGBA row at most five times/second.
 * Uses a worker Surface copy with an ES3 pack-buffer fallback. Only completed
 * copies are decoded. Does not change a framebuffer, texture or shader.
 * The consumer runs on the GL thread and must post to the UI thread.
 */
public final class WrathRTFrameStateSampler {
    private final Consumer<WrathRTGameState> consumer;
    private final WrathRTStatusDecoder decoder = new WrathRTStatusDecoder();
    private final WrathRTBridgeDiagnostics diagnostics = new WrathRTBridgeDiagnostics();
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(WrathRTTouchContract.READBACK_BUFFER_BYTES).order(ByteOrder.nativeOrder());
    private final int[] rgb = new int[WrathRTTouchContract.BATCH_STRIP_CELLS];
    private final int[] spatialRgb = new int[WrathRTTouchContract.BATCH_STRIP_CELLS];
    private final int[] framebuffer = new int[1];
    private long lastSampleAt = -200;
    private final WrathRTReadback readback;
    private final int[] pendingGeometry = new int[6];
    private long pendingAt;
    private long sampleCount, readNanos, maxReadNanos;
    private final BiConsumer<Integer, Long> loginConsumer;
    private final WrathRTLoginDetector loginDetector = new WrathRTLoginDetector();
    private final WrathRTLoginDetector nameDetector = new WrathRTLoginDetector();
    private final WrathRTLoginDetector tokenDetector = new WrathRTLoginDetector();
    private final WrathRTLoginDetector memoryDetector = new WrathRTLoginDetector();
    private final ByteBuffer borderPixels = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder());
    private final int[] borderRgb = new int[16384];
    private long lastLoginSampleAt = -500;
    private final boolean traceMovement = Log.isLoggable("ImitoMovement", Log.DEBUG);
    private int previousMovementTrace = -1;
    private final WrathRTLoginProfile loginProfile;
    private volatile boolean closed;

    public WrathRTFrameStateSampler(Consumer<WrathRTGameState> consumer) {
        this(consumer,null);
    }
    public WrathRTFrameStateSampler(Consumer<WrathRTGameState> consumer,
            BiConsumer<Integer,Long> loginConsumer) {
        this(consumer,loginConsumer,new WrathRTPixelReadback());
    }
    public WrathRTFrameStateSampler(Consumer<WrathRTGameState> consumer,
            BiConsumer<Integer,Long> loginConsumer,WrathRTReadback readback) {
        this(consumer,loginConsumer,readback,WrathRTLoginProfile.WRATH);
    }
    public WrathRTFrameStateSampler(Consumer<WrathRTGameState> consumer,
            BiConsumer<Integer,Long> loginConsumer,WrathRTReadback readback,WrathRTLoginProfile profile) {
        if (consumer==null || readback==null || profile==null)
            throw new IllegalArgumentException("State consumer, readback and login profile are required.");
        this.consumer=consumer;
        this.loginConsumer=loginConsumer;
        this.readback=readback;
        readback.diagnostics(diagnostics);
        this.loginProfile=profile;
    }
    public void close() { closed=true; readback.close(); }
    public void contextCreated() {
        diagnostics.contextResets++;
        readback.contextCreated();
        lastSampleAt = -200;
        consumer.accept(decoder.observe(null, SystemClock.uptimeMillis()));
    }
    public void sample(int surfaceWidth, int surfaceHeight, int viewportX, int viewportY,
            int viewportWidth, int viewportHeight, boolean transformSupported) {
        if (closed) return;
        long now = SystemClock.uptimeMillis();
        diagnostics.frame(now);
        if (!transformSupported || viewportWidth <= 0 || viewportHeight <= 0 ||
                surfaceWidth <= 0 || surfaceHeight <= 0) {
            diagnostics.geometryReject++;diagnostics.failure(100,now);
            if (readback.pending()) readback.cancel();
            consumer.accept(decoder.observe(null, now));
            return;
        }
        int first = cellX(0, viewportX, viewportWidth) - sampleRadius(viewportWidth);
        int last = cellX(rgb.length - 1, viewportX, viewportWidth) + sampleRadius(viewportWidth);
        int y = viewportY + (int)Math.floor(viewportHeight *
                (1f - (WrathRTTouchLayout.STRIP_TOP + WrathRTTouchLayout.STRIP_CELL_SIZE * 0.5f) /
                        WrathRTTouchLayout.HEIGHT));
        int width = last - first + 1;
        if (first < 0 || last >= surfaceWidth || y < 0 || y >= surfaceHeight ||
                width <= 0 || width * 4 > pixels.capacity()) {
            diagnostics.geometryReject++;diagnostics.failure(101,now);
            if (readback.pending()) readback.cancel();
            consumer.accept(decoder.observe(null, now));
            return;
        }
        if (!readback.pending() && now - lastSampleAt < 200) return;
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0);
        if (framebuffer[0] != 0) {
            diagnostics.framebufferReject++;diagnostics.failure(102,now);
            if (readback.pending()) readback.cancel();
            consumer.accept(decoder.observe(null, now));
            return;
        }
        if (readback.pending()) {
            boolean geometryChanged = pendingGeometry[0] != surfaceWidth ||
                    pendingGeometry[1] != surfaceHeight || pendingGeometry[2] != viewportX ||
                    pendingGeometry[3] != viewportY || pendingGeometry[4] != viewportWidth ||
                    pendingGeometry[5] != viewportHeight;
            if (geometryChanged || now - pendingAt > 500) {
                if(geometryChanged){
                    diagnostics.geometryReject++;diagnostics.failure(104,now);
                    readback.cancel();
                }
                else {
                    diagnostics.timeouts++;diagnostics.failure(103,now);
                    readback.timeout();
                }
                consumer.accept(decoder.observe(null, now));
            }
            else {
                long pollStart = diagnosticTime();
                int result = readback.poll(pixels);
                recordTime(diagnosticTime() - pollStart);
                if (result == WrathRTPixelReadback.PENDING) return;
                if (result == WrathRTPixelReadback.READY) {
                    diagnostics.ready++;
                    publish(pendingAt, now, first, surfaceWidth, surfaceHeight,
                            viewportX, viewportY, viewportWidth, viewportHeight);
                } else {diagnostics.pollFailed++;diagnostics.failure(105,now);}
            }
        }
        if (now - lastSampleAt < 200) return;
        lastSampleAt = now;
        pendingGeometry[0] = surfaceWidth; pendingGeometry[1] = surfaceHeight;
        pendingGeometry[2] = viewportX; pendingGeometry[3] = viewportY;
        pendingGeometry[4] = viewportWidth; pendingGeometry[5] = viewportHeight;
        pendingAt = now;
        if (readback instanceof WrathRTSurfaceReadback)
            ((WrathRTSurfaceReadback)readback).setSurfaceHeight(surfaceHeight);
        long queueStart = diagnosticTime();
        boolean queued = readback.request(first, y, width);
        diagnostics.requests++;
        recordTime(diagnosticTime() - queueStart);
        if (queued) return;
        readCurrentRow(first,y,width);
        publish(now, now, first, surfaceWidth, surfaceHeight, viewportX, viewportY,
                viewportWidth, viewportHeight);
    }
    private void readCurrentRow(int first,int y,int width) {
        diagnostics.syncReads++;
        pixels.clear();
        for (int i = 0; i < width * 4; i++) pixels.put(i, (byte)0);
        long start = diagnosticTime();
        GLES20.glReadPixels(first, y, width, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
        recordTime(diagnosticTime() - start);
    }
    /** Consume an already completed Surface copy on the GL event thread without
     * drawing, starting another read, or touching GL. Login border detection and
     * PBO fallback stay on the existing rendered-frame path. */
    public void consumeCompleted(int surfaceWidth,int surfaceHeight,int viewportX,int viewportY,
            int viewportWidth,int viewportHeight,boolean transformSupported) {
        if (closed || loginConsumer!=null || !(readback instanceof WrathRTSurfaceReadback) ||
                !((WrathRTSurfaceReadback)readback).hasCompletedSurfaceCopy()) return;
        long now=SystemClock.uptimeMillis();
        boolean geometryChanged=!transformSupported || pendingGeometry[0]!=surfaceWidth ||
                pendingGeometry[1]!=surfaceHeight || pendingGeometry[2]!=viewportX ||
                pendingGeometry[3]!=viewportY || pendingGeometry[4]!=viewportWidth ||
                pendingGeometry[5]!=viewportHeight;
        if (geometryChanged || now<pendingAt || now-pendingAt>500) {
            if (geometryChanged) {
                diagnostics.geometryReject++;diagnostics.failure(104,now);
                readback.cancel();
            } else {
                diagnostics.timeouts++;diagnostics.failure(103,now);
                readback.timeout();
            }
            consumer.accept(decoder.observe(null,now));
            return;
        }
        int result=readback.poll(pixels);
        if (result==WrathRTReadback.READY) {
            diagnostics.ready++;
            publish(pendingAt,now,cellX(0,viewportX,viewportWidth)-sampleRadius(viewportWidth),surfaceWidth,surfaceHeight,
                    viewportX,viewportY,viewportWidth,viewportHeight);
        } else if (result==WrathRTReadback.FAILED) {
            diagnostics.pollFailed++;diagnostics.failure(105,now);
        }
    }
    private static long diagnosticTime() {
        return com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS ? System.nanoTime() : 0;
    }
    private void recordTime(long duration) {
        if (!com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS) return;
        readNanos += duration;
        maxReadNanos = Math.max(maxReadNanos, duration);
    }
    private void publish(long sampledAt, long now, int first, int surfaceWidth,
            int surfaceHeight, int viewportX, int viewportY, int viewportWidth, int viewportHeight) {
        if (com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS) sampleCount++;
        int offset = 4 * sampleRadius(viewportWidth);
        boolean changed = false;
        for (int i = 0; i < rgb.length; i++) {
            int p = (cellX(i, viewportX, viewportWidth) - first) * 4;
            int center = colorAt(p);
            rgb[i] = spatialRgb[i] = center;
            if (offset > 0) {
                int left = colorAt(p - offset);
                if (left != center) {
                    int symbol = WrathRTStatusDecoder.colorSymbol(left);
                    if (symbol >= 0 && symbol != WrathRTStatusDecoder.colorSymbol(center)
                            && symbol == WrathRTStatusDecoder.colorSymbol(colorAt(p + offset))) {
                        spatialRgb[i] = left;
                        changed = true;
                    }
                }
            }
        }
        WrathRTGameState state = decoder.observeRendered(rgb, changed ? spatialRgb : null, sampledAt);
        readback.decoded(decoder.diagnosticReason(), decoder.hasWorldCarrier());
        diagnostics.decodeCount++;
        diagnostics.lastDecodeReason=decoder.diagnosticReason();
        if (decoder.diagnosticReason()==9) return;
        if(!state.valid){
            diagnostics.invalidDecode++;
            if(decoder.diagnosticReason()!=7)diagnostics.failure(decoder.diagnosticReason(),now);
        }
        if (traceMovement) {
            int trace=(decoder.diagnosticReason()<<16) | (state.flags<<2) |
                    (state.valid?1:0) | (state.movementControls()?2:0);
            if (trace!=previousMovementTrace) {
                previousMovementTrace=trace;
                Log.println(Log.DEBUG,"ImitoMovement","flags="+state.flags+" movement="+state.movementControls()+
                        " reason="+decoder.diagnosticReason()+" heartbeat="+state.heartbeat+" ageMs="+(now-sampledAt));
            }
        }
        consumer.accept(state);
        if (loginConsumer != null && now - lastLoginSampleAt >= 500) {
            lastLoginSampleAt = now;
            long borderStart = diagnosticTime();
            boolean checkLogin = !state.valid && !decoder.hasWorldCarrier();
            boolean token = checkLogin && loginBorders(surfaceWidth,surfaceHeight,
                    viewportX,viewportY,viewportWidth,viewportHeight,WrathRTLoginProfile.TOKEN_BORDERS);
            boolean match = checkLogin && !token && loginBorders(surfaceWidth,surfaceHeight,
                    viewportX,viewportY,viewportWidth,viewportHeight,loginProfile.login);
            boolean accountList = loginProfile.accountList!=null && checkLogin && !token && !match &&
                    loginBorders(surfaceWidth,surfaceHeight,viewportX,viewportY,viewportWidth,viewportHeight,loginProfile.accountList);
            match |= accountList;
            boolean name = checkLogin && !token && !match && loginBorders(surfaceWidth,surfaceHeight,
                    viewportX,viewportY,viewportWidth,viewportHeight,loginProfile.name);
            if (name && loginProfile.secondName!=null)
                name=loginBorders(surfaceWidth,surfaceHeight,viewportX,viewportY,viewportWidth,viewportHeight,loginProfile.secondName);
            boolean memory = loginProfile.memoryDialog && checkLogin && !token && !match && !name &&
                    loginBorders(surfaceWidth,surfaceHeight,viewportX,viewportY,viewportWidth,viewportHeight,WrathRTLoginProfile.MEMORY_BORDERS);
            long borderDuration = diagnosticTime() - borderStart;
            recordTime(borderDuration);
            boolean loginReady = loginDetector.observe(match, now);
            boolean nameReady = nameDetector.observe(name, now);
            boolean tokenReady = tokenDetector.observe(token, now);
            boolean memoryReady = memoryDetector.observe(memory,now);
            loginConsumer.accept(loginProfile.confirmedScreen(memoryReady,tokenReady,loginReady,accountList,nameReady).id,now);
        }
        if (com.winlator.BuildConfig.WRATHRT_DIAGNOSTICS && (sampleCount == 1 || sampleCount % 150 == 0)) {
            Log.i("WrathRTTouch", "status samples=" + sampleCount +
                    " read_us_avg=" + (readNanos / sampleCount / 1000) +
                    " read_us_max=" + (maxReadNanos / 1000) + " valid=" + state.valid +
                    " async=" + readback.enabled());
        }
    }
    private boolean loginBorders(int sw,int sh,int vx,int vy,int vw,int vh,WrathRTLoginProfile.Borders borders) {
        float[] edges=borders.edges;
        float left=borders.centered?WrathRTLoginProfile.memoryX(borders.left,vw/(float)vh)*1280f:borders.left;
        float last=borders.centered?WrathRTLoginProfile.memoryX(borders.right,vw/(float)vh)*1280f:borders.right;
        int x = vx + (int)Math.floor(vw * left / 1280f);
        int right = vx + (int)Math.ceil(vw * last / 1280f);
        int width = right - x;
        boolean passwordSides = false;
        for (int index = 0; index < edges.length; index++) {
            float edge = edges[index];
            int y = vy + (int)Math.floor(vh * (1f - (edge + WrathRTLoginDetector.HALF_HEIGHT) / 720f));
            int top = vy + (int)Math.ceil(vh * (1f - (edge - WrathRTLoginDetector.HALF_HEIGHT) / 720f));
            int height = top - y;
            if (x < 0 || right > sw || y < 0 || top > sh || width <= 0 || height <= 0 ||
                    (long)width * height > borderRgb.length) return false;
            borderPixels.clear();
            for (int i = 0; i < width * height * 4; i++) borderPixels.put(i, (byte)0);
            GLES20.glReadPixels(x, y, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, borderPixels);
            for (int i = 0; i < width * height; i++) borderRgb[i] =
                    (borderPixels.get(i * 4) & 255) << 16 |
                    (borderPixels.get(i * 4 + 1) & 255) << 8 | (borderPixels.get(i * 4 + 2) & 255);
            if (!WrathRTLoginDetector.matchesEdge(borderRgb, width, height)) {
                // At 640x360 the one-pixel upper password highlight disappears
                // completely during native texture filtering. Require BOTH side
                // borders in its place, as well as all other horizontal borders.
                // Never relax the hue test or inspect any entered text.
                if (index == 2 && borders.passwordSides)
                    passwordSides = true;
                else return false;
            }
        }
        return !passwordSides || (loginSide(sw,sh,vx,vy,vw,vh,555f,edges[2]+6,edges[3]-6) &&
                loginSide(sw,sh,vx,vy,vw,vh,731f,edges[2]+6,edges[3]-6));
    }
    private boolean loginSide(int sw,int sh,int vx,int vy,int vw,int vh,float edge,float first,float last) {
        int x=vx+(int)Math.floor(vw*(edge-2.5f)/1280f);
        int right=vx+(int)Math.ceil(vw*(edge+2.5f)/1280f);
        int y=vy+(int)Math.floor(vh*(1f-last/720f));
        int top=vy+(int)Math.ceil(vh*(1f-first/720f));
        int w=right-x,h=top-y;
        if(x<0||right>sw||y<0||top>sh||w<=0||h<6||(long)w*h>borderRgb.length)return false;
        borderPixels.clear();
        GLES20.glReadPixels(x,y,w,h,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,borderPixels);
        for(int i=0;i<w*h;i++)borderRgb[i]=(borderPixels.get(i*4)&255)<<16 |
                (borderPixels.get(i*4+1)&255)<<8 | (borderPixels.get(i*4+2)&255);
        return WrathRTLoginDetector.matchesEdge(borderRgb,w,h,true);
    }
    private int colorAt(int offset) {
        return ((pixels.get(offset) & 255) << 16) | ((pixels.get(offset + 1) & 255) << 8)
                | (pixels.get(offset + 2) & 255);
    }
    private static int sampleRadius(int viewportWidth) {
        // Sample a quarter cell either side of its center, within the same solid-color tile.
        float cellWidth = viewportWidth * WrathRTTouchLayout.STRIP_CELL_SIZE / WrathRTTouchLayout.WIDTH;
        return cellWidth >= 3 ? Math.max(1, (int)(cellWidth / 4)) : 0;
    }
    private static int cellX(int cell, int viewportX, int viewportWidth) {
        return viewportX + (int)Math.floor(viewportWidth *
                (WrathRTTouchLayout.STRIP_LEFT + (cell + 0.5f) * WrathRTTouchLayout.STRIP_CELL_SIZE) /
                WrathRTTouchLayout.WIDTH);
    }
}
