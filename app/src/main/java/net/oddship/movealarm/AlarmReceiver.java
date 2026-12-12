package net.oddship.movealarm;

import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public final class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        AlarmStore store = new AlarmStore(context);
        store.migrate();
        if (AlarmStore.FIRE.equals(intent.getAction())) {
            if (store.fire(intent.getStringExtra(AlarmStore.ID), intent.getLongExtra(AlarmStore.WHEN, 0))) {
                context.startForegroundService(new Intent(context, RingService.class));
            }
            return;
        }
        String action = intent.getAction();
        boolean timeChanged = Intent.ACTION_TIMEZONE_CHANGED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action);
        boolean granted = Build.VERSION.SDK_INT >= 31
                && AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action);
        store.restore(timeChanged || granted, Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action));
    }
}
