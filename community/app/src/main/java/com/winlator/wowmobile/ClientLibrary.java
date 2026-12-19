package com.winlator.wowmobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Environment;
import android.os.storage.*;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import androidx.preference.PreferenceManager;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.*;
import com.winlator.wowmobile.official.ForeverClient;

/** Launcher-only client selection; each PLAY uses the existing preparation pipeline. */
public final class ClientLibrary {
    public static final String PREF_AUTO_FIND="imito_auto_find_clients";
    private final Activity activity;
    private final Executor worker;
    private final BooleanSupplier busy;
    private final Supplier<AlertDialog.Builder> dialogs;
    private final Runnable changed;
    private final SharedPreferences state,settings;
    private final ClientFolderPicker folders;
    private final Map<String,String> clients=new LinkedHashMap<>();
    // Discovery results are not legacy clients or Battle.net registrations.
    // Only explicit confirmation creates the separately owned association.
    private final Set<String> foreverInstallations=new LinkedHashSet<>();
    private String configuredForeverRoot="";
    // Remember unavailable storage without offering its old entries as playable.
    private final Set<String> savedPaths=new LinkedHashSet<>();
    private volatile boolean disposed,refreshing;
    private boolean finding,passiveScan;
    private volatile int scanGeneration;
    private boolean autoAttempted,permissionPending,selecting,libraryChecked;
    private String remembered="";
    private AlertDialog activeDialog;
    public ClientLibrary(Activity activity,Executor worker,BooleanSupplier busy,Supplier<AlertDialog.Builder> dialogs,Runnable changed) {
        this.activity=activity;this.worker=worker;this.busy=busy;this.dialogs=dialogs;this.changed=changed;
        state=activity.getSharedPreferences("imito_client_library",0);settings=PreferenceManager.getDefaultSharedPreferences(activity);
        folders=new ClientFolderPicker(activity,dialogs,this::choose);
        WrathRTRealmSettings.migrate(activity);
        for(String path:new TreeSet<>(state.getStringSet("paths",Collections.emptySet())))
            if(savedPaths.size()<32){savedPaths.add(path);clients.put(path,state.getString("label:"+path,"WoW client"));}
    }
    public boolean working(){return (refreshing && !passiveScan)||selecting||folders.busy();}
    public boolean canOpenPicker(){return !working() || finding;}
    public void chooseFolder(){if(!disposed&&!busy.getAsBoolean()){cancelDiscovery();if(!working())folders.start();}}
    public void dispose(){disposed=true;cancelDiscovery();if(activeDialog!=null){activeDialog.dismiss();activeDialog=null;}}
    public void cancelDiscovery(){
        if(!refreshing)return;
        scanGeneration++;passiveScan=false;refreshing=false;finding=false;
        if(!disposed && !activity.isFinishing() && !activity.isDestroyed())changed.run();
    }
    public void cancelPassiveScan(){
        if(!passiveScan)return;
        scanGeneration++;passiveScan=false;refreshing=false;finding=false;
    }
    /** A real launcher foreground transition, not the one-second UI refresh. */
    public void foreground(){autoAttempted=false;libraryChecked=false;}
    public boolean automaticDetection(){return settings.getBoolean(PREF_AUTO_FIND,true);}
    public void setAutomaticDetection(boolean enabled){
        settings.edit().putBoolean(PREF_AUTO_FIND,enabled).apply();
        // Changing a switch must not open another dialog over Settings. Automatic
        // discovery resumes on the next launcher foreground; manual search is immediate.
        autoAttempted=true;
    }
    public void findClients(){
        if(disposed||busy.getAsBoolean()||working())return;
        if(Environment.isExternalStorageManager())scan(true);else requestAccess();
    }
    private String selected(){return ForeverClient.selected(activity)?ForeverClient.ID:settings.getString(WowMobileActivity.PREF_GAME_FOLDER,"");}
    /** Same cached name as the launcher caption and client picker. */
    public String selectedLabel(){
        if(ForeverClient.selected(activity))return "WoW Forever";
        String path=selected(),text=clients.get(path);
        if(text==null&&!path.isEmpty())try{text=clients.get(new File(path).getCanonicalPath());}catch(IOException|SecurityException ignored){}
        return text;
    }
    private static boolean validate(File root)throws IOException {
        PublicClientValidator.validate(root,PublicClientValidator.executable(root),OctoClient::matches);return true;
    }
    private static String label(File root) {
        try{ClientUpdateSources.Source source=ClientUpdateSources.detect(root);if(source!=null)return source.title;}
        catch(IOException ignored){}
        try{
            WowClientVersion version=WowClientVersion.read(new GameFolder(root).getWowExe());
            if(version.family==WowClientVersion.Family.TBC)return "The Burning Crusade 2.4.3";
            if(version.family==WowClientVersion.Family.VANILLA)return GameClientIdentity.vanillaLabel(version);
        }
        catch(IOException ignored){}
        return "WoW 3.3.5a";
    }
    private void save(){
        // Prefer available clients when the bounded registry is full; retain SD
        // paths so reconnecting a card restores them on the next refresh.
        Set<String> keep=new LinkedHashSet<>(clients.keySet());
        String current=selected();try{if(!current.isEmpty()&&!ForeverClient.ID.equals(current)&&keep.size()<32)keep.add(new File(current).getCanonicalPath());}catch(IOException ignored){}
        for(String path:savedPaths)if(keep.size()<32)keep.add(path);
        savedPaths.clear();savedPaths.addAll(keep);
        SharedPreferences.Editor editor=state.edit().putStringSet("paths",new HashSet<>(savedPaths));
        for(Map.Entry<String,String> item:clients.entrySet())editor.putString("label:"+item.getKey(),item.getValue());editor.apply();}
    public void resume() {
        if(disposed || busy.getAsBoolean() || (activeDialog!=null && activeDialog.isShowing()))return;
        folders.resume();
        rememberSelection();
        if(permissionPending || state.getBoolean("awaiting_access",false)) {
            permissionPending=false;state.edit().remove("awaiting_access").apply();
            if(Environment.isExternalStorageManager()){scan(true);return;}
        }
        // Once per launcher foreground, including when the saved client is valid:
        // players can copy another client while this Activity is backgrounded. Never replace their
        // current selection or interrupt them with a picker unless it is missing.
        if(automaticDetection() && !autoAttempted && !refreshing && !working()) {
            autoAttempted=true;
            boolean needsClient=!selectionAvailable();
            if(Environment.isExternalStorageManager())refresh(needsClient,true,true);
            else if(needsClient&&!state.getBoolean("access_explained",false))requestAccess();
        }
        // Also check remembered installs when discovery is off or this
        // foreground's search is done. This does not search for new clients.
        else if(!libraryChecked && !refreshing && !working())refresh(false,false);
    }
    private boolean selectionAvailable() {
        if(ForeverClient.selected(activity))return true;
        String path=selected();
        try{return !path.isEmpty() && (libraryChecked?clients.containsKey(new File(path).getCanonicalPath()):new GameFolder(path).isValid());}
        catch(IOException|SecurityException unavailable){return false;}
    }
    public void rememberSelection() {
        String path=selected();if(path.isEmpty()||ForeverClient.ID.equals(path)||path.equals(remembered))return;
        // A newly selected path must be checked on the worker before showing it
        // in the picker. Do not re-add a rejected entry on every UI refresh.
        try{savedPaths.add(new File(path).getCanonicalPath());remembered=path;libraryChecked=false;save();}catch(IOException|SecurityException ignored){}
    }
    public void render(View arrow,TextView caption,Button play,View find,boolean progressVisible) {
        rememberSelection();
        find.setVisibility(!automaticDetection()&&!progressVisible?View.VISIBLE:View.GONE);
        find.setEnabled(!busy.getAsBoolean()&&!working());
        find.setAlpha(find.isEnabled()?1f:.35f);
        boolean visible=play.getVisibility()==View.VISIBLE;
        arrow.setVisibility(visible && (!clients.isEmpty()||ForeverClient.available())?View.VISIBLE:View.GONE);
        arrow.setEnabled(!busy.getAsBoolean()&&canOpenPicker());
        arrow.setAlpha(arrow.isEnabled()?1f:.35f);
        play.setPadding(0,0,0,0);
        play.setGravity(android.view.Gravity.CENTER);
        caption.setVisibility(!progressVisible && visible && (working()||clients.size()+foreverInstallations.size()>1||ForeverClient.selected(activity))?View.VISIBLE:View.GONE);
        String text=working()?(finding?"Finding WoW clients...":"Checking client..."):selectedLabel();
        if(!working() && ForeverClient.selected(activity)){
            String unavailable=ForeverClient.unavailableSummary(activity);
            if(unavailable!=null)text="WoW Forever · "+ImitoLanguage.label(activity,unavailable);
        }
        ImitoLanguage.set(caption,text==null?"Choose client":text);
        if(working())play.setEnabled(false);
    }
    public void show() {
        if(disposed || busy.getAsBoolean())return;
        if(refreshing && finding)cancelDiscovery();
        if(working())return;
        rememberSelection();
        if(!libraryChecked){refresh(true,false);return;}
        if(activeDialog!=null && activeDialog.isShowing())activeDialog.dismiss();
        List<String> paths=new ArrayList<>(clients.keySet());
        if(ForeverClient.available()){
            for(String path:foreverInstallations)if(!path.equals(configuredForeverRoot))paths.add(path);
            paths.add(0,ForeverClient.ID);
        }
        String current=selected();try{if(!ForeverClient.ID.equals(current))current=new File(current).getCanonicalPath();}catch(IOException ignored){}
        AlertDialog.Builder box=dialogs.get().setTitle("Choose client");
        final String selectedPath=current;
        final Context themed=box.getContext();
        final AlertDialog[] picker = {null};
        final boolean hasForeverContent = com.winlator.wowmobile.official.ForeverStorage.hasContent(activity.getFilesDir());
        final boolean hasForeverGame = com.winlator.wowmobile.official.ForeverStorage.hasGameFiles(activity.getFilesDir());
        if(!paths.isEmpty())box.setAdapter(new BaseAdapter(){
            public int getCount(){return paths.size();}
            public Object getItem(int position){return paths.get(position);}
            public long getItemId(int position){return position;}
            public View getView(int position,View recycled,android.view.ViewGroup parent){
                String path=paths.get(position);boolean active=path.equals(selectedPath);
                LinearLayout row=new LinearLayout(themed);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(dp(20),dp(14),dp(16),dp(14));row.setMinimumHeight(dp(76));
                row.setBackgroundColor(active?0xff253441:android.graphics.Color.TRANSPARENT);
                LinearLayout words=new LinearLayout(themed);words.setOrientation(LinearLayout.VERTICAL);
                boolean detectedForever=foreverInstallations.contains(path);
                String label=ForeverClient.ID.equals(path)||detectedForever?"WoW Forever":clients.get(path);
                TextView title=new TextView(themed);title.setText(label);title.setTextSize(18);
                title.setTypeface(activity.getResources().getFont(com.winlator.R.font.wow_friz));
                title.setTextColor(active?0xffffdc85:0xffefcf82);title.setMaxLines(2);
                words.addView(title);
                String detail=(detectedForever?ImitoLanguage.label(activity,"Game files detected")+"\n":"")+displayPath(path);
                TextView location=new TextView(themed);location.setText(detail);ImitoLanguage.font(location);location.setTextSize(12);
                location.setTextColor(0xff9eb9cd);location.setPadding(0,dp(5),0,0);location.setMaxLines(2);
                location.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);words.addView(location);
                row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                if(ForeverClient.ID.equals(path) && hasForeverContent) {
                    Button remove=new Button(themed);ImitoLanguage.set(remove,hasForeverGame ? "Remove" : "Remove setup");remove.setTextSize(14);
                    remove.setAllCaps(false);remove.setMaxLines(1);
                    remove.setPadding(dp(8),0,dp(8),0);remove.setGravity(android.view.Gravity.CENTER);
                    remove.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                    remove.setFocusable(false);remove.setFocusableInTouchMode(false);
                    remove.setTextColor(0xffffb4a8);
                    remove.setContentDescription(ImitoLanguage.label(activity,"Remove WoW Forever and Battle.net"));
                    remove.setOnClickListener(v->{if(picker[0]!=null)picker[0].dismiss();confirmRemoveForever();});
                    row.addView(remove,new LinearLayout.LayoutParams(dp(hasForeverGame?112:132),dp(48)));
                }
                RadioButton indicator=new RadioButton(themed);indicator.setChecked(active);
                indicator.setButtonTintList(android.content.res.ColorStateList.valueOf(active?0xffefcf82:0xff728392));
                indicator.setClickable(false);indicator.setFocusable(false);
                indicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(indicator,new LinearLayout.LayoutParams(dp(40),dp(40)));
                row.setContentDescription(label+(active?", selected":"")+", "+detail);
                row.setClickable(true);
                row.setOnClickListener(v->{
                    if(picker[0]!=null)picker[0].dismiss();
                    if(ForeverClient.ID.equals(path))chooseForever();else choose(new File(path));
                });
                return row;
            }
        },(dialog,position)->{
            String path=paths.get(position);
            if(ForeverClient.ID.equals(path))chooseForever();else choose(new File(path));
        });
        else box.setMessage("No complete clients available. Reconnect their storage or add the complete game files.");
        picker[0]=box.setPositiveButton("Find clients",(d,w)->findClients())
                .setNegativeButton("Close",null).create();
        activeDialog=picker[0];
        picker[0].setOnDismissListener(d->{if(activeDialog==picker[0])activeDialog=null;});
        picker[0].show();
    }
    private int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private void confirmRemoveForever() {
        if(disposed||busy.getAsBoolean()||working())return;
        if(!com.winlator.wowmobile.official.ForeverStorage.hasContent(activity.getFilesDir()))return;
        boolean installed=com.winlator.wowmobile.official.ForeverStorage.hasGameFiles(activity.getFilesDir());
        boolean external=com.winlator.wowmobile.official.ForeverExternalStorage.configured(activity.getFilesDir());
        dialogs.get().setTitle(external || !installed ? "Remove Forever setup?" : "Remove WoW Forever?")
                .setMessage(external ? "Remove Battle.net, its saved login and the link to your selected Forever folder?\n\nFiles on external storage will be kept. Other WoW clients and characters saved on the server will not be removed." : "Delete WoW Forever, Battle.net, their local settings and saved login from this device?\n\nOther WoW clients and characters saved on the server will not be removed. To play Forever again, you will need to download it and sign in again.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Remove",(dialog,which)->{
                    if(disposed||busy.getAsBoolean()||working())return;
                    selecting=true;changed.run();
                    AlertDialog progress=dialogs.get().setTitle("Removing WoW Forever...")
                            .setMessage(external?"Removing app setup. Files on external storage will be kept.":"Deleting local game files.").setCancelable(false).create();
                    progress.show();
                    worker.execute(()->{
                        String error=null;
                        try { com.winlator.wowmobile.official.ForeverStorage.remove(activity.getFilesDir()); }
                        catch(IOException|RuntimeException failure){error=failure.getMessage();if(error==null)error="Could not remove all files. Try again.";}
                        final String message=error;
                        activity.runOnUiThread(()->{
                            selecting=false;
                            if(disposed||activity.isFinishing()||activity.isDestroyed())return;
                            if(message==null)configuredForeverRoot="";
                            progress.dismiss();changed.run();
                            dialogs.get().setTitle(message==null?"WoW Forever removed":"Could not remove WoW Forever")
                                    .setMessage(message==null?(external?"App setup was removed. Files on external storage were kept.":"Local files were removed."):message)
                                    .setPositiveButton("OK",null).show();
                        });
                    });
                }).show();
    }
    private String displayPath(String path){
        if(ForeverClient.ID.equals(path)){
            String unavailable=ForeverClient.unavailableSummary(activity);
            if(unavailable!=null)return ImitoLanguage.label(activity,unavailable);
            return com.winlator.wowmobile.official.ForeverExternalStorage.configured(activity.getFilesDir())
                    ? ImitoLanguage.label(activity,"Battle.net · Selected game folder") : ImitoLanguage.label(activity,"Battle.net · App storage");
        }
        try { if(new File(path).getCanonicalPath().startsWith(activity.getFilesDir().getCanonicalPath()+File.separator))return ImitoLanguage.label(activity,"App storage / Client"); }
        catch(IOException ignored){}
        String primary=Environment.getExternalStorageDirectory().getPath();
        if(path.startsWith(primary+"/"))return ImitoLanguage.label(activity,"Internal storage")+"/"+path.substring(primary.length()+1);
        if(path.startsWith("/sdcard/"))return ImitoLanguage.label(activity,"Internal storage")+"/"+path.substring(8);
        return path;
    }
    private void requestAccess() {
        state.edit().putBoolean("access_explained",true).apply();
        dialogs.get().setTitle("Find your WoW clients")
                .setMessage("Allow storage access to find WoW clients in internal storage and on SD cards.")
                .setPositiveButton("Allow access",(d,w)->{
                    permissionPending=true;state.edit().putBoolean("awaiting_access",true).commit();
                    try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+activity.getPackageName())));}
                    catch(ActivityNotFoundException e){try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
                    catch(ActivityNotFoundException unavailable){permissionPending=false;state.edit().remove("awaiting_access").apply();}}
                }).setNegativeButton("Later",null).show();
    }
    private void scan(boolean showResults) {
        refresh(showResults,true);
    }
    private void refresh(boolean showResults,boolean findNew) {
        refresh(showResults,findNew,false);
    }
    private void refresh(boolean showResults,boolean findNew,boolean automatic) {
        if(disposed||busy.getAsBoolean()||working())return;
        // A manual/permission-triggered scan also satisfies this foreground's
        // automatic scan. The refresh callback must not launch another one.
        if(findNew)autoAttempted=true;
        // Revalidating saved paths is not discovery: only an explicit/automatic
        // search receives storage roots and displays the search caption.
        cancelPassiveScan();
        final int generation=++scanGeneration;
        passiveScan=findNew && !showResults;
        rememberSelection();refreshing=true;finding=findNew;changed.run();
        String selectionAtStart=selected();
        List<File> saved=new ArrayList<>();
        if(!selectionAtStart.isEmpty()&&!ForeverClient.ID.equals(selectionAtStart))saved.add(new File(selectionAtStart));
        for(String path:savedPaths){File file=new File(path);if(!saved.contains(file)&&saved.size()<32)saved.add(file);}
        List<File> modernSaved=new ArrayList<>();for(String path:foreverInstallations)modernSaved.add(new File(path));
        List<File> roots=new ArrayList<>();
        if(findNew){
            roots.add(Environment.getExternalStorageDirectory());
            StorageManager manager=activity.getSystemService(StorageManager.class);
            if(manager!=null)for(StorageVolume volume:manager.getStorageVolumes()){
                File root=volume.getDirectory();if(root!=null&&!roots.contains(root))roots.add(root);
            }
        }
        Runnable search=()->{
            Map<String,String> found=new LinkedHashMap<>();
            Set<String> modernFound=new LinkedHashSet<>();
            String associated="";
            boolean limited=false;
            boolean ok=false;
            try {
                if(ForeverClient.available()&&com.winlator.wowmobile.official.ForeverExternalStorage.configured(activity.getFilesDir()))try{
                    File root=com.winlator.wowmobile.official.ForeverExternalStorage.gameFolder(activity.getFilesDir(),false).getParentFile();
                    if(root!=null){associated=root.getCanonicalPath();if(!modernSaved.contains(root))modernSaved.add(0,root);}
                }catch(IOException|SecurityException unavailable){} // Keep the private association when its card is absent.
                ClientDiscovery.Validator modernValidator=ForeverClient.available()?root->
                        com.winlator.wowmobile.official.ForeverInstallation.forSelection(root,
                                new GameFolder(root).getWowExe()) != null : null;
                ClientDiscovery.Result result=ClientDiscovery.refresh(roots,saved,modernSaved,ClientLibrary::validate,modernValidator,()->disposed || generation!=scanGeneration,automatic);
                for(File file:result.clients)found.put(file.getPath(),label(file));
                for(File file:result.foreverInstallations)modernFound.add(file.getPath());
                limited=result.limited;
                ok=true;
            } catch (RuntimeException unavailable) {
                // Storage providers can disappear mid-enumeration. Never commit partial results.
            } finally {
                final String associatedRoot=associated;
                final boolean scanLimited=limited,scanOk=ok;
                activity.runOnUiThread(()->{
                    if(generation!=scanGeneration)return;
                    refreshing=false;finding=false;passiveScan=false;
                    if(disposed||activity.isDestroyed()||activity.isFinishing())return;
                    if(!scanOk){
                        libraryChecked=true;
                        changed.run();
                        if(showResults&&!busy.getAsBoolean())dialogs.get().setTitle("Client unavailable")
                                .setMessage("No complete clients available. Reconnect their storage or add the complete game files.")
                                .setPositiveButton("Close",null).show();
                        return;
                    }
                    if(findNew)autoAttempted=true;
                    if(!selectionAtStart.equals(selected())){libraryChecked=false;changed.run();return;}
                    clients.clear();clients.putAll(found);foreverInstallations.clear();foreverInstallations.addAll(modernFound);
                    configuredForeverRoot=associatedRoot;remembered=selectionAtStart;libraryChecked=true;save();changed.run();
                    if(busy.getAsBoolean())return;
                    if(findNew && found.size()==1 && modernFound.isEmpty() && !selectionAvailable())choose(new File(found.keySet().iterator().next()));
                    else if(showResults) {
                        // The built-in Forever entry is available before files are found.
                        boolean hasMatches=!found.isEmpty() || !modernFound.isEmpty();
                        if(hasMatches || (!findNew && ForeverClient.available()))show();
                        else {
                            AlertDialog.Builder noMatches=dialogs.get().setTitle("Find clients").setMessage(scanLimited?
                                    "Quick search finished. No complete client found in the folders checked. Use Game files to select a folder manually.":
                                    "No complete WoW client found. Add your client using Game files.")
                                    .setPositiveButton("Game files",(d,w)->chooseFolder())
                                    .setNegativeButton("Close",null);
                            if(ForeverClient.available())noMatches.setNeutralButton("Choose client",(d,w)->show());
                            noMatches.show();
                        }
                    }
                });
            }
        };
        if(findNew)new Thread(search,"Imito-client-discovery").start();
        else worker.execute(search);
    }
    public void choose(File root) {
        if(disposed||busy.getAsBoolean())return;
        cancelDiscovery();
        if(working())return;
        selecting=true;changed.run();String previous=selected();
        worker.execute(()->{
            String failure=null,path=null,realm="";
            com.winlator.wowmobile.official.ForeverInstallation modern=null;
            try{
                File executable = new GameFolder(root).getWowExe();
                if (ForeverClient.available())
                    modern = com.winlator.wowmobile.official.ForeverInstallation.forSelection(root, executable);
                if (modern == null) {
                    PublicClientValidator.validate(root, executable, OctoClient::matches);
                    path = root.getCanonicalPath();
                    realm = ClientRealmFile.read(root);
                }
            }
            catch(IOException|SecurityException e){failure=e.getMessage();}
            String error=failure,chosen=path,host=realm;
            final com.winlator.wowmobile.official.ForeverInstallation forever=modern;
            activity.runOnUiThread(()->{
                selecting=false;if(disposed||activity.isFinishing()||activity.isDestroyed())return;
                if(busy.getAsBoolean()||!previous.equals(selected())){changed.run();return;}
                if(error!=null){
                    try{clients.remove(root.getCanonicalPath());}catch(IOException ignored){}
                    remembered=selected();save();
                    dialogs.get().setTitle("Client unavailable").setMessage(error).setPositiveButton("Close",null).show();changed.run();return;
                }
                changed.run();
                if(forever!=null){confirmForeverFolder(forever,root,previous);return;}
                PublicOfficialDownloads.clear(activity);
                if(chosen.equals(previous))return;
                confirmRealm(new File(chosen),previous,host);
            });
        });
    }
    private void confirmForeverFolder(com.winlator.wowmobile.official.ForeverInstallation game,File originalSelection,String previous) {
        String unsupported=ForeverClient.unavailableReason(activity);
        if(unsupported!=null){dialogs.get().setTitle("WoW Forever").setMessage(unsupported).setPositiveButton("Close",null).show();return;}
        String message=ImitoLanguage.label(activity,"Use this existing Forever folder without copying it? Battle.net will handle sign-in, verification and updates. Files on external storage will be kept when you remove app setup.");
        if(game.executable==null)message+="\n\n"+ImitoLanguage.label(activity,"Battle.net must finish downloading or repair the Windows ARM64 client before you can play.");
        message+="\n\n"+ImitoLanguage.label(activity,"If Battle.net asks where the game is installed, choose Locate game and select:")+"\nC:\\Program Files (x86)\\World of Warcraft";
        AlertDialog confirm=dialogs.get().setTitle("Use existing Forever folder?").setMessage(message)
                .setNegativeButton("Cancel",null).setPositiveButton("Use folder",(dialog,which)->{
                    if(disposed||busy.getAsBoolean())return;
                    cancelDiscovery();
                    if(working()||!previous.equals(selected()))return;
                    List<File> volumes=new ArrayList<>();volumes.add(Environment.getExternalStorageDirectory());
                    StorageManager manager=activity.getSystemService(StorageManager.class);
                    if(manager!=null)for(StorageVolume volume:manager.getStorageVolumes())if(volume.getDirectory()!=null)volumes.add(volume.getDirectory());
                    List<File> legacy=new ArrayList<>();for(String path:savedPaths)legacy.add(new File(path));
                    selecting=true;changed.run();
                    worker.execute(()->{
                        String failure=null;
                        try{com.winlator.wowmobile.official.ForeverExternalStorage.select(activity.getFilesDir(),originalSelection,volumes,legacy,
                                ()->!disposed&&settings.edit().putBoolean(ForeverClient.PREFERENCE,true).commit());}
                        catch(IOException|RuntimeException error){failure=error.getMessage();if(failure==null)failure="Cannot save this selection. Please try again.";}
                        final String error=failure;
                        activity.runOnUiThread(()->{
                            selecting=false;if(disposed||activity.isFinishing()||activity.isDestroyed())return;
                            if(error==null){configuredForeverRoot=game.root.getPath();foreverInstallations.add(configuredForeverRoot);}
                            changed.run();
                            if(error!=null)dialogs.get().setTitle("WoW Forever").setMessage(error).setPositiveButton("Close",null).show();
                        });
                    });
                }).create();
        activeDialog=confirm;
        confirm.setOnDismissListener(d->{if(activeDialog==confirm)activeDialog=null;});
        confirm.show();
    }
    private void chooseForever() {
        if(!ForeverClient.available()||disposed||busy.getAsBoolean())return;
        cancelDiscovery();
        if(working())return;
        String unsupported=ForeverClient.unavailableReason(activity);
        if(unsupported!=null){dialogs.get().setTitle("WoW Forever").setMessage(unsupported)
                .setPositiveButton("Close",null).show();return;}
        if(!settings.edit().putBoolean(ForeverClient.PREFERENCE,true).commit()){
            dialogs.get().setTitle("WoW Forever").setMessage("Cannot save this selection. Please try again.")
                    .setPositiveButton("Close",null).show();return;
        }
        PublicOfficialDownloads.clear(activity);
        // Keep the previous legacy folder and every client's realm unchanged.
        changed.run();
    }
    private void confirmRealm(File root,String previous,String host) {
        AlertDialog.Builder builder=dialogs.get();EditText input=new EditText(builder.getContext());
        input.setSingleLine(true);input.setHint("login.example.org");input.setText(host);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        int pad=(int)(20*activity.getResources().getDisplayMetrics().density);input.setPadding(pad,pad,pad,pad);
        AlertDialog box=builder.setTitle("Confirm realm").setMessage(label(root)+"\nConfirm this client's server address, or enter a different one.")
                .setView(input).setPositiveButton("Use client",null).setNegativeButton("Cancel",null).create();
        box.setOnShowListener(d->box.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(disposed||busy.getAsBoolean()||!previous.equals(selected())){box.dismiss();return;}
            String address;try{address=WrathRTRealm.normalize(input.getText().toString());}
            catch(IllegalArgumentException e){input.setError(ImitoLanguage.text(activity,e.getMessage()));return;}
            if(!root.canRead()||!root.canWrite()){input.setError(ImitoLanguage.label(activity,"Reconnect the client's storage and try again."));return;}
            if(!WrathRTRealmSettings.saveForFolder(activity,root,address)||
                    !settings.edit().putString(WowMobileActivity.PREF_GAME_FOLDER,root.getPath())
                            .putBoolean(ForeverClient.PREFERENCE,false).commit()) {
                input.setError(ImitoLanguage.label(activity,"Cannot save this client. Please try again."));return;
            }
            remembered="";rememberSelection();box.dismiss();changed.run();
        }));
        box.show();
    }
}
