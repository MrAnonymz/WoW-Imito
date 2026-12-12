package com.winlator.wowmobile.dualdisplay;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import com.winlator.xserver.XServer;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Measures the selected real companion window before planning a guest canvas. */
public final class DualDisplayPreparation {
    private static final String EXTRA = "imito_panel_preparation", HANDLED = "imito_panel_choice_handled";
    private static final HashMap<String,WeakReference<DualDisplayPreparation>> PENDING = new HashMap<>();
    private final String token = UUID.randomUUID().toString();
    private final WeakReference<Activity> owner;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DualDisplayController controller;
    private Consumer<Selection> continuation;
    private View measuredView;
    private Selection selection;
    private int width, height;
    private boolean completed, cancelled, adopted, attempted;
    private final Runnable settle = this::settled;
    private final Runnable deadline = this::withoutDisplay;
    private final Runnable abandoned = this::cancel;

    /** Values only: safe to pass into background client preparation. */
    public static final class Selection {
        public final int displayId, contentWidth, contentHeight;
        Selection(int displayId,int width,int height) {
            this.displayId=displayId;contentWidth=width;contentHeight=height;
        }
    }

    private DualDisplayPreparation(Activity activity,Consumer<Selection> continuation) {
        owner=new WeakReference<>(activity);this.continuation=continuation;
        controller=DualDisplayController.forPreparation(activity,this);
    }
    public static DualDisplayPreparation start(Activity activity,Consumer<Selection> continuation) {
        DualDisplayPreparation preparation=new DualDisplayPreparation(activity,continuation);
        // The caller first stores its cancellation handle, including on the no-op path.
        preparation.handler.post(()->{
            if(preparation.cancelled)return;
            Activity host=preparation.owner.get();
            if(host==null || host.isFinishing() || host.isDestroyed()){preparation.cancel();return;}
            if(!preparation.controller.beginPreparation())preparation.withoutDisplay();
        });
        return preparation;
    }
    void offered(){attempted=true;}
    void waitingForWindow(){
        if(completed || cancelled)return;
        handler.removeCallbacks(deadline);handler.postDelayed(deadline,10000);
    }
    void measured(View view){
        if(completed || cancelled || view==null || !view.isAttachedToWindow() ||
                view.getWidth()<64 || view.getHeight()<64)return;
        if(measuredView==view && width==view.getWidth() && height==view.getHeight())return;
        measuredView=view;width=view.getWidth();height=view.getHeight();
        handler.removeCallbacks(settle);handler.postDelayed(settle,120);
    }
    private void settled(){
        if(completed || cancelled || controller==null)return;
        Activity activity=owner.get();
        if(activity==null || activity.isFinishing() || activity.isDestroyed()){cancel();return;}
        View view=measuredView;
        if(view==null || !view.isAttachedToWindow() || view.getWidth()!=width || view.getHeight()!=height)return;
        if(!activity.hasWindowFocus() && !controller.hasPanelWindowFocus()){
            handler.postDelayed(settle,120);return; // Bound by the window-creation deadline.
        }
        int display=controller.preparedDisplay();
        if(display<0){withoutDisplay();return;}
        selection=new Selection(display,width,height);completed=true;
        handler.removeCallbacks(deadline);measuredView=null;
        PENDING.put(token,new WeakReference<>(this));
        Consumer<Selection> callback=continuation;continuation=null;
        if(callback!=null)callback.accept(selection);
    }
    /** Explicit chooser Cancel/failure continues the original single-screen launch. */
    void withoutDisplay(){
        if(completed || cancelled)return;
        completed=true;handler.removeCallbacks(settle);handler.removeCallbacks(deadline);measuredView=null;
        closeController();
        Consumer<Selection> callback=continuation;continuation=null;
        if(callback!=null)handler.post(()->{
            Activity activity=owner.get();
            if(!cancelled && activity!=null && !activity.isFinishing() && !activity.isDestroyed())callback.accept(null);
        });
    }
    void lostWindow(){if(!completed)withoutDisplay();else cancel();}
    public boolean isCancelled(){return cancelled;}
    public boolean hasPanelWindowFocus(){return controller!=null && controller.hasPanelWindowFocus();}
    public boolean belongsToPanelFocus(){return !cancelled && !adopted && hasPanelWindowFocus();}

    /** A short-lived, process-local token; no Android objects cross the launch boundary. */
    public void handoff(Intent intent){
        if(attempted)intent.putExtra(HANDLED,true);
        if(!cancelled && completed && selection!=null && controller!=null){
            intent.putExtra(EXTRA,token);
            handler.removeCallbacks(abandoned);handler.postDelayed(abandoned,30000);
        }
    }
    public static DualDisplayController adopt(Activity activity,XServer server,BooleanSupplier ready,Runnable focusChanged) {
        String token=activity.getIntent().getStringExtra(EXTRA);
        WeakReference<DualDisplayPreparation> reference=token==null?null:PENDING.remove(token);
        DualDisplayPreparation preparation=reference==null?null:reference.get();
        if(preparation!=null && !preparation.cancelled && !preparation.adopted && preparation.controller!=null &&
                preparation.selection!=null && preparation.controller.preparedDisplay()==preparation.selection.displayId){
            DualDisplayController controller=preparation.controller;
            preparation.adopted=true;preparation.controller=null;preparation.measuredView=null;
            preparation.owner.clear();
            preparation.handler.removeCallbacks(preparation.settle);
            preparation.handler.removeCallbacks(preparation.deadline);
            preparation.handler.removeCallbacks(preparation.abandoned);
            controller.adoptPrepared(activity,server,ready,focusChanged,preparation.selection);
            return controller;
        }
        if(preparation!=null)preparation.cancel();
        DualDisplayController controller=new DualDisplayController(activity,server,ready,focusChanged);
        if(activity.getIntent().getBooleanExtra(HANDLED,false))controller.choiceHandled();
        return controller;
    }
    public void cancel(){
        if(cancelled || adopted)return;
        cancelled=true;continuation=null;measuredView=null;
        handler.removeCallbacks(settle);handler.removeCallbacks(deadline);handler.removeCallbacks(abandoned);
        PENDING.remove(token);closeController();
    }
    private void closeController(){
        DualDisplayController previous=controller;controller=null;
        if(previous!=null){previous.detachPreparation(this);previous.close();}
    }
}
