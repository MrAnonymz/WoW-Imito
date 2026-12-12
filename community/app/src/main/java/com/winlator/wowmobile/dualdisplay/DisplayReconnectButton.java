package com.winlator.wowmobile.dualdisplay;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import com.winlator.wowmobile.touch.WrathRTKeyboardPlacement;

/** Session-local way back to the display chooser after Cancel, Disconnect or failed launch. */
final class DisplayReconnectButton extends ImageButton {
    private final FrameLayout overlay;
    private final WrathRTKeyboardPlacement position = new WrathRTKeyboardPlacement();
    private final int size, margin, slop;
    private final ViewTreeObserver.OnGlobalLayoutListener layoutListener = this::refresh;
    private boolean available, movedByUser, dragging, canceled;
    private int pointer = -1;
    private float downX, downY, startX, startY;

    DisplayReconnectButton(Context context, FrameLayout overlay, Runnable choose) {
        super(context); this.overlay = overlay;
        float density = getResources().getDisplayMetrics().density;
        size = Math.round(48 * density); margin = Math.round(8 * density);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setImageResource(com.winlator.R.drawable.icon_active_windows);
        setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        setImageTintList(ColorStateList.valueOf(0xffe7c77e));
        setContentDescription(com.winlator.wowmobile.ImitoLanguage.label(context,"Displays"));
        setTooltipText(com.winlator.wowmobile.ImitoLanguage.label(context,"Choose a second screen. Drag to move."));
        setFocusable(false);
        int padding = Math.round(12 * density);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xe618202c); background.setCornerRadius(8*density);
        background.setStroke(Math.max(1,Math.round(density)),0xffb29a65);
        // Keep the accessible 48dp touch target, with a quieter 40dp visible control.
        setBackground(new InsetDrawable(background,Math.round(4*density)));
        setPadding(padding,padding,padding,padding);
        setVisibility(GONE);
        setOnClickListener(v -> { if (available) choose.run(); });
        overlay.addView(this,new FrameLayout.LayoutParams(size,size,Gravity.TOP|Gravity.LEFT));
    }

    void available(boolean value) { available=value;refresh(); }

    private void refresh() {
        WindowInsets insets=getRootWindowInsets();
        boolean visible=available && isAttachedToWindow() && overlay.getWidth()>=size &&
                overlay.getHeight()>=size && (insets==null || !insets.isVisible(WindowInsets.Type.ime()));
        int target=visible?VISIBLE:GONE;
        if(getVisibility()!=target){
            if(!visible){pointer=-1;canceled=true;setPressed(false);}
            setVisibility(target);
        }
        if(!visible)return;
        Insets safe=insets==null?Insets.NONE:insets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        position.bounds(safe.left+margin,safe.top+margin,
                overlay.getWidth()-safe.right-margin,overlay.getHeight()-safe.bottom-margin,size);
        if(!movedByUser){
            // Anchor beside the top-left keyboard, including after a rotation.
            float left=safe.left+margin,top=safe.top+margin;
            boolean beside=left+2*size+margin<=overlay.getWidth()-safe.right-margin;
            position.move(beside?left+size+margin:left,beside?top:top+size+margin);
        }
        place();
    }

    private void place(){if(getX()!=position.x())setX(position.x());if(getY()!=position.y())setY(position.y());}

    @Override public boolean onTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            pointer=event.getPointerId(0);downX=event.getRawX();downY=event.getRawY();
            startX=getX();startY=getY();dragging=canceled=false;setPressed(true);return true;
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN){canceled=true;setPressed(false);}
        int index=event.findPointerIndex(pointer);
        if(action==MotionEvent.ACTION_MOVE && index>=0 && !canceled){
            float dx=event.getRawX(index)-downX,dy=event.getRawY(index)-downY;
            if(Math.hypot(dx,dy)>slop)dragging=true;
            if(dragging){movedByUser=true;setPressed(false);position.move(startX+dx,startY+dy);place();}
        }
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
            boolean click=action==MotionEvent.ACTION_UP && pointer>=0 && index>=0 &&
                    !dragging && !canceled && (event.getFlags()&MotionEvent.FLAG_CANCELED)==0;
            pointer=-1;setPressed(false);if(click)performClick();
        }
        return true; // Never pass this host control's gesture into the game.
    }

    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();overlay.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);refresh();
    }
    @Override protected void onDetachedFromWindow(){
        if(overlay.getViewTreeObserver().isAlive())overlay.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
        pointer=-1;super.onDetachedFromWindow();
    }
    void close(){available(false);overlay.removeView(this);}
}
