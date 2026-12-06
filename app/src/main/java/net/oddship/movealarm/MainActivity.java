package net.oddship.movealarm;

import android.Manifest;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends ComponentActivity {
    private AlarmStore store;
    private AlarmStore.Plan draft;
    private AlarmStore.Plan pending;
    private LinearLayout layout;
    private ScrollView currentScroll;
    private String currentScreen;
    private final ActivityResultLauncher<Intent> exactSettings = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (store.canSchedule()) approveAndSave(); else abandonPermission();
            });
    private final ActivityResultLauncher<Intent> notificationSettings = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (notificationsAllowed()) approveAndSave(); else abandonPermission();
            });
    private final ActivityResultLauncher<String> notifications = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {
                if (allowed) approveAndSave(); else abandonPermission();
            });
    private final ActivityResultLauncher<String[]> chooseAudio = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::setAudio);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new AlarmStore(this);
        store.migrate();
        RingService.createChannel(this);
        if (state != null) {
            draft = restorePlan(state.getString("draft"));
            pending = restorePlan(state.getString("pending"));
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (draft == null) finish();
                else { draft = null; render(); }
            }
        });
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (draft == null) render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        try {
            if (draft != null) state.putString("draft", draft.json().toString());
            if (pending != null) state.putString("pending", pending.json().toString());
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        super.onSaveInstanceState(state);
    }

    private AlarmStore.Plan restorePlan(String value) {
        if (value == null) return null;
        try { return AlarmStore.Plan.read(new JSONObject(value)); }
        catch (JSONException invalid) { return null; }
    }

    private void render() {
        String screen = draft == null ? "alarms" : draft.id();
        int previousScroll = currentScroll != null && screen.equals(currentScreen)
                ? currentScroll.getScrollY() : 0;
        ScrollView scroll = new ScrollView(this);
        currentScroll = scroll;
        currentScreen = screen;
        scroll.setBackgroundColor(Ui.BG);
        scroll.setClipToPadding(false);
        Ui.setInsets(scroll, 20, 14);
        layout = Ui.column(this);
        scroll.addView(layout);
        setContentView(scroll);
        if (draft == null) showAlarms(); else showEditor();
        if (previousScroll > 0) scroll.post(() -> scroll.scrollTo(0, previousScroll));
    }

    private void showAlarms() {
        TextView brand = Ui.text(this, "Move Alarm", 36, Ui.WHITE);
        Ui.heading(brand);
        layout.addView(brand);
        Ui.space(layout, 16);
        Button add = Ui.button(this, "+  Add alarm", true);
        add.setOnClickListener(v -> { draft = AlarmStore.Plan.draft(); render(); });
        layout.addView(add, -1, Ui.dp(this, 56));

        AlarmStore.Ringing ringing = store.active();
        if (ringing != null) {
            Ui.space(layout, 10);
            Button open = Ui.button(this, "Open ringing alarm", false);
            open.setOnClickListener(v -> startActivity(RingService.challenge(this, ringing.token())));
            layout.addView(open, -1, -2);
        }

        List<AlarmStore.Plan> alarms = store.plans();
        Ui.space(layout, 14);
        if (alarms.isEmpty()) {
            layout.addView(Ui.text(this, "No alarms set", 21, Ui.MUTED));
            return;
        }
        boolean enabled = false;
        for (AlarmStore.Plan alarm : alarms) {
            enabled |= alarm.when() != 0;
            showAlarm(alarm);
            Ui.space(layout, 10);
        }
        if (enabled && (!store.canSchedule() || !notificationsAllowed())) {
            Button restore = Ui.button(this, "Review alarm permissions", false);
            restore.setOnClickListener(v -> {
                if (!store.canSchedule()) exactSettings.launch(
                        new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, appUri()));
                else openNotificationSettings();
            });
            layout.addView(restore);
        }
    }

    private void showAlarm(AlarmStore.Plan alarm) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = Ui.dp(this, 14);
        row.setPadding(padding, padding, padding, padding);
        row.setBackground(Ui.surface(this, Ui.PANEL, Ui.BORDER, 20));

        LinearLayout details = Ui.column(this);
        details.setMinimumHeight(Ui.dp(this, 72));
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setFocusable(true);
        details.setOnClickListener(v -> { draft = alarm; render(); });
        TextView time = Ui.text(this, timeText(LocalTime.of(alarm.hour(), alarm.minute())), 38, Ui.WHITE);
        Ui.heading(time);
        details.addView(time);
        Ui.space(details, 5);
        String repeat = alarm.daily() ? "Daily" : "Once";
        details.addView(Ui.text(this, alarm.exercise().title + " · " + alarm.goal() + " "
                + alarm.exercise().unit, 19, Ui.WHITE));
        String upcoming = alarm.when() > System.currentTimeMillis()
                ? " · " + Instant.ofEpochMilli(alarm.when()).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())) : "";
        details.addView(Ui.text(this, repeat + upcoming, 16, Ui.MUTED));
        details.setContentDescription("Edit alarm " + time.getText() + ", " + alarm.exercise().title);
        row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));

        Switch toggle = new Switch(this);
        toggle.setContentDescription("Alarm enabled at " + time.getText());
        toggle.setChecked(alarm.when() != 0);
        toggle.setMinHeight(Ui.dp(this, 48));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked) requestSave(alarm);
            else { store.save(alarm, false); render(); }
        });
        row.addView(toggle);
        layout.addView(row, -1, -2);
    }

    private void showEditor() {
        boolean existing = store.find(draft.id()) != null;
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = Ui.button(this, "‹", false);
        back.setContentDescription("Back to alarms");
        back.setOnClickListener(v -> { draft = null; render(); });
        header.addView(back, Ui.dp(this, 48), Ui.dp(this, 48));
        TextView title = Ui.text(this, existing ? "Edit alarm" : "New alarm", 28, Ui.WHITE);
        Ui.heading(title);
        title.setPadding(Ui.dp(this, 12), 0, 0, 0);
        header.addView(title);
        layout.addView(header);
        Ui.space(layout, 13);

        Button time = Ui.button(this, timeText(LocalTime.of(draft.hour(), draft.minute())), false);
        time.setTextSize(48);
        time.setContentDescription("Change alarm time, " + time.getText());
        time.setOnClickListener(v -> new TimePickerDialog(this, (picker, hour, minute) -> {
            draft = new AlarmStore.Plan(draft.id(), hour, minute, draft.exercise(), draft.goal(),
                    draft.daily(), draft.when(), draft.audio(), draft.audioName());
            render();
        }, draft.hour(), draft.minute(), android.text.format.DateFormat.is24HourFormat(this)).show());
        layout.addView(time, -1, Ui.dp(this, 82));
        Ui.space(layout, 6);

        Switch repeat = new Switch(this);
        repeat.setText("Repeat daily");
        repeat.setTextSize(20);
        repeat.setTextColor(Ui.WHITE);
        repeat.setMinHeight(Ui.dp(this, 52));
        repeat.setChecked(draft.daily());
        repeat.setOnCheckedChangeListener((button, checked) -> draft = new AlarmStore.Plan(draft.id(),
                draft.hour(), draft.minute(), draft.exercise(), draft.goal(), checked,
                draft.when(), draft.audio(), draft.audioName()));
        layout.addView(repeat);

        label("Wake-up challenge");
        LinearLayout choices = new LinearLayout(this);
        for (Exercise exercise : Exercise.values()) {
            Button option = Ui.button(this, exercise.title, exercise == draft.exercise());
            option.setSelected(exercise == draft.exercise());
            option.setOnClickListener(v -> {
                if (exercise == draft.exercise()) return;
                draft = new AlarmStore.Plan(draft.id(), draft.hour(), draft.minute(), exercise,
                        exercise.defaultGoal, draft.daily(), draft.when(), draft.audio(), draft.audioName());
                render();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (exercise.ordinal() != 0) lp.setMarginStart(Ui.dp(this, 6));
            choices.addView(option, lp);
        }
        layout.addView(choices);
        Ui.space(layout, 8);
        LinearLayout target = new LinearLayout(this);
        target.setGravity(Gravity.CENTER_VERTICAL);
        TextView goal = Ui.text(this, "", 25, Ui.WHITE);
        goal.setGravity(Gravity.CENTER);
        Ui.heading(goal);
        Button less = Ui.button(this, "−", false);
        less.setContentDescription("Decrease target");
        less.setOnClickListener(v -> adjust(-1, goal));
        Button more = Ui.button(this, "+", false);
        more.setContentDescription("Increase target");
        more.setOnClickListener(v -> adjust(1, goal));
        target.addView(less, Ui.dp(this, 54), -2);
        target.addView(goal, new LinearLayout.LayoutParams(0, -2, 1));
        target.addView(more, Ui.dp(this, 54), -2);
        updateGoal(goal);
        layout.addView(target);
        Ui.space(layout, 8);
        Button practice = Ui.button(this, "Practice " + draft.exercise().title.toLowerCase(Locale.ROOT), false);
        practice.setOnClickListener(v -> startActivity(new Intent(this, ChallengeActivity.class)
                .putExtra(AlarmStore.PRACTICE, true).putExtra(AlarmStore.EXERCISE, draft.exercise().name())
                .putExtra(AlarmStore.GOAL, draft.goal())));
        layout.addView(practice, -1, -2);

        label("Alarm sound");
        TextView sound = Ui.text(this, draft.audio().isEmpty() ? "Built-in tone" : draft.audioName(), 18, Ui.MUTED);
        layout.addView(sound);
        Ui.space(layout, 7);
        Button audio = Ui.button(this, "Choose audio file", false);
        audio.setOnClickListener(v -> chooseAudio.launch(new String[]{"audio/*"}));
        layout.addView(audio, -1, -2);
        if (!draft.audio().isEmpty()) {
            Ui.space(layout, 6);
            Button reset = Ui.button(this, "Use built-in tone", false);
            reset.setOnClickListener(v -> updateAudio("", ""));
            layout.addView(reset);
        }

        Ui.space(layout, 16);
        Button save = Ui.button(this, "Save alarm", true);
        save.setOnClickListener(v -> {
            if (!existing || draft.when() != 0) requestSave(draft);
            else { store.save(draft, false); draft = null; render(); }
        });
        layout.addView(save, -1, Ui.dp(this, 56));
        if (existing) {
            Ui.space(layout, 8);
            Button delete = Ui.button(this, "Delete alarm", false);
            delete.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Delete this alarm?")
                    .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) -> {
                        store.delete(draft);
                        draft = null;
                        render();
                    }).show());
            layout.addView(delete);
        }
    }

    private void label(String title) {
        Ui.space(layout, 14);
        TextView text = Ui.text(this, title, 22, Ui.WHITE);
        Ui.heading(text);
        layout.addView(text, -1, -2);
        Ui.space(layout, 8);
    }

    private void adjust(int direction, TextView label) {
        int step = draft.exercise() == Exercise.DANCE ? 5 : 1;
        int goal = Math.max(step, Math.min(draft.exercise().maxGoal(), draft.goal() + direction * step));
        draft = new AlarmStore.Plan(draft.id(), draft.hour(), draft.minute(), draft.exercise(), goal,
                draft.daily(), draft.when(), draft.audio(), draft.audioName());
        updateGoal(label);
    }

    private void updateGoal(TextView label) {
        label.setText(draft.goal() + " " + draft.exercise().unit);
    }

    private void setAudio(Uri uri) {
        if (uri == null || draft == null) return;
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (SecurityException e) { toast("Choose a file that can be kept for future alarms."); return; }
        String name = "Selected audio";
        try (Cursor data = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (data != null && data.moveToFirst() && data.getString(0) != null) name = data.getString(0);
        } catch (RuntimeException ignored) {
            // A valid provider can still omit its display name.
        }
        updateAudio(uri.toString(), name);
    }

    private void updateAudio(String uri, String name) {
        draft = new AlarmStore.Plan(draft.id(), draft.hour(), draft.minute(), draft.exercise(), draft.goal(),
                draft.daily(), draft.when(), uri, name);
        render();
    }

    private String timeText(LocalTime time) {
        boolean use24 = android.text.format.DateFormat.is24HourFormat(this);
        return time.format(DateTimeFormatter.ofPattern(use24 ? "HH:mm" : "h:mm a", Locale.getDefault()));
    }

    private boolean notificationsAllowed() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        return manager.areNotificationsEnabled()
                && manager.getNotificationChannel(RingService.CHANNEL).getImportance() >= NotificationManager.IMPORTANCE_HIGH;
    }

    private void requestSave(AlarmStore.Plan plan) {
        pending = plan;
        approveAndSave();
    }

    private void approveAndSave() {
        if (pending == null) { render(); return; }
        if (!store.canSchedule()) {
            exactSettings.launch(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, appUri()));
            return;
        }
        if (!notificationsAllowed()) {
            if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    && !store.prefs.getBoolean("askedNotifications", false)) {
                store.prefs.edit().putBoolean("askedNotifications", true).apply();
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS);
            } else openNotificationSettings();
            return;
        }
        if (!store.save(pending, true)) { abandonPermission(); return; }
        pending = null;
        draft = null;
        render();
        if (Build.VERSION.SDK_INT >= 34 && !store.prefs.getBoolean("askedFullscreen", false)
                && !getSystemService(NotificationManager.class).canUseFullScreenIntent()) {
            store.prefs.edit().putBoolean("askedFullscreen", true).apply();
            new AlertDialog.Builder(this).setTitle("Show on lock screen")
                    .setMessage("Allow full-screen alerts to open the ringing challenge from the lock screen.")
                    .setPositiveButton("Open settings", (dialog, which) -> startActivity(
                            new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, appUri())))
                    .setNegativeButton("Later", null).show();
        }
    }

    private void openNotificationSettings() {
        notificationSettings.launch(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, RingService.CHANNEL));
    }

    private void abandonPermission() {
        if (pending != null) toast("Allow alarms and notifications to enable this alarm.");
        pending = null;
        if (draft == null) render();
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private Uri appUri() { return Uri.parse("package:" + getPackageName()); }
}
