package net.oddship.movealarm;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

public final class UpdateNotificationCheck extends Instrumentation {
    private Bundle arguments;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        arguments = args;
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Context target = getTargetContext();
            getUiAutomation().grantRuntimePermission(target.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
            Activity activity = startActivitySync(new Intent(target, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();
            GitHubUpdates.Release release = new GitHubUpdates.Release("v1.1.4", "Move-Alarm-v1.1.4.apk",
                    "https://github.com/oddship/move-alarm-android/releases/download/v1.1.4/Move-Alarm-v1.1.4.apk",
                    Long.parseLong(arguments.getString("size")), arguments.getString("sha"), "");
            runOnMainSync(() -> UpdateDownloadService.start(activity, release));
            NotificationManager manager = target.getSystemService(NotificationManager.class);
            getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            long until = SystemClock.elapsedRealtime() + 20_000;
            boolean counted = false;
            while (SystemClock.elapsedRealtime() < until) {
                for (StatusBarNotification entry : manager.getActiveNotifications()) {
                    Notification note = entry.getNotification();
                    if (!entry.isOngoing() || !"app.updates".equals(note.getChannelId())) continue;
                    if (note.extras.getInt(Notification.EXTRA_PROGRESS) > 0 && note.actions != null
                            && note.actions.length > 0 && "Cancel".contentEquals(note.actions[0].title)) {
                        note.actions[0].actionIntent.send();
                        counted = true;
                        break;
                    }
                }
                if (counted) break;
                SystemClock.sleep(100);
            }
            if (!counted) throw new AssertionError("No ongoing notification reported transferred bytes in the background.");
            long waitUntil = SystemClock.elapsedRealtime() + 8_000;
            while (manager.getActiveNotifications().length > 0 && SystemClock.elapsedRealtime() < waitUntil) {
                SystemClock.sleep(100);
            }
            if (manager.getActiveNotifications().length > 0) throw new AssertionError("Cancel did not remove the notification.");
            result.putString("progress-check", "passed");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("progress-check", failure.toString());
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
