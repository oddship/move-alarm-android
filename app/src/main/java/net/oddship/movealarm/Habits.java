package net.oddship.movealarm;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;

final class Habits {
    private final SharedPreferences data;
    Habits(Context context) { data = context.getSharedPreferences("movement", Context.MODE_PRIVATE); }

    void complete(String kind) {
        LocalDate today = LocalDate.now();
        String key = today + "/" + kind;
        SharedPreferences.Editor edit = data.edit().putInt(key, data.getInt(key, 0) + 1);
        String first = HabitDays.first(today).toString();
        for (String old : data.getAll().keySet()) if (old.compareTo(first) < 0) edit.remove(old);
        edit.apply();
    }

    void clear() { data.edit().clear().apply(); }

    int count(LocalDate day, String kind) { return data.getInt(day + "/" + kind, 0); }

    int total(LocalDate day) {
        int n = count(day, "routine");
        for (Exercise ex : Exercise.values()) n += count(day, ex.name());
        return n;
    }

    String summary(LocalDate day) {
        java.util.StringJoiner lines = new java.util.StringJoiner(" · ");
        for (Exercise ex : Exercise.values()) {
            int n = count(day, ex.name());
            if (n > 0) lines.add(ex.title + " × " + n);
        }
        int routines = count(day, "routine");
        if (routines > 0) lines.add("Routine × " + routines);
        return lines.length() == 0 ? "No completions" : lines.toString();
    }

    String recent() {
        LocalDate today = LocalDate.now();
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < 7; i++) result.append(i).append(" days ago: ")
                .append(summary(today.minusDays(i))).append('\n');
        return result.toString();
    }
}
