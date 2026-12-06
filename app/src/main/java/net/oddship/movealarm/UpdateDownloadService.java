package net.oddship.movealarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.format.Formatter;

import java.io.File;

public final class UpdateDownloadService extends Service {
    static final String CHANGED = "net.oddship.movealarm.UPDATE_CHANGED";
    static final String SHOW = "net.oddship.movealarm.SHOW_UPDATE";
    private static final String CANCEL = "net.oddship.movealarm.CANCEL_UPDATE";
    private static final String RELEASE = "release";
    private static final String CHANNEL = "app.updates";
    private static final int NOTIFICATION = 2;

    record Progress(GitHubUpdates.Release release, long bytes, boolean verifying) {
        int percent() { return (int) (bytes * 100 / release.size()); }

        String detail(Context context) {
            if (verifying) return "Verifying the download…";
            String size = Formatter.formatShortFileSize(context, release.size());
            if (bytes == 0) return "Connecting to GitHub · " + size;
            return Formatter.formatShortFileSize(context, bytes) + " of " + size + " · " + percent() + "%";
        }
    }

    record Ready(File apk, String version) {}
    record Failure(GitHubUpdates.Release release, boolean signingMismatch) {}

    private static Progress progress;
    private static Failure failure;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;
    private boolean running;

    static Progress progress() { return progress; }

    static Failure takeFailure() {
        Failure error = failure;
        failure = null;
        return error;
    }

    static void start(Context context, GitHubUpdates.Release release) {
        failure = null;
        context.startForegroundService(new Intent(context, UpdateDownloadService.class)
                .putExtra(RELEASE, release.encode()));
    }

    static void cancel(Context context) {
        context.stopService(new Intent(context, UpdateDownloadService.class));
    }

    static Ready ready(Context context) {
        SharedPreferences prefs = prefs(context);
        String name = prefs.getString("ready_file", "");
        String version = prefs.getString("ready_version", "");
        if (!name.matches("move-alarm-[0-9]+\\.apk")) return null;
        File file = new File(GitHubUpdates.directory(context), name);
        try {
            String installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
            if (file.isFile() && GitHubUpdates.isNewer(version, installed)) return new Ready(file, version);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // The staged update is unusable if the installed version cannot be read.
        }
        file.delete();
        forget(context, file);
        return null;
    }

    static void forget(Context context, File file) {
        SharedPreferences prefs = prefs(context);
        if (file.getName().equals(prefs.getString("ready_file", ""))) {
            prefs.edit().remove("ready_file").remove("ready_version").apply();
            context.getSystemService(NotificationManager.class).cancel(NOTIFICATION);
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("app_updates", MODE_PRIVATE);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || CANCEL.equals(intent.getAction()) || intent.getBundleExtra(RELEASE) == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running) return START_NOT_STICKY;

        GitHubUpdates.Release release = GitHubUpdates.Release.decode(intent.getBundleExtra(RELEASE));
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_LOW));
        running = true;
        progress = new Progress(release, 0, false);
        startForeground(NOTIFICATION, progressNotification(progress));
        changed();

        worker = new Thread(() -> {
            try {
                File apk = GitHubUpdates.download(this, release, new GitHubUpdates.DownloadProgress() {
                    @Override public void onBytes(long bytes) {
                        main.post(() -> updateProgress(new Progress(release, bytes, false)));
                    }

                    @Override public void onVerification() {
                        main.post(() -> updateProgress(new Progress(release, release.size(), true)));
                    }
                });
                main.post(() -> complete(release, apk, null));
            } catch (Exception error) {
                main.post(() -> complete(release, null, error));
            }
        }, "Move Alarm update");
        worker.start();
        return START_NOT_STICKY;
    }

    private void updateProgress(Progress value) {
        if (!running) return;
        progress = value;
        getSystemService(NotificationManager.class).notify(NOTIFICATION, progressNotification(value));
        changed();
    }

    private void complete(GitHubUpdates.Release release, File apk, Exception error) {
        if (!running) {
            if (apk != null) apk.delete();
            return;
        }
        running = false;
        progress = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        Notification.Builder notice = notification().setAutoCancel(true);
        if (apk != null && prefs(this).edit().putString("ready_file", apk.getName())
                .putString("ready_version", release.version()).commit()) {
            notice.setContentTitle("Move Alarm " + release.version() + " is ready")
                    .setContentText("Tap to review and install");
        } else {
            if (apk != null) apk.delete();
            boolean mismatch = error instanceof GitHubUpdates.IncompatibleSigningException;
            failure = new Failure(release, mismatch);
            notice.setContentTitle("Move Alarm update failed")
                    .setContentText(mismatch ? "The signing key changed. Tap for details." : "Tap to retry the download.");
        }
        getSystemService(NotificationManager.class).notify(NOTIFICATION, notice.build());
        changed();
        stopSelf();
    }

    private Notification.Builder notification() {
        Intent open = new Intent(this, MainActivity.class).setAction(SHOW)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(this, 2, open, PendingIntent.FLAG_IMMUTABLE));
    }

    private Notification progressNotification(Progress value) {
        Intent cancel = new Intent(this, UpdateDownloadService.class).setAction(CANCEL);
        Notification.Builder notice = notification()
                .setContentTitle("Downloading Move Alarm " + value.release().version())
                .setContentText(value.detail(this))
                .setOngoing(true)
                .setProgress(100, value.percent(), value.bytes() == 0 || value.verifying())
                .addAction(new Notification.Action.Builder(null, "Cancel",
                        PendingIntent.getService(this, 2, cancel, PendingIntent.FLAG_IMMUTABLE)).build());
        if (Build.VERSION.SDK_INT >= 31) {
            notice.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return notice.build();
    }

    private void changed() {
        sendBroadcast(new Intent(CHANGED).setPackage(getPackageName()));
    }

    @Override public void onTimeout(int startId, int fgsType) { stopSelf(); }

    @Override public void onDestroy() {
        if (running) {
            running = false;
            if (worker != null) worker.interrupt();
            progress = null;
            stopForeground(STOP_FOREGROUND_REMOVE);
            changed();
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
