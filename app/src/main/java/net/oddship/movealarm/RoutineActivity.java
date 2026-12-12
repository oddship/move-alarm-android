package net.oddship.movealarm;

import android.app.Activity;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class RoutineActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView stage, title, seconds, cue, next;
    private Button pause, skip;
    private MorningViews.Dial dial;
    private FrameLayout dialFrame;
    private long elapsed, started, lastEnd;
    private boolean running, skipped, finished;
    private int[] order = MorningRoutine.DEFAULT;
    private ToneGenerator tone;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String choice = getIntent().getStringExtra("routine");
        int[] custom = choice == null ? null : AssistantInput.order(choice);
        if (custom != null) order = custom;
        if (state != null) {
            elapsed = state.getLong("elapsed");
            skipped = state.getBoolean("skipped");
            finished = state.getBoolean("finished");
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = Ui.column(this);
        int pad = Ui.dp(this, 24);
        page.setPadding(pad, pad * 2, pad, pad * 2);
        page.setGravity(Gravity.CENTER);
        scroll.addView(page);
        stage = label(page, 15, MorningViews.GOLD);
        stage.setLetterSpacing(.08f);
        Ui.space(page, 14);
        title = label(page, 34, Ui.WHITE);
        title.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Ui.heading(title);
        Ui.space(page, 12);
        dialFrame = new FrameLayout(this);
        dial = new MorningViews.Dial(this);
        dialFrame.addView(dial, -1, -1);
        seconds = Ui.text(this, "", 66, Ui.WHITE);
        seconds.setGravity(Gravity.CENTER);
        seconds.setAutoSizeTextTypeUniformWithConfiguration(20, 66, 2, android.util.TypedValue.COMPLEX_UNIT_SP);
        seconds.setMaxLines(1);
        int size = Ui.dp(this, Math.min(236, getResources().getConfiguration().screenWidthDp - 56));
        dialFrame.addView(seconds, new FrameLayout.LayoutParams(size * 2 / 3, size / 2, Gravity.CENTER));
        page.addView(dialFrame, size, size);
        Ui.space(page, 24);
        cue = label(page, 20, Ui.WHITE);
        Ui.space(page, 8);
        next = label(page, 16, Ui.MUTED);
        Ui.space(page, 26);
        LinearLayout actions = new LinearLayout(this);
        page.addView(actions);
        pause = Ui.button(this, "Pause", true);
        pause.setOnClickListener(v -> { if (running) freeze(); else resumeClock(); });
        actions.addView(pause, new LinearLayout.LayoutParams(0, -2, 1));
        actions.addView(new android.view.View(this), Ui.dp(this, 10), 1);
        skip = Ui.button(this, "Skip interval", false);
        skip.setOnClickListener(v -> {
            MorningRoutine.Phase phase = MorningRoutine.at(position());
            if (phase != null && !phase.resting()) skipped = true;
            elapsed = phase == null ? MorningRoutine.TOTAL : phase.end();
            started = SystemClock.elapsedRealtime();
            draw();
        });
        actions.addView(skip, new LinearLayout.LayoutParams(0, -2, 1));
        Ui.space(page, 8);
        Button stop = Ui.button(this, "Finish", false);
        stop.setBackground(Ui.ripple(this));
        stop.setTextColor(Ui.MUTED);
        stop.setOnClickListener(v -> finish());
        page.addView(stop, -1, -2);
        setContentView(scroll);
        if (state == null) resumeClock(); else freeze();
    }

    private TextView label(LinearLayout page, int size, int colour) {
        TextView view = Ui.text(this, "", size, colour);
        view.setGravity(Gravity.CENTER);
        page.addView(view, -1, -2);
        Ui.space(page, 12);
        return view;
    }

    private long position() {
        return elapsed + (running ? SystemClock.elapsedRealtime() - started : 0);
    }

    private void resumeClock() {
        if (tone == null) {
            try { tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 45); }
            catch (RuntimeException ignored) { /* Visual cues still work. */ }
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        running = true;
        started = SystemClock.elapsedRealtime();
        pause.setText("Pause");
        draw();
    }

    private void freeze() {
        elapsed = position();
        running = false;
        pause.setText("Resume");
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        draw();
    }

    private void draw() {
        handler.removeCallbacksAndMessages(null);
        long time = position();
        MorningRoutine.Phase phase = MorningRoutine.at(time);

        if (phase == null) {
            elapsed = MorningRoutine.TOTAL;
            if (!finished && !skipped) new Habits(this).complete("routine");
            finished = true;
            running = false;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            stage.setText("Morning routine");
            title.setText("All done");
            dialFrame.setVisibility(android.view.View.GONE);
            cue.setText("Enjoy your morning.");
            next.setText("");
            pause.setVisibility(android.view.View.GONE);
            skip.setVisibility(android.view.View.GONE);
            return;
        }
        if (running && lastEnd != 0 && lastEnd != phase.end() && tone != null)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 180);
        lastEnd = phase.end();
        int i = phase.index();
        MorningRoutine.Move move = MorningRoutine.MOVES[order[i]];
        stage.setText((running ? "Morning routine" : "Paused") + " · " + (i + 1) + " of " + order.length);
        String heading = phase.resting() ? "Rest" : move.title();
        if (!heading.contentEquals(title.getText())) title.setText(heading);
        dial.update((phase.end() - time) / (phase.resting() ? 15000f : 45000f), phase.resting());
        seconds.setText(phase.remaining() + "s");
        cue.setText(phase.resting() ? "Take a breath." : move.cue());
        next.setText(i + 1 < order.length ? "Up next · " + MorningRoutine.MOVES[order[i + 1]].title()
                : "Last round");
        if (running) handler.postDelayed(this::draw, 1000 - time % 1000);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong("elapsed", position());
        state.putBoolean("skipped", skipped);
        state.putBoolean("finished", finished);
        super.onSaveInstanceState(state);
    }

    @Override protected void onPause() {
        if (running) freeze();
        if (tone != null) { tone.release(); tone = null; }
        super.onPause();
    }
}
