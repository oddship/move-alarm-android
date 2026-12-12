package net.oddship.movealarm;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AssistantInput {
    private static final Pattern CLOCK = Pattern.compile("([01][0-9]|2[0-3]):([0-5][0-9]) +([01]{7}) +(PUSH_UP|JACK|DANCE) +([1-9][0-9]{0,2})");
    record Alarm(int hour, int minute, int repeat, String exercise, int goal) {}

    static Alarm parseAlarm(String text) {
        Matcher match = CLOCK.matcher(text);
        if (!match.matches()) return null;
        int days = 0;
        for (int i = 0; i < 7; i++) if (match.group(3).charAt(i) == '1') days |= 1 << i;
        int goal = Integer.parseInt(match.group(5));
        if (goal > ("DANCE".equals(match.group(4)) ? 120 : 50)) return null;
        return new Alarm(Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                days, match.group(4), goal);
    }

    static int[] order(String text) {
        if (!text.matches("[1-7]( +[1-7]){4}")) return null;
        String[] ids = text.split(" +");
        int[] result = {0, 1, 2, 3, 4, 5, 6};
        boolean[] used = new boolean[8];
        for (int i = 0; i < ids.length; i++) {
            int id = Integer.parseInt(ids[i]);
            if (used[id]) return null;
            used[id] = true;
            result[i + 1] = id == 6 ? 8 : id;
        }
        return result;
    }
}
