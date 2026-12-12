package net.oddship.movealarm;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

final class MorningViews {
    static final int PEACH = 0xffffb286;
    static final int GOLD = 0xffffc66e;

    static TextView caption(Context c, String text) {
        TextView label = Ui.text(c, text, 12, Ui.MUTED);
        label.setLetterSpacing(.12f);
        Ui.heading(label);
        return label;
    }

    static android.app.AlertDialog sheet(android.app.Activity activity, LinearLayout page) {
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(page);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity)
                .setView(scroll).create();
        dialog.setOnShowListener(d -> {
            android.view.Window window = dialog.getWindow();
            if (window == null) return;
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(-1, -2);
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        });
        return dialog;
    }

    static LinearLayout panel(Context c, int padding) {
        LinearLayout panel = Ui.column(c);
        int p = Ui.dp(c, padding);
        panel.setPadding(p, p, p, p);
        panel.setBackground(Ui.surface(c, 0xff27211e, 0xff392f29, 24));
        return panel;
    }

    static LinearLayout link(Context c, String title, String subtitle, Runnable action) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setBackground(Ui.ripple(c));
        row.setOnClickListener(v -> action.run());
        int p = Ui.dp(c, 16);
        row.setPadding(p, p, p, p);
        LinearLayout labels = Ui.column(c);
        TextView name = Ui.text(c, title, 19, Ui.WHITE);
        Ui.heading(name);
        labels.addView(name);
        Ui.space(labels, 4);
        labels.addView(Ui.text(c, subtitle, 15, Ui.MUTED));
        row.addView(labels, new LinearLayout.LayoutParams(0,-2,1));
        row.addView(Ui.text(c, "  ›", 26, GOLD));
        return row;
    }

    // A small sunrise drawn at the display density, with no bitmap or network dependency.
    static final class Sunrise extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path hills = new Path();
        Sunrise(Context c) { super(c); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.scale(getWidth() / 120f, getHeight() / 100f);
            ink.setColor(0xff633929);
            canvas.drawCircle(67, 51, 42, ink);
            ink.setColor(0xffad5132);
            canvas.drawCircle(67, 51, 34, ink);
            ink.setColor(0xffef7942);
            canvas.drawCircle(67, 51, 27, ink);
            ink.setColor(GOLD);
            canvas.drawCircle(67, 51, 20, ink);
            for (int i = 0; i < 3; i++) {
                ink.setColor(i == 0 ? 0xff3b2821 : i == 1 ? 0xffa44831 : 0xffdf7645);
                hills.reset();
                float y = 54 + i * 10;
                hills.moveTo(0, y + 10);
                hills.cubicTo(34, y - 23, 68, y + 27, 120, y - 10);
                hills.lineTo(120, 90);
                hills.lineTo(0, 90);
                hills.close();
                canvas.drawPath(hills, ink);
            }
            canvas.restore();
        }
    }

    static final class Dial extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private float fraction;
        private boolean resting;

        Dial(Context c) { super(c); }
        void update(float progress, boolean rest) {
            fraction = progress;
            resting = rest;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float r = Math.min(getWidth(), getHeight()) / 2f;
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            line.setStyle(Paint.Style.FILL);
            line.setColor(0xff28211d);
            canvas.drawCircle(0, 0, r * .92f, line);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeWidth(r * .075f);
            arc.set(-r * .93f, -r * .93f, r * .93f, r * .93f);
            line.setColor(0xff47362c);
            canvas.drawArc(arc, 0, 360, false, line);
            line.setColor(resting ? 0xffb2cfbc : GOLD);
            canvas.drawArc(arc, -90, 360 * fraction, false, line);
            line.setStrokeWidth(r * .014f);
            line.setColor(0xff957869);
            for (int i = 0; i < 60; i++) {
                canvas.drawLine(0, -.79f * r, 0, (i % 5 == 0 ? -.73f : -.77f) * r, line);
                canvas.rotate(6);
            }
        }
    }
}
