package com.winlator.wowmobile.touch;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.SurfaceView;
import java.nio.ByteBuffer;

/** Read only the tiny status row from a presented Surface, away from the GL thread.
 * https://developer.android.com/reference/android/view/PixelCopy
 * No full-screen image or text fields are copied, stored or logged.
 */
public final class WrathRTSurfaceReadback implements WrathRTReadback {
    private static final long CORRUPT_ROW_WINDOW_MS = 30_000;
    private static final int PROBE_ROWS = 3;
    private static final int STARTUP_BAD_SIGNATURE_LIMIT = 3;
    private final SurfaceView source;
    private final Runnable wakeRenderer;
    private final HandlerThread thread = new HandlerThread("WrathRTStatus");
    private final Handler worker;
    private final WrathRTPixelReadback fallback = new WrathRTPixelReadback();
    private volatile Ticket current;
    private volatile boolean closed;
    private int failures, surfaceHeight;
    private int probeRemaining, badStartupSignatures;
    private boolean probeRequiresWorld;
    private long retryAfter, olderCorruptRowAt = -1, lastCorruptRowAt = -1;
    private boolean worldSeen, verifiedGl, lastReadSurface, lastReadProbe;
    // Worker-owned storage. At most one PixelCopy may write it, including after
    // a renderer timeout/resize. A cancelled callback must finish before reuse.
    private Bitmap bitmap;
    private int[] pixels;
    private int bufferWidth;
    private boolean copying;
    private WrathRTBridgeDiagnostics diagnostics;
    private static final class Ticket {
        final int x,y,width;
        final long requestedAt=SystemClock.uptimeMillis();
        long completedAt;
        volatile int[] pixels;
        volatile boolean done;
        Ticket(int x,int y,int width){this.x=x;this.y=y;this.width=width;}
    }
    public WrathRTSurfaceReadback(SurfaceView source) {
        this(source,null);
    }
    public WrathRTSurfaceReadback(SurfaceView source,Runnable wakeRenderer) {
        this.source=source;
        this.wakeRenderer=wakeRenderer;
        thread.start();
        worker=new Handler(thread.getLooper());
    }
    public void setSurfaceHeight(int height){surfaceHeight=height;}
    public void diagnostics(WrathRTBridgeDiagnostics value){diagnostics=value;}
    public boolean pending(){return current!=null || fallback.pending();}
    /** CPU-owned completed Surface data only; never polls the GL fallback. */
    public boolean hasCompletedSurfaceCopy(){
        Ticket ticket=current;
        return !closed && ticket!=null && ticket.done;
    }
    public boolean enabled(){return !closed && (failures<3 || fallback.enabled());}
    public void contextCreated(){
        current=null;failures=0;probeRemaining=0;probeRequiresWorld=false;retryAfter=0;
        clearCorruptRows();
        worldSeen=false;verifiedGl=false;lastReadSurface=false;lastReadProbe=false;
        fallback.contextCreated();
    }
    public void decoded(int reason,boolean world){
        // SUCCESS from PixelCopy only describes the transport. Some drivers
        // deliver a blank/corrupt status row with SUCCESS repeatedly (#384).
        // Confirm the alternative against the same decoder; never invent a
        // heartbeat, reuse stale input, or weaken the two-heartbeat/CRC gates.
        boolean intact=reason==0 || reason==7;
        if (intact && !probeRequiresWorld) {
            worldSeen = world;
            if (!world) clearCorruptRows();
        }
        if(lastReadProbe){
            if (probeRequiresWorld ? reason==0 && world : intact) {
                worldSeen=world;verifiedGl=true;probeRemaining=0;probeRequiresWorld=false;clearCorruptRows();
            }
            else if(--probeRemaining<=0)endProbe();
        } else if (lastReadSurface && !intact && reason != 9) {
            long now = SystemClock.uptimeMillis();
            if (now < retryAfter || !fallback.enabled()) return;
            if (!worldSeen) {
                // A broken Surface path may never have shown the first world
                // heartbeat. Limit the probe during login and keep it only if
                // the normal decoder confirms the world from fresh GL rows.
                badStartupSignatures = reason == WrathRTStatusDecoder.BAD_SIGNATURE ? badStartupSignatures + 1 : 0;
                if (badStartupSignatures >= STARTUP_BAD_SIGNATURE_LIMIT) {
                    probeRemaining=PROBE_ROWS;
                    probeRequiresWorld=true;
                    clearCorruptRows();
                }
                return;
            }
            // #384 can lose a row every few seconds with healthy rows between
            // losses. Test the competing transport without accepting stale input.
            if (olderCorruptRowAt >= 0 && now - olderCorruptRowAt < CORRUPT_ROW_WINDOW_MS) {
                probeRemaining = PROBE_ROWS;
                clearCorruptRows();
            } else {
                olderCorruptRowAt = lastCorruptRowAt;
                lastCorruptRowAt = now;
            }
        }
    }
    private void clearCorruptRows() {
        olderCorruptRowAt = lastCorruptRowAt = -1;
        badStartupSignatures = 0;
    }
    private void endProbe(){
        probeRemaining=0;
        probeRequiresWorld=false;
        clearCorruptRows();
        // Loading/logout may legitimately contain no strip. Probe briefly,
        // then keep the inexpensive Surface path until another bounded retry.
        retryAfter=SystemClock.uptimeMillis()+10000;
    }
    public boolean request(int x,int y,int width){
        if(closed || pending() || width<=0 || width>WrathRTTouchContract.READBACK_MAX_PIXELS)return false;
        lastReadSurface=false;lastReadProbe=false;
        if(probeRemaining>0 && !fallback.enabled())endProbe();
        if(failures>=3 || verifiedGl || probeRemaining>0){
            lastReadProbe=probeRemaining>0;
            boolean queued = fallback.request(x,y,width);
            if (queued || !probeRequiresWorld) return queued;
            // A startup probe is optional. If PBO setup fails, leave login on
            // Surface copy without adding a synchronous GL read.
            endProbe();
            lastReadProbe=false;
        }
        // GLES row coordinates start at the bottom; PixelCopy starts at the top.
        Ticket ticket=new Ticket(x,surfaceHeight-y-1,width);
        current=ticket;
        if(!worker.post(()->copy(ticket))){current=null;failures=3;return fallback.request(x,y,width);}
        lastReadSurface=true;
        return true;
    }
    private void copy(Ticket ticket){
        if(closed || current!=ticket || ticket.done || copying)return;
        if(bitmap==null || bufferWidth!=ticket.width){
            releaseBuffer();
            bitmap=Bitmap.createBitmap(ticket.width,1,Bitmap.Config.ARGB_8888);
            pixels=new int[ticket.width];
            bufferWidth=ticket.width;
        }
        copying=true;
        if(diagnostics!=null)diagnostics.surfaceStarted(ticket.requestedAt);
        try {
            PixelCopy.request(source,new Rect(ticket.x,ticket.y,ticket.x+ticket.width,ticket.y+1),
                    bitmap,status->complete(ticket,status),worker);
        }
        catch(IllegalArgumentException exception){complete(ticket,PixelCopy.ERROR_UNKNOWN);}
    }
    private void complete(Ticket ticket,int status){
        if(diagnostics!=null)diagnostics.surfaceCompleted(status,SystemClock.uptimeMillis());
        try {
            if(!closed && current==ticket){
                if(status==PixelCopy.SUCCESS){
                    bitmap.getPixels(pixels,0,ticket.width,0,0,ticket.width,1);
                    ticket.pixels=pixels;
                }
                // Volatile publication makes the array visible to poll(). The
                // GL thread consumes it before requesting another status row.
                ticket.completedAt=SystemClock.uptimeMillis();
                ticket.done=true;
            }
        }
        finally {
            copying=false;
            if(closed)stopWorker();
            else {
                Ticket next=current;
                if(next!=null && next!=ticket)copy(next);
            }
        }
        // Wake the status consumer on its GL thread. The caller may queue a
        // CPU-only status event rather than render the same game frame again.
        // Retired/context-lost tickets must not wake a new session.
        if(!closed && current==ticket && ticket.done && wakeRenderer!=null)
            wakeRenderer.run();
    }
    private void releaseBuffer(){
        if(bitmap!=null)bitmap.recycle();
        bitmap=null;pixels=null;bufferWidth=0;
    }
    private void stopWorker(){
        if(copying)return; // PixelCopy still owns the destination until callback.
        releaseBuffer();
        thread.quitSafely();
    }
    public int poll(ByteBuffer destination){
        if(fallback.pending()){
            int result=fallback.poll(destination);
            if(result==FAILED && lastReadProbe)endProbe();
            return result;
        }
        Ticket ticket=current;
        if(ticket==null)return FAILED;
        if(!ticket.done)return PENDING;
        current=null;
        if(ticket.pixels==null){failures++;return FAILED;}
        failures=0;
        destination.clear();
        for(int pixel:ticket.pixels){
            destination.put((byte)(pixel>>16));destination.put((byte)(pixel>>8));
            destination.put((byte)pixel);destination.put((byte)255);
        }
        destination.flip();
        return READY;
    }
    public void cancel(){current=null;fallback.cancel();}
    public void timeout(){
        Ticket ticket=current;
        if(ticket!=null){
            // Retire the ticket, but retain PixelCopy's destination until its callback.
            current=null;
            // A paused renderer may consume a promptly completed copy too late.
            // Reject its stale state without blaming the Surface transport.
            boolean timely=ticket.done && ticket.pixels!=null &&
                    ticket.completedAt-ticket.requestedAt<=500;
            failures=timely?0:Math.min(3,failures+1);
        }
        else if(fallback.pending()){
            fallback.timeout();
            if(lastReadProbe)endProbe();
        }
    }
    public void close(){closed=true;current=null;worker.post(this::stopWorker);}
}
