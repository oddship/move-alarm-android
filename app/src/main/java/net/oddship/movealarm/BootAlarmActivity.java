package net.oddship.movealarm;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;

// No camera, credential-protected files or model initialization before first unlock.
public final class BootAlarmActivity extends Activity {
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (getIntent().getLongExtra(AlarmStore.SESSION, 0) != intent.getLongExtra(AlarmStore.SESSION, 0)) {
            setIntent(intent);
            recreate();
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        long token = getIntent().getLongExtra(AlarmStore.SESSION, 0);
        AlarmStore store = new AlarmStore(this);
        AlarmStore.Ringing active = store.active();
        if (active == null || active.token() != token) { finish(); return; }
        if (AlarmStore.unlocked(this)) {
            startActivity(RingService.challenge(this, token));
            finish();
            return;
        }
        LinearLayout page = Ui.column(this);
        page.setGravity(Gravity.CENTER);
        page.addView(Ui.text(this, "Time to move", 32, Ui.WHITE));
        Ui.space(page, 16);
        page.addView(Ui.text(this, "Unlock after restart to use the camera.", 18, Ui.MUTED));
        Ui.space(page, 24);
        Button unlock = Ui.button(this, "Unlock for challenge", true);
        unlock.setOnClickListener(v -> getSystemService(android.app.KeyguardManager.class)
                .requestDismissKeyguard(this, new android.app.KeyguardManager.KeyguardDismissCallback() {
                    @Override public void onDismissSucceeded() {
                        if (AlarmStore.unlocked(BootAlarmActivity.this)) {
                            startActivity(RingService.challenge(BootAlarmActivity.this, token));
                            finish();
                        }
                    }
                }));
        page.addView(unlock);
        Ui.space(page, 12);
        Button stop = Ui.button(this, "Alarm help", false);
        stop.setOnClickListener(v -> EmergencyStopDialog.show(this, () -> {
            Intent service = new Intent(this, RingService.class);
            if (store.finish(token) == null) stopService(service);
            else startService(service);
            finish();
        }));
        page.addView(stop);
        setContentView(Ui.viewport(this, page, 24, 16));
    }
}
