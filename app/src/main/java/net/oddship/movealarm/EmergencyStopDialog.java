package net.oddship.movealarm;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.SystemClock;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

final class EmergencyStopDialog {
    private static final long HOLD_MILLIS = 5_000;

    private EmergencyStopDialog() {}

    static AlertDialog show(Context context, Runnable onStop) {
        LinearLayout body = Ui.column(context);
        int side = Ui.dp(context, 24);
        body.setPadding(side, Ui.dp(context, 12), side, Ui.dp(context, 8));
        TextView instructions = Ui.text(context, "Hold for 5 seconds, then release to stop the alarm.", 16, Ui.WHITE);
        body.addView(instructions);
        Ui.space(body, 16);
        Button hold = Ui.button(context, "Hold to stop", true);
        body.addView(hold, -1, -2);
        ProgressBar progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        body.addView(progress, -1, Ui.dp(context, 12));

        EditText confirmation = new EditText(context);
        confirmation.setSingleLine(true);
        confirmation.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        confirmation.setHint("STOP");
        confirmation.setContentDescription("Type STOP to confirm");
        confirmation.setVisibility(View.GONE);
        body.addView(confirmation, -1, -2);

        AlertDialog dialog = new AlertDialog.Builder(context).setTitle("Emergency stop")
                .setView(body)
                .setNegativeButton("Keep ringing", null)
                .setNeutralButton("Type instead", null)
                .setPositiveButton("Stop alarm", null)
                .create();
        Runnable stop = () -> { dialog.dismiss(); onStop.run(); };
        HoldGesture gesture = new HoldGesture(progress);
        hold.setOnTouchListener(gesture);
        dialog.setOnDismissListener(v -> gesture.cancel());
        hold.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
            if (!focused) gesture.cancel();
        });

        dialog.show();
        Button type = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        Button confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        confirm.setVisibility(View.GONE);
        Runnable showTyping = () -> {
            gesture.cancel();
            instructions.setText("Type STOP and confirm to stop the alarm.");
            hold.setVisibility(View.GONE);
            progress.setVisibility(View.GONE);
            type.setVisibility(View.GONE);
            confirmation.setVisibility(View.VISIBLE);
            confirm.setVisibility(View.VISIBLE);
            confirmation.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
            androidx.core.view.WindowInsetsControllerCompat insets = androidx.core.view.ViewCompat
                    .getWindowInsetsController(confirmation);
            if (insets != null) insets.show(androidx.core.view.WindowInsetsCompat.Type.ime());
        };
        type.setOnClickListener(v -> showTyping.run());
        confirm.setOnClickListener(v -> {
            if ("STOP".equalsIgnoreCase(confirmation.getText().toString().trim())) stop.run();
            else confirmation.setError("Enter STOP to confirm.");
        });
        hold.setOnClickListener(v -> {
            if (gesture.confirmed) stop.run();
            else showTyping.run();
        });
        return dialog;
    }

    private static final class HoldGesture implements View.OnTouchListener {
        private final ProgressBar progress;
        private long started = -1;
        private boolean confirmed;
        private final Runnable updateProgress = new Runnable() {
            @Override public void run() {
                if (started < 0) return;
                long elapsed = SystemClock.uptimeMillis() - started;
                progress.setProgress((int) (Math.min(elapsed, HOLD_MILLIS) * 100 / HOLD_MILLIS));
                if (elapsed < HOLD_MILLIS) progress.postDelayed(this, 50);
            }
        };

        HoldGesture(ProgressBar progress) {
            this.progress = progress;
        }

        @Override public boolean onTouch(View view, MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                cancel();
                started = event.getEventTime();
                updateProgress.run();
            } else if (action == MotionEvent.ACTION_UP) {
                boolean held = started >= 0 && inside(view, event)
                        && event.getEventTime() - started >= HOLD_MILLIS;
                cancel();
                if (held) {
                    confirmed = true;
                    view.performClick();
                    confirmed = false;
                }
            } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN
                    || (action == MotionEvent.ACTION_MOVE && !inside(view, event))) {
                cancel();
            }
            return true;
        }

        private boolean inside(View view, MotionEvent event) {
            return event.getX() >= 0 && event.getY() >= 0
                    && event.getX() < view.getWidth() && event.getY() < view.getHeight();
        }

        void cancel() {
            started = -1;
            progress.removeCallbacks(updateProgress);
            progress.setProgress(0);
        }
    }
}
