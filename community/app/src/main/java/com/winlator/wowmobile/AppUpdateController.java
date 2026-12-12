package com.winlator.wowmobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import com.winlator.BuildConfig;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.json.JSONObject;

/** Foreground update checks and system-owned APK downloads. */
public final class AppUpdateController {
    public static final int INSTALL_REQUEST = 4131;
    private static final AppUpdateCheck<AppUpdateRelease> startupCheck = new AppUpdateCheck<>();
    private AppUpdateCheck<AppUpdateRelease>.Subscription checkSubscription;
    private final Activity activity;
    private final SharedPreferences prefs;
    private final DownloadManager downloads;
    private final Supplier<AlertDialog.Builder> dialogs;
    private final BooleanSupplier canPresent;
    private final Handler handler=new Handler(Looper.getMainLooper());
    // Serialize cleanup/reconstruction across Activity recreation as well.
    private static final ExecutorService executor=Executors.newSingleThreadExecutor();
    private volatile int operation;
    private volatile String workMessage="Checking update...";
    private volatile int workProgress=-1;
    private volatile boolean destroyed;
    private boolean visible, verifying, installerLaunched, permissionRequested, awaitingInstaller, deferred, automaticPreparing;
    private AppUpdateRelease offer, pending, verified, preparingOffer;
    private AppUpdateDelta delta;
    private AlertDialog offerDialog, progressDialog, installDialog;
    private TextView progressText;
    private ProgressBar progressBar;
    private final Runnable tick=()->poll();
    private final Runnable retryCheck=()->{if(visible && !destroyed)startUpdateCheck();};

    public AppUpdateController(Activity activity,Supplier<AlertDialog.Builder> dialogs,BooleanSupplier canPresent) {
        this.activity=activity;this.dialogs=dialogs;this.canPresent=canPresent;
        prefs=activity.getSharedPreferences("app-updates",Context.MODE_PRIVATE);
        AppUpdateInstaller.recoverUncommitted(activity);
        AppUpdateInstaller.reconcile(activity);
        if(AppUpdateInstaller.completedForVersion(activity,BuildConfig.VERSION_CODE))AppUpdateInstaller.cancel(activity);
        downloads=(DownloadManager)activity.getSystemService(Context.DOWNLOAD_SERVICE);
        try {
            pending=AppUpdateRelease.manifest(new JSONObject(prefs.getString("pending","{}")),BuildConfig.APPLICATION_ID);
            if (!pending.newerThan(BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE)) {
                prefs.edit().remove("last_install_version").remove("last_install_result").remove("last_install_code").apply();
                discard();
            }
            else if(prefs.contains("delta"))try {
                delta=new AppUpdateDelta(new JSONObject(prefs.getString("delta","{}")),pending);
            }catch(Exception invalidPatch){discard();}
        } catch(Exception ignored) { if (prefs.contains("pending")) discard(); }
        // A recreated launcher must not automatically submit the same APK while
        // Android is still installing it, or after the player cancelled.
        awaitingInstaller = pending != null && prefs.getBoolean("ready", false) &&
                (!automatic() || prefs.getBoolean("install_deferred",false) || prefs.getBoolean("install_started",false));
        cleanupAsync();
    }

    public void checkAtStartup(boolean returnedFromGame) {
        if(checkSubscription==null)checkSubscription=startupCheck.observe(
                release->ui(()->{if(startupCheck.isPending(release)){offer=release;poll();}}),
                ()->ui(this::scheduleCheckRetry));
        if(!returnedFromGame)startUpdateCheck();
    }

    private void startUpdateCheck() {
        // Development builds use a separate package and cannot update from the official feed.
        if (BuildConfig.DEBUG) return;
        if(!startupCheck.begin(SystemClock.elapsedRealtime()))return;
        // The request and its result survive a recreated launcher; the worker
        // captures only the preference store, never the departed Activity.
        SharedPreferences cache=prefs;
        executor.execute(()->{
            AppUpdateRelease result;
            try {
                result=fetchUpdate(cache);
            } catch(Exception unavailable) {
                long minimumDelay=unavailable instanceof FeedRetry ? ((FeedRetry)unavailable).delay : 0;
                startupCheck.failed(SystemClock.elapsedRealtime(),minimumDelay);
                return;
            }
            startupCheck.complete(result);
        });
    }

    private static AppUpdateRelease fetchUpdate(SharedPreferences cache)throws Exception {
        URL url=AppUpdateSource.feed();
        if(url==null)return null;
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        try {
            connection.setConnectTimeout(2000);connection.setReadTimeout(3000);
            connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);
            connection.setRequestProperty("Accept","application/vnd.github+json, application/json");
            connection.setRequestProperty("User-Agent","WoW-Imito/"+BuildConfig.VERSION_NAME);
            String etag=cache.getString("feed_etag","");
            if(!etag.isEmpty())connection.setRequestProperty("If-None-Match",etag);
            int status=connection.getResponseCode();
            if(status==404 || status==410)return null;
            String json;
            if(status==304)json=cache.getString("feed_json","");
            else if(status==200) {
                try(InputStream input=connection.getInputStream()) {json=readBounded(input,1024*1024);}
            } else {
                long delay=GameReportDelivery.retryAfter(connection.getHeaderField("Retry-After"),System.currentTimeMillis());
                if(status==403 || status==429)delay=Math.max(60_000,delay);
                throw new FeedRetry(delay);
            }
            AppUpdateRelease release;
            try {
                release=AppUpdateSource.parse(new JSONObject(json));
            } catch(Exception invalid) {
                if(status==304)cache.edit().remove("feed_json").remove("feed_etag").apply();
                throw invalid;
            }
            if(status==200) {
                String next=connection.getHeaderField("ETag");
                cache.edit().putString("feed_json",json).putString("feed_etag",next==null?"":next).apply();
            }
            return release!=null && release.newerThan(BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE)?release:null;
        } finally {connection.disconnect();}
    }

    private static final class FeedRetry extends IOException {
        final long delay;
        FeedRetry(long delay) { super("Update feed unavailable."); this.delay=delay; }
    }

    private void scheduleCheckRetry() {
        handler.removeCallbacks(retryCheck);
        long delay=startupCheck.retryDelay(SystemClock.elapsedRealtime());
        if(visible && checkSubscription!=null && delay>=0)handler.postDelayed(retryCheck,delay);
    }

    public void resume(){
        visible=true;installerLaunched=false;progressHidden=false;
        scheduleCheckRetry();
        poll();
    }
    public void pause(){visible=false;handler.removeCallbacks(tick);handler.removeCallbacks(retryCheck);}
    public void dispose(){destroyed=true;if(checkSubscription!=null){checkSubscription.close();checkSubscription=null;}operation++;pause();dismissProgress();dismissInstalling();if(offerDialog!=null)offerDialog.dismiss();}

    public boolean automatic(){return prefs.getBoolean("automatic",false);}
    public void setAutomatic(boolean enabled){prefs.edit().putBoolean("automatic",enabled).apply();laterTick();}

    /** Separate from the launcher's canPresent predicate: making this part of that
     * predicate would prevent the installer itself from polling its result. */
    public boolean blocksGameLaunch(){return automaticPreparing || AppUpdateInstaller.tracked(activity);}
    public void showInstallationStatus(){
        if(!visible || destroyed || activity.isFinishing())return;
        if(blocksGameLaunch()){
            if(AppUpdateInstaller.SUCCESS.equals(AppUpdateInstaller.state(activity))){
                if(AppUpdateInstaller.completedForVersion(activity,BuildConfig.VERSION_CODE))discard();
                else activity.finish();
                return;
            }
            showInstalling();laterTick();
        }
    }
    private boolean hasWork(){return pending!=null || offer!=null || blocksGameLaunch();}

    private void ui(Runnable action){handler.post(()->{if(!destroyed && !activity.isFinishing() && !activity.isDestroyed())action.run();});}
    private boolean present(){return visible && !destroyed && !activity.isFinishing() && canPresent.getAsBoolean();}
    private void laterTick(){handler.removeCallbacks(tick);if(visible&&!destroyed)handler.postDelayed(tick,1000);}

    private void poll() {
        handler.removeCallbacks(tick);
        if(!visible || destroyed || (deferred&&!blocksGameLaunch()))return;
        if(!present()){if(hasWork())laterTick();return;}
        // Our progress dialog owns window focus while it is visible. Do not
        // mistake it for another launcher screen and stop download polling.
        if(!activity.hasWindowFocus() && (progressDialog==null || !progressDialog.isShowing()) &&
                (installDialog==null || !installDialog.isShowing())) {
            if(hasWork())laterTick();return;
        }
        if(pollAutomaticInstall())return;
        if(deferred)return;
        if(pending!=null) {
            if(verified!=null) {
                if(awaitingInstaller) {
                    awaitingInstaller=false;installerLaunched=true;
                    offerDialog=dialogs.get().setTitle("Install update").setMessage("The downloaded update is ready.")
                            .setPositiveButton("Install",(d,w)->{prefs.edit().remove("install_deferred").apply();installerLaunched=false;install();})
                            .setNegativeButton("Later",(d,w)->deferInstall())
                            .setOnCancelListener(d->deferInstall()).show();
                } else if(!installerLaunched)install();
                return;
            }
            showProgress();
            if(verifying){ImitoLanguage.set(progressText,workMessage);progressBar.setIndeterminate(workProgress<0);
                if(workProgress>=0)progressBar.setProgress(workProgress);laterTick();return;}
            if(prefs.getBoolean("ready",false)){verify();return;}
            long id=prefs.getLong("download",-1);
            try(Cursor cursor=downloads.query(new DownloadManager.Query().setFilterById(id))) {
                if(cursor==null || !cursor.moveToFirst())throw new IOException("Download was removed.");
                int status=cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long done=cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                if(status==DownloadManager.STATUS_FAILED)throw new IOException("Download failed.");
                if(status==DownloadManager.STATUS_SUCCESSFUL){verify();return;}
                progressBar.setIndeterminate(done<=0);
                long expected=delta==null?pending.bytes:delta.bytes;
                progressBar.setProgress((int)Math.min(100,done*100/Math.max(1,expected)));
                ImitoLanguage.set(progressText,status==DownloadManager.STATUS_PAUSED?"Waiting for connection...":
                        String.format(Locale.US,"%.1f / %.1f MB",done/1048576.0,expected/1048576.0));
            } catch(Exception error) {if(delta!=null)fallback();else failed("Could not download the update. Check your connection and storage, then try again.");return;}
            laterTick();return;
        }
        // Another launcher may have consumed an offer while this one was hidden.
        if(offer!=null&&!startupCheck.isPending(offer))offer=null;
        if(offer!=null && (offerDialog==null || !offerDialog.isShowing())) {
            AppUpdateRelease release=offer;offer=null;
            if(automatic()){download(release);return;}
            String message=ImitoLanguage.format(activity,"New version %s is available",release.version);
            SpannableString title=new SpannableString(message+"\n\n"+ImitoLanguage.label(activity,"Patch notes"));
            int start=message.indexOf(release.version);
            title.setSpan(new ForegroundColorSpan(0xffffd36b),start,start+release.version.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            title.setSpan(new StyleSpan(android.graphics.Typeface.BOLD),start,start+release.version.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            title.setSpan(new android.text.style.ClickableSpan() {
                @Override public void onClick(android.view.View view) {
                    try {activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(release.patchNotesUrl())));}
                    catch(android.content.ActivityNotFoundException unavailable) {
                        android.widget.Toast.makeText(activity,ImitoLanguage.label(activity,"No browser is available."),android.widget.Toast.LENGTH_SHORT).show();
                    }
                }
                @Override public void updateDrawState(android.text.TextPaint paint) {
                    paint.setColor(0xff7edbe6);paint.setUnderlineText(true);
                }
            },message.length()+2,title.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            offerDialog=dialogs.get().setTitle("WoW Imito update").setMessage(title)
                    .setPositiveButton("Download now",(d,w)->download(release))
                    .setNegativeButton("Later",(d,w)->startupCheck.acknowledge(release))
                    .setOnCancelListener(d->startupCheck.acknowledge(release)).show();
            TextView offerText=offerDialog.findViewById(android.R.id.message);
            if(offerText!=null)offerText.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        }
    }

    private File apk(AppUpdateRelease release) throws IOException {
        File base=activity.getExternalFilesDir("app-updates");
        if(base==null || (!base.isDirectory()&&!base.mkdirs()))throw new IOException("Storage is unavailable.");
        return new File(base,"update-"+release.version+"-"+release.sha256.substring(0,16)+".apk");
    }

    private void download(AppUpdateRelease release) {
        if(!discard())return;
        // Retain the exact process-owned offer until DownloadManager and its ID
        // are saved. Recreation during preparation can then offer it again.
        preparingOffer=startupCheck.isPending(release)?release:null;
        deferred=false;pending=release;verifying=true;workMessage="Preparing update...";workProgress=-1;
        final int token=operation;
        showProgress();laterTick();
        executor.execute(()->{
            AppUpdateRelease resolved=release;AppUpdateDelta selected=null;
            try {
                if(release.deltaIndexUrl!=null)try {resolved=release.withDeltaIndex(fetchIndex(release));}catch(Exception ignored){}
                PackageInfo installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
                File base=new File(activity.getApplicationInfo().sourceDir);
                Set<String> certificates=signers(installed);
                boolean possible=false;
                if(activity.getApplicationInfo().splitSourceDirs==null)for(AppUpdateDelta d:resolved.deltas)
                    if(d.baseCode==installed.getLongVersionCode() && d.baseBytes==base.length() && certificates.contains(d.signerSha256))possible=true;
                if(possible)selected=AppUpdateDelta.select(resolved.deltas,installed.getLongVersionCode(),base.length(),
                        AppUpdatePatch.hash(base,()->cancelled(token)),certificates);
            }catch(Exception ignored) {selected=null;}
            AppUpdateRelease target=resolved;AppUpdateDelta patch=selected;
            ui(()->{if(!cancelled(token)){verifying=false;enqueue(target,patch);}});
        });
    }

    private boolean cancelled(int token){return destroyed || token!=operation;}
    private File patch(AppUpdateDelta value)throws IOException {
        return new File(apk(pending).getParentFile(),"patch-"+value.sha256+".imdelta");
    }

    private void enqueue(AppUpdateRelease release,AppUpdateDelta selected) {
        try {
            pending=release;delta=selected;verified=null;permissionRequested=false;
            File target=selected==null?apk(release):patch(selected);
            long need=release.bytes*2+256L*1024*1024+(selected==null?0:selected.bytes);
            if(target.getParentFile().getUsableSpace()<need)
                throw new IOException("Free more internal storage before downloading this update.");
            if(target.exists()&&!target.delete())throw new IOException("Could not prepare update storage.");
            SharedPreferences.Editor state=prefs.edit().putString("pending",release.json().toString()).remove("download").remove("ready");
            if(selected==null)state.remove("delta");else state.putString("delta",selected.json().toString());
            if(!state.commit())throw new IOException("Could not save update progress.");
            DownloadManager.Request request=new DownloadManager.Request(Uri.parse((selected==null?release.url:selected.url).toString()))
                    .setTitle("WoW Imito "+release.version).setDescription(ImitoLanguage.label(activity,"App update"))
                    .setMimeType(selected==null?"application/vnd.android.package-archive":"application/octet-stream")
                    .setAllowedOverMetered(true).setAllowedOverRoaming(false)
                    // Completed APKs are offered by this app only after hash,
                    // package and signing-certificate verification.
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setDestinationInExternalFilesDir(activity,"app-updates",target.getName());
            long id=downloads.enqueue(request);
            if(!prefs.edit().putLong("download",id).commit()) {
                downloads.remove(id);throw new IOException("Could not save update progress.");
            }
            startupCheck.acknowledge(preparingOffer);preparingOffer=null;
            poll();
        } catch(Exception error) {failed(error instanceof IOException?error.getMessage():"Could not start the app download.");}
    }

    private void showProgress() {
        if(progressDialog!=null) {if(!progressHidden&&!progressDialog.isShowing())progressDialog.show();return;}
        LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(24*activity.getResources().getDisplayMetrics().density);box.setPadding(pad,pad/2,pad,pad/2);
        progressText=new TextView(activity);progressText.setTextColor(0xffffd36b);progressText.setTextSize(18);box.addView(progressText);
        progressBar=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);progressBar.setMax(100);box.addView(progressBar);
        progressDialog=dialogs.get().setTitle("Downloading "+pending.version).setView(box)
                .setNegativeButton("Cancel",(d,w)->cancelDownload()).setNeutralButton("Hide",(d,w)->{}).create();
        // A hidden dialog stays hidden for this foreground visit; resume restores it.
        progressDialog.setOnDismissListener(d->{if(visible)progressHidden=true;});
        if(!progressHidden)progressDialog.show();
    }
    private boolean progressHidden;
    private void dismissProgress(){if(progressDialog!=null){progressDialog.setOnDismissListener(null);progressDialog.dismiss();progressDialog=null;}progressHidden=false;}

    private void verify() {
        if(verifying)return;verifying=true;
        AppUpdateRelease release=pending;AppUpdateDelta selected=delta;final int token=operation;
        workMessage=selected==null?"Checking update...":"Preparing update...";workProgress=-1;laterTick();
        executor.execute(()->{
            try {
                File file=apk(release);
                if(selected!=null && !prefs.getBoolean("ready",false)) {
                    File partial=new File(file.getPath()+".building");Files.deleteIfExists(partial.toPath());
                    AppUpdatePatch.apply(new File(activity.getApplicationInfo().sourceDir),patch(selected),partial,release,selected,
                            ()->cancelled(token),done->{workProgress=(int)(done*100/release.bytes);});
                    if(cancelled(token)){Files.deleteIfExists(partial.toPath());return;}
                    Files.move(partial.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING);
                }
                workMessage="Checking update...";workProgress=-1;
                if(file.length()!=release.bytes || !release.sha256.equals(AppUpdatePatch.hash(file,()->cancelled(token))))throw new IOException("The update download is incomplete or damaged.");
                PackageManager pm=activity.getPackageManager();
                PackageInfo installed=pm.getPackageInfo(activity.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
                PackageInfo candidate=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
                if(candidate==null || !activity.getPackageName().equals(candidate.packageName) ||
                        candidate.getLongVersionCode()<=installed.getLongVersionCode() ||
                        !release.version.equals(candidate.versionName) ||
                        (release.versionCode>0 && candidate.getLongVersionCode()!=release.versionCode) ||
                        candidate.applicationInfo==null || candidate.applicationInfo.minSdkVersion>android.os.Build.VERSION.SDK_INT ||
                        (candidate.applicationInfo.flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0 ||
                        !signers(installed).equals(signers(candidate)) || signers(candidate).isEmpty())
                    throw new IOException("This APK is not a compatible signed update for this app.");
                ui(()->{if(!cancelled(token) && pending==release){
                    if(!prefs.edit().putBoolean("ready",true).commit()){failed("Could not save update progress.");return;}
                    // Release the patch only after the final APK has passed all checks.
                    if(selected!=null){long id=prefs.getLong("download",-1);if(id>=0)try{downloads.remove(id);}catch(RuntimeException ignored){}
                        prefs.edit().remove("download").apply();cleanupAsync();}
                    verifying=false;verified=release;dismissProgress();if(present())poll();}});
            } catch(Exception error) {ui(()->{if(!cancelled(token) && pending==release){verifying=false;
                if(selected!=null)fallback();else failed("The update could not be verified. Please download it again.");}});}
        });
    }

    private void fallback() {
        AppUpdateRelease target=pending;if(!discard())return;
        if(target==null)return;
        pending=target;verifying=true;workMessage="Downloading full update...";workProgress=-1;
        final int token=operation;showProgress();laterTick();
        // Cleanup must finish before a new download reuses the target filename.
        executor.execute(()->ui(()->{if(!cancelled(token)){verifying=false;enqueue(target,null);}}));
    }

    private void install() {
        if(!present() || verified==null || installerLaunched)return;
        if(AppUpdateInstaller.tracked(activity)){showInstalling();laterTick();return;}
        try {
            if(!activity.getPackageManager().canRequestPackageInstalls()) {
                if(permissionRequested) {
                    permissionRequested=false;
                    dialogs.get().setTitle("Install update").setMessage("Allow WoW Imito to install updates in Android settings.")
                            .setPositiveButton("Allow",(d,w)->install()).setNegativeButton("Later",(d,w)->deferInstall())
                            .setOnCancelListener(d->deferInstall()).show();return;
                }
                permissionRequested=true;installerLaunched=true;
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));return;
            }
            if(automatic() && !prefs.getBoolean("automatic_manual_install",false)){installAutomatically();return;}
            Uri uri=FileProvider.getUriForFile(activity,activity.getPackageName()+".FileProvider",apk(verified));
            // Use the install action: ACTION_VIEW can show unrelated archive
            // handlers instead of Android's installation confirmation.
            Intent install=new Intent(Intent.ACTION_INSTALL_PACKAGE)
                    .setDataAndType(uri,"application/vnd.android.package-archive")
                    .putExtra(Intent.EXTRA_RETURN_RESULT,true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            install.setClipData(android.content.ClipData.newRawUri("WoW Imito update",uri));
            if(!prefs.edit().putBoolean("install_started",true).remove("install_deferred").commit())
                throw new IOException("Could not save installation progress.");
            installerLaunched=true;awaitingInstaller=true;
            AppUpdateRelaunch.arm(activity,verified.versionCode);
            activity.startActivityForResult(install,INSTALL_REQUEST);
        } catch(Exception error) {AppUpdateRelaunch.cancel(activity);automaticPreparing=false;installerLaunched=false;dismissInstalling();dialogs.get().setTitle("App update")
                .setMessage("Could not open the Android installer.").setPositiveButton("Close",(d,w)->deferInstall()).show();}
    }

    private void showInstalling() {
        if(installDialog==null)installDialog=dialogs.get().setTitle("Installing update")
                .setMessage("Android is preparing the update. WoW Imito will close when it is installed.")
                .setPositiveButton("Cancel update",null)
                .setNegativeButton("Close app",(d,w)->activity.finish()).setCancelable(false).create();
        if(!installDialog.isShowing()) {
            installDialog.show();
            // Keep the dialog open until cancellation is actually confirmed.
            installDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->cancelAutomaticInstall());
        }
        boolean cancelling=AppUpdateInstaller.CANCEL_REQUESTED.equals(AppUpdateInstaller.state(activity));
        installDialog.setMessage(ImitoLanguage.label(activity,cancelling?
                "Android is cancelling the update. You can close WoW Imito.":
                "Android is preparing the update. WoW Imito will close when it is installed."));
        ImitoLanguage.set(installDialog.getButton(AlertDialog.BUTTON_POSITIVE),cancelling?"Retry cancellation":"Cancel update");
    }
    private void dismissInstalling(){if(installDialog!=null){installDialog.dismiss();installDialog=null;}}

    private void cancelAutomaticInstall() {
        AppUpdateRelaunch.cancel(activity);
        if(AppUpdateInstaller.SUCCESS.equals(AppUpdateInstaller.state(activity))){
            if(AppUpdateInstaller.completedForVersion(activity,BuildConfig.VERSION_CODE))discard();
            else activity.finish();
            return;
        }
        operation++;automaticPreparing=false;
        prefs.edit().putBoolean("install_deferred",true).apply();
        if(AppUpdateInstaller.cancel(activity)) {
            installerLaunched=false;awaitingInstaller=true;deferred=true;dismissInstalling();
        } else {
            AppUpdateInstaller.requestCancellation(activity);
            deferred=false;showInstalling();laterTick();
        }
    }

    private void installAutomatically()throws IOException {
        AppUpdateRelease release=verified;File file=apk(release);final int token=operation;
        installerLaunched=true;automaticPreparing=true;showInstalling();
        Context context=activity.getApplicationContext();
        executor.execute(()->{
            AppUpdateInstaller.Ticket ticket=null;
            try {
                ticket=AppUpdateInstaller.prepare(context,file,release.bytes,release.sha256,()->cancelled(token));
                AppUpdateInstaller.Ticket prepared=ticket;
                if(cancelled(token)){AppUpdateInstaller.cancel(context,prepared);return;}
                ui(()->{
                    if(cancelled(token) || pending!=release){AppUpdateInstaller.cancel(context,prepared);return;}
                    automaticPreparing=false;
                    if(!present() || !automatic()) {
                        AppUpdateInstaller.cancel(context,prepared);installerLaunched=false;
                        awaitingInstaller=!automatic() || prefs.getBoolean("install_deferred",false);
                        dismissInstalling();if(visible)laterTick();return;
                    }
                    try {AppUpdateRelaunch.arm(context,release.versionCode);AppUpdateInstaller.commit(context,prepared);laterTick();}
                    catch(Exception error){
                        if(AppUpdateInstaller.cancel(context,prepared))automaticInstallFailed(0);
                        else {
                            // The Binder call may have reached Android before throwing.
                            // Keep the submitted session tracked until cancellation settles.
                            prefs.edit().putBoolean("install_deferred",true).putBoolean("automatic_manual_install",true).apply();
                            AppUpdateInstaller.requestCancellation(context);showInstalling();laterTick();
                        }
                    }
                });
            }catch(Exception error) {
                if(ticket!=null)AppUpdateInstaller.cancel(context,ticket);
                ui(()->{if(!cancelled(token))automaticInstallFailed(0);});
            }
        });
    }

    private boolean pollAutomaticInstall() {
        if(automaticPreparing){showInstalling();laterTick();return true;}
        String state=AppUpdateInstaller.reconcile(activity);
        if(AppUpdateInstaller.NONE.equals(state) && !AppUpdateInstaller.tracked(activity))return false;
        if(AppUpdateInstaller.CONFIRMATION.equals(state)) {
            // OEM policy or a newer Android target requirement can require confirmation.
            // Use the ordinary foreground installer once; never loop silent requests.
            prefs.edit().putBoolean("automatic_manual_install",true).apply();
            AppUpdateInstaller.requestCancellation(activity);
            showInstalling();laterTick();return true;
        }
        if(AppUpdateInstaller.SUCCESS.equals(state)) {
            if(AppUpdateInstaller.completedForVersion(activity,BuildConfig.VERSION_CODE)){discard();return false;}
            // A successful self-update may still be replacing this process. Do not
            // unlock PLAY in a launcher loaded from the previous APK.
            dismissInstalling();activity.finish();return true;
        }
        if(AppUpdateInstaller.CANCELLED.equals(state)) {
            boolean manual=pending!=null && prefs.getBoolean("automatic_manual_install",false) &&
                    !prefs.getBoolean("install_deferred",false);
            if(!AppUpdateInstaller.cancel(activity)){laterTick();return true;}
            prefs.edit().remove("install_started").apply();
            installerLaunched=false;awaitingInstaller=!manual;deferred=!manual;dismissInstalling();
            if(!manual)prefs.edit().putBoolean("install_deferred",true).apply();
            return !manual;
        }
        if(AppUpdateInstaller.FAILED.equals(state)) {
            int status=AppUpdateInstaller.failure(activity);
            AppUpdateInstaller.cancel(activity);automaticInstallFailed(status);return true;
        }
        showInstalling();laterTick();return true;
    }

    private void automaticInstallFailed(int status) {
        AppUpdateRelaunch.cancel(activity);
        automaticPreparing=false;installerLaunched=false;awaitingInstaller=true;deferred=true;dismissInstalling();
        prefs.edit().putBoolean("automatic_manual_install",true).putBoolean("install_deferred",true).remove("install_started").apply();
        String message=status==android.content.pm.PackageInstaller.STATUS_FAILURE_STORAGE?
                "Android needs more free internal storage to install this update.":"Android could not install the update automatically.";
        AlertDialog.Builder failure=dialogs.get().setTitle("Update not installed")
                .setMessage(message+"\n\nKeep the current app installed to preserve your settings.");
        if(pending!=null && pending.newerThan(BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE))
            failure.setPositiveButton("Retry",(d,w)->{prefs.edit().remove("install_deferred").apply();deferred=false;awaitingInstaller=false;verified=null;verify();})
                    .setNegativeButton("Later",null);
        else failure.setPositiveButton("Close",null);
        offerDialog=failure.show();
    }

    /** Android returns before onResume; retain the verified APK for retry.
     * An update never requires deleting the installed app or its game settings. */
    public boolean installerResult(int request,int result,Intent data) {
        if(request!=INSTALL_REQUEST)return false;
        if(result!=Activity.RESULT_OK)AppUpdateRelaunch.cancel(activity);
        installerLaunched=false;awaitingInstaller=false;
        prefs.edit().remove("install_started").apply();
        if(result==Activity.RESULT_OK) {discard();return true;}
        deferred=true;
        prefs.edit().putBoolean("install_deferred",true).apply();
        if(result==Activity.RESULT_CANCELED)return true;
        // Some installers supply the legacy PackageManager result, others only
        // return RESULT_FIRST_USER. Never invent a detailed cause when absent.
        int code=data==null?0:data.getIntExtra("android.intent.extra.INSTALL_RESULT",0);
        String version=pending==null?"":pending.version;
        prefs.edit().putString("last_install_version",version)
                .putInt("last_install_result",result).putInt("last_install_code",code).apply();
        String reason=code==-4?"Android needs more free internal storage to install this update.":
                code==-7?"Android rejected the signing identity of this update.":
                "Android could not install the update.";
        reason=ImitoLanguage.label(activity,reason);
        if(code!=0)reason+=" ("+ImitoLanguage.format(activity,"Code %s",code)+")";
        String message=reason+"\n\nKeep the current app installed to preserve your settings. You can retry or download the full update again.";
        ui(()->{if(visible && pending!=null)offerDialog=dialogs.get().setTitle("Update not installed")
                .setMessage(message).setPositiveButton("Retry",(d,w)->{prefs.edit().remove("install_deferred").apply();deferred=false;verified=null;verify();})
                .setNeutralButton("Download again",(d,w)->{deferred=false;fallback();})
                .setNegativeButton("Later",null).show();});
        return true;
    }

    public static String lastInstallFailure(Context context) {
        SharedPreferences p=context.getSharedPreferences("app-updates",Context.MODE_PRIVATE);
        String version=p.getString("last_install_version","");
        if(!version.matches("[0-9]+\\.[0-9]+\\.[0-9]+"))return "";
        return "App update "+version+": Android installer result="+p.getInt("last_install_result",0)+
                ", package result="+p.getInt("last_install_code",0)+" (0 = not supplied).";
    }
    private void deferInstall(){deferred=true;awaitingInstaller=true;prefs.edit().putBoolean("install_deferred",true).apply();}
    private void cancelDownload() {
        AppUpdateRelease accepted=preparingOffer;
        if(discard())startupCheck.acknowledge(accepted);
    }
    private boolean discard() {
        operation++;
        automaticPreparing=false;
        if(AppUpdateInstaller.SUCCESS.equals(AppUpdateInstaller.state(activity)) &&
                !AppUpdateInstaller.completedForVersion(activity,BuildConfig.VERSION_CODE)) {
            activity.finish();return false;
        }
        if(!AppUpdateInstaller.cancel(activity)){laterTick();return false;}
        dismissInstalling();
        long id=prefs.getLong("download",-1);
        if(id>=0 && downloads!=null)try{downloads.remove(id);}catch(RuntimeException ignored){}
        pending=null;delta=null;verified=null;preparingOffer=null;verifying=false;awaitingInstaller=false;installerLaunched=false;
        prefs.edit().remove("download").remove("pending").remove("delta").remove("ready").remove("install_started")
                .remove("automatic_manual_install").remove("install_deferred").apply();dismissProgress();cleanupAsync();return true;
    }

    private void cleanupAsync() {
        if(AppUpdateInstaller.tracked(activity))return;
        Set<String> keep=new HashSet<>();long currentId=prefs.getLong("download",-1);
        try {if(pending!=null){keep.add(apk(pending).getName());
            if(delta!=null && !prefs.getBoolean("ready",false))keep.add(patch(delta).getName());}}
        catch(IOException ignored) {return;}
        File directory=activity.getExternalFilesDir("app-updates");
        executor.execute(()->{
            try {
                if(directory==null || AppUpdateInstaller.tracked(activity))return;
                // Query is scoped by Android to this app's own DownloadManager rows.
                try(Cursor rows=downloads.query(new DownloadManager.Query())) {
                    while(rows!=null && rows.moveToNext()) {
                        long id=rows.getLong(rows.getColumnIndexOrThrow(DownloadManager.COLUMN_ID));
                        String local=rows.getString(rows.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                        if(id==currentId || local==null)continue;
                        Uri uri=Uri.parse(local);if(!"file".equals(uri.getScheme()))continue;
                        File path=new File(uri.getPath());
                        if(directory.getCanonicalFile().equals(path.getParentFile().getCanonicalFile()) &&
                                AppUpdateFiles.owned(path.getName()) && !keep.contains(path.getName()))downloads.remove(id);
                    }
                }
                AppUpdateFiles.clean(directory,keep);
            }catch(Exception ignored) { /* Retry at next startup; never block PLAY. */ }
        });
    }

    private static JSONObject fetchIndex(AppUpdateRelease release)throws Exception {
        URL url=release.deltaIndexUrl;
        for(int hop=0;hop<5;hop++) {
            HttpURLConnection connection=(HttpURLConnection)url.openConnection();
            connection.setConnectTimeout(3000);connection.setReadTimeout(4000);connection.setInstanceFollowRedirects(false);
            try {
                int status=connection.getResponseCode();
                if(status==301 || status==302 || status==303 || status==307 || status==308) {
                    String location=connection.getHeaderField("Location");if(location==null)throw new IOException("Missing redirect.");
                    url=AppUpdateRelease.https(new URL(url,location).toString());continue;
                }
                if(status!=200)throw new IOException("No patch index.");
                byte[] data;
                try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                    byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){
                        if(out.size()+n>release.deltaIndexBytes)throw new IOException("Patch index too large.");out.write(buffer,0,n);}
                    data=out.toByteArray();
                }
                if(data.length!=release.deltaIndexBytes || !hex(MessageDigest.getInstance("SHA-256").digest(data)).equals(release.deltaIndexSha256))
                    throw new IOException("Patch index checksum mismatch.");
                return new JSONObject(new String(data,StandardCharsets.UTF_8));
            } finally {connection.disconnect();}
        }
        throw new IOException("Too many patch redirects.");
    }
    private void failed(String message) {
        AppUpdateRelease retry=pending,accepted=preparingOffer;
        if(!discard())return;
        if(!present()) {
            // A preparation failure while hidden has not been shown or handled.
            // Return to the original offer when the launcher can present it.
            if(startupCheck.isPending(accepted))offer=accepted;
            return;
        }
        startupCheck.acknowledge(accepted);
        AlertDialog.Builder failure=dialogs.get().setTitle("App update")
                .setMessage(message==null?"Could not update the app.":message);
        if(retry!=null && retry.newerThan(BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE))
            failure.setPositiveButton("Retry",(d,w)->download(retry)).setNegativeButton("Later",null);
        else failure.setPositiveButton("Close",null);
        offerDialog=failure.show();
    }
    private static Set<String> signers(PackageInfo info) throws Exception {
        Set<String> result=new HashSet<>();
        if(info.signingInfo!=null)for(Signature signature:info.signingInfo.getApkContentsSigners())
            result.add(hex(MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())));
        return result;
    }
    private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private static String readBounded(InputStream input,int limit)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;
        while((n=input.read(b))!=-1){if(out.size()+n>limit)throw new IOException("Update information too large.");out.write(b,0,n);}
        return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
}
