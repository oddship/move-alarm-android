package net.oddship.movealarm;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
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
    private Future<?> task;
    private AlertDialog dialog;
    private File stagedApk;
    private boolean closed;
    private boolean waitingForAndroid;
    private int operation;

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
        if (closed || stagedApk != null || task != null || !canInstallNow.getAsBoolean()) {
            if (manual) toast("Finish your active alarm or update first.");
            return;
        }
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
        int current = ++operation;
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Downloading update")
                .setMessage("Move Alarm " + release.version() + " from GitHub")
                .setNegativeButton("Cancel", (view, which) -> cancelDownload())
                .setOnCancelListener(view -> cancelDownload())
                .show();
        task = worker.submit(() -> {
            try {
                File verified = GitHubUpdates.download(activity, release);
                activity.runOnUiThread(() -> {
                    if (closed || current != operation) {
                        verified.delete();
                        return;
                    }
                    task = null;
                    dismissDialog();
                    if (!foreground()) {
                        verified.delete();
                        return;
                    }
                    stagedApk = verified;
                    offerInstallation();
                });
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    if (closed || current != operation) return;
                    task = null;
                    dismissDialog();
                    if (!foreground()) return;
                    if (error instanceof GitHubUpdates.IncompatibleSigningException) showSigningMismatch(release);
                    else toast("Couldn’t download or verify the APK. Try again later.");
                });
            }
        });
    }

    private void cancelDownload() {
        operation++;
        if (task != null) task.cancel(true);
        task = null;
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
            stagedApk.delete();
            stagedApk = null;
        }
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    void saveState(Bundle out) {
        if (waitingForAndroid && stagedApk != null) out.putString(STAGED_APK, stagedApk.getName());
    }

    void close() {
        closed = true;
        worker.shutdownNow();
        dismissDialog();
        if (!waitingForAndroid || activity.isFinishing()) discardApk();
    }
}
