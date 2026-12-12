package com.winlator.wowmobile;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import android.util.Log;
import androidx.core.app.NotificationCompat;
import androidx.preference.PreferenceManager;
import com.winlator.BuildConfig;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Semaphore;

/** Foreground download survives leaving the app; partial files survive process death. */
public class GameDownloadService extends JobService {
    public static final String PREFS = "wrathrt_download";
    public static final String ACTION_PAUSE = "com.winlator.wowmobile.PAUSE_DOWNLOAD";
    public static final AtomicBoolean ACTIVE = new AtomicBoolean(false);
    static final Semaphore FILE_OPERATION = new Semaphore(1);
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private static final int NOTIFICATION = 7301;
    private static final String CHANNEL = "wrathrt_download";
    private long lastUpdate;
    private String lastPhase = "";
    private long sampleTime, sampleDone;
    private double speed;
    private int completedFiles,totalFiles;
    private ClientUpdateEngine.Progress clientProgress() {
        return new ClientUpdateEngine.Progress() {
            @Override public void files(int completed,int total){completedFiles=completed;totalFiles=total;}
            @Override public void report(String phase,long done,long total,String file){publish(phase,done,total,file,"running",false);}
        };
    }
    private PowerManager.WakeLock wakeLock;
    private volatile Thread worker;
    private int latestStartId;
    private static final int JOB_ID = 7301;
    private static volatile GameDownloadService instance;
    private volatile JobParameters job;
    private volatile boolean stoppedBySystem;
    private volatile boolean userPaused;

    /** Called while the launcher is visible, in response to the user's install/resume. */
    public static void start(Context context) {
        if (ACTIVE.get()) return;
        if (Build.VERSION.SDK_INT >= 34) {
            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            if (scheduler.getPendingJob(JOB_ID) != null) return;
            android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
            long remaining = Math.max(1, prefs.getLong("total", 0) - prefs.getLong("done", 0));
            JobInfo info = new JobInfo.Builder(JOB_ID, new ComponentName(context, GameDownloadService.class))
                    .setUserInitiated(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setEstimatedNetworkBytes(remaining, 0).build();
            if (scheduler.schedule(info) != JobScheduler.RESULT_SUCCESS)
                throw new IllegalStateException("Android could not schedule the download. Tap Resume.");
            prefs.edit().putString("state", "running").putString("phase", "waiting")
                    .putString("message", "Waiting for a connection...").apply();
        } else androidx.core.content.ContextCompat.startForegroundService(context,
                new Intent(context, GameDownloadService.class));
    }

    public static boolean pending(Context context) {
        return ACTIVE.get() || (Build.VERSION.SDK_INT >= 34 &&
                context.getSystemService(JobScheduler.class).getPendingJob(JOB_ID) != null);
    }

    public static void pause(Context context) {
        GameDownloadService running = instance;
        if (running != null) {
            running.userPaused = true;
            running.cancelled.set(true);
            if (running.worker != null) running.worker.interrupt();
        }
        if (Build.VERSION.SDK_INT >= 34) context.getSystemService(JobScheduler.class).cancel(JOB_ID);
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("state", "paused")
                .putString("message", "Paused. Your download progress has been saved.").apply();
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
    }

    @Override public boolean onStartJob(JobParameters parameters) {
        // Android may restart a stopped job before its interrupted worker has
        // finished closing an archive/network request. Do not replace that
        // worker's stop reason or job reference: its cleanup would otherwise
        // mark the replacement job paused or finish the wrong JobParameters.
        if (ACTIVE.get()) {
            jobFinished(parameters, true);
            return true;
        }
        job = parameters;
        stoppedBySystem = false;
        userPaused = false;
        if (Build.VERSION.SDK_INT >= 34) setNotification(parameters, NOTIFICATION,
                notification("Preparing download...", 0, 0, true), JOB_END_NOTIFICATION_POLICY_DETACH);
        if (startWorker()) return true;
        jobFinished(parameters, true);
        job = null;
        return true;
    }

    @Override public boolean onStopJob(JobParameters parameters) {
        stoppedBySystem = !userPaused && parameters.getStopReason() != JobParameters.STOP_REASON_USER;
        job = null;
        cancelled.set(true);
        if (worker != null) worker.interrupt();
        return stoppedBySystem;
    }

    public static File baseDir(Context context) throws IOException {
        // Wine performs ordinary filesystem calls; private storage avoids the
        // MediaProvider/FUSE layer and does not need broad storage permissions.
        File internal = context.getFilesDir();
        if (internal == null) throw new IOException("Internal storage is unavailable.");
        return new File(internal, "public-download");
    }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        ensureNotificationChannel(this);
    }

    public static void ensureNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            // Reusing the same channel preserves the user's notification preferences.
            manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                    ImitoLanguage.label(context, "WoW Imito download"), NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        latestStartId = startId;
        if (intent != null && ACTION_PAUSE.equals(intent.getAction())) { pause(this); return START_NOT_STICKY; }
        if (ACTIVE.get()) return START_NOT_STICKY;
        if (!startWorker()) stopSelfResult(startId);
        return START_NOT_STICKY;
    }

    private boolean startWorker() {
        if (ACTIVE.get() || !FILE_OPERATION.tryAcquire()) return false;
        if (!ACTIVE.compareAndSet(false, true)) { FILE_OPERATION.release(); return false; }
        cancelled.set(false);
        completedFiles=totalFiles=0;sampleTime=sampleDone=0;speed=0;lastPhase="";
        if (job == null) startForeground(NOTIFICATION, notification("Preparing download…", 0, 0, true));
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WrathRT:client-download");
        // A progressing download has no overall deadline. Release on completion,
        // pause, failure or service destruction below, rather than after a fixed lease.
        wakeLock.acquire();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putLong("started_wall_ms", System.currentTimeMillis()).apply();
        publish("preparing", 0, 0, "Preparing download…", "running", true);
        worker = new Thread(() -> {
            try {
                File game;
                int failures = 0;
                for (;;) {
                    if (cancelled.get()) throw new InterruptedIOException("Paused.");
                    try {
                        if (ClientUpdateController.operation(this)) {
                            JobParameters updateJob = job;
                            android.net.Network updateNetwork = Build.VERSION.SDK_INT >= 34 && updateJob != null ? updateJob.getNetwork() : null;
                            game = ClientUpdateController.install(this, cancelled::get,
                                    clientProgress(), updateNetwork);
                            break;
                        }
                        if (PublicOfficialDownloads.operation(this)) {
                            JobParameters downloadJob=job;
                            android.net.Network downloadNetwork=Build.VERSION.SDK_INT>=34 && downloadJob!=null ? downloadJob.getNetwork() : null;
                            game=PublicOfficialDownloads.install(this,cancelled::get,
                                    clientProgress(),downloadNetwork);
                            break;
                        }
                        String link=getSharedPreferences(PREFS, MODE_PRIVATE).getString("zip_url", "");
                        PublicZipInstaller installer=new PublicZipInstaller(
                                (phase,done,total,file)->publish(phase,done,total,file,"running",false), cancelled::get);
                        if (!android.os.Environment.isExternalStorageManager())
                            throw new IOException("Allow All files access under Game files to download into the shared Client folder.");
                        game=installer.install(baseDir(this), link, PublicClientStorage.client());
                        break;
                    } catch (IOException failure) {
                        if (cancelled.get() || !DownloadRetryPolicy.transientFailure(failure)) throw failure;
                        android.content.SharedPreferences state = getSharedPreferences(PREFS, MODE_PRIVATE);
                        speed = 0; sampleTime = 0;
                        publish("waiting", state.getLong("done", 0), state.getLong("total", 0),
                                "Connection interrupted. Resuming automatically...", "running", true);
                        Thread.sleep(DownloadRetryPolicy.delayMillis(failures++));
                    }
                }
                PreferenceManager.getDefaultSharedPreferences(this).edit()
                        .putString(WowMobileActivity.PREF_GAME_FOLDER, game.getAbsolutePath()).commit();
                publish("done", 1, 1, "The game is ready. Open the app and tap PLAY.", "done", true);
            } catch (Exception error) {
                boolean paused = cancelled.get();
                String message = paused ? "Paused. Your download progress has been saved." :
                        (error instanceof IOException ? safePublicError(error) : "Download failed. Check storage and tap Resume.");
                android.content.SharedPreferences saved = getSharedPreferences(PREFS, MODE_PRIVATE);
                if (stoppedBySystem) message = "Download will resume when Android restores the connection.";
                publish(stoppedBySystem ? "waiting" : "stopped", saved.getLong("done", 0), saved.getLong("total", 0),
                        message, stoppedBySystem ? "running" : paused ? "paused" : "error", true);
            } finally {
                // Serialize lifecycle cleanup with onStartCommand on the main thread.
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
                    boolean paused = "paused".equals(getSharedPreferences(PREFS, MODE_PRIVATE)
                            .getString("state", ""));
                    if (job != null) {
                        jobFinished(job, false);
                        job = null;
                    } else if (Build.VERSION.SDK_INT < 34) {
                        stopForeground(paused ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH);
                    }
                    worker = null;
                    ACTIVE.set(false);
                    FILE_OPERATION.release();
                    if (Build.VERSION.SDK_INT < 34) stopSelfResult(latestStartId);
                });
            }
        }, "WrathRTClientInstaller");
        worker.start();
        return true;
    }

    private void publish(String phase, long done, long total, String message, String state, boolean force) {
        long now = SystemClock.elapsedRealtime();
        // Entry-based updates alternate download/write for every tiny object.
        // Treat that pair as one progress phase so it cannot flood preferences,
        // the Activity and NotificationManager with two updates per object.
        String publicationPhase = "downloading".equals(phase) || "installing".equals(phase)
                ? "transferring" : phase;
        if (!force && publicationPhase.equals(lastPhase) && now - lastUpdate < 750) return;
        lastUpdate = now;
        lastPhase = publicationPhase;
        String currentFile = "";
        long eta = -1;
        if ("downloading".equals(phase) || "downloading_unknown".equals(phase)) {
            currentFile = DownloadMessages.file(message);
            if (sampleTime > 0 && done >= sampleDone && now > sampleTime) {
                double instant = (done - sampleDone) * 1000.0 / (now - sampleTime);
                speed = speed > 0 ? speed * 0.8 + instant * 0.2 : instant;
            }
            sampleTime = now;
            sampleDone = done;
            if (total > 0 && speed > 1024) eta = (long)Math.ceil(Math.max(0, total - done) / speed);
            message = ("downloading_unknown".equals(phase) ? "Size unavailable - unpacking " : "Downloading ") + currentFile;
        } else if ("checking".equals(phase) || "verifying".equals(phase)) {
            currentFile = DownloadMessages.file(message);
            message = currentFile;
            sampleTime = 0;
        } else if ("installing".equals(phase)) {
            currentFile = DownloadMessages.file(message);
            sampleTime = 0;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("phase", phase).putLong("done", done).putLong("total", total)
                .putInt("files_done",completedFiles).putInt("files_total",totalFiles)
                .putString("current_file", currentFile).putLong("eta_seconds", eta)
                .putLong("bytes_per_second", (long)speed)
                .putString("message", message).putString("state", state).apply();
        getSystemService(NotificationManager.class)
                .notify(NOTIFICATION, notification(message, done, total, "running".equals(state)));
    }

    private Notification notification(String message, long done, long total, boolean ongoing) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, GameInstallerActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("WoW Imito").setContentText(ImitoLanguage.text(this,message))
                .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(ongoing);
        if (ongoing) {
            builder.setProgress(100, total > 0 ? (int)(100.0 * done / total) : 0, total <= 0);
            PendingIntent pause = PendingIntent.getBroadcast(this, 1,
                    new Intent(this, DownloadPauseReceiver.class).setAction(ACTION_PAUSE),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(android.R.drawable.ic_media_pause, ImitoLanguage.label(this,"Pause"), pause);
        }
        return builder.build();
    }

    private static String safePublicError(Exception error) {
        String value=error.getMessage();
        if (value==null || value.length()>240 || value.contains("http") || value.contains("/storage/") || value.contains("/data/"))
            return "Download interrupted. Check the connection and storage, then tap Resume.";
        return value;
    }
    @Override public void onDestroy() {
        cancelled.set(true);
        if (worker != null && worker.isAlive()) worker.interrupt();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (instance == this) instance = null;
        super.onDestroy();
    }
}
