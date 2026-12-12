package com.winlator.wowmobile.dualdisplay;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;

/** Non-exported host on a user-selected display. No independent game/session. */
public class DualDisplayActivity extends Activity {
    private DualDisplayController controller;
    private boolean fullscreenRequested;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        String key=getIntent().getStringExtra(DualDisplayController.EXTRA_SESSION);
        controller=DualDisplayController.session(key);
        if(controller==null || !controller.attach(this,key)){
            controller=null;finishAndRemoveTask();
        }
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused)DualDisplayController.hideBars(getWindow());
        if(controller!=null)controller.panelFocus(focused);
    }
    @Override protected void onResume(){
        super.onResume();
        if(controller!=null)DualDisplayController.prepareWindow(getWindow());
    }
    @Override public void onTopResumedActivityChanged(boolean top){
        super.onTopResumedActivityChanged(top);
        // User selected this panel as fullscreen controls. Desktop shells can
        // otherwise open it as a freeform window where bars cannot be hidden.
        if(top && controller!=null && !fullscreenRequested && isInMultiWindowMode()
                && android.os.Build.VERSION.SDK_INT>=34){
            fullscreenRequested=true;
            requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER,null);
        }
    }
    @Override public void onMultiWindowModeChanged(boolean multi,android.content.res.Configuration configuration){
        super.onMultiWindowModeChanged(multi,configuration);
        if(!multi)DualDisplayController.hideBars(getWindow());
    }
    @Override protected void onPause(){
        if(controller!=null)controller.panelFocus(false);
        super.onPause();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);
        if(controller!=null)controller.panelConfiguration(this);
    }
    @Override protected void onStop(){
        super.onStop();
        if(!isChangingConfigurations())finishAndRemoveTask();
    }
    @Override protected void onDestroy(){
        if(controller!=null){controller.detached(this);controller=null;}
        super.onDestroy();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        return controller!=null && controller.panelKey(event);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){
        return controller!=null && controller.panelMotion(event) || super.dispatchGenericMotionEvent(event);
    }
}
