package com.winlator.wowmobile;

import android.app.*;
import android.content.*;
import android.net.Network;
import android.os.Environment;
import android.os.storage.*;
import android.view.View;
import android.widget.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import androidx.preference.PreferenceManager;
import java.io.*;
import java.net.HttpURLConnection;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Explicit Game files workflow. PLAY only uses the separate in-place updater. */
public final class PublicOfficialDownloads {
    private static final String OP="official_download_provider";
    private final Activity activity;
    private final Executor worker;
    private final Runnable changed,chooseFolder;
    private final Consumer<File> select;
    private volatile boolean checking;
    public PublicOfficialDownloads(Activity activity,Executor worker,Runnable changed,Consumer<File> select,Runnable chooseFolder) {
        this.activity=activity;this.worker=worker;this.changed=changed;this.select=select;this.chooseFolder=chooseFolder;
    }
    public boolean busy(){return checking;}
    private AlertDialog.Builder dialog(){return PublicTheme.dialog(activity);}
    public void show() {
        if(checking||GameDownloadService.pending(activity))return;
        OfficialClientDownload.Provider[] providers=OfficialClientDownload.Provider.values();
        String[] labels=new String[providers.length];for(int i=0;i<labels.length;i++)labels[i]=providers[i].title;
        dialog().setTitle("Download a client").setItems(labels,(d,w)->find(providers[w]))
                .setNegativeButton("Back",null).show();
    }
    private void find(OfficialClientDownload.Provider provider) {
        checking=true;AtomicBoolean cancel=new AtomicBoolean();
        AlertDialog progress=dialog().setTitle("Finding WoW clients...")
                .setMessage("Checking the phone and SD card before downloading.")
                .setNegativeButton("Cancel",(d,w)->cancel.set(true)).create();
        progress.setOnCancelListener(d->cancel.set(true));progress.show();
        worker.execute(()->{
            ClientDiscovery.Result result=existing(activity,provider,()->cancel.get()||activity.isDestroyed());
            activity.runOnUiThread(()->{
                checking=false;progress.dismiss();
                if(cancel.get()||activity.isFinishing()||activity.isDestroyed())return;
                if(!result.clients.isEmpty())useExisting(provider,result.clients);
                else confirmNew(provider);
            });
        });
    }
    private void useExisting(OfficialClientDownload.Provider provider,List<File> clients) {
        String[] paths=new String[clients.size()];for(int i=0;i<paths.length;i++)paths[i]=clients.get(i).getPath();
        choice(provider.title+" · "+ImitoLanguage.label(activity,"Existing client"),
                "Use the existing client. Only required updates will be downloaded.","Use client",()->{
                    if(clients.size()==1){clear(activity);select.accept(clients.get(0));}
                    else dialog().setTitle(com.winlator.R.string.tour_choose_folder).setItems(paths,(d2,w2)->{clear(activity);select.accept(clients.get(w2));})
                            .setNegativeButton("Cancel",null).show();
                });
    }
    private void confirmNew(OfficialClientDownload.Provider provider) {
        boolean resume=false;
        try{resume=ClientDownloadTarget.owned(target(provider),state(activity,provider),provider.id);}catch(IOException ignored){}
        choice(provider.title,resume?"Resume this client download? Completed files will be kept.":
                        "No matching client was found. If you already copied it, choose its folder. Download only if you need a new copy.",
                resume?"Resume":"Download",()->{
                    ClientUpdateController.clearOperation(activity);
                    // The user explicitly chose a classic client. Keep their
                    // existing folder, but show this transfer instead of the
                    // Forever launcher page while it is active or paused.
                    PreferenceManager.getDefaultSharedPreferences(activity).edit()
                            .putBoolean(com.winlator.wowmobile.official.ForeverClient.PREFERENCE,false).commit();
                    activity.getSharedPreferences(GameDownloadService.PREFS,0).edit()
                            .putString(OP,provider.id).putString("state","paused").putLong("done",0).putLong("total",0).commit();
                    GameDownloadService.start(activity);changed.run();
                });
    }
    /** Two balanced footer actions; the alternate source stays with the text.
     * Native three-button bars stack into a right-hand column on narrow screens. */
    private void choice(String title,String message,String primary,Runnable action) {
        AlertDialog.Builder builder=dialog().setTitle(title);
        LinearLayout content=new LinearLayout(builder.getContext());content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20),dp(8),dp(20),dp(20));
        TextView description=new TextView(builder.getContext());PublicTheme.text(description);
        description.setText(ImitoLanguage.label(activity,message));description.setTextSize(16);
        description.setLineSpacing(dp(3),1);content.addView(description);
        Button folder=choiceButton(builder.getContext(),activity.getString(com.winlator.R.string.tour_choose_folder),false);
        LinearLayout.LayoutParams folderLayout=new LinearLayout.LayoutParams(-1,-2);folderLayout.topMargin=dp(18);
        content.addView(folder,folderLayout);
        LinearLayout footer=new LinearLayout(builder.getContext());footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams footerLayout=new LinearLayout.LayoutParams(-1,-2);footerLayout.topMargin=dp(20);
        content.addView(footer,footerLayout);
        Button back=choiceButton(builder.getContext(),ImitoLanguage.label(activity,"Cancel"),false);
        Button next=choiceButton(builder.getContext(),ImitoLanguage.label(activity,primary),true);
        back.setId(android.R.id.button2);next.setId(android.R.id.button1);
        footer.addView(back,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams nextLayout=new LinearLayout.LayoutParams(0,-2,1);nextLayout.leftMargin=dp(12);
        footer.addView(next,nextLayout);
        ScrollView scroll=new ScrollView(builder.getContext());scroll.setFillViewport(true);scroll.addView(content);
        AlertDialog box=builder.setView(scroll).create();
        folder.setOnClickListener(v->{box.dismiss();chooseFolder.run();});
        back.setOnClickListener(v->box.dismiss());next.setOnClickListener(v->{box.dismiss();action.run();});
        box.show();
    }
    private Button choiceButton(Context context,String caption,boolean primary) {
        Button button=new Button(context,null,0,com.winlator.R.style.WowPublicButton);
        button.setText(caption);button.setAllCaps(false);button.setTextSize(15);button.setMinHeight(dp(50));
        button.setMinWidth(0);button.setMinimumWidth(0);button.setMaxLines(2);button.setPadding(dp(12),dp(10),dp(12),dp(10));
        if(!primary) {
            GradientDrawable background=new GradientDrawable();background.setColor(0x332b3440);
            background.setCornerRadius(dp(3));background.setStroke(dp(1),0xff756a4f);
            button.setBackground(new InsetDrawable(new RippleDrawable(ColorStateList.valueOf(0x33d5b56b),background,null),dp(3),dp(4),dp(3),dp(4)));
            button.setTextColor(0xffd4c6a5);
        }
        ImitoLanguage.font(button);return button;
    }
    private int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private static File target(OfficialClientDownload.Provider provider) {
        return new File(Environment.getExternalStorageDirectory(),"WoW-Imito/Clients/"+provider.title);
    }
    private static File state(Context context,OfficialClientDownload.Provider provider) {
        return new File(context.getFilesDir(),"official-downloads/"+provider.id);
    }
    private static ClientDiscovery.Result existing(Context context,OfficialClientDownload.Provider provider,java.util.function.BooleanSupplier cancel) {
        List<File> roots=new ArrayList<>(),saved=new ArrayList<>();
        roots.add(Environment.getExternalStorageDirectory());
        StorageManager manager=context.getSystemService(StorageManager.class);
        if(manager!=null)for(StorageVolume volume:manager.getStorageVolumes()) {
            File root=volume.getDirectory();if(root!=null&&!roots.contains(root))roots.add(root);
        }
        String selected=PreferenceManager.getDefaultSharedPreferences(context).getString(WowMobileActivity.PREF_GAME_FOLDER,"");
        if(!selected.isEmpty())saved.add(new File(selected));
        for(String path:context.getSharedPreferences("imito_client_library",0).getStringSet("paths",Collections.emptySet()))
            if(!path.isEmpty()&&saved.size()<32)saved.add(new File(path));
        return OfficialClientDownload.existing(provider,roots,saved,target(provider),state(context,provider),cancel);
    }
    public static boolean operation(Context context) {
        return !context.getSharedPreferences(GameDownloadService.PREFS,0).getString(OP,"").isEmpty();
    }
    public static void clear(Context context){context.getSharedPreferences(GameDownloadService.PREFS,0).edit().remove(OP).commit();}
    public static File install(Context context,ClientUpdateEngine.Cancel cancel,ClientUpdateEngine.Progress progress,Network network)throws IOException {
        if(!Environment.isExternalStorageManager())throw new IOException("Allow storage access under Game files first.");
        if(com.winlator.XServerDisplayActivity.hasActiveWrathRTSession())throw new IOException("Close the game before downloading.");
        OfficialClientDownload.Provider provider=OfficialClientDownload.provider(context.getSharedPreferences(GameDownloadService.PREFS,0).getString(OP,""));
        progress.report("checking",0,0,"Checking the phone and SD card before downloading.");
        // Recheck on Resume too: a client may have been copied since the dialog.
        if(!existing(context,provider,cancel::cancelled).clients.isEmpty()) {
            throw new IOException("An existing client was found. Select it under Game files; no new copy was downloaded.");
        }
        File result=OfficialClientDownload.install(provider,target(provider),state(context,provider),cancel,progress,
                url->(HttpURLConnection)(network==null?url.openConnection():network.openConnection(url)),File::getUsableSpace);
        clear(context);return result;
    }
}
