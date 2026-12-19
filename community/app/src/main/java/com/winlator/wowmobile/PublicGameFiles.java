package com.winlator.wowmobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import androidx.preference.PreferenceManager;
import com.winlator.R;
import com.winlator.wowmobile.official.ForeverClient;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executor;

/** Local folder selection uses direct file access; no 18 GB import copy. */
public final class PublicGameFiles {
    private final Activity activity;
    private final Executor worker;
    private final Runnable changed;
    private final Runnable findClients;
    private final java.util.function.Consumer<File> selectClient;
    private final java.util.function.BooleanSupplier blocked;
    private final ClientFolderPicker appFolders;
    private AlertDialog activeFiles;
    private boolean permissionPending, checking;
    private PublicOfficialDownloads official;
    public PublicGameFiles(Activity activity,Executor worker,Runnable changed,Runnable findClients,java.util.function.Consumer<File> selectClient,java.util.function.BooleanSupplier blocked){
        this.activity=activity;this.worker=worker;this.changed=changed;this.findClients=findClients;this.selectClient=selectClient;this.blocked=blocked;
        appFolders=new ClientFolderPicker(activity,this::dialog,this::select);
    }
    public boolean busy(){return checking||permissionPending||appFolders.busy()||(official!=null&&official.busy())||(activeFiles!=null && activeFiles.isShowing());}
    private AlertDialog.Builder dialog(){return PublicTheme.dialog(activity);}
    private void error(String message){if(!activity.isFinishing())dialog().setTitle("Game files").setMessage(message).setPositiveButton("Close",null).show();}
    public void show(){
        if(checking)return;
        if(GameDownloadService.pending(activity)){
            dialog().setTitle("Download in progress").setMessage("Your download continues in the background. You can minimise the app.")
                .setPositiveButton("Pause",(d,w)->{GameDownloadService.pause(activity);changed.run();})
                .setNegativeButton("Close",null).show();return;
        }
        if(blocked.getAsBoolean())return;
        fileDialog(GameFilesPage.SOURCE, false);
    }

    AlertDialog fileDialog(GameFilesPage page, boolean preview) {
        AlertDialog.Builder builder = dialog();
        LinearLayout panel = new LinearLayout(builder.getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setFocusableInTouchMode(true);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        panel.setPadding(pad, pad / 2, pad, pad / 2);
        ScrollView scroll = new ScrollView(panel.getContext());
        scroll.addView(panel);
        builder.setView(scroll);
        if (page == GameFilesPage.SOURCE) {
            builder.setTitle("Game files").setNegativeButton("Cancel", null);
        } else {
            builder.setTitle(page == GameFilesPage.DEVICE ? R.string.files_on_device : R.string.files_from_link);
            builder.setNegativeButton("Back", (d, w) -> { if (!preview) fileDialog(GameFilesPage.SOURCE, false); });
        }
        if (page == GameFilesPage.ZIP) builder.setPositiveButton(activity.getString(R.string.tour_download_zip), null);
        AlertDialog box = builder.create();
        switch (page) {
            case SOURCE:
                action(panel, R.id.ImitoFilesDevice, R.string.files_on_device, v -> {
                    if (!preview) { box.dismiss(); fileDialog(GameFilesPage.DEVICE, false); }
                });
                action(panel, R.id.ImitoFilesZip, R.string.files_from_link, v -> {
                    if (!preview) { box.dismiss(); fileDialog(GameFilesPage.ZIP, false); }
                });
                {
                    Button download=new Button(panel.getContext(),null,0,R.style.WowPublicButton);
                    download.setId(R.id.ImitoFilesDownload);
                    download.setText(ImitoLanguage.label(activity,"Download a client"));download.setAllCaps(false);
                    download.setOnClickListener(v->{if(!preview){box.dismiss();showOfficial();}});panel.addView(download);
                }
                File managed = new File(activity.getFilesDir(), "public-download");
                if (!preview && managed.exists())
                    action(panel, View.NO_ID, R.string.files_remove_download, v -> confirmRemoval(box, managed));
                break;
            case DEVICE:
                TextView instructions=help(panel, R.string.files_local_help);
                if(ForeverClient.available())instructions.append("\n\n"+ImitoLanguage.label(activity,
                        "For Forever, export the whole World of Warcraft folder to shared storage, including .build.info, Data and _forever_. Choose that folder here. Battle.net may need to repair or update it."));
                action(panel, R.id.ImitoFindClients, R.string.files_find_installed, v -> {
                    if (!preview) { box.dismiss(); findClients.run(); }
                });
                action(panel, R.id.ImitoChooseFolder, R.string.tour_choose_folder, v -> {
                    if (!preview) { box.dismiss(); choose(); }
                });
                break;
            case ZIP:
                setupZip(box, panel, preview);
                break;
        }
        if (!preview && page != GameFilesPage.SOURCE) {
            box.setCanceledOnTouchOutside(false);
            box.setOnCancelListener(d -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) fileDialog(GameFilesPage.SOURCE, false);
            });
        }
        activeFiles = box;
        box.setOnDismissListener(d -> { if (activeFiles == box) activeFiles = null; });
        panel.requestFocus();
        box.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        box.show();
        return box;
    }

    private void action(LinearLayout panel, int id, int caption, View.OnClickListener click) {
        Button button = new Button(panel.getContext(), null, 0, R.style.WowPublicButton);
        button.setId(id);
        button.setText(caption);
        button.setAllCaps(false);
        button.setOnClickListener(click);
        panel.addView(button);
    }

    private TextView help(LinearLayout panel, int message) {
        TextView text = new TextView(panel.getContext());
        PublicTheme.text(text);
        text.setText(message);
        text.setTextSize(15);
        text.setPadding(0, 0, 0, Math.round(6 * activity.getResources().getDisplayMetrics().density));
        panel.addView(text);
        return text;
    }

    private void setupZip(AlertDialog box, LinearLayout panel, boolean preview) {
        TextView prompt = help(panel, R.string.tour_link_body);
        EditText link=new EditText(panel.getContext());link.setId(R.id.ImitoClientZipLink);link.setHint("https://…/client.zip");link.setSingleLine(true);link.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        prompt.setLabelFor(link.getId());
        link.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        if (!preview) link.setText(activity.getSharedPreferences(GameDownloadService.PREFS,0).getString("zip_url",""));
        panel.addView(link);
        if (preview) return;
        box.setOnShowListener(ignored->box.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=link.getText().toString().trim();
            try{RemoteZipChannel.validate(value);}catch(IOException e){link.setError(ImitoLanguage.text(activity,e.getMessage()));return;}
            ClientUpdateController.clearOperation(activity);
            PublicOfficialDownloads.clear(activity);
            activity.getSharedPreferences(GameDownloadService.PREFS,0).edit().putString("zip_url",value).putString("state","idle").apply();
            SharedPreferences chosen=PreferenceManager.getDefaultSharedPreferences(activity);
            String current=chosen.getString(WowMobileActivity.PREF_GAME_FOLDER,"");
            String destination=PublicClientStorage.client().getAbsolutePath();
            if(current.equals(destination)||current.startsWith(destination+File.separator))
                chosen.edit().remove(WowMobileActivity.PREF_GAME_FOLDER).commit();
            box.dismiss();startDownload();
        }));
    }

    private void confirmRemoval(AlertDialog box, File managed) {
        dialog().setTitle("Remove downloaded client?")
            .setMessage(ImitoLanguage.format(activity,"Remove this app's recorded downloads from %1$s? Files copied by you, modified files and saved settings are kept. Other folders are not touched.",ImitoLanguage.label(activity,"Internal storage")+"/WoW-Imito/Client"))
            .setPositiveButton("Remove",(d,w)->{
                box.dismiss();checking=true;
                worker.execute(()->{String failure=null;try{
                    if(GameDownloadService.pending(activity))throw new IOException("Pause the download before removing its files.");
                    File base=managed.getCanonicalFile();
                    if(!base.getParentFile().equals(activity.getFilesDir().getCanonicalFile())||!base.getName().equals("public-download"))throw new IOException("Invalid download folder.");
                    PublicZipInstaller.removeDownloaded(base,PublicClientStorage.client());
                    deleteOwned(base);
                    SharedPreferences preferences=PreferenceManager.getDefaultSharedPreferences(activity);
                    String selected=preferences.getString(WowMobileActivity.PREF_GAME_FOLDER,"");
                    String destination=PublicClientStorage.client().getAbsolutePath();
                    if(selected.equals(destination)||selected.startsWith(destination+File.separator))preferences.edit().remove(WowMobileActivity.PREF_GAME_FOLDER).commit();
                    activity.getSharedPreferences(GameDownloadService.PREFS,0).edit().clear().commit();
                }catch(IOException e){failure=e.getMessage();}
                String result=failure;activity.runOnUiThread(()->{checking=false;changed.run();if(result!=null)error(result);});});
            }).setNegativeButton("Cancel",null).show();
    }
    private static void deleteOwned(File file)throws IOException {
        if(Files.isSymbolicLink(file.toPath())){Files.delete(file.toPath());return;}
        if(file.isDirectory()){File[] children=file.listFiles();if(children==null)throw new IOException("Cannot read download folder.");for(File f:children)deleteOwned(f);}
        Files.deleteIfExists(file.toPath());
    }
    private void choose(){
        if(!Environment.isExternalStorageManager()){requestAccess("folder");return;}
        volumes();
    }
    private void startDownload(){
        if(!Environment.isExternalStorageManager()){requestAccess("download");return;}
        GameDownloadService.start(activity);changed.run();
    }
    private void showOfficial(){
        if(!Environment.isExternalStorageManager()){requestAccess("official");return;}
        if(official==null)official=new PublicOfficialDownloads(activity,worker,changed,selectClient,this::choose);
        official.show();
    }
    private void requestAccess(String action){
        boolean allowAppFolder=action.equals("folder") && activity.getExternalFilesDir(null)!=null;
        AlertDialog.Builder permission=dialog().setTitle("Access your game folder")
                .setPositiveButton("Open Android settings",(d,w)->{
                    permissionPending=true;
                    activity.getSharedPreferences("public_import",0).edit().putString("pending_action",action).commit();
                    try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+activity.getPackageName())));}
                    catch(ActivityNotFoundException e){activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
                }).setNegativeButton("Cancel",null);
        if(allowAppFolder)permission.setMessage("Choose the app’s folder, or allow access to use a folder elsewhere.")
                .setNeutralButton("App folder",(d,w)->appFolders.chooseAppFolder());
        else permission.setMessage(R.string.files_access_help);
        permission.show();
    }
    public void resume(){
        SharedPreferences state=activity.getSharedPreferences("public_import",0);
        if(permissionPending||state.contains("pending_action")||state.getBoolean("pending_folder",false)){
            String action=state.getString("pending_action","folder");
            permissionPending=false;state.edit().remove("pending_action").remove("pending_folder").commit();
            if(Environment.isExternalStorageManager()) {
                if(action.equals("download"))startDownload();else if(action.equals("official"))showOfficial();else volumes();
            }
        }
    }
    private void volumes(){
        List<File> roots=new ArrayList<>();roots.add(Environment.getExternalStorageDirectory());
        android.os.storage.StorageManager storage=activity.getSystemService(android.os.storage.StorageManager.class);
        for(android.os.storage.StorageVolume volume:storage.getStorageVolumes()){
            File path=volume.getDirectory();if(path!=null && path.canRead() && !roots.contains(path))roots.add(path);
        }
        if(roots.size()==1){browse(roots.get(0),roots.get(0));return;}
        String[] labels=new String[roots.size()];for(int i=0;i<labels.length;i++){
            labels[i]=i==0?ImitoLanguage.label(activity,"Internal storage"):ImitoLanguage.format(activity,"SD / external storage (%1$s)",roots.get(i).getName());
            for(android.os.storage.StorageVolume volume:storage.getStorageVolumes())
                if(i>0&&roots.get(i).equals(volume.getDirectory()))labels[i]=ImitoLanguage.format(activity,"SD / external storage (%1$s)",volume.getDescription(activity));
        }
        dialog().setTitle("Choose storage").setItems(labels,(d,w)->browse(roots.get(w),roots.get(w))).setNegativeButton("Cancel",null).show();
    }
    private void browse(File root,File folder){
        File[] entries=folder.listFiles(f->f.isDirectory()&&!Files.isSymbolicLink(f.toPath())&&!f.getName().startsWith("."));
        if(entries==null){error("This folder is not accessible. Choose a folder outside Android/data and Android/obb.");return;}
        Arrays.sort(entries,(a,b)->a.getName().compareToIgnoreCase(b.getName()));
        String[] names=new String[entries.length];for(int i=0;i<names.length;i++)names[i]=entries[i].getName()+"/";
        String relative=folder.equals(root)?"Choose game folder":folder.getPath().substring(root.getPath().length()+1);
        dialog().setTitle(relative)
            .setItems(names,(d,w)->browse(root,entries[w]))
            .setPositiveButton("Use this folder",(d,w)->select(folder))
            .setNeutralButton("Storage",(d,w)->volumes())
            .setNegativeButton("Cancel",null).show();
    }
    private void select(File folder){
        checking=true;
        AlertDialog progress=dialog().setTitle("Checking client").setMessage("Recognising your WoW client...").setCancelable(false).show();
        worker.execute(()->{
            File result=null;String failure=null;
            try {
                if(ForeverClient.available())
                    result=com.winlator.wowmobile.official.ForeverInstallation.manualFolder(folder,new GameFolder(folder).getWowExe());
                if(result==null)result=PublicClientValidator.find(folder,OctoClient::matches);
            } catch(IOException | SecurityException e){
                failure=e.getMessage();
                if(failure==null)failure="This folder is not accessible. Choose a folder outside Android/data and Android/obb.";
            }
            File selected=result;String message=failure;
            activity.runOnUiThread(()->{
                checking=false;if(activity.isFinishing()||activity.isDestroyed())return;progress.dismiss();
                if(selected==null){error(message);return;}
                ClientUpdateController.clearOperation(activity);
                PublicOfficialDownloads.clear(activity);
                selectClient.accept(selected);
            });
        });
    }
}
