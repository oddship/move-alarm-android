package net.oddship.movealarm;

import java.time.LocalDate;
import java.util.function.Predicate;

final class HabitDays {
    static LocalDate first(LocalDate today) {
        return today.minusDays(today.getDayOfWeek().getValue() - 1L).minusWeeks(52);
    }

    record Stats(int days, int current, int best) {}
    static Stats stats(LocalDate today, Predicate<LocalDate> active) {
        int count = 0, streak = 0, best = 0;
        for (LocalDate date = first(today); !date.isAfter(today); date = date.plusDays(1)) {
            if (active.test(date)) {
                count++;
                best = Math.max(best, ++streak);
            } else if (!date.equals(today)) streak = 0;
        }
        return new Stats(count, streak, best);
    }
}
