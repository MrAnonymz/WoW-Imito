package com.winlator.wowmobile;

import android.app.*;
import android.content.*;
import android.net.Network;
import android.os.SystemClock;
import android.widget.*;
import androidx.preference.PreferenceManager;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/** Launcher-only orchestration. Downloads use the existing foreground job. */
public final class ClientUpdateController {
    private static final String OP="client_update_root";
    private final Activity activity;
    private final Executor executor;
    private final Supplier<AlertDialog.Builder> dialogs;
    private final Runnable refresh;
    private volatile boolean cancelled, destroyed, checking;
    private volatile String message="";
    private volatile long done,total;
    private final Map<String,Long> checked = new HashMap<>();

    public ClientUpdateController(Activity activity,Executor executor,Supplier<AlertDialog.Builder> dialogs,Runnable refresh) {
        this.activity=activity;this.executor=executor;this.dialogs=dialogs;this.refresh=refresh;
    }
    public boolean checking(){return checking;}
    public String message(){return message;}
    public long done(){return done;}
    public long total(){return total;}
    public void dispose(){destroyed=true;cancelled=true;}
    public void cancelCheck(){cancelled=true;}
    void forgetVerification(String canonicalPath) { checked.remove(canonicalPath); }

    static File state(Context context,File root)throws IOException {
        String key=ClientUpdateManifest.digest(root.getCanonicalPath().getBytes(StandardCharsets.UTF_8));
        return new File(context.getFilesDir(),"client-updates/"+key);
    }
    static SharedPreferences downloads(Context c){return c.getSharedPreferences(GameDownloadService.PREFS,Context.MODE_PRIVATE);}
    public static boolean operation(Context context){return !downloads(context).getString(OP,"").isEmpty();}
    public static void clearOperation(Context context){downloads(context).edit().remove(OP).remove("client_update_provider").commit();}

    private static ClientUpdateEngine engine(Context context,File root,ClientUpdateEngine.Cancel cancel,
            ClientUpdateEngine.Progress progress,Network network)throws IOException {
        ClientUpdateEngine engine=new ClientUpdateEngine(root,state(context,root),cancel,progress,
                url->(HttpURLConnection)(network==null?url.openConnection():network.openConnection(url)),
                File::getUsableSpace,ClientUpdateSources::equivalent);
        ClientUpdateSources.seedPrivateCache(engine,root,context.getFilesDir());
        return engine;
    }

    public void beforePlay(GameFolder folder,Runnable play) {
        if(checking || GameDownloadService.pending(activity))return;
        try {
            boolean incomplete=ClientUpdateEngine.incomplete(folder.root);
            ClientUpdateSources.Source source=ClientUpdateSources.detect(folder.root);
            if(incomplete && source==null)throw new IOException("Finish the interrupted update for this client before playing.");
            if(source==null){play.run();return;}
            String key=folder.root.getCanonicalPath();
            // Rebuffed checks its channel again inside the DLL on every launch.
            // A cached result here could hand a newly published update back to
            // that Windows updater, so always refresh its tiny version document.
            if(!incomplete && !ClientUpdateSources.REBUFFED.equals(source.id) && SystemClock.elapsedRealtime()-checked.getOrDefault(key,-600000L)<600000){
                play.run();return;
            }
            check(folder,source,play,false);
        }catch(IOException e){failure(e,null);}
    }

    public void show(GameFolder folder) {
        if(folder==null || checking || GameDownloadService.pending(activity))return;
        try {
            ClientUpdateSources.Source source=ClientUpdateSources.detect(folder.root);
            if(source==null) {
                dialogs.get().setTitle("Game update").setMessage("Automatic updates are not available for this client.")
                        .setPositiveButton("Close",null).show();return;
            }
            check(folder,source,null,false);
        }catch(IOException e){failure(e,null);}
    }

    private void check(GameFolder folder,ClientUpdateSources.Source source,Runnable play,boolean verifyContents) {
        if(checking || GameDownloadService.pending(activity))return;
        checking=true;cancelled=false;done=total=0;message="Checking "+source.title+" updates...";refresh.run();
        executor.execute(()->{
            try(ClientUpdateLease ignored=ClientUpdateLease.update(folder.root)) {
                ClientUpdateEngine updater=engine(activity,folder.root,()->cancelled||destroyed,
                        (phase,d,t,file)->{done=d;total=t;message=DownloadMessages.file(file);},null);
                String json=updater.fetch(source.url,Collections.singleton(source.url.getHost()),4*1024*1024);
                if(ClientUpdateSources.REBUFFED.equals(source.id)) {
                    RebuffedUpdate.Root version=RebuffedUpdate.select(folder.root,json);
                    RebuffedUpdate rebuffed=new RebuffedUpdate(folder.root,state(activity,folder.root),updater,()->cancelled||destroyed,
                            (phase,d,t,file)->{done=d;total=t;message=DownloadMessages.file(file);});
                    boolean current=rebuffed.currentVerified(version);
                    if(current){
                        // Migration for updates completed before revision-aware
                        // recovery: this private stamp is written by our updater,
                        // and current() also requires the transaction to be closed.
                        boolean managed=version.line.equals(ClientUpdateEngine.load(new File(state(activity,folder.root),"rebuffed-list.properties")).getProperty("root"));
                        WrathRTGraphicsRecovery.clientVersion(activity,state(activity,folder.root).getName(),version.line,managed);
                        finish(()->{
                        try{checked.put(folder.root.getCanonicalPath(),SystemClock.elapsedRealtime());}catch(IOException ignored2){}
                        if(play!=null)play.run();else dialogs.get().setTitle("Game update").setMessage("Your game is up to date.").setPositiveButton("Close",null).show();
                    });return;}
                    RebuffedUpdate.Plan plan=rebuffed.prepare(version);
                    finish(()->{
                        dialogs.get().setTitle("Game update")
                                .setMessage(String.format(Locale.ROOT,"Download: up to %.2f GiB.\nYou can leave the app while it downloads.",plan.bytes/1073741824.0))
                                .setPositiveButton("Update",(d,w)->enqueueRebuffed(folder,source,plan))
                                .setNegativeButton("Later",null).show();
                    });return;
                }
                ClientUpdateManifest manifest=ClientUpdateSources.parse(source,json);
                ClientUpdateEngine.Plan plan=updater.scan(manifest,verifyContents);
                boolean incomplete=ClientUpdateEngine.incomplete(folder.root);
                if(plan.changed.isEmpty()) {
                    if(incomplete)updater.apply(plan);
                    WrathRTGraphicsRecovery.clientVersion(activity,state(activity,folder.root).getName(),source.id+"|"+manifest.version,incomplete);
                    finish(()->{
                        try{checked.put(folder.root.getCanonicalPath(),SystemClock.elapsedRealtime());}catch(IOException ignored2){}
                        if(!GameDownloadService.pending(activity))clearOperation(activity);
                        if(play!=null)play.run();
                        else {
                            AlertDialog.Builder dialog=dialogs.get().setTitle("Game update")
                                    .setMessage(verifyContents?"Game files verified.":"Your game is up to date.")
                                    .setPositiveButton("Close",null);
                            if(!verifyContents&&OctoClient.PROVIDER.equals(source.id))
                                dialog.setNeutralButton("Verify files",(d,w)->check(folder,source,null,true));
                            dialog.show();
                        }
                    });return;
                }
                finish(()->{
                    String size=String.format(Locale.ROOT,"%.2f GiB",plan.bytes/1073741824.0);
                    AlertDialog.Builder dialog=dialogs.get().setTitle(incomplete?"Finish game update":"Game update")
                            .setMessage("Download: up to "+size+".\nYou can leave the app while it downloads.")
                            .setPositiveButton(incomplete?"Resume":"Update",(d,w)->enqueue(folder,source,plan))
                            .setNegativeButton("Later",(d,w)->{if(play!=null&&!incomplete)play.run();});
                    dialog.show();
                });
            }catch(Exception e){finish(()->{if(!cancelled)failure(e,ClientUpdateEngine.incomplete(folder.root)||ClientUpdateSources.REBUFFED.equals(source.id)?null:play);});}
        });
    }

    private void finish(Runnable next){
        if(destroyed){checking=false;return;}
        try { executor.execute(()->activity.runOnUiThread(()->{
        checking=false;if(destroyed || activity.isFinishing() || activity.isDestroyed())return;
        refresh.run();if(!cancelled)next.run();
        })); } catch(java.util.concurrent.RejectedExecutionException ignored) { checking=false; }
    }
    private void failure(Exception error,Runnable play) {
        String text=error.getMessage();
        if(text==null || text.length()>220 || text.contains("http") || text.contains("/data/") || text.contains("/storage/"))
            text="Could not check this client's updates. Check your connection and try again.";
        AlertDialog.Builder dialog=dialogs.get().setTitle("Game update").setMessage(text).setNegativeButton("Close",null);
        if(play!=null)dialog.setPositiveButton(ImitoLanguage.text(activity,"Play without updating"),(d,w)->play.run());
        dialog.show();
    }
    private void enqueue(GameFolder folder,ClientUpdateSources.Source source,ClientUpdateEngine.Plan plan) {
        try {
            if(folder.root.getUsableSpace()<plan.extraSpace && !ClientUpdateEngine.incomplete(folder.root))
                throw new IOException(String.format(Locale.ROOT,"Free %.2f GiB of storage to install this update.",plan.extraSpace/1073741824.0));
            ClientUpdateEngine.write(new File(state(activity,folder.root),"queued.json"),plan.manifest.json.getBytes(StandardCharsets.UTF_8));
            downloads(activity).edit().putString(OP,folder.root.getCanonicalPath()).putString("client_update_provider",source.id)
                    .putString("state","paused").putLong("done",0).putLong("total",plan.bytes).commit();
            GameDownloadService.start(activity);refresh.run();
        }catch(Exception e){failure(e,null);}
    }
    private void enqueueRebuffed(GameFolder folder,ClientUpdateSources.Source source,RebuffedUpdate.Plan plan) {
        try {
            if(folder.root.getUsableSpace()<plan.space)throw new IOException(String.format(Locale.ROOT,"Free %.2f GiB of storage to install this update.",plan.space/1073741824.0));
            ClientUpdateEngine.write(new File(state(activity,folder.root),"queued.json"),plan.version.line.getBytes(StandardCharsets.UTF_8));
            downloads(activity).edit().putString(OP,folder.root.getCanonicalPath()).putString("client_update_provider",source.id)
                    .putString("state","paused").putLong("done",0).putLong("total",plan.bytes).commit();
            GameDownloadService.start(activity);refresh.run();
        }catch(Exception e){failure(e,null);}
    }
    public boolean retry(GameFolder folder) {
        if(checking){cancelCheck();return true;}
        if(!operation(activity)) {
            if(folder!=null && ClientUpdateEngine.incomplete(folder.root)){show(folder);return true;}
            return false;
        }
        if(GameDownloadService.pending(activity)){GameDownloadService.pause(activity);refresh.run();return true;}
        try {
            String path=downloads(activity).getString(OP,"");
            if(folder==null || !folder.root.getCanonicalPath().equals(path))return false;
            if(new File(state(activity,folder.root),"queued.json").isFile())GameDownloadService.start(activity);
            else show(folder);
            refresh.run();
        }catch(Exception e){failure(e,null);}
        return true;
    }

    /** Runs only under the existing download service's single worker and wake lock. */
    public static File install(Context context,ClientUpdateEngine.Cancel cancelled,ClientUpdateEngine.Progress progress,Network network)throws IOException {
        SharedPreferences prefs=downloads(context);File root=new File(prefs.getString(OP,""));
        String selected=PreferenceManager.getDefaultSharedPreferences(context).getString(WowMobileActivity.PREF_GAME_FOLDER,"");
        if(!root.getCanonicalPath().equals(new File(selected).getCanonicalPath()))throw new IOException("The selected client changed. Choose it again before resuming.");
        if(com.winlator.XServerDisplayActivity.hasActiveWrathRTSession())throw new IOException("Close the game before updating.");
        try(ClientUpdateLease ignored=ClientUpdateLease.update(root)) {
            ClientUpdateSources.Source source=ClientUpdateSources.detect(root);
            if(source==null || !source.id.equals(prefs.getString("client_update_provider","")))
                throw new IOException("This update does not belong to the selected client.");
            File queued=new File(state(context,root),"queued.json");
            if(ClientUpdateSources.REBUFFED.equals(source.id)) {
                ClientUpdateEngine engine=engine(context,root,cancelled,progress,network);
                RebuffedUpdate.Root version=RebuffedUpdate.select(root,engine.fetch(source.url,RebuffedUpdate.HOSTS,8192));
                RebuffedUpdate updater=new RebuffedUpdate(root,state(context,root),engine,cancelled,progress);
                updater.apply(updater.prepare(version));
                WrathRTGraphicsRecovery.clientVersion(context,state(context,root).getName(),version.line,true);
                java.nio.file.Files.deleteIfExists(queued.toPath());clearOperation(context);return root;
            }
            ClientUpdateManifest manifest=ClientUpdateSources.parse(source,ClientUpdateEngine.read(queued,4*1024*1024));
            ClientUpdateEngine engine=engine(context,root,cancelled,progress,network);
            engine.apply(engine.scan(manifest));
            WrathRTGraphicsRecovery.clientVersion(context,state(context,root).getName(),source.id+"|"+manifest.version,true);
            java.nio.file.Files.deleteIfExists(queued.toPath());
            clearOperation(context);
            return root;
        }
    }
}
