package com.winlator.wowmobile.dualdisplay;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import com.winlator.renderer.DualHudReadback;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Live guest HUD pixels and explicit input, sharing one bounded capture lease. */
public final class DualHudView extends View {
    public static final long MAX_FRAME_AGE_MS = 1500;
    public interface Sink {
        void click(int x, int y);
        void scroll(int x, int y, int ticks);
    }
    private final Sink sink;
    private final BooleanSupplier inputReady;
    private final Consumer<Boolean> acknowledgement;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF target = new RectF();
    private final int[] marker = new int[16];
    private final int slop;
    private final float scrollStep;
    private DualHudReadback.Frame frame;
    private DualHudGeometry geometry;
    private long newestGeneration = -1, newestSequence = -1, gestureGeneration;
    private boolean acknowledged, moved;
    private int pointer = -1;
    private float downX, downY, lastY, scrollRemainder;
    private final Runnable expiry = () -> {
        if (!fresh(SystemClock.uptimeMillis())) clearFrame();
    };

    public DualHudView(Context context, Sink sink, BooleanSupplier inputReady,
            Consumer<Boolean> acknowledgement) {
        super(context);
        if (sink == null || inputReady == null || acknowledgement == null)
            throw new IllegalArgumentException("HUD input and acknowledgement are required");
        this.sink = sink;
        this.inputReady = inputReady;
        this.acknowledgement = acknowledgement;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        scrollStep = Math.max(1,24 * getResources().getDisplayMetrics().density);
        setContentDescription(com.winlator.wowmobile.ImitoLanguage.label(context,"Live game HUD. Tap to interact; drag vertically to scroll."));
        setBackgroundColor(0xff211b13);
        setFocusable(false);
        // Rasterise before returning the source lease to the pool. Hardware
        // display lists could otherwise read a reused Bitmap on RenderThread.
        setLayerType(View.LAYER_TYPE_SOFTWARE,null);
    }

    /** UI thread. Ownership transfers to this view, including for rejected frames. */
    public void acceptFrame(DualHudReadback.Frame incoming, DualHudGeometry bounds) {
        if (incoming == frame && incoming != null) return;
        long now = SystemClock.uptimeMillis();
        if (incoming == null || bounds == null) {
            if (incoming != null) incoming.release();
            clearFrame();return;
        }
        if (!isAttachedToWindow() || !isShown() || !incoming.isCurrent() ||
                incoming.capturedAtMs() < 0 || incoming.capturedAtMs() > now || now - incoming.capturedAtMs() > MAX_FRAME_AGE_MS ||
                incoming.generation() < newestGeneration ||
                (incoming.generation() == newestGeneration && incoming.sequence() <= newestSequence)) {
            incoming.release();
            if (!fresh(now)) clearFrame();
            return;
        }
        newestGeneration = incoming.generation(); newestSequence = incoming.sequence();
        Bitmap bitmap = incoming.bitmap();
        if (bitmap == null || bitmap.isRecycled() || incoming.width() < 32 || incoming.height() < 4) {
            incoming.release();clearFrame();return;
        }
        for (int i=0;i<marker.length;i++) marker[i]=bitmap.getPixel(
                DualHudGeometry.markerX(i,incoming.width()),DualHudGeometry.markerY(incoming.height()));
        if (DualHudGeometry.markerState(marker) != 2 || !incoming.isCurrent()) {
            incoming.release();clearFrame();return;
        }
        if (frame == null || incoming.generation() != frame.generation() ||
                geometry == null || !bounds.hud.sameBounds(geometry.hud)) cancelGesture();
        DualHudReadback.Frame previous = frame;
        frame = incoming; geometry = bounds;
        newestGeneration = incoming.generation(); newestSequence = incoming.sequence();
        // Canvas filtering can sample just outside its source rectangle. Leave
        // one additional readback row between visible pixels and the beacon;
        // marker validation above still reads the unchanged protocol strip.
        int top=Math.min(incoming.height()-1,DualHudGeometry.contentTop(incoming.height())+1);
        source.set(0,top,incoming.width(),incoming.height());
        fit();
        if (previous != null) previous.release();
        removeCallbacks(expiry);
        postDelayed(expiry,Math.max(1,MAX_FRAME_AGE_MS - (now-incoming.capturedAtMs()) + 1));
        acknowledge(true);invalidate();
    }

    public void clearFrame() {
        removeCallbacks(expiry);cancelGesture();
        DualHudReadback.Frame previous = frame;
        frame = null;geometry = null;target.setEmpty();
        if (previous != null) previous.release();
        acknowledge(false);invalidate();
    }

    /** Call before switching capture sources; generations are local to a readback owner. */
    public void resetSource() {
        clearFrame();newestGeneration = newestSequence = -1;
    }

    private void acknowledge(boolean value) {
        if (acknowledged == value) return;
        acknowledged = value;acknowledgement.accept(value);
    }
    private boolean fresh(long now) {
        return frame != null && frame.isCurrent() && now >= frame.capturedAtMs() &&
                now-frame.capturedAtMs() <= MAX_FRAME_AGE_MS;
    }
    private void fit() {
        if (frame == null || getWidth() <= 0 || getHeight() <= 0 || source.height() <= 0) {
            target.setEmpty();return;
        }
        float scale=Math.min(getWidth()/(float)source.width(),getHeight()/(float)source.height());
        float w=source.width()*scale,h=source.height()*scale;
        target.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh) {
        super.onSizeChanged(w,h,oldw,oldh);cancelGesture();fit();
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!fresh(SystemClock.uptimeMillis())) { if(frame!=null)clearFrame();return; }
        if (!target.isEmpty()) canvas.drawBitmap(frame.bitmap(),source,target,paint);
    }
    private void cancelGesture(){pointer=-1;moved=false;scrollRemainder=0;}
    private boolean canInput() {
        if (!fresh(SystemClock.uptimeMillis())) {clearFrame();return false;}
        return isShown() && inputReady.getAsBoolean();
    }
    // Map the very same source rectangle used by drawBitmap back to the guest.
    // Readback dimensions are rounded during downscaling, so a separately
    // computed guest-side 2% inset would drift from the displayed pixels.
    private int guestX(float x){
        float captured=source.left+(x-target.left)/target.width()*source.width();
        return geometry.hud.pointerX(captured/frame.width());
    }
    private int guestY(float y){
        float captured=source.top+(y-target.top)/target.height()*source.height();
        return geometry.hud.pointerY(captured/frame.height());
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_POINTER_DOWN ||
                action==MotionEvent.ACTION_POINTER_UP){cancelGesture();return true;}
        if(!canInput()){cancelGesture();return true;}
        if(action==MotionEvent.ACTION_DOWN){
            cancelGesture();
            if(event.getPointerCount()!=1 || !target.contains(event.getX(),event.getY()))return true;
            pointer=event.getPointerId(0);gestureGeneration=frame.generation();
            downX=event.getX();downY=lastY=event.getY();return true;
        }
        int index=event.findPointerIndex(pointer);
        if(pointer<0 || index<0 || event.getPointerCount()!=1 || gestureGeneration!=frame.generation()) {
            cancelGesture();return true;
        }
        float x=event.getX(index),y=event.getY(index);
        if(!target.contains(x,y)){cancelGesture();return true;}
        if(Math.hypot(x-downX,y-downY)>slop)moved=true;
        if(action==MotionEvent.ACTION_MOVE){
            if(moved){
                scrollRemainder+=y-lastY;
                int ticks=(int)(scrollRemainder/scrollStep);
                if(ticks!=0){
                    sink.scroll(guestX(x),guestY(y),-Math.max(-6,Math.min(6,ticks)));
                    scrollRemainder-=ticks*scrollStep;
                }
            }
            lastY=y;
        }else if(action==MotionEvent.ACTION_UP){
            if(!moved && (event.getFlags()&MotionEvent.FLAG_CANCELED)==0) {
                sink.click(guestX(x),guestY(y));performClick();
            }
            cancelGesture();
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
    @Override protected void onDetachedFromWindow(){clearFrame();super.onDetachedFromWindow();}
    @Override protected void onVisibilityChanged(View changedView,int visibility){
        super.onVisibilityChanged(changedView,visibility);
        // View construction may call this before the fields are initialised.
        if(marker!=null && !isShown())clearFrame();
    }
}
