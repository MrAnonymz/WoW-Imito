package com.winlator.wowmobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.winlator.R;
import java.io.File;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Explicit, per-client file import. Automatic selection remains the default. */
final class ClassicDriverOptions {
    static final int REQUEST_IMPORT=7318;
    private static final String ADRENO_850_TURNIP="https://github.com/The412Banner/Banners-Turnip/releases/download/"
            +"v27.0.0-20261210-r3/Turnip-v27.0.0-20261210-r3-A8xx.zip";
    private final Activity activity;
    private final Executor worker;
    private final Supplier<GameFolder> selected;
    private final BooleanSupplier unavailable;
    private final Runnable changed;
    private Button entry;
    private File boundRoot,pendingRoot;
    private String label="Automatic";
    private volatile boolean disposed;
    private boolean operating,labelLoading;
    private long generation;
    private ClassicVulkanDrivers.Task task;
    private AlertDialog progress;

    ClassicDriverOptions(Activity activity,Executor worker,Supplier<GameFolder> selected,
                         BooleanSupplier unavailable,Runnable changed) {
        this.activity=activity;this.worker=worker;this.selected=selected;
        this.unavailable=unavailable;this.changed=changed;
    }
    boolean busy(){return pendingRoot!=null||operating;}
    void dispose(){disposed=true;cancel();entry=null;boundRoot=null;}

    void bind(LinearLayout page,GameFolder folder) {
        if(folder==null)return; // Forever has an independent, unchanged runtime.
        boundRoot=folder.root;
        label="Automatic";
        entry=new Button(page.getContext(),null,0,R.style.ImitoSettingsAction);
        page.addView(entry,new LinearLayout.LayoutParams(-1,-2));
        final File root=folder.root;
        entry.setOnClickListener(v->show(root));
        refreshLabel();
    }
    private boolean live(){return !disposed&&!activity.isFinishing()&&!activity.isDestroyed();}
    private boolean sameClient(File root){
        GameFolder current=selected.get();return root!=null&&current!=null&&root.equals(current.root);
    }
    private boolean available(File root){return live()&&!busy()&&!unavailable.getAsBoolean()&&sameClient(root);}
    private CharSequence driverLabel() {
        return ClassicVulkanDrivers.COMPATIBILITY_STARTUP.equals(label)
                ? activity.getText(R.string.classic_startup_compatibility_profile) : ImitoLanguage.label(activity,label);
    }
    private void render(){
        if(entry==null)return;
        entry.setText(ImitoLanguage.format(activity,"Graphics driver: %1$s",driverLabel()));
        boolean enabled=!labelLoading&&available(boundRoot);entry.setEnabled(enabled);entry.setAlpha(enabled?1f:.35f);
    }
    private void refreshLabel(){
        final File root=boundRoot;final long epoch=generation;
        labelLoading=true;
        render();if(root==null)return;
        worker.execute(()->{
            String value=ClassicVulkanDrivers.selectedLabel(activity.getApplicationContext(),root);
            activity.runOnUiThread(()->{
                if(live()&&epoch==generation&&root.equals(boundRoot)&&sameClient(root)){
                    label=value;labelLoading=false;render();
                }
            });
        });
    }
    private void show(File root){
        if(labelLoading||!available(root))return;
        LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(18*activity.getResources().getDisplayMetrics().density);body.setPadding(pad,0,pad,pad);
        TextView current=new TextView(activity);PublicTheme.text(current);current.setTextSize(17);
        current.setText(ImitoLanguage.format(activity,"Graphics driver: %1$s",driverLabel()));
        body.addView(current);
        TextView hint=new TextView(activity);PublicTheme.text(hint);hint.setTextSize(14);hint.setPadding(0,pad,0,pad);
        ImitoLanguage.set(hint,"For this client only. Automatic uses the recommended device driver.");body.addView(hint);
        TextView formats=new TextView(activity);PublicTheme.text(formats);formats.setTextSize(14);
        ImitoLanguage.set(formats,"Choose a trusted Android Vulkan driver package (.zip or compatible .wcp). Compatibility is checked before use.");
        body.addView(formats);
        TextView turnip=new TextView(activity);PublicTheme.text(turnip);turnip.setTextSize(14);turnip.setPadding(0,pad/2,0,0);
        ImitoLanguage.set(turnip,"For Turnip, choose the Android ZIP for X11 or AdrenoTools.");
        body.addView(turnip);
        String renderer=WrathRTHardware.facts(activity).optString("renderer");
        if (renderer.matches("(?i).*\\badreno\\s*(?:\\(tm\\))?\\s*850\\b.*")) {
            Button download=new Button(activity,null,0,R.style.ImitoSettingsAction);
            ImitoLanguage.set(download,"Download Turnip for Adreno 850");
            download.setOnClickListener(v->{
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(ADRENO_850_TURNIP))
                            .addCategory(Intent.CATEGORY_BROWSABLE));
                } catch(android.content.ActivityNotFoundException unavailableBrowser) {
                    failure("No browser is available.");
                }
            });
            body.addView(download);
        }
        AlertDialog dialog=PublicTheme.dialog(activity).setTitle("Graphics driver").setView(body)
                .setPositiveButton("Import driver…",(d,w)->pick(root))
                .setNeutralButton("Reset to Automatic",(d,w)->reset(root))
                .setNegativeButton("Close",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(!"Automatic".equals(label)));
        dialog.show();
    }
    private void pick(File root){
        if(!available(root))return;
        pendingRoot=root;generation++;render();changed.run();
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{activity.startActivityForResult(intent,REQUEST_IMPORT);}
        catch(android.content.ActivityNotFoundException failure){
            pendingRoot=null;render();changed.run();failure("No file picker is available.");
        }
    }
    boolean result(int request,int result,Intent data){
        if(request!=REQUEST_IMPORT)return false;
        File root=pendingRoot;pendingRoot=null;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null||!available(root)){
            render();changed.run();return true;
        }
        operating=true;long epoch=++generation;render();changed.run();
        progress=PublicTheme.dialog(activity).setTitle("Graphics driver").setMessage("Checking driver compatibility…")
                .setNegativeButton("Cancel",(d,w)->cancel()).create();
        progress.setCancelable(false);progress.show();
        try {
            ClassicVulkanDrivers.Task started=ClassicVulkanDrivers.importAndProbe(activity.getApplicationContext(),root,data.getData(),
                    error->finishImport(root,epoch,error));
            if(operating&&epoch==generation)task=started;
        } catch(RuntimeException failure) {
            finishImport(root,epoch,"Could not import the graphics driver. Check storage access and try again.");
        }
        return true;
    }
    private void finishImport(File root,long epoch,String error){
        if(!live()||epoch!=generation)return;
        task=null;operating=false;closeProgress();changed.run();
        if(sameClient(root)){if(error!=null)failure(error);refreshLabel();}else render();
    }
    private void reset(File root){
        if(!available(root))return;
        operating=true;long epoch=++generation;render();changed.run();
        progress=PublicTheme.dialog(activity).setTitle("Graphics driver").setMessage("Applying driver choice…").create();
        progress.setCancelable(false);progress.show();
        worker.execute(()->{
            String error=null;
            if(disposed)return;
            try{ClassicVulkanDrivers.reset(activity.getApplicationContext(),root);}
            catch(RuntimeException failure){
                error=launchErrorDetail(failure);
                if(error==null)error="Could not reset the graphics driver. Please try again.";
            }
            final String message=error;
            activity.runOnUiThread(()->{
                if(!live()||epoch!=generation)return;
                operating=false;closeProgress();changed.run();
                if(message!=null)failure(message);refreshLabel();
            });
        });
    }
    private void cancel(){
        generation++;pendingRoot=null;operating=false;
        ClassicVulkanDrivers.Task old=task;task=null;if(old!=null)old.cancel();
        closeProgress();
        if(live()){
            render();changed.run();
            // Commit may already have completed just before Cancel reached
            // the task monitor. Display the actual saved choice in either case.
            if(boundRoot!=null&&sameClient(boundRoot))refreshLabel();
        }
    }
    private void closeProgress(){if(progress!=null){progress.dismiss();progress=null;}}
    private void failure(String message){if(live())PublicTheme.dialog(activity).setTitle("Graphics driver")
            .setMessage(message).setPositiveButton("Close",null).show();}

    static String launchErrorDetail(Throwable failure){
        return failure instanceof ClassicVulkanDrivers.SelectionException ? failure.getMessage() : null;
    }
}
