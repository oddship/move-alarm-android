package net.oddship.movealarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.text.InputFilter;
import android.widget.EditText;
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
        android.widget.LinearLayout page = MorningViews.panel(screen, 16);
        android.widget.TextView title = Ui.text(screen, "On-device assistant", 24, Ui.WHITE);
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
        android.widget.Button close = Ui.button(screen, "Close", false);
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
        android.widget.LinearLayout page = MorningViews.panel(screen, 22);
        AlertDialog dialog = MorningViews.sheet(screen, page);
        android.widget.TextView heading = Ui.text(screen, title, 23, Ui.WHITE);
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
        android.widget.Button go = Ui.button(screen, "Generate on device", true);
        go.setOnClickListener(v -> {
            String text = field.getText().toString().trim();
            if (text.isEmpty()) { field.setError("Enter a request or tap Use example"); return; }
            retry = () -> edit(title, message, example, text, submit);
            dialog.dismiss();
            submit.accept(text);
        });
        page.addView(go, -1, -2);
        android.widget.Button cancel = Ui.button(screen, "Cancel", false);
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
        progress = new AlertDialog.Builder(screen).setMessage("Working on this phone…")
                .setNegativeButton("Cancel", (d, i) -> { nano.cancel(); revise(); })
                .setOnCancelListener(d -> { nano.cancel(); revise(); }).show();
        nano.ask(prompt, result -> {
            if (progress == null || screen.isFinishing() || screen.isDestroyed()) return;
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
        AlertDialog.Builder result = new AlertDialog.Builder(screen).setTitle(title).setMessage(text);
        if (retry != null) result.setNeutralButton("Edit request", (d, i) -> revise());
        result.setPositiveButton("Done", null).show();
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
                    new AlertDialog.Builder(screen).setTitle(valid ? "Your mirror round" : "Try a shuffled round instead")
                            .setMessage(moves.toString()).setNegativeButton("Cancel", null)
                            .setNeutralButton("Edit", (d, i) -> revise())
                            .setPositiveButton("Preview", (d, i) -> CameraCoach.play(screen, ids)).show();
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
                    new AlertDialog.Builder(screen).setTitle("Your seven minutes")
                            .setMessage(list + "\n\n45 seconds moving · 15 seconds rest")
                            .setNegativeButton("Cancel", null)
                            .setNeutralButton("Edit", (d, i) -> revise())
                            .setPositiveButton("Start", (d, i) -> screen.startActivity(
                                    new Intent(screen, RoutineActivity.class).putExtra("routine", sequence))).show();
                }));
    }

    void briefing() {
        input("Morning briefing", "Summarise your own notes locally. No calendar or inbox access.",
                "9 am stand-up, send drawings by lunch, groceries", text ->
                ask("Turn the following notes into a concise morning briefing in time order. "
                        + "Use only facts in the notes. Preserve dates and times. Do not invent tasks. Notes: " + text,
                        output -> new AlertDialog.Builder(screen).setTitle("Morning briefing · AI")
                                .setMessage(output).setNegativeButton("Done", null)
                                .setNeutralButton("Edit", (d, i) -> revise())
                                .setPositiveButton("Copy", (d, i) -> screen.getSystemService(android.content.ClipboardManager.class)
                                        .setPrimaryClip(android.content.ClipData.newPlainText("Morning briefing", output))).show()));
    }

    void coach(Exercise exercise, String signals) {
        ask("Give a friendly two-sentence practice recap. Mention one measured success then one specific camera tip based on the most frequent missing joint cue. Counts are frames, not mistakes. "
                + "No medical or form assessment. If there is no framing issue, reinforce the setup. "
                + exercise.title + ". " + exercise.instructions + " Detector cues: " + signals,
                output -> show("Practice tip · AI", output));
    }
}
