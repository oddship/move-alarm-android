package net.oddship.movealarm;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class HabitActivity extends Activity {
    private static final int[] COLORS = {0xff372f29, 0xff865223, 0xffc67720, Ui.ACCENT, 0xffffd79a};
    private final DateTimeFormatter date = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault());
    private Habits habits;
    private TextView detail, selectedDate;
    private LocalDate selected;
    private View selection;
    private int cell;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        habits = new Habits(this);
        selected = state == null ? LocalDate.now() : LocalDate.ofEpochDay(state.getLong("day"));
        cell = Ui.dp(this, 30 * getResources().getConfiguration().fontScale);
    }

    @Override protected void onResume() {
        super.onResume();
        LocalDate today = LocalDate.now();
        LocalDate first = HabitDays.first(today);
        if (selected.isBefore(first) || selected.isAfter(today)) selected = today;
        ScrollView scroll = new ScrollView(this);
        Ui.setInsets(scroll, 0, 0);
        LinearLayout page = Ui.column(this);
        page.setPadding(Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 24));
        scroll.addView(page);
        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        Button back = Ui.button(this, "‹  Alarms", false);
        back.setTextColor(MorningViews.GOLD);
        back.setBackground(Ui.ripple(this));
        back.setOnClickListener(v -> finish());
        nav.addView(back);
        nav.addView(new View(this), new LinearLayout.LayoutParams(0,1,1));
        page.addView(nav);
        Ui.space(page, 18);
        TextView title = Ui.text(this, "Movement history", 30, Ui.WHITE);
        Ui.heading(title);
        page.addView(title);
        HabitDays.Stats stats = HabitDays.stats(today, day -> habits.total(day) > 0);
        Ui.space(page, 22);
        LinearLayout metrics = new LinearLayout(this);
        if (Ui.compact(this)) metrics.setOrientation(LinearLayout.VERTICAL);
        int[] numbers = {stats.current(), stats.best(), stats.days()};
        String[] names = {"Day streak", "Best streak", "Active days"};
        for (int i = 0; i < numbers.length; i++) {
            if (Ui.compact(this)) {
                TextView row = Ui.text(this, numbers[i] + "  ·  " + names[i], 18,
                        i == 0 ? MorningViews.GOLD : Ui.WHITE);
                Ui.heading(row);
                metrics.addView(row, -1, -2);
                Ui.space(metrics, 6);
            } else {
                LinearLayout group = Ui.column(this);
                TextView value = Ui.text(this, String.valueOf(numbers[i]), 34, i == 0 ? MorningViews.GOLD : Ui.WHITE);
                Ui.heading(value);
                group.addView(value);
                Ui.space(group, 4);
                group.addView(Ui.text(this, names[i], 14, Ui.MUTED));
                metrics.addView(group, new LinearLayout.LayoutParams(0, -2, 1));
            }
        }
        page.addView(metrics, -1, -2);
        Ui.space(page, 26);
        LinearLayout calendar = MorningViews.panel(this, 14);
        calendar.addView(MorningViews.caption(this, "LAST 53 WEEKS"));
        Ui.space(calendar, 15);
        page.addView(calendar);
        LinearLayout chart = new LinearLayout(this);
        LinearLayout labels = Ui.column(this);
        labels.addView(new View(this), cell, cell);
        for (String name : new String[]{"M","","W","","F","","S"}) {
            TextView label = Ui.text(this, name, 14, Ui.MUTED);
            label.setGravity(Gravity.CENTER);
            labels.addView(label, cell, cell);
        }
        chart.addView(labels);
        HorizontalScrollView viewport = new HorizontalScrollView(this);
        viewport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout grid = new LinearLayout(this);
        viewport.addView(grid);
        chart.addView(viewport, new LinearLayout.LayoutParams(0, -2, 1));
        calendar.addView(chart);
        detail = Ui.text(this, "", 17, Ui.WHITE);
        selectedDate = MorningViews.caption(this, "");
        selection = null;
        int target = 0;
        for (int week = 0; week <= 52; week++) {
            LocalDate monday = first.plusWeeks(week);
            LinearLayout column = Ui.column(this);
            grid.addView(column, cell, -2);
            String month = monday.getDayOfMonth() <= 7
                    ? monday.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault())) : "";
            column.addView(Ui.text(this, month, 11, Ui.MUTED), cell, cell);
            for (int row = 0; row < 7; row++) {
                LocalDate day = monday.plusDays(row);
                if (day.isAfter(today)) break;
                View square = new View(this);
                square.setFocusable(true);
                square.setContentDescription(day.format(date) + ", " + habits.summary(day));
                square.setOnClickListener(v -> select(v, day));
                paint(square, day, false);
                column.addView(square, cell, cell);
                if (day.equals(selected)) { select(square, day); target = week; }
            }
        }
        int index = target;
        viewport.post(() -> viewport.scrollTo(index * cell - viewport.getWidth() / 2, 0));
        Ui.space(calendar, 12);
        LinearLayout legend = new LinearLayout(this);
        legend.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        legend.addView(Ui.text(this, "Less  ", 14, Ui.MUTED));
        for (int color : COLORS) {
            View sample = new View(this);
            sample.setBackground(Ui.surface(this, color, Ui.BG, 4));
            legend.addView(sample, Ui.dp(this, 12), Ui.dp(this, 12));
        }
        legend.addView(Ui.text(this, "  4+", 14, Ui.MUTED));
        calendar.addView(legend);
        Ui.space(page, 24);
        detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(selectedDate);
        Ui.space(page, 10);
        page.addView(detail);
        Ui.space(page, 16);
        page.addView(Ui.text(this, "Tap a day for details. Swipe to see earlier weeks.", 16, Ui.MUTED));
        Ui.space(page, 24);
        Button clear = Ui.button(this, "⋮", false);
        clear.setBackground(Ui.ripple(this));
        clear.setTextSize(24);
        clear.setContentDescription("History options");
        View.OnClickListener clearListener = v -> new AlertDialog.Builder(this).setTitle("Clear movement history?")
                .setMessage("This permanently removes your activity and streaks on this phone.")
                .setNegativeButton("Cancel", null).setPositiveButton("Clear", (d, i) -> {
                    habits.clear();
                    recreate();
                }).show();
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setItems(new String[]{"Clear history"},
                (dialog, indexToClear) -> clearListener.onClick(v)).show());
        nav.addView(clear, Ui.dp(this, 48), -2);
        setContentView(scroll);
    }

    private void paint(View view, LocalDate day, boolean selected) {
        int color = COLORS[Math.min(4, habits.total(day))];
        view.setBackground(new android.graphics.drawable.InsetDrawable(
                Ui.surface(this, color, selected ? Ui.WHITE : color, 5), Ui.dp(this, 2)));
    }

    private void select(View square, LocalDate day) {
        if (selection != null) paint(selection, selected, false);
        selection = square;
        selected = day;
        paint(square, day, true);
        selectedDate.setText(day.format(date).toUpperCase(Locale.getDefault()));
        detail.setText(habits.summary(day));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putLong("day", selected.toEpochDay());
        super.onSaveInstanceState(out);
    }
}
