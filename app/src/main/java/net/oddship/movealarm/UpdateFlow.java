package net.oddship.movealarm;

import android.Manifest;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.lifecycle.Lifecycle;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

final class UpdateFlow {
    private static final String STAGED_APK = "stagedUpdate";
    private static final long CHECK_INTERVAL_MS = 86_400_000L;

    private final ComponentActivity activity;
    private final SharedPreferences prefs;
    private final BooleanSupplier canInstallNow;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<Intent> sourceSettings;
    private final ActivityResultLauncher<Intent> installer;
    private final ActivityResultLauncher<String> notificationPermission;
    private final BroadcastReceiver downloadChanges;
    private GitHubUpdates.Release pendingDownload;
    private AlertDialog progressDialog;
    private ProgressBar progressBar;
    private TextView progressText;
    private String shownReady;
    private boolean showFromNotification;
    private boolean startingDownload;
    private Future<?> task;
    private AlertDialog dialog;
    private File stagedApk;
    private boolean closed;
    private boolean waitingForAndroid;

    UpdateFlow(ComponentActivity activity, Bundle state, BooleanSupplier canInstallNow) {
        this.activity = activity;
        this.canInstallNow = canInstallNow;
        prefs = activity.getSharedPreferences("app_updates", 0);
        sourceSettings = activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (stagedApk == null) return;
            if (activity.getPackageManager().canRequestPackageInstalls()) openInstaller();
            else {
                discardApk();
                toast("Allow installs from Move Alarm to apply the update.");
            }
        });
        installer = activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> discardApk());
        notificationPermission = activity.registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            GitHubUpdates.Release release = pendingDownload;
            pendingDownload = null;
            if (release != null && !closed && canInstallNow.getAsBoolean()) startDownload(release);
        });
        downloadChanges = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                startingDownload = false;
                refreshDownload(false);
            }
        };
        ContextCompat.registerReceiver(activity, downloadChanges, new IntentFilter(UpdateDownloadService.CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        Bundle pending = state == null ? null : state.getBundle("pendingDownload");
        if (pending != null) pendingDownload = GitHubUpdates.Release.decode(pending);
        String name = state == null ? null : state.getString(STAGED_APK);
        if (name != null && name.matches("move-alarm-[0-9]+\\.apk")) {
            File restored = new File(GitHubUpdates.directory(activity), name);
            if (restored.isFile()) {
                stagedApk = restored;
                waitingForAndroid = true;
            }
        }
    }

    void check(boolean manual) {
        if (closed || stagedApk != null || task != null || pendingDownload != null || !canInstallNow.getAsBoolean()) {
            if (manual) toast("Finish your active alarm or update first.");
            return;
        }
        if (refreshDownload(manual)) return;
        long now = System.currentTimeMillis();
        long checked = prefs.getLong("last_check", 0);
        if (!manual && checked <= now && now - checked < CHECK_INTERVAL_MS) return;
        prefs.edit().putLong("last_check", now).apply();
        if (manual) toast("Checking GitHub for updates…");
        task = worker.submit(() -> {
            try {
                PackageInfo installed = GitHubUpdates.installed(activity);
                GitHubUpdates.Release release = GitHubUpdates.check(installed.versionName);
                String signer = GitHubUpdates.signer(installed);
                activity.runOnUiThread(() -> {
                    task = null;
                    if (!foreground()) return;
                    if (release == null) {
                        if (manual) toast("Move Alarm is up to date.");
                    } else if (manual || !release.tag().equals(prefs.getString("last_prompt", ""))) {
                        prefs.edit().putString("last_prompt", release.tag()).apply();
                        if (release.canReplace(signer)) showUpdate(release);
                        else showSigningMismatch(release);
                    }
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    task = null;
                    if (manual && foreground()) toast("Couldn’t check GitHub. Try again later.");
                });
            }
        });
    }

    private void showUpdate(GitHubUpdates.Release release) {
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Move Alarm " + release.version() + " is available")
                .setMessage("Download the update from GitHub, then confirm the installation in Android.")
                .setPositiveButton("Download update", (view, which) -> download(release))
                .setNegativeButton("Later", null)
                .show();
    }

    private void download(GitHubUpdates.Release release) {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("asked_for_update_notifications", false)) {
            prefs.edit().putBoolean("asked_for_update_notifications", true).apply();
            pendingDownload = release;
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        startDownload(release);
    }

    private void startDownload(GitHubUpdates.Release release) {
        try {
            startingDownload = true;
            UpdateDownloadService.start(activity, release);
            showProgress(new UpdateDownloadService.Progress(release, 0, false));
        } catch (RuntimeException error) {
            startingDownload = false;
            toast("Couldn’t start the update download. Try again while Move Alarm is open.");
        }
    }

    void onIntent(Intent intent) {
        if (UpdateDownloadService.SHOW.equals(intent.getAction())) {
            intent.setAction(null);
            showFromNotification = true;
            onResume();
        }
    }

    void onResume() {
        if (!foreground()) return;
        boolean requested = showFromNotification;
        showFromNotification = false;
        if (!refreshDownload(requested)) check(requested);
    }

    private boolean refreshDownload(boolean show) {
        if (!foreground() || stagedApk != null || pendingDownload != null) return false;
        UpdateDownloadService.Progress progress = UpdateDownloadService.progress();
        if (progress != null) {
            startingDownload = false;
            if (show || (progressDialog != null && progressDialog.isShowing())) showProgress(progress);
            return true;
        }
        if (startingDownload) return true;

        dismissProgress();
        UpdateDownloadService.Ready ready = UpdateDownloadService.ready(activity);
        if (ready != null) {
            if (show || !ready.apk().getName().equals(shownReady)) {
                shownReady = ready.apk().getName();
                dialog = new AlertDialog.Builder(activity)
                        .setTitle("Move Alarm " + ready.version() + " is ready")
                        .setMessage("Confirm the update in Android. Your alarms will stay on this device.")
                        .setPositiveButton("Install update", (view, which) -> {
                            stagedApk = ready.apk();
                            offerInstallation();
                        })
                        .setNegativeButton("Later", null)
                        .show();
            }
            return true;
        }
        UpdateDownloadService.Failure error = UpdateDownloadService.takeFailure();
        if (error != null) {
            if (error.signingMismatch()) showSigningMismatch(error.release());
            else if (!show) toast("Couldn’t download or verify the APK. Try again later.");
            return !show || error.signingMismatch();
        }
        return false;
    }

    private void showProgress(UpdateDownloadService.Progress progress) {
        if (progressDialog == null || !progressDialog.isShowing()) {
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            int inset = Ui.dp(activity, 24);
            content.setPadding(inset, Ui.dp(activity, 8), inset, 0);
            progressText = new TextView(activity);
            progressText.setTextSize(16);
            content.addView(progressText);
            progressBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            progressBar.setMax(100);
            progressBar.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
            progressBar.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
            LinearLayout.LayoutParams bar = new LinearLayout.LayoutParams(-1, -2);
            bar.topMargin = Ui.dp(activity, 12);
            content.addView(progressBar, bar);
            progressDialog = new AlertDialog.Builder(activity)
                    .setTitle("Downloading Move Alarm " + progress.release().version())
                    .setView(content)
                    .setNegativeButton("Cancel download", (view, which) -> UpdateDownloadService.cancel(activity))
                    .setPositiveButton("Keep downloading", null)
                    .show();
        }
        progressText.setText(progress.detail(activity));
        progressBar.setIndeterminate(progress.verifying() || progress.bytes() == 0);
        progressBar.setProgress(progress.percent());
    }

    private void dismissProgress() {
        if (progressDialog != null) {
            progressDialog.dismiss();
            progressDialog = null;
        }
    }

    private void offerInstallation() {
        if (activity.getPackageManager().canRequestPackageInstalls()) {
            openInstaller();
            return;
        }
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Allow Move Alarm to install the update")
                .setMessage("In Android settings, enable Allow from this source for Move Alarm. Return here to confirm the update.")
                .setPositiveButton("Open settings", (view, which) -> {
                    try {
                        waitingForAndroid = true;
                        sourceSettings.launch(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.fromParts("package", activity.getPackageName(), null)));
                    } catch (ActivityNotFoundException | SecurityException error) {
                        discardApk();
                        toast("Android couldn’t open the install settings.");
                    }
                })
                .setNegativeButton("Cancel", (view, which) -> discardApk())
                .setOnCancelListener(view -> discardApk())
                .show();
    }

    private void openInstaller() {
        if (stagedApk == null) return;
        if (!stagedApk.isFile() || !canInstallNow.getAsBoolean()) {
            discardApk();
            toast("Check for updates again when no alarm is ringing.");
            return;
        }
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", stagedApk);
        Intent intent = new Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true);
        try {
            waitingForAndroid = true;
            installer.launch(intent);
        } catch (ActivityNotFoundException | SecurityException error) {
            discardApk();
            toast("Android couldn’t open the APK installer.");
        }
    }

    private void showSigningMismatch(GitHubUpdates.Release release) {
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Move Alarm " + release.version() + " is available")
                .setMessage("This release uses a different signing key. Android requires a fresh install. "
                        + "Note your alarm settings before uninstalling because uninstalling clears them.")
                .setPositiveButton("View release", (view, which) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.page())));
                    } catch (ActivityNotFoundException error) {
                        toast("Open the Move Alarm GitHub releases page in a browser.");
                    }
                })
                .setNegativeButton("Later", null)
                .show();
    }

    private boolean foreground() {
        return !closed && !activity.isFinishing() && canInstallNow.getAsBoolean()
                && activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED);
    }

    private void dismissDialog() {
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }

    private void discardApk() {
        waitingForAndroid = false;
        if (stagedApk != null) {
            UpdateDownloadService.forget(activity, stagedApk);
            stagedApk.delete();
            stagedApk = null;
        }
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    void saveState(Bundle out) {
        if (pendingDownload != null) out.putBundle("pendingDownload", pendingDownload.encode());
        if (waitingForAndroid && stagedApk != null) out.putString(STAGED_APK, stagedApk.getName());
    }

    void close() {
        closed = true;
        worker.shutdownNow();
        activity.unregisterReceiver(downloadChanges);
        dismissProgress();
        dismissDialog();
        if (waitingForAndroid && activity.isFinishing()) discardApk();
    }
}
