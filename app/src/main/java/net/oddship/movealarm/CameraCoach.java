package net.oddship.movealarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

final class CameraCoach {
    static final String ROUND = "poseRound";

    static void open(Activity activity) {
        LinearLayout page = MorningViews.panel(activity, 12);
        AlertDialog dialog = MorningViews.sheet(activity, page);
        page.addView(CoachVoice.toggle(activity, null), -1, -2);
        page.addView(MorningViews.link(activity, "Morning routine", "Seven camera-tracked movements", () -> {
            dialog.dismiss();
            activity.startActivity(new Intent(activity, RoutineActivity.class));
        }));
        page.addView(MorningViews.link(activity, "Mirror match", "Copy six poses. Hold each for a beat.", () -> {
            dialog.dismiss();
            play(activity, PoseRound.shuffle());
        }));
        for (Exercise ex : Exercise.values()) {
            page.addView(MorningViews.link(activity, ex.title, ex.defaultGoal + " " + ex.unit, () -> {
                dialog.dismiss();
                activity.startActivity(new Intent(activity, ChallengeActivity.class)
                        .putExtra(AlarmStore.PRACTICE, true).putExtra(AlarmStore.EXERCISE, ex.name())
                        .putExtra(AlarmStore.GOAL, ex.defaultGoal));
            }));
        }
        android.widget.Button close = Ui.button(activity, "Close", false);
        close.setOnClickListener(v -> dialog.dismiss());
        page.addView(close, -1, -2);
        dialog.show();
    }

    static void play(Activity activity, String sequence) {
        activity.startActivity(new Intent(activity, ChallengeActivity.class)
                .putExtra(AlarmStore.PRACTICE, true).putExtra(AlarmStore.EXERCISE, Exercise.DANCE.name())
                .putExtra(ROUND, sequence).putExtra(AlarmStore.GOAL, 6));
    }

    static final class Figure extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int pose;
        Figure(Activity context) { super(context); }
        void show(int next) {
            if (pose != next) { pose = next; invalidate(); }
            setContentDescription(PoseRound.NAMES[next]);
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            c.save();
            c.translate(getWidth()/2f, getHeight()/2f);
            float scale = Math.min(getWidth(), getHeight()) / 200f;
            c.scale(scale, scale);
            paint.setColor(0xcc28211d);
            c.drawCircle(0,0,97,paint);
            paint.setColor(MorningViews.GOLD);
            c.drawCircle(0,-46,14,paint);
            paint.setStrokeWidth(11);
            paint.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(0,-19,0,25,paint);
            for (int side : new int[]{-1,1}) {
                c.drawLine(0,25,side*23,68,paint);
                boolean up = pose == 0 || pose == (side < 0 ? 3 : 4);
                c.drawLine(0,-19,side*22,-19,paint);
                c.drawLine(side*22,-19,side*(pose == 1 ? 72 : 42),up ? -67 : pose == 1 ? -19 : 24,paint);
            }
            c.restore();
        }
    }
}
