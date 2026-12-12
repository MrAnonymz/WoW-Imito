package com.winlator.wowmobile.dualdisplay;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.Presentation;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.preference.PreferenceManager;
import com.winlator.wowmobile.PublicTheme;
import com.winlator.wowmobile.ImitoLanguage;
import com.winlator.renderer.GLRenderer;
import com.winlator.xserver.Pointer;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XServer;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** One renderer, optional live HUD and capability-selected controls; no model whitelist. */
public final class DualDisplayController implements DisplayManager.DisplayListener {
    public static final String PREF_ENABLED = "imito_second_screen";
    static final String EXTRA_SESSION = "imito_panel_session", EXTRA_DISPLAY = "imito_panel_display";
    // Each game process owns its own registry. Nothing is persisted or exported.
    private static final HashMap<String,WeakReference<DualDisplayController>> SESSIONS=new HashMap<>();
    private Activity activity;
    private XServer server;
    private BooleanSupplier targetsReady;
    private Runnable sessionFocusChanged;
    private DisplayManager displays;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private PanelContent content;
    private PanelPresentation presentation;
    private DualDisplayActivity panelActivity;
    private AlertDialog chooser;
    private boolean resumed, game, closed, registered;
    private final DisplayOfferState offers = new DisplayOfferState();
    private DisplayReconnectButton reconnect;
    private DualHudSession hudSession;
    private DualDisplayPreparation preparation;
    private boolean preparing, preparedBoundsChanged;
    private int preparedWidth,preparedHeight;
    private Boolean pendingDock;
    private final Runnable dockPoll = this::flushDock;
    private int selected = -1;
    private String sessionKey, currentPage="HUD";
    private final Runnable launchTimeout=()->{
        if(sessionKey!=null && panelActivity==null){clearLaunch();showPresentation();}
    };

    public static boolean enabled(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(PREF_ENABLED,false);
    }
    public static boolean isPanelTask(Context context,Intent root){
        android.content.ComponentName component=root==null?null:root.getComponent();
        return component!=null && DualDisplayPolicy.isControlsTask(context.getPackageName(),
                component.getPackageName(),component.getClassName());
    }
    public static String addonConfig(Context c,String table) {
        return "\n"+table+".secondScreen = "+enabled(c)+"\n";
    }
    public DualDisplayController(Activity a,XServer s,BooleanSupplier ready,Runnable focusChanged) {
        this(a,s,ready,focusChanged,false);
    }
    private DualDisplayController(Activity a,XServer s,BooleanSupplier ready,Runnable focusChanged,boolean preparing) {
        this.preparing=preparing;
        activity=a;server=s;targetsReady=ready;sessionFocusChanged=focusChanged;
        displays=a.getSystemService(DisplayManager.class);
        if(enabled(a) && displays!=null){
            displays.registerDisplayListener(this,handler);registered=true;
            View root=a.findViewById(android.R.id.content);
            if(!preparing && root instanceof android.widget.FrameLayout)
                reconnect=new DisplayReconnectButton(a,(android.widget.FrameLayout)root,this::choose);
        }
    }
    static DualDisplayController forPreparation(Activity activity,DualDisplayPreparation preparation){
        DualDisplayController controller=new DualDisplayController(activity,null,()->false,()->{},true);
        controller.preparation=preparation;return controller;
    }
    boolean beginPreparation(){
        if(closed || !registered || screens().isEmpty())return false;
        resumed=true;choose();return chooser!=null;
    }
    int preparedDisplay(){return !closed && content!=null && chosen()!=null ? selected : -1;}
    void detachPreparation(DualDisplayPreparation value){if(preparation==value)preparation=null;}
    void choiceHandled(){offers.offered();}
    void adoptPrepared(Activity owner,XServer runtime,BooleanSupplier ready,Runnable focusChanged,
                       DualDisplayPreparation.Selection selection){
        handler.removeCallbacks(sessionFocusChanged);
        if(reconnect!=null){reconnect.close();reconnect=null;}
        if(registered){displays.unregisterDisplayListener(this);registered=false;}
        activity=owner;server=runtime;targetsReady=ready;sessionFocusChanged=focusChanged;
        displays=owner.getSystemService(DisplayManager.class);
        if(enabled(owner) && displays!=null){displays.registerDisplayListener(this,handler);registered=true;}
        preparation=null;preparing=false;resumed=false;game=false;
        preparedWidth=selection.contentWidth;preparedHeight=selection.contentHeight;
        offers.offered();
    }
    public boolean preparedBoundsChanged(){return preparedBoundsChanged;}
    public void gameAvailable(boolean available) {
        game=available;if(!available)dismissPanel();else offer();updateHudSource();refreshReconnect();
    }
    public void resume(){resumed=true;updateHudSource();offer();refreshReconnect();}
    public void pause(){resumed=false;dismissChooser();dismissPanel();updateHudSource();refreshReconnect();}

    /** Only a launch-prepared, independently validated canvas can enable capture. */
    public void configureHud(GLRenderer renderer,DualHudLaunch.Layout layout){
        if(closed)return;
        if(hudSession!=null){hudSession.close();hudSession=null;}
        if(registered && renderer!=null && layout!=null)
            hudSession=new DualHudSession(renderer,layout.mainFraction(),layout::matches,new DualHudSession.DockSink(){
                @Override public void request(boolean wanted){requestDock(wanted);}
                @Override public boolean replay(boolean wanted){return replayDock(wanted);}
                @Override public void acknowledged(){pendingDock=null;handler.removeCallbacks(dockPoll);}
            });
        updateHudSource();
        if(content!=null)content.page(currentPage);
    }
    private void updateHudSource(){
        if(hudSession!=null)hudSession.setSourceAvailable(active());
        handler.removeCallbacks(dockPoll);
        if(active()){
            flushDock();
            // A measured preflight window can already be attached when the
            // game creates its HUD source, before resume/gameAvailable. Retry
            // that guarded attachment when activation changes; Session.attach
            // is idempotent for the same view and never repeats the dock key.
            if(content!=null)content.attachHudWhenReady();
        }
    }
    private void requestDock(boolean wanted){pendingDock=wanted;flushDock();}
    private boolean replayDock(boolean wanted){
        // Called only for a fresh validated beacon that disagrees with the live
        // session intent. Never queue replay input through a later Lua reload.
        if(!active() || pendingDock!=null || !targetsReady.getAsBoolean())return false;
        return server.tryInjectPanelKey(wanted?XKeycode.KEY_9:XKeycode.KEY_0,0,
                XKeycode.KEY_CTRL_L,XKeycode.KEY_ALT_L,XKeycode.KEY_SHIFT_L);
    }
    private void flushDock(){
        handler.removeCallbacks(dockPoll);
        if(!active() || pendingDock==null)return;
        if(!targetsReady.getAsBoolean()){handler.postDelayed(dockPoll,250);return;}
        boolean wanted=pendingDock;
        if(server.tryInjectPanelKey(wanted?XKeycode.KEY_9:XKeycode.KEY_0,0,
                XKeycode.KEY_CTRL_L,XKeycode.KEY_ALT_L,XKeycode.KEY_SHIFT_L))pendingDock=null;
        else handler.postDelayed(dockPoll,250);
    }
    private void detachHud(){if(hudSession!=null)hudSession.detach();}
    public void focus(boolean focused){
        if(closed)return;
        if(!focused)release();
        else if(panelActivity!=null)hideBars(panelActivity.getWindow());
        else if(presentation!=null)hideBars(presentation.getWindow());
        notifyFocus();refreshReconnect();
    }
    private void notifyFocus(){handler.removeCallbacks(sessionFocusChanged);if(!closed)handler.post(sessionFocusChanged);}
    public void close(){
        closed=true;pause();handler.removeCallbacks(sessionFocusChanged);
        if(hudSession!=null){hudSession.close();hudSession=null;}
        pendingDock=null;handler.removeCallbacks(dockPoll);
        if(reconnect!=null){reconnect.close();reconnect=null;}
        if(registered){displays.unregisterDisplayListener(this);registered=false;}
    }
    private boolean active(){return !closed && resumed && (game || preparing) && !activity.isFinishing() && !activity.isDestroyed();}
    boolean hasPanelWindowFocus(){
        return panelActivity!=null && panelActivity.hasWindowFocus()
                && panelActivity.getDisplay()!=null && panelActivity.getDisplay().getDisplayId()==selected
                || presentation!=null && presentation.getWindow().getDecorView().hasWindowFocus();
    }
    public boolean hasSessionFocus(){
        return !preparing && server!=null && active() && DualDisplayPolicy.acceptsInput(resumed,
                activity.hasWindowFocus(),hasPanelWindowFocus(),content!=null);
    }
    private boolean input(){return !preparing && server!=null && hasSessionFocus();}
    private Intent panelIntent(){
        // Forever uses its own process; its companion must share the same live X server.
        Class<?> host=activity instanceof com.winlator.wowmobile.official.ForeverActivity
                ? ForeverDualDisplayActivity.class : DualDisplayActivity.class;
        return new Intent(activity,host).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
    }
    private boolean canStart(Display display){
        if(!activity.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS))return false;
        ActivityManager manager=activity.getSystemService(ActivityManager.class);
        try{return manager!=null && manager.isActivityStartAllowedOnDisplay(activity,display.getDisplayId(),panelIntent());}
        catch(SecurityException | IllegalArgumentException unavailable){return false;}
    }
    private boolean usable(Display display){
        Display primary=activity.getDisplay();
        if(display==null || primary==null)return false;
        DualDisplayPolicy.Screen candidate=new DualDisplayPolicy.Screen(display.getDisplayId(),
                display.isValid() && display.getState()!=Display.STATE_OFF,
                (display.getFlags()&Display.FLAG_PRESENTATION)!=0,canStart(display));
        return DualDisplayPolicy.select(registered,primary.getDisplayId(),candidate.id,
                new DualDisplayPolicy.Screen[]{candidate})>=0;
    }
    private ArrayList<Display> screens(){
        ArrayList<Display> result=new ArrayList<>();
        if(displays!=null)for(Display display:displays.getDisplays())if(usable(display))result.add(display);
        return result;
    }
    private Display chosen(){Display screen=selected>=0 && displays!=null?displays.getDisplay(selected):null;return usable(screen)?screen:null;}
    private void refreshReconnect(){
        if(preparing)return;
        if(registered && !closed && resumed){
            View root=activity.findViewById(android.R.id.content);
            if(root instanceof android.widget.FrameLayout && (reconnect==null || reconnect.getParent()!=root)){
                if(reconnect!=null)reconnect.close();
                reconnect=new DisplayReconnectButton(activity,(android.widget.FrameLayout)root,this::choose);
            }
        }
        if(reconnect!=null)reconnect.available(registered && active() &&
                offers.reconnect(!screens().isEmpty(),content!=null,sessionKey!=null,chooser!=null));
    }
    private void offer(){
        if(!registered || !active() || content!=null || sessionKey!=null || chooser!=null)return;
        if(selected>=0){if(chosen()!=null)showPanel();else selected=-1;}
        if(offers.automatic(!screens().isEmpty(),content!=null,sessionKey!=null,chooser!=null))choose();
    }
    public void choose(){
        if(!registered || !active() || chooser!=null)return;
        ArrayList<Integer> ids=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
        for(Display display:screens()){
            android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();display.getRealMetrics(metrics);
            ids.add(display.getDisplayId());labels.add(ImitoLanguage.format(activity,"Display %d (%d x %d)",ids.size(),metrics.widthPixels,metrics.heightPixels));
        }
        if(ids.isEmpty()){refreshReconnect();return;}
        offers.offered();
        if(preparation!=null)preparation.offered();
        // The chooser belongs to the focused app window, including on a second display.
        Context owner=panelActivity!=null ? panelActivity : activity;
        chooser=PublicTheme.dialog(owner).setTitle(ImitoLanguage.label(owner,"Second screen"))
                .setItems(labels.toArray(new String[0]),(dialog,which)->{
                    dismissPanel();selected=ids.get(which);handler.post(this::showPanel);
                }).setNegativeButton(ImitoLanguage.label(owner,"Cancel"),null)
                .setNeutralButton(ImitoLanguage.label(owner,"Disconnect"),(dialog,which)->{selected=-1;dismissPanel();}).create();
        chooser.setOnDismissListener(dialog->{
            chooser=null;
            if(preparation!=null && selected<0)preparation.withoutDisplay();
            refreshReconnect();
        });chooser.show();refreshReconnect();
    }
    private void showPanel(){
        Display screen=chosen();if(!active() || screen==null || content!=null || sessionKey!=null)return;
        if(preparation!=null)preparation.waitingForWindow();
        if(canStart(screen)){
            sessionKey=UUID.randomUUID().toString();SESSIONS.put(sessionKey,new WeakReference<>(this));
            refreshReconnect();
            Intent intent=panelIntent().putExtra(EXTRA_SESSION,sessionKey).putExtra(EXTRA_DISPLAY,selected);
            try{
                // Empty launch bounds also request fullscreen on desktop shells
                // such as DeX; normal secondary-display hosts ignore this hint.
                activity.startActivity(intent,ActivityOptions.makeBasic().setLaunchDisplayId(selected)
                        .setLaunchBounds(new android.graphics.Rect()).toBundle());
                handler.postDelayed(launchTimeout,5000);return;
            }catch(SecurityException | IllegalArgumentException | android.content.ActivityNotFoundException unavailable){clearLaunch();}
        }
        showPresentation();
    }
    private void showPresentation(){
        Display screen=chosen();if(!active() || content!=null || screen==null)return;
        if((screen.getFlags()&Display.FLAG_PRESENTATION)!=0){
            PanelPresentation candidate=new PanelPresentation(screen);presentation=candidate;
            candidate.setOnDismissListener(dialog->{if(presentation==candidate){release();detachHud();presentation=null;content=null;notifyFocus();refreshReconnect();if(preparation!=null)preparation.lostWindow();}});
            try{candidate.show();refreshReconnect();return;}
            catch(WindowManager.InvalidDisplayException | SecurityException unavailable){detachHud();presentation=null;content=null;}
        }
        selected=-1;release();refreshReconnect();Toast.makeText(activity,ImitoLanguage.label(activity,"Android could not open controls on this display. The game remains on its current screen."),Toast.LENGTH_LONG).show();
        if(preparation!=null)preparation.withoutDisplay();
    }
    private void clearLaunch(){
        handler.removeCallbacks(launchTimeout);if(sessionKey!=null)SESSIONS.remove(sessionKey);sessionKey=null;
    }
    static DualDisplayController session(String key){WeakReference<DualDisplayController> ref=SESSIONS.get(key);return ref==null?null:ref.get();}
    boolean attach(DualDisplayActivity host,String key){
        Display display=host.getDisplay();
        if(!active() || sessionKey==null || !sessionKey.equals(key) || display==null
                || display.getDisplayId()!=selected || chosen()==null || panelActivity!=null)return false;
        handler.removeCallbacks(launchTimeout);panelActivity=host;content=new PanelContent(host);
        host.setContentView(content);content.attachHudWhenReady();prepareWindow(host.getWindow());notifyFocus();refreshReconnect();return true;
    }
    void detached(DualDisplayActivity host){
        if(panelActivity!=host)return;release();detachHud();panelActivity=null;content=null;clearLaunch();selected=-1;notifyFocus();refreshReconnect();
        if(preparation!=null)preparation.lostWindow();
    }
    void panelFocus(boolean focused){if(!focused)release();notifyFocus();}
    void panelConfiguration(DualDisplayActivity host){
        if(panelActivity!=host)return;
        if(host.getDisplay()==null || host.getDisplay().getDisplayId()!=selected || chosen()==null){
            selected=-1;dismissPanel();return;
        }
        release();detachHud();content=new PanelContent(host);host.setContentView(content);content.attachHudWhenReady();
        prepareWindow(host.getWindow());
    }
    boolean panelKey(KeyEvent event){
        if(preparing){
            if(event.getKeyCode()==KeyEvent.KEYCODE_BACK && event.getAction()==KeyEvent.ACTION_UP &&
                    !event.isCanceled() && preparation!=null)preparation.lostWindow();
            return true;
        }
        if(event.getKeyCode()==KeyEvent.KEYCODE_BACK){
            if(event.getAction()==KeyEvent.ACTION_UP && !event.isCanceled() && content!=null)content.page("HUD");return true;
        }
        return input() && activity.dispatchKeyEvent(event);
    }
    boolean panelMotion(MotionEvent event){
        if(preparing || server==null)return true;
        // A mouse on the controls screen belongs to its native buttons/scroll
        // views. Its coordinates are not coordinates of the game's display.
        boolean gamepad=event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)
                || event.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD);
        return gamepad && input() && activity.dispatchGenericMotionEvent(event);
    }
    static void prepareWindow(Window window){
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        window.setNavigationBarContrastEnforced(false);
        window.setStatusBarContrastEnforced(false);
        window.setDecorFitsSystemWindows(false);hideBars(window);
        window.getDecorView().post(()->hideBars(window));
    }
    static void hideBars(Window window){
        if(window==null)return;
        // Some handheld shells still follow legacy immersive flags on their
        // second display. Keep them consistent with the Android 12+ inset API.
        int flags=View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if(window.getDecorView().getSystemUiVisibility()!=flags)
            window.getDecorView().setSystemUiVisibility(flags);
        WindowInsetsController insets=window.getInsetsController();
        if(insets!=null){
            insets.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            insets.hide(WindowInsets.Type.systemBars());
        }
        window.getDecorView().requestApplyInsets();
    }
    static android.graphics.Insets panelInsets(WindowInsets insets,Activity host){
        int types=WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout();
        android.graphics.Insets visible=insets.getInsets(types);
        if(host==null || !host.isInMultiWindowMode())return visible;
        // Desktop shells can retain a taskbar after the immersive request has
        // marked navigation bars hidden. Only windowed hosts reserve its stable
        // bounds; fullscreen handhelds keep all space vacated by hidden bars.
        android.graphics.Insets stable=insets.getInsetsIgnoringVisibility(types);
        android.graphics.Insets safe=android.graphics.Insets.of(Math.max(visible.left,stable.left),Math.max(visible.top,stable.top),
                Math.max(visible.right,stable.right),Math.max(visible.bottom,stable.bottom));
        try{
            // Floating-window policy can remove navigation sources entirely
            // from dispatched View insets, including their stable values.
            // Current WindowMetrics use the display's source state and this
            // task's bounds. Only add visible navigation bars: caption/cutout
            // insets may already have been consumed by the window decoration.
            WindowManager manager=host.getWindowManager();
            if(manager!=null){
                android.graphics.Insets navigation=manager.getCurrentWindowMetrics().getWindowInsets()
                        .getInsets(WindowInsets.Type.navigationBars());
                safe=android.graphics.Insets.of(Math.max(safe.left,navigation.left),Math.max(safe.top,navigation.top),
                        Math.max(safe.right,navigation.right),Math.max(safe.bottom,navigation.bottom));
            }
        }catch(IllegalArgumentException | IllegalStateException unavailable){
            // A display may disappear between the callback and the metrics query.
        }
        return safe;
    }
    private void dismissChooser(){if(chooser!=null){chooser.dismiss();chooser=null;}}
    private void dismissPanel(){
        release();detachHud();clearLaunch();content=null;
        if(presentation!=null){PanelPresentation old=presentation;presentation=null;old.dismiss();}
        if(panelActivity!=null){DualDisplayActivity old=panelActivity;panelActivity=null;old.finishAndRemoveTask();}
        notifyFocus();
        refreshReconnect();
    }
    private void release(){
        if(server!=null)for(String owner:new String[]{"left","right","drag","hud"})server.releasePanelButton(owner);
        if(content!=null)content.cancelInput();
    }
    @Override public void onDisplayAdded(int id){if(selected<0 && active()){offers.displayAdded();offer();}refreshReconnect();}
    @Override public void onDisplayRemoved(int id){
        boolean lost=id==selected;
        if(lost){selected=-1;dismissPanel();}
        dismissChooser();refreshReconnect();
        if(lost && preparation!=null)preparation.lostWindow();
    }
    @Override public void onDisplayChanged(int id){
        if(id==selected && chosen()==null){selected=-1;dismissPanel();}
        refreshReconnect();
        // Activity/window layout handles size, density and rotation. A refresh-rate
        // change must not tear down the panel, reset its page or release a drag.
    }
    private final class PanelPresentation extends Presentation {
        PanelPresentation(Display display){super(activity.getApplicationContext(),display);}
        @Override protected void onCreate(Bundle saved){super.onCreate(saved);content=new PanelContent(getContext());setContentView(content);content.attachHudWhenReady();prepareWindow(getWindow());}
        @Override protected void onStart(){super.onStart();getWindow().setLayout(-1,-1);hideBars(getWindow());if(content!=null)content.attachHudWhenReady();}
        @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused)hideBars(getWindow());panelFocus(focused);}
        @Override public boolean dispatchKeyEvent(KeyEvent event){return panelKey(event);}
        @Override public boolean dispatchGenericMotionEvent(MotionEvent event){return panelMotion(event) || super.dispatchGenericMotionEvent(event);}
    }

    final class PanelContent extends LinearLayout {
        private LinearLayout root, body;
        private final ArrayList<Button> tabs=new ArrayList<>();
        private boolean shift, ctrl, alt, symbols;
        private Pad pad;
        private DualHudView hud;
        private View measuredHud;
        private final ArrayList<Button> modifiers=new ArrayList<>();
        PanelContent(Context context){super(context);build();}
        private int dp(float n){return Math.round(n*getContext().getResources().getDisplayMetrics().density);}
        private void build(){
            root=this;setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(8),dp(6),dp(8),dp(6));root.setBackground(background(0xff1b2630,0xff0c1119,0xff6b5b3c));
            LinearLayout header=row();TextView title=new TextView(getContext());PublicTheme.text(title);com.winlator.wowmobile.ImitoLanguage.set(title,"WoW Imito");title.setTextColor(0xffedce87);title.setTextSize(20);
            header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            header.addView(button("Displays",()->{release();choose();}),new LinearLayout.LayoutParams(-2,dp(44)));
            root.addView(header);
            body=column();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
            body.setPadding(0,dp(10),0,dp(10));
            LinearLayout navigation=row();
            for(String name:new String[]{"HUD","Targets","Trackpad","Keyboard"}){
                Button tab=button(name,()->page(name));tab.setTag(name);tabs.add(tab);add(navigation,tab);
            }
            root.addView(navigation);
            page(currentPage);
            // Use this display's insets. Cutouts and any bars retained by the OS
            // must not cover controls, even on a desktop-mode secondary display.
            root.setOnApplyWindowInsetsListener((view,insets)->{
                Context host=getContext();
                android.graphics.Insets safe=panelInsets(insets,host instanceof Activity?(Activity)host:null);
                view.setPadding(dp(8)+safe.left,dp(6)+safe.top,dp(8)+safe.right,dp(6)+safe.bottom);
                return insets;
            });
        }
        private LinearLayout column(){LinearLayout l=new LinearLayout(getContext());l.setOrientation(LinearLayout.VERTICAL);return l;}
        private LinearLayout row(){LinearLayout l=new LinearLayout(getContext());l.setGravity(Gravity.CENTER_VERTICAL);return l;}
        private android.graphics.drawable.GradientDrawable background(int top,int bottom,int edge){
            android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});
            d.setCornerRadius(dp(6));d.setStroke(dp(1),edge);return d;
        }
        private Button button(String label,Runnable action){
            return button(label,action,true);
        }
        private Button button(String label,Runnable action,boolean translate){
            Button b=new Button(getContext());if(translate)ImitoLanguage.set(b,label);else b.setText(label);b.setTextSize(16);b.setTextColor(0xfff6e7c6);b.setAllCaps(false);b.setGravity(Gravity.CENTER);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(44));b.setPadding(dp(6),0,dp(6),0);b.setFocusable(false);
            b.setBackgroundTintList(null);
            android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
            states.addState(new int[]{android.R.attr.state_pressed},background(0xff805332,0xff493020,0xffffdc89));
            states.addState(new int[]{android.R.attr.state_selected},background(0xff79342c,0xff351b20,0xffe7c470));
            states.addState(new int[]{},background(0xff303943,0xff19222b,0xff786748));b.setBackground(states);
            b.setOnClickListener(v->{if(input())action.run();});return b;
        }
        private void add(LinearLayout row,View view){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(4),dp(4),dp(4),dp(4));row.addView(view,p);}
        void page(String page){
            release();detachHud();currentPage=page;pad=null;hud=null;body.removeAllViews();modifiers.clear();
            measuredHud=null;
            for(Button tab:tabs)tab.setSelected(page.equals(tab.getTag()));
            if(page.equals("HUD")){
                if(hudSession==null){
                    TextView hint=new TextView(getContext());ImitoLanguage.set(hint,"Start the game with this second screen connected to show its live HUD here.");
                    hint.setTextColor(0xffbecbd7);hint.setTextSize(18);hint.setGravity(Gravity.CENTER);
                    measuredHud=hint;body.addView(hint,new LinearLayout.LayoutParams(-1,-1));return;
                }
                hud=hudSession.createView(getContext(),new DualHudView.Sink(){
                    @Override public void click(int x,int y){hudInput(x,y,0);}
                    @Override public void scroll(int x,int y,int ticks){hudInput(x,y,ticks);}
                },()->input() && content==PanelContent.this && "HUD".equals(currentPage));
                measuredHud=hud;body.addView(hud,new LinearLayout.LayoutParams(-1,-1));attachHudWhenReady();return;
            }
            if(page.equals("Trackpad")) {
                pad=new Pad();body.addView(pad,new LinearLayout.LayoutParams(-1,0,1));
                LinearLayout buttons=row();add(buttons,hold("Left / drag","left",Pointer.Button.BUTTON_LEFT));add(buttons,hold("Right","right",Pointer.Button.BUTTON_RIGHT));
                add(buttons,button("Scroll +",()->scroll(1)));add(buttons,button("Scroll -",()->scroll(-1)));body.addView(buttons);
                return;
            }
            ScrollView scroll=new ScrollView(getContext());scroll.setFillViewport(true);LinearLayout contents=column();scroll.addView(contents);body.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
            if(page.equals("Targets")) {
                String[] names={"Self","Party 1","Party 2","Party 3","Party 4","Next enemy","Previous enemy","Clear target"};
                for(int i=0;i<names.length;i+=2){LinearLayout row=row();row.setMinimumHeight(dp(56));for(int j=i;j<Math.min(i+2,names.length);j++){final int target=j;Button targetButton=button(names[j],()->{
                    if(targetsReady.getAsBoolean())server.injectPanelKey(XKeycode.valueOf("KEY_"+(target+1)),0,XKeycode.KEY_CTRL_L,XKeycode.KEY_ALT_L,XKeycode.KEY_SHIFT_L);
                });LinearLayout.LayoutParams tile=new LinearLayout.LayoutParams(0,-1,1);tile.setMargins(dp(4),dp(4),dp(4),dp(4));row.addView(targetButton,tile);}contents.addView(row,new LinearLayout.LayoutParams(-1,0,1));}
                TextView hint=new TextView(getContext());com.winlator.wowmobile.ImitoLanguage.set(hint,"Select a party member or target. Available in the world while no text field is active.");hint.setTextColor(0xffbecbd7);hint.setTextSize(14);hint.setPadding(dp(6),dp(10),dp(6),dp(4));contents.addView(hint);
            } else {
                android.widget.HorizontalScrollView horizontal=new android.widget.HorizontalScrollView(getContext());
                horizontal.setFillViewport(true);LinearLayout keys=column();keys.setMinimumWidth(dp(560));
                keyboard(keys);horizontal.addView(keys);contents.addView(horizontal);
            }
        }
        void attachHudWhenReady(){
            final DualHudSession source=hudSession;final DualHudView view=hud;
            if(source==null || view==null)return;
            post(()->{
                if(active() && content==this && hudSession==source && hud==view &&
                        "HUD".equals(currentPage) && view.isAttachedToWindow())source.attach(view);
            });
        }
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();attachHudWhenReady();}
        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
            super.onLayout(changed,left,top,right,bottom);
            if(measuredHud==null)return;
            if(preparation!=null)preparation.measured(measuredHud);
            else if(preparedWidth>0 && measuredHud.getWidth()>0 && measuredHud.getHeight()>0 &&
                    (Math.abs(measuredHud.getWidth()-preparedWidth)>1 || Math.abs(measuredHud.getHeight()-preparedHeight)>1))
                preparedBoundsChanged=true; // Keep safe aspect fit; never repeat the guest mode change.
        }
        @Override protected void onDetachedFromWindow(){
            if(content==this)detachHud();super.onDetachedFromWindow();
        }
        private void hudInput(int x,int y,int ticks){
            if(!input() || content!=this || hud==null || !"HUD".equals(currentPage))return;
            server.injectPointerMove(x,y);
            Pointer.Button button=ticks==0?Pointer.Button.BUTTON_LEFT:
                    ticks>0?Pointer.Button.BUTTON_SCROLL_UP:Pointer.Button.BUTTON_SCROLL_DOWN;
            for(int i=0;i<(ticks==0?1:Math.min(6,Math.abs(ticks)));i++){
                try{server.injectPanelButton("hud",button,true);}
                finally{server.injectPanelButton("hud",button,false);}
            }
        }
        private void keyboard(LinearLayout contents){
            for(String keys:symbols?new String[]{"1234567890","!@#$%^&*()","-_=+[]{}",";:'\"/\\|?",",.<>`~"}:new String[]{"1234567890","qwertyuiop","asdfghjkl","zxcvbnm"}){
                LinearLayout row=row();for(int i=0;i<keys.length();i++){final char key=keys.charAt(i);add(row,button(String.valueOf(key),()->character(key),false));}contents.addView(row);
            }
            LinearLayout mods=row();
            String[] labels={"Shift","Ctrl","Alt"};for(int i=0;i<3;i++){final int mod=i;Button b=button(labels[i],()->{if(mod==0)shift=!shift;else if(mod==1)ctrl=!ctrl;else alt=!alt;updateModifiers();});modifiers.add(b);add(mods,b);}
            add(mods,button(symbols?"ABC":"Symbols",()->{symbols=!symbols;page("Keyboard");}));contents.addView(mods);
            LinearLayout edit=row();add(edit,button("Esc",()->key(XKeycode.KEY_ESC)));add(edit,button("Tab",()->key(XKeycode.KEY_TAB)));add(edit,button("Space",()->key(XKeycode.KEY_SPACE)));add(edit,button("Backspace",()->key(XKeycode.KEY_BKSP)));add(edit,button("Enter",()->key(XKeycode.KEY_ENTER)));contents.addView(edit);
        }
        private XKeycode[] heldModifiers(){ArrayList<XKeycode> m=new ArrayList<>();if(shift)m.add(XKeycode.KEY_SHIFT_L);if(ctrl)m.add(XKeycode.KEY_CTRL_L);if(alt)m.add(XKeycode.KEY_ALT_L);return m.toArray(new XKeycode[0]);}
        private void key(XKeycode code){server.injectPanelKey(code,0,heldModifiers());}
        private void character(char c){
            if(c>='a'&&c<='z'||c>='0'&&c<='9')key(XKeycode.valueOf("KEY_"+Character.toUpperCase(c)));
            else server.injectPanelKey(XKeycode.getCustomKeys()[0],com.winlator.wowmobile.touch.WrathRTTextInput.xKeysym(c),heldModifiers());
        }
        private void updateModifiers(){for(int i=0;i<modifiers.size();i++)modifiers.get(i).setSelected(i==0?shift:i==1?ctrl:alt);}
        void cancelInput(){shift=ctrl=alt=false;updateModifiers();if(pad!=null)pad.cancel();}
        private Button hold(String label,String owner,Pointer.Button mouse){
            Button b=button(label,()->{});b.setOnTouchListener((v,event)->{
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN && input()){server.injectPanelButton(owner,mouse,true);v.setPressed(true);}
                else if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){if(server!=null)server.releasePanelButton(owner);v.setPressed(false);}
                return true;
            });return b;
        }
        private void scroll(int ticks){Pointer.Button b=ticks>0?Pointer.Button.BUTTON_SCROLL_UP:Pointer.Button.BUTTON_SCROLL_DOWN;for(int i=0;i<Math.min(6,Math.abs(ticks));i++){server.injectPanelButton("scroll",b,true);server.injectPanelButton("scroll",b,false);}}
        private final class Pad extends View {
            private float x,y,startX,startY,scrollY,remX,remY;private long started;private int fingers;private boolean moved;
            private final android.graphics.Paint paint=new android.graphics.Paint(3);
            Pad(){super(PanelContent.this.getContext());setBackgroundColor(0xff1b2937);setContentDescription(ImitoLanguage.label(getContext(),"Second-screen trackpad: tap to click; two fingers scroll"));}
            void cancel(){fingers=0;remX=remY=scrollY=0;moved=false;}
            @Override protected void onDraw(android.graphics.Canvas canvas){paint.setColor(0xffa8b8c8);paint.setTextSize(dp(16));paint.setTextAlign(android.graphics.Paint.Align.CENTER);canvas.drawText(ImitoLanguage.label(getContext(),"Move pointer · two fingers scroll"),getWidth()/2f,getHeight()/2f,paint);}
            @Override public boolean onTouchEvent(MotionEvent e){
                if(!input()){cancel();return true;}
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){cancel();fingers=1;x=startX=e.getX();y=startY=e.getY();started=e.getEventTime();}
                else if(action==MotionEvent.ACTION_POINTER_DOWN || action==MotionEvent.ACTION_POINTER_UP){
                    fingers=e.getPointerCount()-(action==MotionEvent.ACTION_POINTER_UP?1:0);moved=true;scrollY=0;
                    int remaining=action==MotionEvent.ACTION_POINTER_UP && e.getActionIndex()==0 ? 1 : 0;
                    x=e.getX(remaining);y=e.getY(remaining);
                }
                else if(action==MotionEvent.ACTION_MOVE && fingers>0){
                    float nx=e.getX(),ny=e.getY(),dx=nx-x,dy=ny-y;x=nx;y=ny;
                    if(Math.abs(nx-startX)+Math.abs(ny-startY)>dp(6))moved=true;
                    if(e.getPointerCount()>1){scrollY+=dy;int ticks=(int)(scrollY/dp(24));if(ticks!=0){scroll(-ticks);scrollY-=ticks*dp(24);}}
                    else {float scale=server.screenInfo.width/(float)Math.max(1,getWidth());remX+=dx*scale;remY+=dy*scale;int ix=Math.round(remX),iy=Math.round(remY);remX-=ix;remY-=iy;if(ix!=0||iy!=0)server.injectPointerMoveDelta(ix,iy);}
                } else if(action==MotionEvent.ACTION_UP){if(!moved && e.getEventTime()-started<350){server.injectPanelButton("drag",Pointer.Button.BUTTON_LEFT,true);server.injectPanelButton("drag",Pointer.Button.BUTTON_LEFT,false);}cancel();}
                else if(action==MotionEvent.ACTION_CANCEL)cancel();
                return true;
            }
        }
    }
}
