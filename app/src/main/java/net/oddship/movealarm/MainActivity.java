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
import android.graphics.Color;
import android.graphics.Typeface;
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
    private enum SetupStep { TIME, CHALLENGE, PRACTICE }

    private SetupStep setupStep;
    private AlarmStore store;
    private UpdateFlow updates;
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
        updates = new UpdateFlow(this, state, () -> draft == null && store.active() == null);
        RingService.createChannel(this);
        updates.onIntent(getIntent());
        if (state != null) {
            draft = restorePlan(state.getString("draft"));
            pending = restorePlan(state.getString("pending"));
            String step = state.getString("setup_step");
            if (draft != null && step != null) setupStep = SetupStep.valueOf(step);
        }
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (draft == null) finish();
                else goBackFromEditor();
            }
        });
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (draft == null) render();
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        getWindow().getDecorView().post(updates::onResume);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        updates.onIntent(intent);
    }

    @Override protected void onDestroy() {
        updates.close();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        try {
            if (draft != null) state.putString("draft", draft.json().toString());
            if (pending != null) state.putString("pending", pending.json().toString());
            if (setupStep != null) state.putString("setup_step", setupStep.name());
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        super.onSaveInstanceState(state);
        updates.saveState(state);
    }

    private AlarmStore.Plan restorePlan(String value) {
        if (value == null) return null;
        try { return AlarmStore.Plan.read(new JSONObject(value)); }
        catch (JSONException invalid) { return null; }
    }

    private void render() {
        String screen = draft == null ? "alarms" : draft.id() + ":" + setupStep;
        int previousScroll = currentScroll != null && screen.equals(currentScreen)
                ? currentScroll.getScrollY() : 0;
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.BG);
        Ui.setInsets(page, 20, 10);

        ScrollView scroll = new ScrollView(this);
        currentScroll = scroll;
        currentScreen = screen;
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        layout = Ui.column(this);
        scroll.addView(layout);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);

        if (draft == null) showAlarms();
        else if (setupStep == null) showEditor(page);
        else showSetup(page);
        if (previousScroll > 0) scroll.post(() -> scroll.scrollTo(0, previousScroll));
    }

    private void showAlarms() {
        TextView brand = Ui.text(this, "Move Alarm", 36, Ui.WHITE);
        Ui.heading(brand);
        layout.addView(brand);
        Ui.space(layout, 16);
        List<AlarmStore.Plan> alarms = store.plans();
        AlarmStore.Ringing ringing = store.active();
        if (alarms.isEmpty() && ringing == null) {
            showEmptyAlarms();
        } else {
            Button add = Ui.button(this, "+  Add alarm", true);
            add.setOnClickListener(v -> startAlarm(null));
            layout.addView(add, -1, Ui.dp(this, 56));
        }

        if (ringing != null) {
            Ui.space(layout, 10);
            Button open = Ui.button(this, "Open ringing alarm", false);
            open.setOnClickListener(v -> startActivity(RingService.challenge(this, ringing.token())));
            layout.addView(open, -1, -2);
        }

        if (!alarms.isEmpty()) Ui.space(layout, 14);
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
        if (ringing == null) {
            Ui.space(layout, 16);
            Button checkUpdates = quietButton("Check for updates");
            checkUpdates.setOnClickListener(v -> updates.check(true));
            layout.addView(checkUpdates);
        }
    }

    private void showEmptyAlarms() {
        LinearLayout card = editorCard();
        int inset = Ui.dp(this, 18);
        card.setPadding(inset, inset, inset, inset);

        TextView title = Ui.text(this, "Set your first alarm", 27, Ui.WHITE);
        Ui.heading(title);
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
        card.addView(title);
        Ui.space(card, 8);
        card.addView(Ui.text(this, "Pick a wake-up time and a movement challenge. Try it before you save.", 17, Ui.MUTED));
        Ui.space(card, 18);

        Button start = Ui.button(this, "Get started", true);
        start.setOnClickListener(v -> startAlarm(SetupStep.TIME));
        card.addView(start, -1, -2);

        Ui.space(card, 6);
        Button manual = quietButton("Add alarm manually");
        manual.setOnClickListener(v -> startAlarm(null));
        card.addView(manual, -1, -2);
    }

    private void startAlarm(SetupStep step) {
        draft = AlarmStore.Plan.draft();
        setupStep = step;
        render();
    }

    private void leaveEditor() {
        draft = null;
        setupStep = null;
        render();
    }

    private void goBackFromEditor() {
        if (setupStep == null || setupStep == SetupStep.TIME) {
            leaveEditor();
            return;
        }
        setupStep = SetupStep.values()[setupStep.ordinal() - 1];
        render();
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

    private void showEditor(LinearLayout page) {
        boolean existing = store.find(draft.id()) != null;
        editorHeader(existing ? "Edit alarm" : "New alarm");
        showSchedule();
        sectionTitle("Wake-up challenge");
        LinearLayout challenge = showChallengeSettings();
        divider(challenge);
        showPractice(challenge);
        showSoundSettings();

        if (existing) {
            Ui.space(layout, 12);
            Button delete = quietButton("Delete alarm");
            delete.setTextColor(0xffefb4aa);
            delete.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Delete this alarm?")
                    .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) -> {
                        store.delete(draft);
                        leaveEditor();
                    }).show());
            layout.addView(delete);
        }
        Ui.space(layout, 16);
        showSaveButton(page, existing);
    }

    private void showSetup(LinearLayout page) {
        editorHeader("First alarm");
        TextView step = Ui.text(this, "Step " + (setupStep.ordinal() + 1) + " of " + SetupStep.values().length,
                15, Ui.MUTED);
        layout.addView(step);
        Ui.space(layout, 8);
        String prompt = switch (setupStep) {
            case TIME -> "Set your wake-up time";
            case CHALLENGE -> "Choose a challenge";
            case PRACTICE -> "Try it before you save";
        };
        TextView title = Ui.text(this, prompt, 28, Ui.WHITE);
        Ui.heading(title);
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
        layout.addView(title);
        Ui.space(layout, 16);

        switch (setupStep) {
            case TIME -> showSchedule();
            case CHALLENGE -> showChallengeSettings();
            case PRACTICE -> {
                String time = timeText(LocalTime.of(draft.hour(), draft.minute()));
                String schedule = draft.daily() ? "Daily" : "Once";
                layout.addView(Ui.text(this, time + " · " + schedule + " · " + draft.exercise().title
                        + " · " + draft.goal() + " " + draft.exercise().unit, 18, Ui.WHITE));
                Ui.space(layout, 12);
                layout.addView(Ui.text(this, "Practice uses the camera with the alarm sound off.", 17, Ui.MUTED));
                Ui.space(layout, 12);
                showPractice(editorCard());
                showSoundSettings();
            }
        }
        Ui.space(layout, 16);

        if (setupStep == SetupStep.PRACTICE) {
            showSaveButton(page, false);
        } else {
            Ui.space(page, 8);
            Button next = Ui.button(this, "Continue", true);
            next.setMinimumHeight(Ui.dp(this, 54));
            next.setOnClickListener(v -> {
                setupStep = SetupStep.values()[setupStep.ordinal() + 1];
                render();
            });
            page.addView(next, -1, -2);
        }
    }

    private void editorHeader(String heading) {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = quietButton("‹");
        back.setTextSize(30);
        back.setContentDescription(setupStep == null || setupStep == SetupStep.TIME ? "Back to alarms" : "Previous step");
        back.setOnClickListener(v -> goBackFromEditor());
        header.addView(back, Ui.dp(this, 48), -2);
        TextView title = Ui.text(this, heading, 26, Ui.WHITE);
        Ui.heading(title);
        title.setPadding(Ui.dp(this, 4), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(header);
        Ui.space(layout, 14);
    }

    private void showSchedule() {
        LinearLayout schedule = editorCard();
        LinearLayout timeRow = editorRow();
        LinearLayout clock = Ui.column(this);
        clock.addView(Ui.text(this, "Alarm time", 14, Ui.MUTED));
        Ui.space(clock, 5);
        String time = timeText(LocalTime.of(draft.hour(), draft.minute()));
        TextView timeValue = Ui.text(this, time, 43, Ui.WHITE);
        timeValue.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clock.addView(timeValue);
        timeRow.addView(clock, new LinearLayout.LayoutParams(0, -2, 1));
        TextView changeTime = Ui.text(this, "Edit", 15, Ui.ACCENT);
        changeTime.setPadding(Ui.dp(this, 12), 0, 0, 0);
        timeRow.addView(changeTime);
        makeRowAction(timeRow, "Change alarm time, " + time, () -> new TimePickerDialog(this, (picker, hour, minute) -> {
            draft = new AlarmStore.Plan(draft.id(), hour, minute, draft.exercise(), draft.goal(),
                    draft.daily(), draft.when(), draft.audio(), draft.audioName());
            render();
        }, draft.hour(), draft.minute(), android.text.format.DateFormat.is24HourFormat(this)).show());
        schedule.addView(timeRow);
        divider(schedule);
        Switch repeat = new Switch(this);
        int padding = Ui.dp(this, 16);
        repeat.setText("Repeat daily");
        repeat.setPadding(padding, Ui.dp(this, 10), padding, Ui.dp(this, 10));
        repeat.setTextSize(17);
        repeat.setTextColor(Ui.WHITE);
        repeat.setMinHeight(Ui.dp(this, 54));
        repeat.setChecked(draft.daily());
        repeat.setOnCheckedChangeListener((button, checked) -> draft = new AlarmStore.Plan(draft.id(),
                draft.hour(), draft.minute(), draft.exercise(), draft.goal(), checked,
                draft.when(), draft.audio(), draft.audioName()));
        schedule.addView(repeat, -1, -2);
    }

    private LinearLayout showChallengeSettings() {
        LinearLayout challenge = editorCard();
        LinearLayout picker = editorRow();
        addRowTitle(picker, draft.exercise().title, Ui.WHITE);
        addChevron(picker);
        makeRowAction(picker, "Change challenge, " + draft.exercise().title, this::chooseExercise);
        challenge.addView(picker);
        divider(challenge);

        LinearLayout target = editorRow();
        LinearLayout targetText = Ui.column(this);
        targetText.addView(Ui.text(this, "Target", 14, Ui.MUTED));
        Ui.space(targetText, 3);
        TextView goal = Ui.text(this, "", 22, Ui.WHITE);
        goal.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Ui.heading(goal);
        targetText.addView(goal);
        target.addView(targetText, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout stepper = new LinearLayout(this);
        stepper.setGravity(Gravity.CENTER_VERTICAL);
        stepper.setBackground(Ui.surface(this, Ui.BG, Color.TRANSPARENT, 14));
        Button less = quietButton("−");
        less.setTextSize(22);
        less.setContentDescription("Decrease target");
        Button more = quietButton("+");
        more.setTextSize(22);
        more.setContentDescription("Increase target");
        less.setOnClickListener(v -> adjust(-1, goal, less, more));
        more.setOnClickListener(v -> adjust(1, goal, less, more));
        stepper.addView(less, Ui.dp(this, 48), -2);
        stepper.addView(more, Ui.dp(this, 48), -2);
        target.addView(stepper);
        updateGoal(goal, less, more);
        challenge.addView(target);
        return challenge;
    }

    private void showPractice(LinearLayout card) {
        LinearLayout practice = editorRow();
        addRowTitle(practice, "Practice " + draft.exercise().title.toLowerCase(Locale.ROOT), Ui.ACCENT);
        addChevron(practice);
        makeRowAction(practice, "Practice " + draft.exercise().title, () -> startActivity(
                new Intent(this, ChallengeActivity.class).putExtra(AlarmStore.PRACTICE, true)
                        .putExtra(AlarmStore.EXERCISE, draft.exercise().name()).putExtra(AlarmStore.GOAL, draft.goal())));
        card.addView(practice);
    }

    private void showSoundSettings() {
        sectionTitle("Alarm sound");
        LinearLayout soundCard = editorCard();
        LinearLayout sound = editorRow();
        String soundName = draft.audio().isEmpty() ? "Built-in tone" : draft.audioName();
        addRowTitle(sound, soundName, Ui.WHITE);
        addChevron(sound);
        makeRowAction(sound, "Change alarm sound, " + soundName, this::chooseSound);
        soundCard.addView(sound);
    }

    private void showSaveButton(LinearLayout page, boolean existing) {
        Ui.space(page, 8);
        Button save = Ui.button(this, "Save alarm", true);
        save.setMinimumHeight(Ui.dp(this, 54));
        save.setOnClickListener(v -> {
            if (!existing || draft.when() != 0) requestSave(draft);
            else { store.save(draft, false); leaveEditor(); }
        });
        page.addView(save, -1, -2);
    }

    private void chooseExercise() {
        Exercise[] exercises = Exercise.values();
        String[] labels = new String[exercises.length];
        for (int i = 0; i < exercises.length; i++) labels[i] = exercises[i].title;
        new AlertDialog.Builder(this).setTitle("Wake-up challenge")
                .setSingleChoiceItems(labels, draft.exercise().ordinal(), (dialog, which) -> {
                    Exercise exercise = exercises[which];
                    dialog.dismiss();
                    if (exercise == draft.exercise()) return;
                    draft = new AlarmStore.Plan(draft.id(), draft.hour(), draft.minute(), exercise,
                            exercise.defaultGoal, draft.daily(), draft.when(), draft.audio(), draft.audioName());
                    render();
                }).setNegativeButton("Cancel", null).show();
    }

    private void chooseSound() {
        new AlertDialog.Builder(this).setTitle("Alarm sound")
                .setItems(new String[]{"Use built-in tone", "Choose audio file"}, (dialog, option) -> {
                    if (option == 0) updateAudio("", "");
                    else chooseAudio.launch(new String[]{"audio/*"});
                }).setNegativeButton("Cancel", null).show();
    }

    private LinearLayout editorCard() {
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.surface(this, Ui.PANEL, Color.TRANSPARENT, 20));
        card.setClipToOutline(true);
        layout.addView(card, -1, -2);
        return card;
    }

    private LinearLayout editorRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Ui.dp(this, 54));
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        return row;
    }

    private void sectionTitle(String title) {
        Ui.space(layout, 19);
        TextView label = Ui.text(this, title, 15, Ui.MUTED);
        androidx.core.view.ViewCompat.setAccessibilityHeading(label, true);
        Ui.heading(label);
        label.setPadding(Ui.dp(this, 4), 0, 0, 0);
        layout.addView(label);
        Ui.space(layout, 8);
    }

    private void addRowTitle(LinearLayout row, String title, int color) {
        TextView label = Ui.text(this, title, 18, color);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void addChevron(LinearLayout row) {
        TextView arrow = Ui.text(this, "›", 25, Ui.MUTED);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setPadding(Ui.dp(this, 10), 0, 0, 0);
        row.addView(arrow);
    }

    private void makeRowAction(LinearLayout row, String description, Runnable action) {
        row.setBackground(Ui.ripple(this));
        row.setFocusable(true);
        row.setContentDescription(description);
        row.setOnClickListener(v -> action.run());
    }

    private Button quietButton(String label) {
        Button button = Ui.button(this, label, false);
        button.setTextColor(Ui.ACCENT);
        button.setBackground(Ui.ripple(this));
        button.setStateListAnimator(null);
        return button;
    }

    private void divider(LinearLayout card) {
        View line = new View(this);
        line.setBackgroundColor(Ui.BORDER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, Ui.dp(this, 1));
        params.setMarginStart(Ui.dp(this, 16));
        params.setMarginEnd(Ui.dp(this, 16));
        card.addView(line, params);
    }

    private void adjust(int direction, TextView label, Button less, Button more) {
        int step = draft.exercise() == Exercise.DANCE ? 5 : 1;
        int goal = Math.max(step, Math.min(draft.exercise().maxGoal(), draft.goal() + direction * step));
        draft = new AlarmStore.Plan(draft.id(), draft.hour(), draft.minute(), draft.exercise(), goal,
                draft.daily(), draft.when(), draft.audio(), draft.audioName());
        updateGoal(label, less, more);
    }

    private void updateGoal(TextView label, Button less, Button more) {
        label.setText(draft.goal() + " " + draft.exercise().unit);
        int minimum = draft.exercise() == Exercise.DANCE ? 5 : 1;
        less.setEnabled(draft.goal() > minimum);
        more.setEnabled(draft.goal() < draft.exercise().maxGoal());
        less.setAlpha(less.isEnabled() ? 1f : 0.38f);
        more.setAlpha(more.isEnabled() ? 1f : 0.38f);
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
        leaveEditor();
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
