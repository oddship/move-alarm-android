package net.oddship.movealarm;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

final class AlarmTimes {
    static long next(int hour, int minute, int repeatDays, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalTime time = LocalTime.of(hour, minute);
        for (int offset = 0; offset <= 7; offset++) {
            LocalDate date = today.plusDays(offset);
            if (repeatDays != 0 && (repeatDays & (1 << (date.getDayOfWeek().getValue() - 1))) == 0) continue;
            ZonedDateTime candidate = date.atTime(time).atZone(now.getZone());
            if (candidate.isAfter(now)) return candidate.toInstant().toEpochMilli();
        }
        throw new IllegalStateException("No upcoming alarm day");
    }
}
