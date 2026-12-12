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
        for (int id = 0; id < MorningRoutine.MOVES.length; id++) {
            MorningRoutine.Tracker tracker = new MorningRoutine.Tracker();
            assert !tracker.active(0);
            assert !tracker.update(id, 0, 0, .4f, 0, 0, 0);
            assert !tracker.update(id, 300, .4f, 2, .5f, 2, 2);
            assert tracker.update(id, 400, .4f, 2, .5f, 2, 2);
            assert !tracker.update(id, 900, .4f, 2, .5f, 2, 2);
            assert tracker.active(1000) && !tracker.active(4900);
            tracker.reset();
            assert !tracker.update(id, 5000, .4f, 2, .5f, 2, 2);
            assert !tracker.update(id, 5100, .4f, 2, .5f, 2, 2);
        }
        int[] reps = {4, 3, 5, 6, 1, 2, 7};
        assert MorningRoutine.earnsCredit(420000, false, false, reps);
        assert !MorningRoutine.earnsCredit(419999, false, false, reps);
        assert !MorningRoutine.earnsCredit(420000, true, false, reps);
        assert !MorningRoutine.earnsCredit(420000, false, true, reps);
        reps[2] = 0;
        assert !MorningRoutine.earnsCredit(420000, false, false, reps);
        assert MorningRoutine.at(420000) == null;
        assert MorningRoutine.at(421000) == null;
        assert !MorningRoutine.at(60000).resting();
        MorningRoutine.Tracker jack = new MorningRoutine.Tracker();
        jack.update(4, 0, 0, .4f, 0, 0, 0);
        for (int t = 100; t <= 900; t += 100) {
            assert !jack.update(4, t, 0, 1.5f, 0, .1f, .1f);
            assert !jack.update(4, t, 0, .4f, 0, 1.3f, 1.3f);
        }
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 12);
        assert HabitDays.first(today).getDayOfWeek().getValue() == 1;
        assert HabitDays.stats(today, day -> false).days() == 0;
        assert HabitDays.stats(today, day -> day.isBefore(today)).current() == 369;
        assert HabitDays.stats(today, day -> !day.isBefore(today.minusDays(2))).current() == 3;
        assert HabitDays.stats(today, day -> day.isBefore(today.minusDays(1))).current() == 0;
        assert HabitDays.stats(today, day -> day.equals(today)).best() == 1;
        assert AssistantInput.parseAlarm("07:00 1111100 JACK 10").repeat() == 31;
        assert AssistantInput.parseAlarm("23:59 0000011 DANCE 120").repeat() == 96;
        for (String bad : new String[]{"24:05 1111100 JACK 10", "text", "10:00 0000000 JACK 51",
                "12:60 1111111 DANCE 10", "02:00 0000000 OTHER 10", "07:00 0000000 PUSH_UP 0"})
            assert AssistantInput.parseAlarm(bad) == null;
        assert AssistantInput.order("1 1 3 4 5") == null;
        assert AssistantInput.order("1 2 3 4 8") == null;
        int[] plan = AssistantInput.order("6 3 1 7 4");
        assert plan.length == 7 && plan[0] == 0 && plan[6] == 6;
        for (int move : plan) assert move >= 0 && move < MorningRoutine.MOVES.length;
        for (int i = 0; i < 100; i++) assert PoseRound.valid(PoseRound.shuffle());
        assert !PoseRound.valid("001234") && !PoseRound.valid("123450");
        assert PoseRound.detect(100,100,200,100,90,0,210,0) == 0;
        assert PoseRound.detect(200,100,100,100,280,100,20,100) == 1;
        assert PoseRound.detect(200,100,100,100,210,20,90,200) == 3;
        PoseRound game = new PoseRound("012340", 0);
        game.accept(0, 0); game.accept(0, 700); game.accept(-1, 850);
        assert game.count == 0;
        for (int i = 0; i < 6; i++) {
            int pose = game.target();
            for (int n = 0; n <= 600; n += 100) game.accept(pose, 1000L * (i + 1) + n);
            assert game.count == i + 1;
        }
        System.out.println("Timing checks passed");
    }
}
