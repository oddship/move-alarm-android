package net.oddship.movealarm;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;


import static com.google.mlkit.vision.pose.PoseLandmark.*;

final class PoseOverlay extends View {
    private static final int[][] BONES = {
        {LEFT_SHOULDER, RIGHT_SHOULDER}, {LEFT_SHOULDER, LEFT_ELBOW}, {LEFT_ELBOW, LEFT_WRIST},
        {RIGHT_SHOULDER, RIGHT_ELBOW}, {RIGHT_ELBOW, RIGHT_WRIST},
        {LEFT_SHOULDER, LEFT_HIP}, {RIGHT_SHOULDER, RIGHT_HIP}, {LEFT_HIP, RIGHT_HIP},
        {LEFT_HIP, LEFT_KNEE}, {LEFT_KNEE, LEFT_ANKLE}, {LEFT_ANKLE, LEFT_FOOT_INDEX},
        {RIGHT_HIP, RIGHT_KNEE}, {RIGHT_KNEE, RIGHT_ANKLE}, {RIGHT_ANKLE, RIGHT_FOOT_INDEX},
        {LEFT_EAR, LEFT_EYE}, {LEFT_EYE, NOSE}, {NOSE, RIGHT_EYE}, {RIGHT_EYE, RIGHT_EAR}
    };
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int thickness;
    private float[] positions;
    private boolean[] visible;

    PoseOverlay(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        ink.setStrokeCap(Paint.Cap.ROUND);
        thickness = Ui.dp(context, 3);
    }

    void update(float[] points, boolean[] confidence) {
        positions = points;
        visible = confidence;
        invalidate();
    }

    void clear() { update(null, null); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (positions == null) return;
        ink.setColor(0x99000000);
        ink.setStrokeWidth(thickness * 2f);
        drawBones(canvas);
        ink.setColor(Ui.ACCENT);
        ink.setStrokeWidth(thickness);
        drawBones(canvas);
        ink.setColor(Color.WHITE);
        for (int i = 0; i < visible.length; i++) {
            if (visible[i]) canvas.drawCircle(positions[2 * i], positions[2 * i + 1], thickness * 1.4f, ink);
        }
    }

    private void drawBones(Canvas canvas) {
        for (int[] bone : BONES) {
            int a = bone[0];
            int b = bone[1];
            if (visible[a] && visible[b]) canvas.drawLine(positions[2 * a], positions[2 * a + 1],
                    positions[2 * b], positions[2 * b + 1], ink);
        }
    }
}
