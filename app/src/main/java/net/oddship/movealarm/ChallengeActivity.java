package net.oddship.movealarm;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.Image;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.CameraState;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.UseCaseGroup;
import androidx.camera.core.ViewPort;
import androidx.camera.core.ZoomState;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.camera.view.transform.CoordinateTransform;
import androidx.camera.view.transform.ImageProxyTransformFactory;
import androidx.camera.view.transform.OutputTransform;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseDetection;
import com.google.mlkit.vision.pose.PoseDetector;
import com.google.mlkit.vision.pose.PoseLandmark;
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions;

import java.text.NumberFormat;
import java.util.Locale;

@androidx.annotation.OptIn(markerClass = androidx.camera.view.TransformExperimental.class)
public final class ChallengeActivity extends ComponentActivity {
    private static final int[] LANDMARKS = {
            PoseLandmark.LEFT_SHOULDER, PoseLandmark.RIGHT_SHOULDER, PoseLandmark.LEFT_ELBOW,
            PoseLandmark.RIGHT_ELBOW, PoseLandmark.LEFT_WRIST, PoseLandmark.RIGHT_WRIST,
            PoseLandmark.LEFT_HIP, PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_ANKLE, PoseLandmark.RIGHT_ANKLE
    };
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.Executor mainThread = handler::post;
    private AlarmStore store;
    private boolean practice;
    private boolean completed;
    private boolean cameraRequested;
    private boolean cameraStarted;
    private int cameraRequest;
    private boolean wideFrame;
    private boolean rearCamera;
    private boolean canSwitchCamera;
    private LinearLayout cameraControls;
    private Button zoomToggle;
    private boolean offerRoutine;
    private final MorningAssistant assistant = new MorningAssistant(this);
    private final java.util.Map<String, Integer> cues = new java.util.LinkedHashMap<>();
    private boolean practiceDone;
    private PoseRound round;
    private CameraCoach.Figure figure;
    private final CoachVoice voice = new CoachVoice();
    private Button sound;
    private boolean speaking;
    private long lastFrame = -1, trackedMs, missingMs;
    private int previousCount;
    private String instructions() {
        return round == null ? exercise.instructions : "Copy the pose. Keep shoulders and hands in view.";
    }
    private String cameraKey(String key) { return key + "." + (round == null ? exercise.name() : "MIRROR"); }
    private Button lensToggle;
    private Camera camera;
    private long session;
    private Exercise exercise;
    private int goal;
    private MovementCounter counter;
    private PreviewView previewView;
    private LinearLayout practiceGuide;
    private ImageView practiceExample;
    private boolean showFrontExample;
    private PoseOverlay overlay;
    private boolean showPose;
    private Button poseToggle;
    private final ImageProxyTransformFactory imageTransform = new ImageProxyTransformFactory();
    private TextView cue;
    private TextView score;
    private ProgressBar meter;
    private Button start;
    private Button leave;
    private AlertDialog emergencyDialog;
    private ProcessCameraProvider provider;
    private PoseDetector detector;
    private ImageAnalysis analysis;
    private Preview preview;
    private final Runnable ringCheck = new Runnable() {
        @Override public void run() {
            if (practice || completed || isFinishing()) return;
            if (!isRinging()) {
                AlarmStore.Ringing active = store.active();
                if (active != null && active.token() == session) {
                    store.missed(active.plan());
                    dismissAlarm();
                }
                showStopped("Alarm ended");
            } else {
                handler.postDelayed(this, 1000);
            }
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new AlarmStore(this);
        Intent intent = getIntent();
        practice = intent.getBooleanExtra(AlarmStore.PRACTICE, false);
        showFrontExample = state != null && state.getBoolean("frontExample");
        session = intent.getLongExtra(AlarmStore.SESSION, 0);
        boolean restored = state != null && state.getLong("session") == session;
        boolean valid = practice || isRinging();
        practiceDone = restored && state.getBoolean("practiceDone");
        offerRoutine = restored && state.getBoolean("offerRoutine");
        completed = restored && state.getBoolean("completed");
        AlarmStore.Ringing ringing = store.active();
        AlarmStore.Plan plan = ringing != null && ringing.token() == session ? ringing.plan() : AlarmStore.Plan.draft();
        exercise = practice ? Exercise.parse(intent.getStringExtra(AlarmStore.EXERCISE)) : plan.exercise();
        goal = practice ? intent.getIntExtra(AlarmStore.GOAL, exercise.defaultGoal) : plan.goal();
        String sequence = intent.getStringExtra(CameraCoach.ROUND);
        if (practice && PoseRound.valid(sequence)) {
            round = new PoseRound(sequence, restored ? state.getInt("progress") : 0);
            goal = 6;
        }
        showPose = store.prefs.getBoolean("showPose", true);
        rearCamera = store.prefs.getBoolean(cameraKey("rearCamera"), store.prefs.getBoolean("rearCamera", false));
        wideFrame = store.prefs.getBoolean(cameraKey("wideFrame." + rearCamera), store.prefs.getBoolean("wideFrame", false));
        imageTransform.setUsingRotationDegrees(true);
        goal = Math.max(1, Math.min(goal, exercise.maxGoal()));
        int progress = restored ? state.getInt("progress") : 0;
        counter = new MovementCounter(exercise, progress);
        if (!practice && valid) {
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true);
                setTurnScreenOn(true);
            } else {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            }
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildScreen(!practice && valid ? plan : null);
        updateScore(round == null && exercise == Exercise.DANCE ? progress / 1000 : progress);
        if (completed || !valid) showStopped(completed ? "Challenge complete" : "Alarm ended");
        else if (restored && state.getBoolean("cameraStarted") && hasCameraPermission()) {
            previewView.post(this::connectCamera);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (session != intent.getLongExtra(AlarmStore.SESSION, 0)) {
            setIntent(intent);
            recreate();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        ringCheck.run();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(ringCheck);
        closeEmergencyDialog();
        voice.stop();
        lastFrame = -1;
        if (round != null) round.reset();
        if (counter != null) counter.pauseTracking();
        if (overlay != null) overlay.clear();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong("session", session);
        state.putBoolean("completed", completed);
        state.putBoolean("practiceDone", practiceDone);
        state.putBoolean("offerRoutine", offerRoutine);
        state.putBoolean("cameraStarted", cameraStarted);
        state.putBoolean("frontExample", showFrontExample);
        state.putInt("progress", round == null ? counter.savedProgress() : round.count);
        super.onSaveInstanceState(state);
    }

    private boolean isRinging() {
        AlarmStore.Ringing active = store.active();
        return active != null && session == active.token()
                && active.ageMillis() < RingService.RING_LIMIT;
    }

    private void buildScreen(AlarmStore.Plan plan) {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackgroundColor(Ui.BG);
        previewView = new PreviewView(this);
        previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        updatePreviewScale();
        previewView.setBackgroundColor(Color.BLACK);
        previewView.setVisibility(View.INVISIBLE);
        screen.addView(previewView, new FrameLayout.LayoutParams(-1, -1));
        overlay = new PoseOverlay(this);
        screen.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout chrome = Ui.column(this);
        Ui.setInsets(chrome, 14, 7);
        screen.addView(chrome, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = Ui.column(this);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xeb1a1614, 0xb51a1614, 0x001a1614}));
        boolean named = plan != null && !plan.name().isEmpty();
        TextView heading = Ui.text(this, round != null ? "Mirror match" : named ? plan.name() : exercise.title, 27, Ui.WHITE);
        Ui.heading(heading);
        heading.setGravity(Gravity.CENTER);
        top.addView(heading, -1, -2);
        if (plan != null && !plan.description().isEmpty()) {
            Ui.space(top, 4);
            TextView description = Ui.text(this, plan.description(), 18, Ui.WHITE);
            description.setGravity(Gravity.CENTER);
            top.addView(description, -1, -2);
        }
        if (named) {
            Ui.space(top, 4);
            TextView challenge = Ui.text(this, exercise.title, 18, Ui.MUTED);
            challenge.setGravity(Gravity.CENTER);
            top.addView(challenge, -1, -2);
        }
        Ui.space(top, 5);
        score = Ui.text(this, "", 61, Ui.ACCENT);
        score.setMaxLines(1);
        score.setAutoSizeTextTypeUniformWithConfiguration(30, 61, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        Ui.heading(score);
        score.setGravity(Gravity.CENTER);
        top.addView(score, -1, Ui.dp(this, 76));
        meter = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        meter.setMax(goal);
        meter.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        meter.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff65564a));
        top.addView(meter, Ui.dp(this, 200), Ui.dp(this, 14));
        Ui.space(top, 20);
        chrome.addView(top, -1, -2);

        practiceGuide = Ui.column(this);
        if (round != null) {
            figure = new CameraCoach.Figure(this);
            figure.show(round.target());
            practiceGuide.addView(figure, new LinearLayout.LayoutParams(-1, 0, 1));
        } else if (practice) {
            practiceExample = new ImageView(this);
            practiceExample.setScaleType(ImageView.ScaleType.FIT_CENTER);
            practiceExample.setPadding(0, 0, 0, Ui.dp(this, 8));
            practiceGuide.addView(practiceExample, new LinearLayout.LayoutParams(-1, 0, 1));
            if (exercise == Exercise.PUSH_UP) {
                Button changeAngle = Ui.button(this, "", false);
                showPushUpExample(changeAngle);
                changeAngle.setOnClickListener(v -> {
                    showFrontExample = !showFrontExample;
                    showPushUpExample(changeAngle);
                });
                practiceGuide.addView(changeAngle, -1, -2);
                Ui.space(practiceGuide, 8);
            } else {
                practiceExample.setImageResource(exercise.exampleImage);
                practiceExample.setContentDescription(exercise.exampleDescription);
            }
        }
        chrome.addView(practiceGuide, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bottom = Ui.column(this);
        int pad = Ui.dp(this, 12);
        bottom.setPadding(pad, pad, pad, pad);
        bottom.setBackground(Ui.surface(this, 0xe51a1614, Ui.BORDER, 24));
        cue = Ui.text(this, instructions(), 24, Ui.WHITE);
        cue.setGravity(Gravity.CENTER);
        Ui.heading(cue);
        cue.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bottom.addView(cue, -1, -2);
        if (practice) {
            sound = Ui.button(this, "Voice coach off", false);
            sound.setBackground(Ui.ripple(this));
            sound.setOnClickListener(v -> {
                speaking = !speaking;
                sound.setText(speaking ? "Voice coach on" : "Voice coach off");
                if (!speaking) voice.close();
                else voice.enable(this, () -> {
                    speaking = false;
                    voice.close();
                    sound.setText("Offline voice unavailable");
                });
            });
            bottom.addView(sound, -1, -2);
        }

        Ui.space(bottom, 10);
        start = Ui.button(this, "Start camera", true);
        start.setOnClickListener(v -> requestCamera());
        bottom.addView(start, -1, Ui.dp(this, 54));

        cameraControls = new LinearLayout(this);
        cameraControls.setPadding(0, Ui.dp(this, 8), 0, 0);
        cameraControls.setVisibility(View.GONE);
        zoomToggle = Ui.button(this, "Wide frame", false);
        zoomToggle.setOnClickListener(v -> changeCameraView(!wideFrame, rearCamera));
        cameraControls.addView(zoomToggle, new LinearLayout.LayoutParams(0, -2, 1));
        lensToggle = Ui.button(this, "", false);
        lensToggle.setOnClickListener(v -> changeCameraView(wideFrame, !rearCamera));
        LinearLayout.LayoutParams lensParams = new LinearLayout.LayoutParams(0, -2, 1);
        lensParams.setMarginStart(Ui.dp(this, 7));
        cameraControls.addView(lensToggle, lensParams);
        bottom.addView(cameraControls, -1, -2);

        LinearLayout controls = new LinearLayout(this);
        Ui.space(bottom, 8);
        poseToggle = Ui.button(this, "", false);
        poseToggle.setOnClickListener(v -> {
            showPose = !showPose;
            store.prefs.edit().putBoolean("showPose", showPose).apply();
            if (!showPose) overlay.clear();
            updateToggle();
        });
        updateToggle();
        controls.addView(poseToggle, new LinearLayout.LayoutParams(0, -2, 1));

        leave = Ui.button(this, practice ? "Back" : "Alarm help", false);
        leave.setOnClickListener(v -> {
            if (completed && !practice && store.active() != null) {
                startActivity(RingService.challenge(this, store.active().token()));
                return;
            }
            if (practice || completed || !isRinging()) { finish(); return; }
            emergencyDialog = EmergencyStopDialog.show(this, () -> {
                if (!isRinging() || completed) return;
                dismissAlarm();
                showStopped("Alarm stopped");
            });
        });
        LinearLayout.LayoutParams leaveParams = new LinearLayout.LayoutParams(0, -2, 1);
        leaveParams.setMarginStart(Ui.dp(this, 7));
        controls.addView(leave, leaveParams);
        bottom.addView(controls);
        chrome.addView(bottom, -1, -2);

        setContentView(screen);
    }

    private void showPushUpExample(Button changeAngle) {
        practiceExample.setImageResource(showFrontExample ? R.drawable.pose_push_ups_front : exercise.exampleImage);
        practiceExample.setContentDescription(showFrontExample
                ? "Front-view push-up example. Face the camera, lower your chest, then press back up."
                : exercise.exampleDescription);
        changeAngle.setText(showFrontExample ? "Show side-view example" : "Show front-view example");
    }

    private void updateToggle() {
        poseToggle.setText(showPose ? "Pose overlay on" : "Pose overlay off");
        poseToggle.setSelected(showPose);
        Ui.style(poseToggle, showPose);
    }

    private void requestCamera() {
        if (hasCameraPermission()) {
            connectCamera();
        } else if (!cameraRequested || shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            cameraRequested = true;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 20);
        } else {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + getPackageName())));
        }
    }

    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != 20 || completed) return;
        if (hasCameraPermission()) connectCamera();
        else message("Camera access is needed to count the challenge. Unlock the phone if prompted.");
    }

    private void updatePreviewScale() {
        previewView.setScaleType(wideFrame ? PreviewView.ScaleType.FIT_CENTER : PreviewView.ScaleType.FILL_CENTER);
    }

    private void changeCameraView(boolean wide, boolean rear) {
        if (rear != rearCamera) wide = store.prefs.getBoolean(cameraKey("wideFrame." + rear), false);
        wideFrame = wide;
        rearCamera = rear;
        store.prefs.edit().putBoolean(cameraKey("wideFrame." + rear), wide).putBoolean(cameraKey("rearCamera"), rear).apply();
        counter.pauseTracking();
        closeCamera();
        updatePreviewScale();
        connectCamera();
    }

    private void updateCameraControls(ZoomState zoom) {
        boolean supported = zoom != null && zoom.getMinZoomRatio() < .99f;
        zoomToggle.setVisibility(supported ? View.VISIBLE : View.GONE);
        String text = "1×";
        if (wideFrame && zoom != null && zoom.getZoomRatio() < 0.99f) {
            NumberFormat format = NumberFormat.getNumberInstance(Locale.getDefault());
            format.setMaximumFractionDigits(2);
            text = format.format(zoom.getZoomRatio()) + "×";
        }
        if (supported && !wideFrame) text += " → " + Math.round(zoom.getMinZoomRatio() * 100) / 100f + "×";
        zoomToggle.setText(text);
        zoomToggle.setSelected(supported && wideFrame);
        zoomToggle.setContentDescription(text + (wideFrame ? ", on" : ", off"));
        Ui.style(zoomToggle, wideFrame);
        lensToggle.setText(rearCamera ? "Rear camera" : "Front camera");
        lensToggle.setContentDescription(rearCamera ? "Switch to front camera" : "Switch to rear camera");
        lensToggle.setVisibility(canSwitchCamera ? View.VISIBLE : View.GONE);
        cameraControls.setVisibility(View.VISIBLE);
    }

    @androidx.annotation.OptIn(markerClass = androidx.camera.core.ExperimentalCameraInfo.class)
    private void connectCamera() {
        if (cameraStarted || completed) return;
        int request = ++cameraRequest;
        cameraStarted = true;
        start.setEnabled(false);
        message("Opening camera…");
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (isDestroyed() || completed || isFinishing() || request != cameraRequest) return;
            try {
                provider = future.get();
                CameraSelector front = CameraSelector.DEFAULT_FRONT_CAMERA;
                CameraSelector rear = CameraSelector.DEFAULT_BACK_CAMERA;
                boolean hasFront = provider.hasCamera(front);
                boolean hasRear = provider.hasCamera(rear);
                if (!hasFront && !hasRear) {
                    cameraError("This device has no available camera.");
                    return;
                }
                canSwitchCamera = hasFront && hasRear;
                rearCamera = hasRear && (rearCamera || !hasFront);
                CameraSelector selected = rearCamera ? rear : front;
                ZoomState limits = provider.getCameraInfo(selected).getZoomState().getValue();
                if (wideFrame && limits != null && limits.getMinZoomRatio() >= .99f) {
                    wideFrame = false;
                    updatePreviewScale();
                }
                detector = PoseDetection.getClient(new PoseDetectorOptions.Builder()
                        .setDetectorMode(PoseDetectorOptions.STREAM_MODE).build());
                ViewPort viewport = previewView.getViewPort();
                if (viewport == null) { cameraError("Try starting the camera again."); return; }
                int rotation = previewView.getDisplay().getRotation();
                preview = new Preview.Builder().setTargetRotation(rotation).build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                analysis = new ImageAnalysis.Builder().setTargetRotation(rotation)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                analysis.setAnalyzer(mainThread, this::analyze);
                previewView.setVisibility(android.view.View.VISIBLE);
                UseCaseGroup group = new UseCaseGroup.Builder().setViewPort(viewport)
                        .addUseCase(preview).addUseCase(analysis).build();
                camera = provider.bindToLifecycle(this, rearCamera ? rear : front, group);
                Camera activeCamera = camera;
                activeCamera.getCameraInfo().getCameraState().observe(this, state -> {
                    if (camera != activeCamera) return;
                    if (state.getError() != null) {
                        cameraError("Camera unavailable. Unlock the phone or try again.");
                    } else if (wideFrame && state.getType() == CameraState.Type.OPEN) {
                        ZoomState zoom = activeCamera.getCameraInfo().getZoomState().getValue();
                        if (zoom != null && zoom.getMinZoomRatio() < 1f) {
                            activeCamera.getCameraControl().setZoomRatio(zoom.getMinZoomRatio());
                        }
                    }
                });
                if (camera == activeCamera) {
                    updateCameraControls(activeCamera.getCameraInfo().getZoomState().getValue());
                    activeCamera.getCameraInfo().getZoomState().observe(this, zoom -> {
                        if (camera == activeCamera) updateCameraControls(zoom);
                    });
                }
                if (cameraStarted) {
                    start.setVisibility(View.GONE);
                    if (round == null) practiceGuide.setVisibility(View.INVISIBLE);
                    else {
                        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(Ui.dp(this, 94), Ui.dp(this, 94));
                        small.gravity = Gravity.END;
                        figure.setLayoutParams(small);
                    }
                    message(instructions());
                }
            } catch (Exception failure) {
                cameraError("Couldn’t open the camera. Check access and try again.");
            }
        }, mainThread);
    }

    @androidx.annotation.OptIn(markerClass = {ExperimentalGetImage.class, androidx.camera.view.TransformExperimental.class})
    private void analyze(ImageProxy frame) {
        Image image = frame.getImage();
        PoseDetector runningDetector = detector;
        if (image == null || runningDetector == null || completed ||
                !getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            frame.close();
            return;
        }
        long time = SystemClock.elapsedRealtime();
        OutputTransform source;
        com.google.android.gms.tasks.Task<Pose> detection;
        try {
            source = showPose ? imageTransform.getOutputTransform(frame) : null;
            InputImage input = InputImage.fromMediaImage(image, frame.getImageInfo().getRotationDegrees());
            detection = runningDetector.process(input);
        } catch (RuntimeException failure) {
            frame.close();
            cameraError("Couldn’t analyze the camera image. Try again.");
            return;
        }
        detection.addOnCompleteListener(mainThread, task -> {
            frame.close();
            if (runningDetector != detector || completed || isFinishing() || isDestroyed()
                    || !getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return;
            if (!task.isSuccessful()) {
                overlay.clear();
                message("Pose detection paused. Check camera access and lighting.");
                return;
            }
            Pose pose = task.getResult();
            if (showPose && source != null) updateOverlay(pose, source);
            MovementCounter.Point[] joints = new MovementCounter.Point[LANDMARKS.length];
            for (int i = 0; i < LANDMARKS.length; i++) {
                PoseLandmark landmark = pose.getPoseLandmark(LANDMARKS[i]);
                joints[i] = landmark == null ? new MovementCounter.Point(0, 0, 0)
                        : new MovementCounter.Point(landmark.getPosition().x, landmark.getPosition().y,
                                landmark.getPosition3D().getZ(), landmark.getInFrameLikelihood());
            }
            if (round != null) {
                playFrame(joints, time);
                return;
            }
            MovementCounter.Result result = counter.accept(new MovementCounter.Frame(joints), time);
            if (practice) {
                long delta = lastFrame < 0 ? 0 : Math.min(400, time - lastFrame);
                trackedMs += delta;
                lastFrame = time;
                if (result.cue().contains("in view") || result.cue().contains("camera frame")) missingMs += delta;
                voice.feedback(result.cue(), result.count(), goal, time, exercise == Exercise.DANCE, false);
                if (result.count() > previousCount) celebrate();
                previousCount = result.count();
            }
            if (practice && result.cue() != null) cues.merge(result.cue(), 1, Integer::sum);
            updateScore(result.count());
            message(result.cue());
            if (result.count() >= goal) {
                practiceDone = practice;
                if (practice) store.prefs.edit().putBoolean("tried." + exercise, true).apply();
                if (!practice && isRinging()) {
                    AlarmStore.Ringing active = store.active();
                    dismissAlarm();
                    if (active != null && !AlarmStore.TEST.equals(active.plan().id()))
                        new Habits(this).complete(exercise.name());
                    offerRoutine = active != null && !AlarmStore.TEST.equals(active.plan().id()) && store.active() == null;
                }
                showStopped("Challenge complete");
            }
        });
    }

    private void celebrate() {
        score.animate().cancel();
        score.setScaleX(1.12f);
        score.setScaleY(1.12f);
        score.animate().scaleX(1).scaleY(1).setDuration(230).start();
    }

    private void playFrame(MovementCounter.Point[] joints, long now) {
        MovementCounter.Point a = joints[0], b = joints[1], l = joints[4], r = joints[5];
        boolean visible = a.visible() && b.visible() && l.visible() && r.visible();
        int pose = visible ? PoseRound.detect(a.x(), a.y(), b.x(), b.y(), l.x(), l.y(), r.x(), r.y()) : -1;
        int before = round.count;
        String line = round.accept(pose, now);
        if (!visible) line = "Show both hands and shoulders";
        if (before != round.count) celebrate();
        voice.feedback(line, round.count, goal, now, false, true);
        updateScore(round.count);
        meter.setMax(600);
        meter.setProgress(round.count * 100 + round.percent);
        if (round.count == goal) {
            showStopped("Six poses matched!");
            return;
        }
        figure.show(round.target());
        message(round.percent > 0 ? "Hold it…" : line);
    }

    private void updateOverlay(Pose pose, OutputTransform source) {
        OutputTransform target = previewView.getOutputTransform();
        if (target == null || pose.getAllPoseLandmarks().isEmpty()) { overlay.clear(); return; }
        float[] points = new float[33 * 2];
        boolean[] visible = new boolean[33];
        for (PoseLandmark landmark : pose.getAllPoseLandmarks()) {
            int index = landmark.getLandmarkType();
            if (index < 0 || index >= visible.length) continue;
            visible[index] = landmark.getInFrameLikelihood() >= .55f;
            points[2 * index] = landmark.getPosition().x;
            points[2 * index + 1] = landmark.getPosition().y;
        }
        new CoordinateTransform(source, target).mapPoints(points);
        overlay.update(points, visible);
    }

    private void message(String value) {
        if (!value.contentEquals(cue.getText())) cue.setText(value);
    }

    private void updateScore(int count) {
        String value = count + " / " + goal + " " + (round == null ? exercise.unit : "poses");
        if (!value.contentEquals(score.getText())) score.setText(value);
        meter.setProgress(count);
    }

    private void cameraError(String text) {
        closeCamera();
        start.setEnabled(true);
        start.setVisibility(android.view.View.VISIBLE);
        previewView.setVisibility(View.INVISIBLE);
        if (practice) practiceGuide.setVisibility(View.VISIBLE);
        message(text);
    }

    private void dismissAlarm() {
        AlarmStore.Ringing next = store.finish(session);
        Intent service = new Intent(this, RingService.class);
        if (next == null) stopService(service);
        else startService(service);
    }

    private void closeEmergencyDialog() {
        if (emergencyDialog == null) return;
        emergencyDialog.dismiss();
        emergencyDialog = null;
    }

    private void showStopped(String text) {
        completed = true;
        closeEmergencyDialog();
        handler.removeCallbacks(ringCheck);
        message(text);
        closeCamera();
        start.setVisibility(android.view.View.GONE);
        previewView.setVisibility(android.view.View.INVISIBLE);
        practiceGuide.setVisibility(View.INVISIBLE);
        poseToggle.setVisibility(View.GONE);
        if (sound != null) sound.setVisibility(View.GONE);
        if (round != null) {
            message("Six poses matched!");
            start.setEnabled(true);
            start.setText("Play again");
            start.setVisibility(View.VISIBLE);
            start.setOnClickListener(v -> {
                finish();
                CameraCoach.play(this, PoseRound.shuffle());
            });
        }
        if (practiceDone && !cues.isEmpty()) {
            String summary = goal + " " + exercise.unit + " in " + Math.round(trackedMs / 1000f)
                    + "s · " + Math.round(100f * (trackedMs - missingMs) / Math.max(1, trackedMs)) + "% in frame";
            message(summary);
            assistant.probe(() -> {
                start.setEnabled(true);
                start.setVisibility(View.VISIBLE);
                start.setText("Get a practice tip");
                start.setOnClickListener(v -> assistant.coach(exercise, summary + " · " + cues));
            });
        }
        if (offerRoutine && store.active() == null) {
            start.setEnabled(true);
            start.setText("Start 7-minute routine");
            start.setVisibility(View.VISIBLE);
            start.setOnClickListener(v -> {
                if (store.active() == null) startActivity(new Intent(this, RoutineActivity.class));
                finish();
            });
        }
        leave.setText(!practice && store.active() != null ? "Next alarm" : "Back to alarms");
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void closeCamera() {
        if (round != null) round.reset();
        cameraStarted = false;
        cameraRequest++;
        cameraControls.setVisibility(View.GONE);
        if (camera != null) {
            camera.getCameraInfo().getCameraState().removeObservers(this);
            camera.getCameraInfo().getZoomState().removeObservers(this);
            camera = null;
        }
        if (overlay != null) overlay.clear();
        if (analysis != null) analysis.clearAnalyzer();
        if (provider != null && preview != null && analysis != null) provider.unbind(preview, analysis);
        preview = null;
        analysis = null;
        if (detector != null) {
            detector.close();
            detector = null;
        }
    }

    @Override protected void onDestroy() {
        voice.close();
        assistant.close();
        handler.removeCallbacks(ringCheck);
        closeCamera();
        super.onDestroy();
    }
}
