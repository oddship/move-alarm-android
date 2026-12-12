package net.oddship.movealarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.LinearLayout;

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

    // Each tile is one target. The left/right variants mirror the same raised arm.
    static final class Figure extends View {
        private static final int[] ROUTINE_TILES = {4, 0, 5, 3, 6, 4, 8, 5, 7};
        private final android.graphics.Bitmap poses;
        private final android.graphics.Rect source = new android.graphics.Rect();
        private final android.graphics.RectF bounds = new android.graphics.RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private int tile = -1;
        private boolean flip, pair;

        Figure(Activity context) {
            super(context);
            poses = android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.coach_poses);
        }

        void show(int next) {
            set(next == 4 ? 3 : next, next == 4, false, PoseRound.NAMES[next]);
        }

        void routine(int move) {
            set(ROUTINE_TILES[move], false, true, MorningRoutine.MOVES[move].cue());
        }

        private void set(int id, boolean mirror, boolean both, String description) {
            if (tile == id && flip == mirror && pair == both && android.text.TextUtils.equals(description, getContentDescription())) return;
            tile = id;
            flip = mirror;
            pair = both;
            setContentDescription(description);
            invalidate();
        }

        private void drawTile(Canvas canvas, int id, float cx, float cy, float size) {
            int w = poses.getWidth() / 3, h = poses.getHeight() / 3;
            int left = id % 3 * w, top = id / 3 * h;
            source.set(left, top, left + w, top + h);
            bounds.set(cx-size/2, cy-size/2, cx+size/2, cy+size/2);
            canvas.drawBitmap(poses, source, bounds, paint);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (tile < 0) return;
            float cx = getWidth()/2f, cy = getHeight()/2f;
            float width = Math.min(getWidth(), getHeight() * (pair ? 2.1f : 1.5f));
            float height = Math.min(getHeight(), width / (pair ? 1.55f : 1f));
            float radius = Math.min(Ui.dp(getContext(), 22), height / 7);
            paint.setColor(poses.getPixel(1, 1));
            canvas.drawRoundRect(cx-width/2, cy-height/2, cx+width/2, cy+height/2, radius, radius, paint);
            float size = Math.min(height * .91f, width * (pair ? .47f : .91f));
            canvas.save();
            if (flip) canvas.scale(-1, 1, cx, cy);
            if (pair) drawTile(canvas, 2, cx-width*.234f, cy, size);
            drawTile(canvas, tile, pair ? cx+width*.234f : cx, cy, size);
            canvas.restore();
        }
    }
}
