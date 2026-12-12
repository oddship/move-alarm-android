package net.oddship.movealarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.text.InputFilter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.TextView;
import java.util.StringJoiner;
import java.util.function.Consumer;

final class MorningAssistant {
    private final Activity screen;
    private final Nano nano = new Nano();
    private AlertDialog progress;

    MorningAssistant(Activity screen) { this.screen = screen; }

    void probe(Runnable available) { nano.probe(available); }

    void close() {
        if (progress != null) progress.dismiss();
        progress = null;
        nano.close();
    }

    void menu(Consumer<AlarmStore.Plan> review) {
        LinearLayout page = MorningViews.panel(screen, 16);
        TextView title = Ui.text(screen, "On-device assistant", 24, Ui.WHITE);
        Ui.heading(title);
        int inset = Ui.dp(screen, 14);
        title.setPadding(inset, inset, inset, 0);
        page.addView(title);
        Ui.space(page, 12);
        AlertDialog dialog = MorningViews.sheet(screen, page);
        page.addView(MorningViews.link(screen, "Mix a mirror round", "Design a camera game in six poses.",
                () -> { dialog.dismiss(); mirror(); }));
        page.addView(MorningViews.link(screen, "Describe an alarm", "Review the time and days before saving.",
                () -> { dialog.dismiss(); alarm(review); }));
        page.addView(MorningViews.link(screen, "Personalise a routine", "Choose movements for your morning.",
                () -> { dialog.dismiss(); routine(); }));
        page.addView(MorningViews.link(screen, "Morning briefing", "Summarise your notes on this phone.",
                () -> { dialog.dismiss(); briefing(); }));
        Button close = Ui.button(screen, "Close", false);
        close.setOnClickListener(v -> dialog.dismiss());
        page.addView(close);
        dialog.show();
    }

    private Runnable retry;
    private String lastSession = "";

    private void input(String title, String message, String example, Consumer<String> submit) {
        edit(title, message, example, "", submit);
    }

    private void edit(String title, String message, String example, String draft, Consumer<String> submit) {
        LinearLayout page = MorningViews.panel(screen, 22);
        AlertDialog dialog = MorningViews.sheet(screen, page);
        TextView heading = Ui.text(screen, title, 23, Ui.WHITE);
        Ui.heading(heading);
        page.addView(heading);
        Ui.space(page, 8);
        page.addView(Ui.text(screen, message, 16, Ui.MUTED));
        Ui.space(page, 16);
        EditText field = new EditText(screen);
        field.setHint("Type your request or use the example");
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setMinLines(3);
        field.setMaxLines(5);
        field.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        field.setTextSize(17);
        field.setTextColor(Ui.WHITE);
        field.setHintTextColor(Ui.MUTED);
        field.setBackground(Ui.surface(screen, Ui.BG, MorningViews.GOLD, 14));
        int inset = Ui.dp(screen, 14);
        field.setPadding(inset, inset, inset, inset);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(600)});
        field.setText(draft);
        field.setSelection(field.length());
        page.addView(field, -1, -2);
        page.addView(MorningViews.link(screen, "Use example", example, () -> {
            field.setText(example);
            field.setSelection(field.length());
            field.requestFocus();
        }));
        Button go = Ui.button(screen, "Generate on device", true);
        go.setOnClickListener(v -> {
            String text = field.getText().toString().trim();
            if (text.isEmpty()) { field.setError("Enter a request or tap Use example"); return; }
            retry = () -> edit(title, message, example, text, submit);
            dialog.dismiss();
            submit.accept(text);
        });
        page.addView(go, -1, -2);
        Button cancel = Ui.button(screen, "Cancel", false);
        cancel.setOnClickListener(v -> dialog.dismiss());
        page.addView(cancel, -1, -2);
        dialog.show();
        field.requestFocus();
        field.post(() -> screen.getSystemService(android.view.inputmethod.InputMethodManager.class)
                .showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));
    }

    private void revise() {
        if (retry != null) retry.run();
    }

    private void ask(String prompt, Consumer<String> answer) {
        LinearLayout page = MorningViews.panel(screen, 22);
        page.addView(Ui.text(screen, "Working on this phone…", 19, Ui.WHITE));
        progress = MorningViews.sheet(screen, page);
        AlertDialog pending = progress;
        pending.setOnCancelListener(d -> {
            if (progress != pending) return;
            progress = null;
            nano.cancel();
            revise();
        });
        Ui.space(page, 14);
        Button cancel = Ui.button(screen, "Cancel", false);
        cancel.setOnClickListener(v -> pending.cancel());
        page.addView(cancel, -1, -2);
        pending.show();
        nano.ask(prompt, result -> {
            if (progress != pending || screen.isFinishing() || screen.isDestroyed()) return;
            progress.dismiss();
            progress = null;
            if (result == null || result.isEmpty()) {
                show("No response", "The on-device model couldn’t respond. Try again later.");
                return;
            }
            answer.accept(result);
        });
    }

    private void show(String title, String text) {
        result(title, text, "Done", null);
    }

    private void result(String title, String text, String primary, Runnable action) {
        LinearLayout page = MorningViews.panel(screen, 22);
        AlertDialog dialog = MorningViews.sheet(screen, page);
        TextView heading = Ui.text(screen, title, 23, Ui.WHITE);
        Ui.heading(heading);
        page.addView(heading);
        Ui.space(page, 14);
        TextView body = Ui.text(screen, text, 17, Ui.MUTED);
        body.setLineSpacing(Ui.dp(screen, 4), 1);
        body.setTextIsSelectable(true);
        page.addView(body);
        Ui.space(page, 18);
        Button accept = Ui.button(screen, primary, true);
        accept.setOnClickListener(v -> {
            dialog.dismiss();
            if (action != null) action.run();
        });
        page.addView(accept, -1, -2);
        if (retry != null) {
            Ui.space(page, 8);
            Button edit = Ui.button(screen, "Edit request", false);
            edit.setOnClickListener(v -> { dialog.dismiss(); revise(); });
            page.addView(edit, -1, -2);
        }
        if (action != null) {
            Button close = Ui.button(screen, "Close", false);
            close.setBackground(Ui.ripple(screen));
            close.setOnClickListener(v -> dialog.dismiss());
            page.addView(close, -1, -2);
        }
        dialog.show();
    }

    private void mirror() {
        input("Mix a mirror round", "Describe a pattern. You’ll see all six moves before opening the camera.",
                "Alternate left and right, then finish with wings", text ->
                ask("Compose a six-pose game. Output exactly six digits without separators. "
                        + "0 hands up, 1 wings out, 2 hands down, 3 left hand up, 4 right hand up. "
                        + "Never repeat a digit consecutively. Example: 343401. Preference: " + text, output -> {
                    String sequence = output.replaceAll("[,\\s]+", "");
                    boolean valid = PoseRound.valid(sequence);
                    String ids = valid ? sequence : PoseRound.shuffle();
                    StringJoiner moves = new StringJoiner("\n");
                    for (int i = 0; i < ids.length(); i++)
                        moves.add((i + 1) + ". " + PoseRound.NAMES[ids.charAt(i) - '0']);
                    result(valid ? "Your mirror round" : "Try a shuffled round instead",
                            moves.toString(), "Preview", () -> CameraCoach.play(screen, ids));
                }));
    }

    private void alarm(Consumer<AlarmStore.Plan> review) {
        input("Describe an alarm", "Check the time, days and challenge before saving.",
                "Weekdays at 7 am, ten jumping jacks", text ->
                ask("Extract a wake-up alarm. Return only HH:mm DDDDDDD EXERCISE GOAL. "
                        + "24-hour clock. Seven binary digits Monday through Sunday. Once = 0000000, "
                        + "weekdays = 1111100, daily = 1111111. Exercise is PUSH_UP, JACK or DANCE. "
                        + "Default to PUSH_UP 5. Goal is reps or seconds for dance. No repeat means once. "
                        + "If time is missing or a date cannot be represented return INVALID. "
                        + "Example: 07:30 1111100 JACK 10. Request: " + text, output -> {
                    AssistantInput.Alarm alarm = AssistantInput.parseAlarm(output);
                    if (alarm == null) {
                        show("Couldn’t read that alarm", "Try a time with AM or PM and a weekday or repeat pattern.");
                        return;
                    }
                    review.accept(AlarmStore.Plan.draft().withClock(alarm.hour(), alarm.minute())
                            .withRepeatDays(alarm.repeat()).withChallenge(Exercise.valueOf(alarm.exercise()), alarm.goal()));
                }));
    }

    void followUp(String summary) {
        lastSession = summary;
        routine();
    }

    private void routine() {
        input("Personalise a routine", lastSession.isEmpty()
                ? "Preview seven camera-tracked moves based on your last week."
                : "Uses the reps you just completed. Tell the coach what you want to change.",
                lastSession.isEmpty() ? "Quiet movements for a small room"
                        : "Keep my most repeated moves and swap out two others", text ->
                ask("Choose five distinct movement numbers for a morning routine with a fixed warmup and cooldown. "
                        + "Return only five numbers separated by spaces. 1 arm raises, 2 side steps, "
                        + "3 side reaches, 4 step jacks, 5 knee lifts, 6 elbow bends, 7 side taps. "
                        + "Use recent activity to vary movement. Recent activity: " + new Habits(screen).recent()
                        + " Last session rep counts: " + lastSession
                        + " Preference: " + text, output -> {
                    String sequence = output.trim().replaceAll("[,\\s]+", " ");
                    int[] order = AssistantInput.order(sequence);
                    if (order == null) {
                        show("Couldn’t build a routine", "Try another description or use the standard routine.");
                        return;
                    }
                    StringJoiner list = new StringJoiner("\n");
                    for (int i = 0; i < order.length; i++)
                        list.add((i + 1) + ". " + MorningRoutine.MOVES[order[i]].title());
                    result("Your seven minutes", list + "\n\n45 seconds moving · 15 seconds rest",
                            "Start", () -> screen.startActivity(new Intent(screen, RoutineActivity.class)
                                    .putExtra("routine", sequence)));
                }));
    }

    void briefing() {
        input("Morning briefing", "Summarise your own notes locally. No calendar or inbox access.",
                "9 am stand-up, send drawings by lunch, groceries", text ->
                ask("Turn the following notes into a concise morning briefing in time order. "
                        + "Use only facts in the notes. Preserve dates and times. Do not invent tasks. Notes: " + text,
                        output -> result("Morning briefing · AI", output, "Copy", () ->
                                screen.getSystemService(android.content.ClipboardManager.class)
                                        .setPrimaryClip(android.content.ClipData.newPlainText("Morning briefing", output)))));
    }

    void coach(Exercise exercise, String signals) {
        ask("Give a friendly two-sentence practice recap. Mention one measured success then one specific camera tip based on the most frequent missing joint cue. Counts are frames, not mistakes. "
                + "No medical or form assessment. If there is no framing issue, reinforce the setup. "
                + exercise.title + ". " + exercise.instructions + " Detector cues: " + signals,
                output -> show("Practice tip · AI", output));
    }
}
