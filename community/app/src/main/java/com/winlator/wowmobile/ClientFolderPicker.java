package com.winlator.wowmobile;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Environment;
import android.os.storage.*;
import android.provider.Settings;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.function.*;

/** Manual selection only: never imports, copies or deletes the selected game. */
public final class ClientFolderPicker {
    private final Activity activity;
    private final Supplier<AlertDialog.Builder> dialogs;
    private final Consumer<File> select;
    private final SharedPreferences state;
    private AlertDialog open;
    private boolean awaitingAccess;
    public ClientFolderPicker(Activity activity,Supplier<AlertDialog.Builder> dialogs,Consumer<File> select) {
        this.activity=activity;this.dialogs=dialogs;this.select=select;
        state=activity.getSharedPreferences("imito_manual_folder",0);
    }
    public boolean busy(){return open!=null || awaitingAccess;}
    void chooseAppFolder() {
        File folder=activity.getExternalFilesDir(null);
        if(!busy() && folder!=null)browse(folder,folder);
    }
    private void show(AlertDialog.Builder builder) {
        AlertDialog dialog=builder.create();open=dialog;
        dialog.setOnDismissListener(d->{if(open==dialog)open=null;});dialog.show();
    }
    public void start() {
        if(busy())return;
        if(Environment.isExternalStorageManager()){defaultFolder();return;}
        File appFolder=activity.getExternalFilesDir(null);
        AlertDialog.Builder chooser=dialogs.get().setTitle("Game files")
                .setMessage(appFolder!=null?"Choose the app’s folder, or allow access to use a folder elsewhere.":
                        "Allow storage access to choose your WoW client folder.")
                .setPositiveButton("Allow access",(d,w)->{
                    awaitingAccess=true;state.edit().putBoolean("awaiting_access",true).commit();
                    try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+activity.getPackageName())));}
                    catch(ActivityNotFoundException e){try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}
                    catch(ActivityNotFoundException absent){awaitingAccess=false;state.edit().remove("awaiting_access").apply();}}
                }).setNegativeButton("Cancel",null);
        if(appFolder!=null)chooser.setNeutralButton("App folder",(d,w)->browse(appFolder,appFolder));
        show(chooser);
    }
    public void resume() {
        if(!awaitingAccess&&!state.getBoolean("awaiting_access",false))return;
        awaitingAccess=false;state.edit().remove("awaiting_access").apply();
        if(Environment.isExternalStorageManager())defaultFolder();
    }
    private void defaultFolder() {
        File root=Environment.getExternalStorageDirectory(),folder=new File(root,"WoW-Imito/Client");
        if(!folder.isDirectory()&&!folder.mkdirs())folder=root;
        browse(root,folder);
    }
    private void storage() {
        List<File> roots=new ArrayList<>();List<String> labels=new ArrayList<>();
        roots.add(Environment.getExternalStorageDirectory());labels.add("Internal storage");
        StorageManager manager=activity.getSystemService(StorageManager.class);
        if(manager!=null)for(StorageVolume volume:manager.getStorageVolumes()) {
            File directory=volume.getDirectory();
            if(directory!=null&&directory.canRead()&&!roots.contains(directory)){
                roots.add(directory);labels.add(volume.getDescription(activity));
            }
        }
        show(dialogs.get().setTitle("Choose storage").setItems(labels.toArray(new String[0]),(d,w)->browse(roots.get(w),roots.get(w)))
                .setNegativeButton("Cancel",null));
    }
    private void browse(File root,File folder) {
        if(!inside(root,folder)){unavailableFolder();return;}
        File[] entries=folder.listFiles(f->f.isDirectory()&&!Files.isSymbolicLink(f.toPath())&&!f.getName().startsWith("."));
        if(entries==null){unavailableFolder();return;}
        Arrays.sort(entries,Comparator.comparing(File::getName,String.CASE_INSENSITIVE_ORDER));
        List<File> paths=new ArrayList<>();List<String> names=new ArrayList<>();
        if(!folder.equals(root)){paths.add(folder.getParentFile());names.add(".. / Parent folder");}
        for(File entry:entries){paths.add(entry);names.add(entry.getName()+"/");}
        String title=folder.equals(root)?"Choose game folder":folder.getPath().substring(root.getPath().length()+1);
        AlertDialog.Builder picker=dialogs.get().setTitle(title)
                .setItems(names.toArray(new String[0]),(d,w)->browse(root,paths.get(w)))
                .setPositiveButton("Use this folder",(d,w)->{
                    open=null;
                    if(inside(root,folder))select.accept(folder);
                    else unavailableFolder();
                })
                .setNegativeButton("Cancel",null);
        if(Environment.isExternalStorageManager())picker.setNeutralButton("Storage",(d,w)->storage());
        show(picker);
    }
    static boolean inside(File root,File folder) {
        try {return folder.getCanonicalFile().toPath().startsWith(root.getCanonicalFile().toPath());}
        catch(IOException|SecurityException inaccessible){return false;}
    }
    private void unavailableFolder() {
        show(dialogs.get().setTitle("Game files")
                .setMessage("This folder is not accessible. Choose another folder or check storage access.")
                .setPositiveButton("Close",null));
    }
}
