package net.oddship.movealarm;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.pose.*;
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions;
import static com.google.mlkit.vision.pose.PoseLandmark.*;

public final class RoutineActivity extends ComponentActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MorningRoutine.Tracker tracker = new MorningRoutine.Tracker();
    private final CoachVoice voice = new CoachVoice();
    private final MorningAssistant assistant = new MorningAssistant(this);
    private int[] order = MorningRoutine.DEFAULT, counts = new int[7];
    private TextView stage, title, score, status, cue, next;
    private Button start, skip, timer, sound, lens, recap;
    private PreviewView view;
    private CameraCoach.Figure guide;
    private LinearLayout phases;
    private int shownPhase = -1;
    private ProcessCameraProvider provider;
    private PoseDetector detector;
    private ImageAnalysis analysis;
    private Preview preview;
    private Camera activeCamera;
    private static final int[] JOINTS = {LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_HIP, RIGHT_HIP,
            LEFT_ANKLE, RIGHT_ANKLE, LEFT_KNEE, RIGHT_KNEE, LEFT_WRIST, RIGHT_WRIST};
    private final float[] x = new float[JOINTS.length], y = new float[JOINTS.length];
    private boolean running, timed, skipped, finished, rear;
    private long elapsed, tick, seen, lastFrame;
    private int generation;
    private String issue = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String choice = getIntent().getStringExtra("routine");
        int[] custom = choice == null ? null : AssistantInput.order(choice);
        if (custom != null) order = custom;
        rear = getSharedPreferences("coach", 0).getBoolean("routineRear", false);
        if (state != null) {
            elapsed = state.getLong("elapsed");
            counts = state.getIntArray("counts");
            skipped = state.getBoolean("skipped");
            finished = state.getBoolean("finished");
            timed = state.getBoolean("timed");
        }
        LinearLayout page = Ui.column(this);
        page.setGravity(Gravity.CENTER_VERTICAL);
        ScrollView scroll = Ui.viewport(this, page, 18, 16);
        stage = label(page, 14, MorningViews.GOLD);
        stage.setLetterSpacing(.06f);
        title = label(page, 30, Ui.WHITE);
        Ui.heading(title);
        phases = new LinearLayout(this);
        for (int i = 0; i < order.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, Ui.dp(this, 5), 1);
            if (i > 0) params.setMarginStart(Ui.dp(this, 5));
            phases.addView(new View(this), params);
        }
        page.addView(phases, -1, -2);
        Ui.space(page, 16);
        guide = new CameraCoach.Figure(this);
        int artHeight = Ui.compact(this) ? 148 : Math.max(150, Math.min(275, getResources().getConfiguration().screenHeightDp / 3));
        page.addView(guide, -1, Ui.dp(this, artHeight));
        view = new PreviewView(this);
        view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        view.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        view.setVisibility(View.GONE);
        page.addView(view, -1, Ui.dp(this, Math.max(180, getResources().getConfiguration().screenHeightDp * .35f)));
        Ui.space(page, 14);
        score = label(page, 32, Ui.WHITE);
        Ui.heading(score);
        status = label(page, 17, MorningViews.GOLD);
        LinearLayout controls = MorningViews.panel(this, 14);
        page.addView(controls, -1, -2);
        cue = label(controls, 18, Ui.WHITE);
        boolean compact = Ui.compact(this);
        if (!compact) next = label(controls, 15, Ui.MUTED);
        Ui.space(controls, 6);
        start = Ui.button(this, "Start camera", true);
        start.setOnClickListener(v -> { if (running) pause(); else begin(); });
        addAction(controls, start);
        if (compact) {
            Ui.space(controls, 10);
            next = label(controls, 15, Ui.MUTED);
        }
        timer = Ui.button(this, "Timer only · no habit credit", false);
        timer.setBackground(Ui.ripple(this));
        timer.setTextColor(Ui.MUTED);
        timer.setOnClickListener(v -> { timed = true; begin(); });
        addAction(controls, timer);
        sound = CoachVoice.toggle(this, voice);
        addAction(controls, sound);
        lens = Ui.button(this, "Switch camera", false);
        lens.setOnClickListener(v -> {
            rear = !rear;
            getSharedPreferences("coach", 0).edit().putBoolean("routineRear", rear).apply();
            closeCamera();
            connect();
        });
        addAction(controls, lens);
        skip = Ui.button(this, "Skip interval", false);
        skip.setOnClickListener(v -> {
            MorningRoutine.Phase phase = MorningRoutine.at(elapsed);
            if (phase == null) return;
            if (!phase.resting()) skipped = true;
            advance(phase.end());
            draw();
        });
        addAction(controls, skip);
        recap = Ui.button(this, "Plan my next routine", true);
        recap.setVisibility(View.GONE);
        recap.setOnClickListener(v -> assistant.followUp(summary()));
        addAction(controls, recap);
        Button stop = Ui.button(this, "Finish", false);
        stop.setBackground(Ui.ripple(this));
        stop.setOnClickListener(v -> finish());
        addAction(controls, stop);
        setContentView(scroll);
        draw();
    }

    private void addAction(LinearLayout parent, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.dp(this, 6);
        parent.addView(button, params);
    }

    private TextView label(LinearLayout page, int size, int color) {
        TextView label = Ui.text(this, "", size, color);
        label.setGravity(Gravity.CENTER);
        page.addView(label, -1, -2);
        Ui.space(page, 8);
        return label;
    }

    private void begin() {
        if (!timed && checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, 1);
            return;
        }
        issue = "";
        running = true;
        tick = SystemClock.elapsedRealtime();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (!timed) connect();
        draw();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code != 1) return;
        if (grants.length > 0 && grants[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) begin();
        else { issue = "Allow camera access in Settings or use the timer."; draw(); }
    }

    private void connect() {
        int token = ++generation;
        view.setVisibility(View.VISIBLE);
        var future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (generation != token) return;
            try {
                provider = future.get();
                boolean front = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA);
                boolean back = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA);
                rear = !front || (rear && back);
                lens.setVisibility(front && back ? View.VISIBLE : View.GONE);
                preview = new Preview.Builder().build();
                preview.setSurfaceProvider(view.getSurfaceProvider());
                analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                detector = PoseDetection.getClient(new PoseDetectorOptions.Builder()
                        .setDetectorMode(PoseDetectorOptions.STREAM_MODE).build());
                analysis.setAnalyzer(ContextCompat.getMainExecutor(this), this::analyze);
                Camera camera = provider.bindToLifecycle(this,
                        rear ? CameraSelector.DEFAULT_BACK_CAMERA : CameraSelector.DEFAULT_FRONT_CAMERA,
                        preview, analysis);
                activeCamera = camera;
                camera.getCameraInfo().getCameraState().observe(this, state -> {
                    if (generation == token && state.getError() != null) unavailable();
                });
                var zoom = camera.getCameraInfo().getZoomState().getValue();
                if (zoom != null && zoom.getMinZoomRatio() < 1)
                    camera.getCameraControl().setZoomRatio(zoom.getMinZoomRatio());
            } catch (Exception e) { unavailable(); }
        }, ContextCompat.getMainExecutor(this));
    }

    private void unavailable() {
        issue = "Tracking unavailable. Retry or use the timer.";
        pause();
    }

    @androidx.annotation.OptIn(markerClass = ExperimentalGetImage.class)
    private void analyze(ImageProxy frame) {
        int token = generation;
        MorningRoutine.Phase phase = MorningRoutine.at(elapsed);
        if (phase == null || phase.resting() || frame.getImage() == null || detector == null) {
            frame.close();
            return;
        }
        try {
            detector.process(InputImage.fromMediaImage(frame.getImage(), frame.getImageInfo().getRotationDegrees()))
                    .addOnCompleteListener(task -> {
                        frame.close();
                        if (token != generation || elapsed >= phase.end()) return;
                        if (!task.isSuccessful()) { unavailable(); return; }
                        track(task.getResult(), phase.index());
                    });
        } catch (RuntimeException e) { frame.close(); unavailable(); }
    }

    private void track(Pose pose, int index) {
        int move = order[index];
        boolean arms = move == 1 || move == 3 || move == 4 || move == 8;
        for (int i = 0; i < JOINTS.length; i++) {
            if ((i >= 8 && !arms) || (i >= 4 && i < 8 && arms && move != 4)) continue;
            PoseLandmark point = pose.getPoseLandmark(JOINTS[i]);
            if (point == null || point.getInFrameLikelihood() < .65f) {
                seen = 0;
                tracker.reset();
                return;
            }
            x[i] = point.getPosition().x;
            y[i] = point.getPosition().y;
        }
        float hip = (y[2] + y[3]) / 2, scale = hip - (y[0] + y[1]) / 2;
        if (scale < 20) { tracker.reset(); seen = 0; return; }
        seen = SystemClock.elapsedRealtime();
        if (seen - lastFrame > 750) tracker.reset();
        lastFrame = seen;
        if (tracker.update(move, seen, Math.abs(y[4]-y[5])/scale, Math.abs(x[4]-x[5])/scale,
                Math.abs(y[6]-y[7])/scale, (hip-Math.min(y[8],y[9]))/scale,
                (hip-Math.max(y[8],y[9]))/scale)) counts[index]++;
    }

    private void closeCamera() {
        generation++;
        tracker.reset();
        seen = 0;
        if (activeCamera != null) {
            activeCamera.getCameraInfo().getCameraState().removeObservers(this);
            activeCamera = null;
        }
        if (analysis != null) analysis.clearAnalyzer();
        if (provider != null && preview != null && analysis != null) provider.unbind(preview, analysis);
        if (detector != null) detector.close();
        detector = null;
        analysis = null;
        preview = null;
        lens.setVisibility(View.GONE);
        view.setVisibility(View.GONE);
    }

    private void pause() {
        running = false;
        closeCamera();
        voice.stop();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        draw();
    }

    private void advance(long end) {
        elapsed = end;
        tracker.reset();
        seen = 0;
        tick = SystemClock.elapsedRealtime();
    }

    private String summary() {
        java.util.StringJoiner list = new java.util.StringJoiner("\n");
        for (int i = 0; i < order.length; i++)
            list.add(MorningRoutine.MOVES[order[i]].title() + " · " + counts[i]);
        return list.toString();
    }

    private void draw() {
        handler.removeCallbacksAndMessages(null);
        long now = SystemClock.elapsedRealtime();
        MorningRoutine.Phase phase = MorningRoutine.at(elapsed);
        boolean visible = seen != 0 && now - seen < 750;
        boolean moving = visible && tracker.active(now);
        if (running && phase != null && (timed || phase.resting() || moving)) {
            elapsed += Math.min(300, now - tick);
            if (elapsed >= phase.end()) {
                advance(phase.end());
                phase = MorningRoutine.at(elapsed);
                visible = moving = false;
            }
        }
        tick = now;
        if (phase == null) {
            boolean credit = MorningRoutine.earnsCredit(elapsed, timed, skipped, counts);
            if (!finished && credit) new Habits(this).complete("routine");
            if (!finished) voice.prompt("Routine finished");
            finished = true;
            running = false;
            closeCamera();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            guide.setVisibility(View.GONE);
            phases.setVisibility(View.GONE);
            stage.setText("Morning routine");
            title.setText(credit ? "Routine complete" : "Session ended");
            score.setText(timed ? "" : java.util.Arrays.stream(counts).sum() + " reps");
            cue.setText(timed ? "" : summary());
            status.setText(credit ? "Added to movement history" : "No habit credit");
            next.setText("");
            for (Button b : new Button[]{start, timer, skip, sound}) b.setVisibility(View.GONE);
            if (credit) assistant.probe(() -> recap.setVisibility(View.VISIBLE));
            return;
        }
        int i = phase.index();
        boolean rest = phase.resting();
        MorningRoutine.Move move = MorningRoutine.MOVES[order[i]];
        if (shownPhase != i) {
            shownPhase = i;
            for (int j = 0; j < order.length; j++)
                phases.getChildAt(j).setBackground(Ui.surface(this,
                        j < i ? Ui.ACCENT : j == i ? MorningViews.GOLD : Ui.BORDER, 0, 3));
        }
        boolean example = !running || timed || rest;
        guide.setVisibility(example ? View.VISIBLE : View.GONE);
        view.setVisibility(example ? View.GONE : View.VISIBLE);
        if (example) guide.routine(order[rest && i + 1 < order.length ? i+1 : i]);
        score.setVisibility(!running && elapsed == 0 ? View.GONE : View.VISIBLE);
        stage.setText((timed ? "Timer only" : "Camera routine") + " · " + (i+1) + " of 7");
        title.setText(rest ? "Rest" : move.title());
        score.setText(phase.remaining() + "s" + (timed || rest ? "" : "  ·  " + counts[i] + " reps"));
        status.setText(!issue.isEmpty() ? issue : !running ? (elapsed > 0 ? "Paused" : "45s moving · 15s rest")
                : rest ? "Rest interval" : timed ? "Untracked" : !visible ? "Step into view"
                : moving ? "Tracking" : "Move to start the clock");
        cue.setText(rest ? "Take a breath." : move.cue());
        String upcoming = i + 1 < order.length ? "Up next · " + MorningRoutine.MOVES[order[i+1]].title() : "Last round";
        next.setText(upcoming);
        start.setText(running ? "Pause" : timed || elapsed > 0 ? "Resume" : "Start camera");
        timer.setVisibility(!running && !timed ? View.VISIBLE : View.GONE);
        skip.setVisibility(running ? View.VISIBLE : View.GONE);
        if (!running) lens.setVisibility(View.GONE);
        if (running) {
            String prompt = rest ? "Rest. " + upcoming : move.title() + ". " + move.cue();
            if (!rest && !timed && !moving && phase.remaining() < 45)
                prompt = visible ? "Keep going. " + move.cue() : "Step back into view.";
            voice.prompt(prompt);
            handler.postDelayed(this::draw, 150);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong("elapsed", elapsed);
        state.putIntArray("counts", counts);
        state.putBoolean("skipped", skipped);
        state.putBoolean("timed", timed);
        state.putBoolean("finished", finished);
        super.onSaveInstanceState(state);
    }

    @Override protected void onPause() {
        if (running) pause();
        voice.stop();
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        closeCamera();
        voice.close();
        assistant.close();
        super.onDestroy();
    }
}
