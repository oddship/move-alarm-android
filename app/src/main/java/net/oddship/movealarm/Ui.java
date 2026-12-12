package net.oddship.movealarm;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int BG = 0xff1a1614;
    static final int PANEL = 0xff211e1a;
    static final int BORDER = 0xff3b332c;
    static final int WHITE = 0xfff8f2eb;
    static final int MUTED = 0xffc2b7ac;
    static final int ACCENT = 0xffeaa221;

    static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, CharSequence value, int size, int color) {
        TextView result = new TextView(c);
        result.setText(value);
        result.setTextSize(size);
        result.setTextColor(color);
        result.setIncludeFontPadding(false);
        return result;
    }

    static void heading(TextView label) {
        label.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    }

    static GradientDrawable surface(Context c, int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(c, radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(c, 1), stroke);
        return shape;
    }

    static Button button(Context c, String label, boolean primary) {
        Button button = new Button(c);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(17);
        button.setGravity(Gravity.CENTER);
        button.setLetterSpacing(0);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setMinHeight(dp(c, 48));
        button.setMinimumHeight(dp(c, 48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
        style(button, primary);
        return button;
    }

    static void style(Button button, boolean primary) {
        int fill = primary ? ACCENT : PANEL;
        int line = primary ? Color.TRANSPARENT : BORDER;
        button.setTextColor(primary ? BG : WHITE);
        Context context = button.getContext();
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x355b4637),
                surface(context, fill, line, 16), null));
    }

    static RippleDrawable ripple(Context c) {
        return new RippleDrawable(ColorStateList.valueOf(0x28eaa221), null,
                surface(c, Color.WHITE, Color.TRANSPARENT, 12));
    }

    static LinearLayout column(Context c) {
        LinearLayout view = new LinearLayout(c);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    static void space(LinearLayout group, int height) {
        group.addView(new View(group.getContext()), 1, dp(group.getContext(), height));
    }

    static boolean compact(Context context) {
        android.content.res.Configuration config = context.getResources().getConfiguration();
        return config.screenWidthDp < 360 || config.fontScale > 1.2f;
    }

    static android.widget.ScrollView viewport(Context context, LinearLayout content, int h, int v) {
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        scroll.setFillViewport(true);
        setInsets(scroll, h, v);
        scroll.addView(content, -1, -2);
        return scroll;
    }

    static void setInsets(View view, int horizontal, int vertical) {
        int h = dp(view.getContext(), horizontal);
        int v = dp(view.getContext(), vertical);
        // Older Android versions can consume window insets before dispatch to child views.
        view.setPadding(h, v, h, v);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view, (target, insets) -> {
            int types = androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                    | androidx.core.view.WindowInsetsCompat.Type.ime();
            androidx.core.graphics.Insets safe = insets.getInsets(types);
            target.setPadding(h + safe.left, v + safe.top, h + safe.right, v + safe.bottom);
            return insets;
        });
    }
}
