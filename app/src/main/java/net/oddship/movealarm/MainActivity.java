package net.oddship.movealarm;

import android.Manifest;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.EditText;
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

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

public final class MainActivity extends ComponentActivity {
    private static final String PHONE_TONE = "Phone default alarm tone";

    private enum SetupStep { TIME, CHALLENGE, PRACTICE }

    private SetupStep setupStep;
    private AlarmStore store;
    private UpdateFlow updates;
    private final MorningAssistant assistant = new MorningAssistant(this);
    private View assistantButton;
    private boolean available;
    private AlarmStore.Plan draft;
    private AlarmStore.Plan pending;
    private LinearLayout layout;
    private ScrollView currentScroll;
    private String currentScreen;
    private int alarmsScroll;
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
            alarmsScroll = state.getInt("alarmsScroll");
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
        if (!available && store.active() == null) assistant.probe(() -> {
            available = true;
            if (assistantButton != null) assistantButton.setVisibility(View.VISIBLE);
        });
    }

    @Override protected void onStop() {
        available = false;
        assistant.close();
        if (assistantButton != null) assistantButton.setVisibility(View.GONE);
        super.onStop();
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
        state.putInt("alarmsScroll", draft == null && currentScroll != null ? currentScroll.getScrollY() : alarmsScroll);
        super.onSaveInstanceState(state);
        updates.saveState(state);
    }

    private AlarmStore.Plan restorePlan(String value) {
        if (value == null) return null;
        try { return AlarmStore.Plan.read(new JSONObject(value)); }
        catch (JSONException invalid) { return null; }
    }

    private void render() {
        timer.removeCallbacksAndMessages(null);
        String screen = draft == null ? "alarms" : draft.id() + ":" + setupStep;
        if ("alarms".equals(currentScreen) && currentScroll != null) alarmsScroll = currentScroll.getScrollY();
        int previousScroll = draft == null ? alarmsScroll
                : currentScroll != null && screen.equals(currentScreen) ? currentScroll.getScrollY() : 0;
        currentScreen = screen;

        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Ui.BG);
        Ui.setInsets(page, 16, 10);
        currentScroll = addScrollContent(page);
        if (draft == null) {
            showAlarms();
            setContentView(page);
        } else if (setupStep != null) {
            showSetup(page);
            setContentView(page);
        } else {
            showAlarms();
            ScrollView list = currentScroll;
            list.post(() -> list.scrollTo(0, alarmsScroll));
            setContentView(alarmSheet(page));
        }
        ScrollView scroll = currentScroll;
        if (previousScroll > 0) scroll.post(() -> scroll.scrollTo(0, previousScroll));
    }

    private ScrollView addScrollContent(LinearLayout page) {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        layout = Ui.column(this);
        scroll.addView(layout);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        return scroll;
    }

    private FrameLayout alarmSheet(LinearLayout alarms) {
        FrameLayout frame = new FrameLayout(this);
        alarms.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        frame.addView(alarms, new FrameLayout.LayoutParams(-1, -1));

        View scrim = new View(this);
        scrim.setBackgroundColor(0x9a0e0b09);
        scrim.setClickable(true);
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        frame.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout sheet = Ui.column(this);
        GradientDrawable surface = Ui.surface(this, 0xff29221c, Color.TRANSPARENT, 0);
        int corner = Ui.dp(this, 30);
        surface.setCornerRadii(new float[]{corner, corner, corner, corner, 0, 0, 0, 0});
        sheet.setBackground(surface);
        sheet.setClickable(true);
        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(-1, -1, Gravity.BOTTOM);
        bounds.topMargin = Ui.dp(this, Ui.compact(this) || getResources().getConfiguration().screenHeightDp < 700 ? 12 : 72);
        frame.addView(sheet, bounds);
        Ui.setInsets(sheet, 16, 8);

        boolean existing = store.find(draft.id()) != null;
        String heading = existing ? "Edit alarm" : "New alarm";
        androidx.core.view.ViewCompat.setAccessibilityPaneTitle(sheet, heading);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, heading, 22, Ui.WHITE);
        Ui.heading(title);
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = quietButton("Close");
        close.setOnClickListener(v -> leaveEditor());
        header.addView(close, -2, -2);
        sheet.addView(header, -1, -2);
        currentScroll = addScrollContent(sheet);
        showEditor(sheet, existing);
        return frame;
    }

    private final android.os.Handler timer = new android.os.Handler(android.os.Looper.getMainLooper());
    private TextView countdown;
    private AlarmStore.Plan upcoming;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (draft != null || countdown == null || upcoming == null) return;
            long remaining = upcoming.when() - System.currentTimeMillis();
            if (remaining <= 0) {
                countdown.setText("Alarm due");
                timer.postDelayed(() -> {
                    if (draft == null && !upcoming.equals(store.find(upcoming.id()))) render();
                }, 1500);
                return;
            }
            long minutes = (remaining + 59999) / 60000;
            String duration = remaining < 60000 ? ((remaining + 999) / 1000) + "s"
                    : (minutes >= 60 ? minutes / 60 + "h " : "") + minutes % 60 + "m";
            countdown.setText("Next alarm in " + duration);
            timer.postDelayed(this, remaining < 60000 ? 1000 : remaining % 60000 + 1);
        }
    };

    @Override protected void onPause() {
        timer.removeCallbacksAndMessages(null);
        super.onPause();
    }

    private String dateLabel(long time) {
        java.time.ZonedDateTime date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault());
        return date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))
                + " · " + timeText(date.toLocalTime());
    }

    private boolean fullScreen() {
        return Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }

    private boolean audible() {
        return getSystemService(android.media.AudioManager.class)
                .getStreamVolume(android.media.AudioManager.STREAM_ALARM) > 0;
    }

    private void readiness(AlarmStore.Plan plan) {
        boolean camera = checkSelfPermission(Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        String checks = (store.canSchedule() ? "✓" : "Allow") + "  Exact alarms\n"
                + (notificationsAllowed() ? "✓" : "Allow") + "  Ringing notifications\n"
                + (fullScreen() ? "✓" : "Review") + "  Lock-screen alerts\n"
                + (audible() ? "✓  Alarm volume above zero" : "Alarm volume is zero") + "\n"
                + (camera ? "✓  Camera permission" : "Camera permission needed for movement") + "\n"
                + (store.prefs.getBoolean("tried." + plan.exercise(), false) ? "✓  Practised " : "Try ")
                + plan.exercise().title + "\n\nTest uses " + plan.exercise().title
                + " and the selected sound. Lock your phone after starting.";
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Alarm check")
                .setMessage(checks).setNegativeButton("Close", null);
        if (!store.canSchedule() || !notificationsAllowed()) {
            dialog.setPositiveButton("Review permissions", (d, i) -> {
                if (!store.canSchedule()) exactSettings.launch(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, appUri()));
                else openNotificationSettings();
            });
        } else if (store.active() == null && store.find(AlarmStore.TEST) == null) {
            dialog.setPositiveButton("Test in 30s", (d, i) -> {
                if (store.test(plan)) { toast("Test in 30 seconds · Lock your phone"); render(); }
                else toast("Couldn’t schedule test");
            });
        }
        if (Build.VERSION.SDK_INT >= 34 && !fullScreen()) {
            dialog.setNeutralButton("Lock screen", (d, i) -> startActivity(
                    new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, appUri())));
        } else if (!audible()) {
            dialog.setNeutralButton("Volume", (d, i) -> startActivity(new Intent(Settings.ACTION_SOUND_SETTINGS)));
        } else if (!camera) {
            dialog.setNeutralButton("Camera", (d, i) -> startActivity(
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri())));
        }
        dialog.show();
    }

    private void showAlarms() {
        List<AlarmStore.Plan> alarms = store.plans();
        AlarmStore.Ringing ringing = store.active();
        upcoming = null;
        AlarmStore.Plan check = null;
        for (AlarmStore.Plan plan : alarms) {
            if (plan.when() > 0 && (upcoming == null || plan.when() < upcoming.when())) upcoming = plan;
            if (!AlarmStore.TEST.equals(plan.id()) && (check == null || (plan.when() > 0 &&
                    (check.when() == 0 || plan.when() < check.when())))) check = plan;
        }
        AlarmStore.Plan target = check == null ? AlarmStore.Plan.draft() : check;
        boolean showAdd = !alarms.isEmpty() || ringing != null;
        Ui.space(layout, 10);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = Ui.text(this, "Move Alarm", Ui.compact(this) ? 22 : 30, Ui.WHITE);
        Ui.heading(brand);
        androidx.core.view.ViewCompat.setAccessibilityHeading(brand, true);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        if (showAdd) {
            Button add = Ui.button(this, Ui.compact(this) ? "+ Add" : "+ Add alarm", true);
            add.setContentDescription("Add alarm");
            add.setOnClickListener(v -> startAlarm(null));
            header.addView(add, -2, -2);
        }
        Button more = quietButton("⋮");
        more.setTextSize(25);
        more.setTextColor(Ui.WHITE);
        more.setContentDescription("Alarm setup and updates");
        more.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Move Alarm")
                .setItems(new String[]{"Check setup & test alarm", "Check for updates"}, (d, i) -> {
                    if (i == 0) readiness(target); else updates.check(true);
                }).show());
        header.addView(more, Ui.dp(this, 42), -2);
        layout.addView(header, -1, -2);
        Ui.space(layout, 18);
        if (upcoming != null) {
            LinearLayout dawn = new LinearLayout(this);
            dawn.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout schedule = Ui.column(this);
            countdown = Ui.text(this, "", 20, MorningViews.GOLD);
            Ui.heading(countdown);
            schedule.addView(countdown);
            Ui.space(schedule, 6);
            schedule.addView(Ui.text(this, dateLabel(upcoming.when()), 16, Ui.MUTED));
            dawn.addView(schedule, new LinearLayout.LayoutParams(0, -2, 1));
            if (!Ui.compact(this)) dawn.addView(new MorningViews.Sunrise(this), Ui.dp(this, 98), Ui.dp(this, 82));
            layout.addView(dawn);
            tick.run();
            Ui.space(layout, 12);
        }
        for (long missed : store.missedTimes()) {
            Button notice = quietButton("Missed · " + dateLabel(missed) + " · Dismiss");
            notice.setOnClickListener(v -> { store.acknowledge(missed); render(); });
            layout.addView(notice);
        }
        if (!showAdd) showEmptyAlarms();

        if (ringing != null) {
            Ui.space(layout, 10);
            Button open = Ui.button(this, "Open ringing alarm", false);
            open.setOnClickListener(v -> startActivity(RingService.challenge(this, ringing.token())));
            layout.addView(open, -1, -2);
        }

        boolean enabled = false;
        for (AlarmStore.Plan alarm : alarms) {
            if (AlarmStore.TEST.equals(alarm.id())) {
                if (alarm.when() > 0) {
                    Button cancel = quietButton("Cancel test alarm");
                    cancel.setOnClickListener(v -> { store.delete(alarm); render(); });
                    layout.addView(cancel);
                }
                continue;
            }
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
            layout.addView(MorningViews.caption(this, "MORNING"));
            Ui.space(layout, 10);
            LinearLayout movement = MorningViews.panel(this, 2);
            movement.addView(MorningViews.link(this, "Morning routine", "Camera tracking  ·  7 minutes",
                    () -> startActivity(new Intent(this, RoutineActivity.class))));
            divider(movement);
            Habits habits = new Habits(this);
            LinearLayout history = MorningViews.link(this, "Movement history", "View your activity and streaks",
                    () -> startActivity(new Intent(this, HabitActivity.class)));
            LinearLayout week = new LinearLayout(this);
            java.time.LocalDate today = java.time.LocalDate.now();
            for (int i = 6; i >= 0; i--) {
                java.time.LocalDate day = today.minusDays(i);
                TextView dot = Ui.text(this, day.getDayOfWeek().getDisplayName(TextStyle.NARROW,
                        Locale.getDefault()), 14, Ui.MUTED);
                int n = habits.total(day);
                dot.setGravity(Gravity.CENTER);
                dot.setContentDescription(day + " · " + habits.summary(day));
                if (n > 0) dot.setTextColor(Ui.BG);
                dot.setBackground(new android.graphics.drawable.InsetDrawable(Ui.surface(this,
                        n > 0 ? MorningViews.GOLD : 0xff382f29,
                        i == 0 ? MorningViews.GOLD : Color.TRANSPARENT, 14), Ui.dp(this, 3)));
                week.addView(dot, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1));
            }
            LinearLayout historyBlock = Ui.column(this);
            historyBlock.addView(history);
            week.setOnClickListener(v -> history.performClick());
            week.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 14));
            historyBlock.addView(week);
            movement.addView(historyBlock);
            divider(movement);
            movement.addView(MorningViews.link(this, "Camera coach", "Mirror match and guided practice",
                    () -> CameraCoach.open(this)));
            layout.addView(movement);
            assistantButton = MorningViews.link(this, "On-device assistant", "Alarms, routines and briefings",
                    () -> assistant.menu(plan -> {
                        draft = plan;
                        setupStep = null;
                        render();
                    }));
            assistantButton.setVisibility(available ? View.VISIBLE : View.GONE);
            layout.addView(assistantButton);
            Ui.space(layout, 10);
            Button health = quietButton(!audible() ? "Alarm muted · Check setup" :
                    !fullScreen() ? "Review lock-screen alerts" : "Check setup & test alarm");
            health.setTextSize(15);
            if (audible() && fullScreen()) health.setTextColor(Ui.MUTED);
            health.setOnClickListener(v -> readiness(target));
            layout.addView(health);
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
        LinearLayout card = MorningViews.panel(this, 3);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = Ui.dp(this, 16);
        row.setPadding(padding, padding, padding, padding);
        LinearLayout details = Ui.column(this);
        details.setMinimumHeight(Ui.dp(this, 72));
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setFocusable(true);
        details.setOnClickListener(v -> { draft = alarm; render(); });
        TextView time = Ui.text(this, clockFace(LocalTime.of(alarm.hour(), alarm.minute())),
                52, alarm.when() == 0 ? Ui.MUTED : Ui.WHITE);
        Ui.heading(time);
        details.addView(time);
        Ui.space(details, 5);
        if (!alarm.name().isEmpty()) {
            TextView name = Ui.text(this, alarm.name(), 17, MorningViews.GOLD);
            Ui.heading(name);
            details.addView(name);
        }
        String repeat = repeatText(alarm.repeatDays());
        Ui.space(details, 6);
        details.addView(Ui.text(this, alarm.exercise().title + " · " + alarm.goal() + " "
                + alarm.exercise().unit, 17, Ui.WHITE));
        String name = alarm.name().isEmpty() ? "" : ", " + alarm.name();
        details.setContentDescription("Edit alarm " + time.getText() + name + ", " + alarm.exercise().title + ", " + repeat);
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
        card.addView(row, -1, -2);
        divider(card);
        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setMinimumHeight(Ui.dp(this, 48));
        footer.setPadding(padding, 0, padding / 2, 0);
        footer.addView(Ui.text(this, repeat, 15, Ui.MUTED), new LinearLayout.LayoutParams(0,-2,1));
        card.addView(footer);
        layout.addView(card, -1, -2);
        if (alarm.repeats() && alarm.when() > 0) {
            boolean undo = store.skipping(alarm);
            Button skip = quietButton(undo ? "Undo skip" : "Skip next");
            skip.setContentDescription(skip.getText() + " · " + dateLabel(alarm.when()));
            skip.setOnClickListener(v -> {
                if (!store.skip(alarm, undo)) toast("Schedule changed. Check this alarm.");
                render();
            });
            skip.setTextSize(15);
            footer.addView(skip);
        }
    }

    private void showEditor(LinearLayout page, boolean existing) {
        showSchedule();
        sectionTitle("Wake-up challenge");
        LinearLayout challenge = showChallengeSettings();
        divider(challenge);
        showPractice(challenge);
        showAlarmSettings();
        Ui.space(layout, 12);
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
                String schedule = repeatText(draft.repeatDays());
                layout.addView(Ui.text(this, time + " · " + schedule + " · " + draft.exercise().title
                        + " · " + draft.goal() + " " + draft.exercise().unit, 18, Ui.WHITE));
                Ui.space(layout, 12);
                layout.addView(Ui.text(this, "Practice uses the camera with the alarm sound off.", 17, Ui.MUTED));
                Ui.space(layout, 12);
                showPractice(editorCard());
                showAlarmSettings();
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
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        LocalTime time = LocalTime.of(draft.hour(), draft.minute());
        TextView timeValue = Ui.text(this, clockFace(time), 52, Ui.ACCENT);
        timeValue.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        timeValue.setMaxLines(1);
        timeValue.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        timeValue.setAutoSizeTextTypeUniformWithConfiguration(24, 52, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        if (Ui.compact(this)) {
            timeRow.setOrientation(LinearLayout.VERTICAL);
            timeRow.addView(timeValue, -1, Ui.dp(this, 76));
        } else timeRow.addView(timeValue, new LinearLayout.LayoutParams(0, Ui.dp(this, 76), 1));
        Button editTime = Ui.button(this, "Edit time", false);
        editTime.setContentDescription("Change alarm time, " + timeText(time));
        editTime.setOnClickListener(v -> new TimePickerDialog(this, (picker, hour, minute) -> {
            draft = draft.withClock(hour, minute);
            render();
        }, draft.hour(), draft.minute(), android.text.format.DateFormat.is24HourFormat(this)).show());
        timeRow.addView(editTime, Ui.compact(this) ? -1 : -2, -2);
        layout.addView(timeRow, -1, -2);

        Button repeat = quietButton("");
        repeat.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        repeat.setOnClickListener(v -> chooseRepeat());
        layout.addView(repeat, -1, -2);
        refreshRepeatLabel(repeat);

        DayOfWeek first = WeekFields.of(Locale.getDefault()).getFirstDayOfWeek();
        if (!Ui.compact(this) && getResources().getConfiguration().screenWidthDp >= 388) {
            addWeekdayRow(first, 7, repeat);
        } else {
            addWeekdayRow(first, 4, repeat);
            Ui.space(layout, 4);
            addWeekdayRow(first.plus(4), 3, repeat);
        }
    }

    private void addWeekdayRow(DayOfWeek first, int count, Button repeat) {
        LinearLayout days = new LinearLayout(this);
        Locale locale = Locale.getDefault();
        for (int i = 0; i < count; i++) {
            DayOfWeek day = first.plus(i);
            int bit = AlarmStore.dayBit(day);
            CheckBox chip = new CheckBox(this);
            chip.setButtonDrawable((android.graphics.drawable.Drawable) null);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, 0, 0, 0);
            chip.setMinHeight(Ui.dp(this, 48));
            chip.setMinimumHeight(Ui.dp(this, 48));
            chip.setTextSize(17);
            chip.setText(day.getDisplayName(count == 7 || Ui.compact(this) ? TextStyle.NARROW : TextStyle.SHORT, locale));
            chip.setContentDescription(day.getDisplayName(TextStyle.FULL, locale));
            chip.setChecked((draft.repeatDays() & bit) != 0);
            styleWeekday(chip, chip.isChecked());
            chip.setOnCheckedChangeListener((button, checked) -> {
                int mask = draft.repeatDays();
                draft = draft.withRepeatDays(checked ? mask | bit : mask & ~bit);
                styleWeekday(chip, checked);
                refreshRepeatLabel(repeat);
            });
            LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) position.setMarginStart(Ui.dp(this, 3));
            days.addView(chip, position);
        }
        layout.addView(days, -1, -2);
    }

    private void styleWeekday(CheckBox chip, boolean selected) {
        chip.setTextColor(selected ? Ui.BG : Ui.WHITE);
        chip.setBackground(new RippleDrawable(ColorStateList.valueOf(0x406d5036),
                Ui.surface(this, selected ? 0xffebba66 : Ui.PANEL,
                        selected ? Color.TRANSPARENT : Ui.BORDER, 14), null));
    }

    private void refreshRepeatLabel(Button repeat) {
        repeat.setText("Repeat · " + repeatText(draft.repeatDays()));
    }

    private static String repeatText(int repeatDays) {
        return switch (repeatDays) {
            case 0 -> "Once";
            case AlarmStore.EVERY_DAY -> "Every day";
            case AlarmStore.WEEKDAYS -> "Weekdays";
            case AlarmStore.WEEKENDS -> "Weekends";
            default -> {
                StringJoiner days = new StringJoiner(", ");
                for (DayOfWeek day : DayOfWeek.values()) {
                    if ((repeatDays & AlarmStore.dayBit(day)) != 0) {
                        days.add(day.getDisplayName(TextStyle.SHORT, Locale.getDefault()));
                    }
                }
                yield days.toString();
            }
        };
    }

    private void chooseRepeat() {
        int[] presets = {0, AlarmStore.EVERY_DAY, AlarmStore.WEEKDAYS, AlarmStore.WEEKENDS};
        String[] labels = {"Once", "Every day", "Weekdays", "Weekends"};
        int selected = -1;
        for (int i = 0; i < presets.length; i++) {
            if (draft.repeatDays() == presets[i]) selected = i;
        }
        new AlertDialog.Builder(this).setTitle("Repeat")
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    dialog.dismiss();
                    draft = draft.withRepeatDays(presets[which]);
                    render();
                }).setNegativeButton("Cancel", null).show();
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

    private void showAlarmSettings() {
        sectionTitle("Alarm settings");
        LinearLayout card = editorCard();
        addSettingRow(card, "Alarm name", draft.name().isEmpty() ? "Optional" : draft.name(),
                () -> editDetail("Alarm name", draft.name(), false));
        divider(card);
        addSettingRow(card, "Description", draft.description().isEmpty() ? "Optional" : draft.description(),
                () -> editDetail("Alarm description", draft.description(), true));
        divider(card);
        String soundName = draft.audio().isEmpty() ? "Built-in tone"
                : draft.audio().equals(RingService.phoneAlarmTone()) ? PHONE_TONE : draft.audioName();
        addSettingRow(card, "Alarm sound", soundName, this::chooseSound);
        divider(card);

        Switch vibrate = new Switch(this);
        int padding = Ui.dp(this, 16);
        vibrate.setText("Vibrate");
        vibrate.setTextSize(18);
        vibrate.setTextColor(Ui.WHITE);
        vibrate.setPadding(padding, Ui.dp(this, 10), padding, Ui.dp(this, 10));
        vibrate.setMinHeight(Ui.dp(this, 54));
        vibrate.setChecked(draft.vibrate());
        vibrate.setOnCheckedChangeListener((button, checked) -> draft = draft.withVibration(checked));
        card.addView(vibrate, -1, -2);
    }

    private void addSettingRow(LinearLayout card, String title, String value, Runnable action) {
        LinearLayout row = editorRow();
        LinearLayout labels = Ui.column(this);
        labels.addView(Ui.text(this, title, 18, Ui.WHITE));
        TextView summary = Ui.text(this, value, 16, Ui.MUTED);
        summary.setMaxLines(2);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(summary);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        addChevron(row);
        makeRowAction(row, title + ", " + value, action);
        card.addView(row);
    }

    private void editDetail(String title, String value, boolean multiline) {
        LinearLayout content = Ui.column(this);
        int padding = Ui.dp(this, 24);
        content.setPadding(padding, Ui.dp(this, 8), padding, 0);
        EditText field = new EditText(this);
        field.setTextSize(18);
        field.setSingleLine(!multiline);
        if (multiline) field.setMaxLines(4);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        field.setHint(multiline ? "Shown when the alarm rings" : "Optional");
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(multiline ? 200 : 60)});
        field.setText(value);
        field.setSelection(field.length());
        content.addView(field, -1, -2);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(content)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", (ignored, which) -> {
                    String text = field.getText().toString().trim();
                    draft = multiline ? draft.withDetails(draft.name(), text)
                            : draft.withDetails(text, draft.description());
                    render();
                }).create();
        field.requestFocus();
        if (dialog.getWindow() != null) dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
    }

    private void showSaveButton(LinearLayout page, boolean existing) {
        Ui.space(page, 8);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        if (Ui.compact(this)) actions.setOrientation(LinearLayout.VERTICAL);
        if (existing) {
            Button delete = quietButton("Delete");
            delete.setContentDescription("Delete alarm");
            delete.setTextColor(0xffefb4aa);
            delete.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Delete this alarm?")
                    .setNegativeButton("Cancel", null).setPositiveButton("Delete", (dialog, which) -> {
                        store.delete(draft);
                        leaveEditor();
                    }).show());
            actions.addView(delete, -2, -2);
            if (!Ui.compact(this)) actions.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
        Button save = Ui.button(this, "Save alarm", true);
        save.setMinimumHeight(Ui.dp(this, 54));
        save.setOnClickListener(v -> {
            if (!existing || draft.when() != 0) requestSave(draft);
            else { store.save(draft, false); leaveEditor(); }
        });
        actions.addView(save, existing && !Ui.compact(this) ? -2 : -1, -2);
        page.addView(actions, -1, -2);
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
                    draft = draft.withChallenge(exercise, exercise.defaultGoal);
                    render();
                }).setNegativeButton("Cancel", null).show();
    }

    private void chooseSound() {
        new AlertDialog.Builder(this).setTitle("Alarm sound")
                .setItems(new String[]{"Use built-in tone", PHONE_TONE, "Choose audio file"}, (dialog, option) -> {
                    if (option == 0) updateAudio("", "");
                    else if (option == 1) updateAudio(RingService.phoneAlarmTone(), PHONE_TONE);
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
        draft = draft.withChallenge(draft.exercise(), goal);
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
        draft = draft.withAudio(uri, name);
        render();
    }

    private CharSequence clockFace(LocalTime time) {
        String clock = timeText(time);
        SpannableString face = new SpannableString(clock);
        if (!android.text.format.DateFormat.is24HourFormat(this)) {
            int period = clock.indexOf(' ') + 1;
            if (period > 0) face.setSpan(new RelativeSizeSpan(0.48f), period, clock.length(), 0);
        }
        return face;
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
        if (!audible()) toast("Alarm volume is zero. Check sound settings.");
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
