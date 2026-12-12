package net.oddship.movealarm;

import java.time.ZonedDateTime;
import java.time.Instant;

public class TimingTest {
    public static void main(String[] args) {
        ZonedDateTime friday = ZonedDateTime.parse("2026-12-11T06:00+05:30[Asia/Kolkata]");
        long first = AlarmTimes.next(7, 0, 31, friday);
        ZonedDateTime due = Instant.ofEpochMilli(first).atZone(friday.getZone());
        assert due.equals(friday.plusHours(1));
        assert AlarmTimes.next(7, 0, 31, due) == due.plusDays(3).toInstant().toEpochMilli();
        assert AlarmTimes.next(7, 0, 16, due) == due.plusWeeks(1).toInstant().toEpochMilli();
        assert AlarmTimes.next(7, 0, 0, due) == due.plusDays(1).toInstant().toEpochMilli();
        ZonedDateTime beforeDst = ZonedDateTime.parse("2026-03-07T07:00-05:00[America/New_York]");
        assert AlarmTimes.next(7, 0, 127, beforeDst) == beforeDst.plusDays(1).toInstant().toEpochMilli();
        for (int i = 0; i < 7; i++) {
            long start = i * 60000L;
            assert MorningRoutine.at(start).index() == i;
            assert MorningRoutine.at(start).remaining() == 45;
            assert !MorningRoutine.at(start + 44999).resting();
            assert MorningRoutine.at(start + 45000).resting();
            assert MorningRoutine.at(start + 45000).remaining() == 15;
            assert MorningRoutine.at(start + 59999).remaining() == 1;
        }
        assert MorningRoutine.at(420000) == null;
        assert MorningRoutine.at(421000) == null;
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 12);
        assert HabitDays.first(today).getDayOfWeek().getValue() == 1;
        assert HabitDays.stats(today, day -> false).days() == 0;
        assert HabitDays.stats(today, day -> day.isBefore(today)).current() == 369;
        assert HabitDays.stats(today, day -> !day.isBefore(today.minusDays(2))).current() == 3;
        assert HabitDays.stats(today, day -> day.isBefore(today.minusDays(1))).current() == 0;
        assert HabitDays.stats(today, day -> day.equals(today)).best() == 1;
        System.out.println("Timing checks passed");
    }
}
