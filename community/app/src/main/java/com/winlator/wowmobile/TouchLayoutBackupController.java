package com.winlator.wowmobile;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.provider.DocumentsContract;
import com.winlator.wowmobile.official.ForeverStorage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Local document picker and confirmation for a single client's Touch UI layouts. */
public final class TouchLayoutBackupController {
    private static final int EXPORT=7322, IMPORT=7323;
    private static final String PICKER_STATE="imito_touch_layout_picker";
    private static final String TITLE="Touch UI layout backup";
    private static final String FILE_UNAVAILABLE="Could not open the layout backup. Close the game and check the selected file.";
    private static final String RECOVERY_FAILED="Could not recover the interrupted Touch UI layout import. Your local files were preserved where they had changed.";
    private static final String RECOVERY_CONFLICT="A layout file changed after an interrupted import. Open Touch UI layout backup in Options to keep your current layouts.";
    private static final String PEER_RECOVERY="This client has an interrupted layout import. Open Touch UI layout backup in Options to finish recovery.";
    private final Activity activity;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Supplier<GameFolder> selectedClassic;
    private Bundle pending;

    TouchLayoutBackupController(Activity activity,Supplier<GameFolder> selectedClassic,Bundle savedState) {
        this.activity=activity;
        this.selectedClassic=selectedClassic;
        if(savedState!=null)pending=savedState.getBundle(PICKER_STATE);
    }

    void save(Bundle state) {
        if(pending!=null)state.putBundle(PICKER_STATE,pending);
    }

    void dispose() { worker.shutdown(); }

    void show(boolean forever) {
        run(()->{
            GameFolder selected=forever?null:selectedClassic.get();
            TouchLayoutBackupData.Client client=selectedFamily(forever,selected);
            Path root=selectedRoot(forever,selected);
            String owner=forever?null:classicOwner(activity);
            List<TouchLayoutBackupFiles.Account> accounts;
            try(AutoCloseable lease=lease(client,root)) {
                Path install=root.toRealPath();
                try { recover(activity.getFilesDir(),install,client,owner); }
                catch(RecoveryFailure unavailable) {
                    Throwable cause=unavailable.getCause();
                    if(cause instanceof TouchLayoutBackupFiles.Conflict) {
                        String token=((TouchLayoutBackupFiles.Conflict)cause).token();
                        activity.runOnUiThread(()->confirmRecovery(install,client,owner,token));
                    } else if(cause instanceof TouchLayoutBackupFiles.PeerConflict) {
                        String token=((TouchLayoutBackupFiles.PeerConflict)cause).token();
                        activity.runOnUiThread(()->confirmPeerRecovery(install,client,owner,token));
                    } else throw unavailable;
                    return;
                }
                if(client==null)throw new IOException("Unrecognized game client");
                accounts=TouchLayoutBackupFiles.accounts(install,client);
            }
            activity.runOnUiThread(()->choose(accounts));
        });
    }

    private void choose(List<TouchLayoutBackupFiles.Account> accounts) {
        if(!live())return;
        if(accounts.isEmpty()) {
            message("No character layouts were found. Enter the game with the Touch UI enabled first.");
            return;
        }
        if(accounts.size()==1) { actions(accounts.get(0)); return; }
        CharSequence[] labels=new CharSequence[accounts.size()];
        for(int i=0;i<accounts.size();i++) {
            TouchLayoutBackupFiles.Account account=accounts.get(i);
            TouchLayoutBackupData.CharacterKey example=account.characters.keySet().iterator().next();
            labels[i]=example.name()+" · "+example.realm()+" ("+account.characters.size()+")";
        }
        PublicTheme.dialog(activity).setTitle(TITLE).setItems(labels,(d,which)->actions(accounts.get(which)))
                .setNegativeButton("Cancel",null).show();
    }

    private void actions(TouchLayoutBackupFiles.Account account) {
        String[] choices={"Export layouts","Import layouts"};
        PublicTheme.dialog(activity).setTitle(TITLE).setItems(choices,(d,which)->pick(account,which==0?EXPORT:IMPORT))
                .setNegativeButton("Cancel",null).show();
    }

    private void pick(TouchLayoutBackupFiles.Account account,int request) {
        pending=new Bundle();
        pending.putInt("request",request);
        pending.putString("family",account.client.name());
        pending.putString("installation",account.install.toString());
        pending.putString("account",account.folder.getFileName().toString());
        Intent intent=new Intent(request==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(request==EXPORT?"application/octet-stream":"*/*");
        if(request==EXPORT)intent.putExtra(Intent.EXTRA_TITLE,"Touch-UI"+TouchLayoutBackupData.FILE_EXTENSION);
        try { activity.startActivityForResult(intent,request); }
        catch(ActivityNotFoundException unavailable) {pending=null;message("No file picker is available.");}
    }

    boolean result(int request,int status,Intent data) {
        if(request!=EXPORT && request!=IMPORT)return false;
        Bundle selection=pending;
        pending=null;
        if(status!=Activity.RESULT_OK || data==null || data.getData()==null)return true;
        if(selection==null || selection.getInt("request")!=request) {
            message(FILE_UNAVAILABLE);
            return true;
        }
        Uri document=data.getData();
        int access=request==EXPORT ? Intent.FLAG_GRANT_WRITE_URI_PERMISSION : Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if(!ContentResolver.SCHEME_CONTENT.equals(document.getScheme()) || (data.getFlags() & access)==0
                || (activity.getPackageName()+".FileProvider").equals(document.getAuthority())
                || !DocumentsContract.isDocumentUri(activity,document)
                || activity.checkUriPermission(document,Process.myPid(),Process.myUid(),access)!=PackageManager.PERMISSION_GRANTED) {
            message(FILE_UNAVAILABLE);
            return true;
        }
        run(()->{
            boolean forever=com.winlator.wowmobile.official.ForeverClient.selected(activity);
            GameFolder selected=forever?null:selectedClassic.get();
            TouchLayoutBackupData.Client client=selectedFamily(forever,selected);
            Path root=selectedRoot(forever,selected).toRealPath();
            String owner=forever?null:classicOwner(activity);
            if(client==null || !client.name().equals(selection.getString("family"))
                    || !root.toString().equals(selection.getString("installation")))
                throw new IOException("Selected installation changed");
            if(request==EXPORT) {
                byte[] content;
                try(AutoCloseable lease=lease(client,root)) {
                    recover(activity.getFilesDir(),root,client,owner);
                    content=findAccount(root,client,selection).export().encode().getBytes(StandardCharsets.UTF_8);
                }
                try(OutputStream output=activity.getContentResolver().openOutputStream(document,"wt")) {
                    if(output==null)throw new IOException("Could not open backup document");
                    output.write(content);
                }
                activity.runOnUiThread(()->message("Touch UI layout backup saved."));
            } else {
                TouchLayoutBackupData backup;
                try(InputStream input=activity.getContentResolver().openInputStream(document)) {
                    if(input==null)throw new IOException("Could not open backup document");
                    backup=TouchLayoutBackupData.decode(TouchLayoutBackupFiles.read(input,TouchLayoutBackupData.MAX_BACKUP_BYTES));
                }
                TouchLayoutBackupFiles.ImportPlan preview;
                try(AutoCloseable lease=lease(client,root)) {
                    recover(activity.getFilesDir(),root,client,owner);
                    preview=findAccount(root,client,selection).preview(backup);
                }
                activity.runOnUiThread(()->confirm(preview));
            }
        });
        return true;
    }

    private void confirm(TouchLayoutBackupFiles.ImportPlan preview) {
        if(!live())return;
        if(!preview.hasChanges()) {message("These layouts are already in place or no matching characters were found.");return;}
        CharSequence note=ImitoLanguage.format(activity,
                "Matching characters: %1$d. Skipped: %2$d. Import replaces their layouts and the account layout copies.",
                preview.matches,preview.skipped);
        PublicTheme.dialog(activity).setTitle(TITLE).setMessage(note).setNegativeButton("Cancel",null)
                .setPositiveButton("Import layouts",(d,w)->run(()->{
                    String owner=preview.account.client==TouchLayoutBackupData.Client.FOREVER?null:classicOwner(activity);
                    try(AutoCloseable lease=lease(preview.account.client,preview.account.install)) {
                        recover(activity.getFilesDir(),preview.account.install,preview.account.client,owner);
                        preview.apply(activity.getFilesDir().toPath(),owner);
                    }
                    activity.runOnUiThread(()->message("Touch UI layouts restored."));
                })).show();
    }

    private void confirmRecovery(Path install,TouchLayoutBackupData.Client client,String owner,String token) {
        if(!live())return;
        PublicTheme.dialog(activity).setTitle(TITLE)
                .setMessage("Some layout files were edited after the import stopped. Other files were restored. Keep the edits and finish recovery?")
                .setNegativeButton("Cancel",null).setPositiveButton("Keep current layouts",(d,w)->run(()->{
                    try(AutoCloseable lease=lease(client,install)) {
                        try { TouchLayoutBackupFiles.keepCurrent(activity.getFilesDir().toPath(),install,client,owner,token); }
                        catch(IOException failure) { throw new RecoveryFailure(failure); }
                    }
                    activity.runOnUiThread(()->message("Your current layouts were kept. You can start the game now."));
                })).show();
    }

    private void confirmPeerRecovery(Path install,TouchLayoutBackupData.Client expected,String owner,String token) {
        if(!live())return;
        PublicTheme.dialog(activity).setTitle(TITLE)
                .setMessage("Open the app edition that started this import to restore its layouts. If its data is unavailable, you can keep the files as they are and unlock the client. Some layouts may already have changed. Unlocking cancels automatic recovery.")
                .setNegativeButton("Cancel",null).setPositiveButton("Keep files and unlock",(d,w)->run(()->{
                    try(ClientUpdateLease lease=ClientUpdateLease.update(install.toFile())) {
                        GameFolder selected=selectedClassic.get();
                        if(selected==null || !selected.root.toPath().toRealPath().equals(install)
                                || selectedFamily(false,selected)!=expected)
                            throw new IOException("Selected installation changed");
                        try { TouchLayoutBackupFiles.clearPeerMarker(install,owner,token); }
                        catch(IOException failure) { throw new RecoveryFailure(failure); }
                    }
                    activity.runOnUiThread(()->message("Automatic recovery was cancelled. The current files were kept."));
                })).show();
    }

    private AutoCloseable lease(TouchLayoutBackupData.Client client,Path root) throws IOException {
        return client==TouchLayoutBackupData.Client.FOREVER
                ? ForeverStorage.acquire(activity.getFilesDir()) : ClientUpdateLease.update(root.toFile());
    }

    private static TouchLayoutBackupFiles.Account findAccount(Path root,TouchLayoutBackupData.Client client,Bundle selection) throws IOException {
        for(TouchLayoutBackupFiles.Account account:TouchLayoutBackupFiles.accounts(root,client))
            if(account.folder.getFileName().toString().equals(selection.getString("account")))return account;
        throw new IOException("Selected account is unavailable");
    }

    private Path selectedRoot(boolean forever,GameFolder classic) throws IOException {
        if(forever)return ForeverStorage.gameFolder(activity.getFilesDir()).toPath();
        if(classic==null)throw new IOException("No selected game client");
        return classic.root.toPath();
    }

    private TouchLayoutBackupData.Client selectedFamily(boolean forever,GameFolder classic) throws IOException {
        if(forever)return TouchLayoutBackupData.Client.FOREVER;
        if(classic==null)throw new IOException("No selected game client");
        return classicFamily(installedFamily(classic,WrathRTRealmSettings.selected(activity)));
    }

    /** The caller already owns the same installation lease used by the document picker. */
    static void recoverClassic(Context context,File game,WowClientVersion.Family family) throws IOException {
        TouchLayoutBackupData.Client client=classicFamily(family);
        recover(context.getFilesDir(),game.toPath(),client,classicOwner(context));
    }

    private static String classicOwner(Context context) {
        return "pub.wowimito".equals(context.getPackageName()) ? "public-edition" : "private-edition";
    }

    /** A recreated classic activity can reacquire its lease without the launcher. */
    public static void recoverRestoredClassic(Context context,File game,String realm) throws IOException {
        recoverClassic(context,game,installedFamily(new GameFolder(game),realm));
    }

    /** Called under the Forever storage lease before starting Battle.net. */
    public static void recoverForever(File files) throws IOException {
        File game=ForeverStorage.gameFolder(files);
        if(game.isDirectory())recover(files,game.toPath(),TouchLayoutBackupData.Client.FOREVER,null);
    }

    private static TouchLayoutBackupData.Client classicFamily(WowClientVersion.Family family) {
        switch(family) {
            case VANILLA: return TouchLayoutBackupData.Client.VANILLA;
            case TBC: return TouchLayoutBackupData.Client.TBC;
            case WOTLK: return TouchLayoutBackupData.Client.WRATH;
            default: return null;
        }
    }

    private static WowClientVersion.Family installedFamily(GameFolder game,String realm) {
        try { return PublicClientValidator.clientFamily(game.getLaunchExe(realm)); }
        catch(IOException unavailable) { return WowClientVersion.Family.UNKNOWN; }
    }

    private static void recover(File files,Path root,TouchLayoutBackupData.Client client,String owner) throws RecoveryFailure {
        try { TouchLayoutBackupFiles.recover(files.toPath(),root,client,owner); }
        catch(IOException unavailable) { throw new RecoveryFailure(unavailable); }
    }

    static final class RecoveryFailure extends IOException {
        RecoveryFailure(IOException cause) {
            super(cause instanceof TouchLayoutBackupFiles.Conflict ? RECOVERY_CONFLICT
                    : cause instanceof TouchLayoutBackupFiles.PeerConflict ? PEER_RECOVERY : RECOVERY_FAILED,cause);
        }
    }

    private boolean live(){return !activity.isFinishing() && !activity.isDestroyed();}
    private void message(String text) {
        if(live())PublicTheme.dialog(activity).setTitle(TITLE).setMessage(ImitoLanguage.text(activity,text))
                .setPositiveButton("Close",null).show();
    }
    private interface Operation {void perform() throws Exception;}
    private void run(Operation operation) {
        worker.execute(()->{
            try { operation.perform(); }
            catch(RecoveryFailure unavailable) { activity.runOnUiThread(()->message(unavailable.getMessage())); }
            catch(Exception unavailable) {
                activity.runOnUiThread(()->message(FILE_UNAVAILABLE));
            }
        });
    }
}
