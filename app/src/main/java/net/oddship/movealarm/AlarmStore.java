package net.oddship.movealarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class AlarmStore {
    static final String FIRE = "net.oddship.movealarm.FIRE";
    static final String WHEN = "when";
    static final String ID = "alarmId";
    static final String SESSION = "session";
    static final String PRACTICE = "practice";
    static final String EXERCISE = "exercise";
    static final String GOAL = "goal";

    static final int WEEKDAYS = 0b0011111;
    static final int WEEKENDS = 0b1100000;
    static final int EVERY_DAY = WEEKDAYS | WEEKENDS;

    static int dayBit(DayOfWeek day) { return 1 << (day.getValue() - 1); }

    record Plan(String id, int hour, int minute, Exercise exercise, int goal, int repeatDays,
                long when, String audio, String audioName, String name, String description, boolean vibrate) {
        Plan {
            repeatDays &= EVERY_DAY;
        }

        static Plan draft() {
            return new Plan(UUID.randomUUID().toString(), 7, 0, Exercise.PUSH_UP, 5, EVERY_DAY,
                    0, "", "", "", "", false);
        }

        boolean repeats() { return repeatDays != 0; }

        long nextTime() { return nextTime(ZonedDateTime.now()); }

        long nextTime(ZonedDateTime now) {
            return AlarmTimes.next(hour, minute, repeatDays, now);
        }

        Plan withTime(long time) {
            return new Plan(id, hour, minute, exercise, goal, repeatDays, time,
                    audio, audioName, name, description, vibrate);
        }

        Plan withClock(int hour, int minute) {
            return new Plan(id, hour, minute, exercise, goal, repeatDays, when,
                    audio, audioName, name, description, vibrate);
        }

        Plan withRepeatDays(int repeatDays) {
            return new Plan(id, hour, minute, exercise, goal, repeatDays, when,
                    audio, audioName, name, description, vibrate);
        }

        Plan withChallenge(Exercise exercise, int goal) {
            return new Plan(id, hour, minute, exercise, goal, repeatDays, when,
                    audio, audioName, name, description, vibrate);
        }

        Plan withAudio(String audio, String audioName) {
            return new Plan(id, hour, minute, exercise, goal, repeatDays, when,
                    audio, audioName, name, description, vibrate);
        }

        Plan withDetails(String name, String description) {
            return new Plan(id, hour, minute, exercise, goal, repeatDays, when,
                    audio, audioName, name, description, vibrate);
        }

        Plan withVibration(boolean vibrate) {
            return new Plan(id, hour, minute, exercise, goal, repeatDays, when,
                    audio, audioName, name, description, vibrate);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put(ID, id).put("hour", hour).put("minute", minute)
                    .put(EXERCISE, exercise.name()).put(GOAL, goal).put("repeatDays", repeatDays)
                    .put(WHEN, when).put("audio", audio).put("audioName", audioName)
                    .put("name", name).put("description", description).put("vibrate", vibrate);
        }

        static Plan read(JSONObject data) throws JSONException {
            int repeatDays = data.optInt("repeatDays", data.optBoolean("daily") ? EVERY_DAY : 0);
            return new Plan(data.getString(ID), data.getInt("hour"), data.getInt("minute"),
                    Exercise.parse(data.getString(EXERCISE)), data.getInt(GOAL), repeatDays,
                    data.getLong(WHEN), data.optString("audio"), data.optString("audioName"),
                    data.optString("name"), data.optString("description"), data.optBoolean("vibrate"));
        }
    }

    record Ringing(long token, long started, long elapsedStart, Plan plan) {
        Ringing start() {
            return new Ringing(token, System.currentTimeMillis(), SystemClock.elapsedRealtime(), plan);
        }

        long ageMillis() {
            if (elapsedStart >= 0) return Math.max(0, SystemClock.elapsedRealtime() - elapsedStart);
            return Math.max(0, System.currentTimeMillis() - started);
        }

        JSONObject json() throws JSONException {
            return new JSONObject().put(SESSION, token).put("started", started)
                    .put("elapsedStart", elapsedStart).put("plan", plan.json());
        }

        static Ringing read(JSONObject data) throws JSONException {
            return new Ringing(data.getLong(SESSION), data.getLong("started"),
                    data.optLong("elapsedStart", -1), Plan.read(data.getJSONObject("plan")));
        }
    }

    private static final String ALARMS = "alarms";
    private static final String QUEUE = "queue";
    final Context context;
    private final AlarmManager manager;
    final SharedPreferences prefs;
    private final SharedPreferences schedule;
    static final String TEST = "test-30s";

    static boolean unlocked(Context context) {
        return context.getSystemService(android.os.UserManager.class).isUserUnlocked();
    }

    // Only timing, challenge parameters and vibration are needed before first unlock.
    private Plan minimal(Plan plan) {
        return plan.withDetails("", "").withAudio("", "");
    }

    private Plan details(Plan plan) {
        if (prefs == schedule) return plan;
        String raw = prefs.getString("details." + plan.id(), null);
        if (raw == null) return plan;
        try {
            Plan saved = Plan.read(new JSONObject(raw));
            return plan.withDetails(saved.name(), saved.description()).withAudio(saved.audio(), saved.audioName());
        } catch (JSONException invalid) { return plan; }
    }


    AlarmStore(Context context) {
        this.context = context;
        manager = context.getSystemService(AlarmManager.class);
        schedule = context.createDeviceProtectedStorageContext().getSharedPreferences("schedule", Context.MODE_PRIVATE);
        prefs = unlocked(context) ? context.getSharedPreferences("alarm", Context.MODE_PRIVATE) : schedule;
    }

    void migrate() {
        if (schedule.contains(ALARMS) || !unlocked(context)) return;
        if (prefs.contains(ALARMS)) {
            List<Plan> migrated = new ArrayList<>();
            try {
                JSONArray rows = new JSONArray(prefs.getString(ALARMS, "[]"));
                for (int i = 0; i < rows.length(); i++) migrated.add(Plan.read(rows.getJSONObject(i)));
            } catch (JSONException invalid) {
                android.util.Log.w("MoveAlarm", "Cannot migrate schedules", invalid);
                return;
            }
            // An update stops the old service. Surface interrupted alarms without
            // replaying stale audio, and never migrate the disposable test slot.
            try {
                JSONArray queue = new JSONArray(prefs.getString(QUEUE, "[]"));
                for (int i = 0; i < queue.length(); i++) {
                    try { missed(Ringing.read(queue.getJSONObject(i)).plan()); }
                    catch (JSONException invalid) { android.util.Log.w("MoveAlarm", "Invalid queued alarm", invalid); }
                }
            } catch (JSONException invalid) { android.util.Log.w("MoveAlarm", "Unreadable queue", invalid); }
            migrated.removeIf(plan -> TEST.equals(plan.id()));
            writePlans(migrated);
            prefs.edit().remove(ALARMS).remove(QUEUE).apply();
            return;
        }
        long previous = prefs.getLong(WHEN, 0);
        List<Plan> plans = new ArrayList<>();
        if (prefs.contains("hour")) {
            Exercise exercise = Exercise.parse(prefs.getString(EXERCISE, null));
            Plan plan = new Plan("original", prefs.getInt("hour", 7), prefs.getInt("minute", 0),
                    exercise, prefs.getInt(GOAL, exercise.defaultGoal), prefs.getBoolean("daily", true) ? EVERY_DAY : 0,
                    previous, "", "", "", "", false);
            if (previous != 0) {
                Intent old = new Intent(context, AlarmReceiver.class).setAction(FIRE)
                        .setData(Uri.parse("movealarm://fire/" + previous)).putExtra(WHEN, previous);
                PendingIntent pending = PendingIntent.getBroadcast(context, 0, old,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
                if (pending != null) manager.cancel(pending);
                if (previous <= System.currentTimeMillis() && plan.repeats()) plan = plan.withTime(plan.nextTime());
                if (plan.when() > System.currentTimeMillis()) register(plan);
                else plan = plan.withTime(0);
            }
            plans.add(plan);
        }
        writePlans(plans);
    }

    List<Plan> plans() {
        List<Plan> result = new ArrayList<>();
        JSONArray array = array(ALARMS);
        for (int i = 0; i < array.length(); i++) {
            try { result.add(details(Plan.read(array.getJSONObject(i)))); }
            catch (JSONException malformed) { android.util.Log.w("MoveAlarm", "Invalid alarm row", malformed); }
        }
        result.sort(Comparator.comparingInt(plan -> plan.hour() * 60 + plan.minute()));
        return result;
    }

    Plan find(String id) {
        for (Plan plan : plans()) if (plan.id().equals(id)) return plan;
        return null;
    }

    boolean canSchedule() {
        return android.os.Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms();
    }

    boolean save(Plan draft, boolean enabled) {
        boolean saved = replace(draft.withTime(enabled ? draft.nextTime() : 0));
        if (saved) schedule.edit().remove("skip." + draft.id()).commit();
        return saved;
    }

    boolean skip(Plan plan, boolean undo) {
        Plan current = find(plan.id());
        if (current == null || current.when() != plan.when() || !current.repeats()
                || current.when() <= System.currentTimeMillis()) return false;
        long target = undo ? current.nextTime() : current.nextTime(java.time.Instant.ofEpochMilli(current.when())
                .atZone(java.time.ZoneId.systemDefault()));
        if (!replace(current.withTime(target))) return false;
        schedule.edit().putLong("skip." + current.id(), undo ? 0 : current.when()).commit();
        return true;
    }

    boolean skipping(Plan plan) {
        return schedule.getLong("skip." + plan.id(), 0) > System.currentTimeMillis();
    }

    boolean test(Plan source) {
        long when = System.currentTimeMillis() + 30_000;
        LocalTime time = java.time.Instant.ofEpochMilli(when).atZone(java.time.ZoneId.systemDefault()).toLocalTime();
        return replace(new Plan(TEST, time.getHour(), time.getMinute(), source.exercise(), source.goal(),
                0, when, source.audio(), source.audioName(), "Test alarm", "", source.vibrate()));
    }

    private boolean replace(Plan next) {
        Plan previous = find(next.id());
        if (next.when() != 0 && !register(next)) return false;
        update(next);
        if (previous != null && previous.when() != next.when()) cancel(previous);
        return true;
    }

    void delete(Plan plan) {
        Plan current = find(plan.id());
        if (current == null) return;
        List<Plan> plans = plans();
        plans.removeIf(item -> item.id().equals(plan.id()));
        writePlans(plans);
        cancel(current);
        schedule.edit().remove("skip." + plan.id()).apply();
        if (unlocked(context)) prefs.edit().remove("details." + plan.id()).apply();
    }

    void restore(boolean timeChanged, boolean afterBoot) {
        if (afterBoot) {
            for (Ringing old : rings()) missed(old.plan());
            schedule.edit().remove(QUEUE).commit();
        }
        long now = System.currentTimeMillis();
        for (Plan plan : plans()) {
            if (plan.when() == 0) {
                if (afterBoot && TEST.equals(plan.id())) delete(plan);
                continue;
            }
            if (TEST.equals(plan.id())) {
                if (afterBoot || plan.when() <= now) delete(plan);
                else register(plan);
                continue;
            }
            if (plan.when() <= now) missed(plan);
            if (!plan.repeats() && plan.when() <= now) {
                save(plan, false);
            } else if (timeChanged || plan.when() <= now) {
                if (canSchedule()) {
                    if (skipping(plan)) {
                        long first = plan.nextTime();
                        if (replace(plan.withTime(plan.nextTime(java.time.Instant.ofEpochMilli(first)
                                .atZone(java.time.ZoneId.systemDefault()))))) {
                            schedule.edit().putLong("skip." + plan.id(), first).commit();
                        }
                    } else save(plan, true);
                }
            } else {
                register(plan);
            }
        }
    }

    boolean fire(String id, long when) {
        Plan current = find(id);
        if (current == null || when == 0 || current.when() != when) return false;
        if (!current.repeats() || !save(current, true)) save(current, false);

        List<Ringing> queue = rings();
        long now = System.currentTimeMillis();
        long token = Math.max(now, schedule.getLong("lastToken", 0) + 1);
        Ringing ringing = new Ringing(token, 0, -1, current);
        queue.add(queue.isEmpty() ? ringing.start() : ringing);
        schedule.edit().putLong("lastToken", token).commit();
        writeRings(queue);
        return true;
    }

    void missed(Plan plan) {
        if (TEST.equals(plan.id())) return;
        schedule.edit().putLong("missed." + plan.when(), plan.when()).commit();
        List<Long> times = missedTimes();
        for (int i = 10; i < times.size(); i++) acknowledge(times.get(i));
    }

    List<Long> missedTimes() {
        List<Long> times = new ArrayList<>();
        for (String key : schedule.getAll().keySet()) {
            if (key.startsWith("missed.")) times.add(schedule.getLong(key, 0));
        }
        times.sort(Comparator.reverseOrder());
        return times;
    }

    void acknowledge(long time) { schedule.edit().remove("missed." + time).apply(); }

    Ringing active() {
        List<Ringing> queue = rings();
        return queue.isEmpty() ? null : queue.get(0);
    }

    Ringing finish(long token) {
        List<Ringing> queue = rings();
        if (queue.isEmpty()) return null;
        if (queue.get(0).token() != token) return queue.get(0);
        Ringing finished = queue.remove(0);
        if (TEST.equals(finished.plan().id())) delete(finished.plan());
        if (!queue.isEmpty()) {
            queue.set(0, queue.get(0).start());
        }
        writeRings(queue);
        return queue.isEmpty() ? null : queue.get(0);
    }

    private List<Ringing> rings() {
        List<Ringing> result = new ArrayList<>();
        JSONArray array = array(QUEUE);
        for (int i = 0; i < array.length(); i++) {
            try { Ringing row = Ringing.read(array.getJSONObject(i));
                result.add(new Ringing(row.token(), row.started(), row.elapsedStart(), details(row.plan()))); }
            catch (JSONException malformed) { android.util.Log.w("MoveAlarm", "Invalid alarm session", malformed); }
        }
        return result;
    }

    private JSONArray array(String key) {
        try { return new JSONArray(schedule.getString(key, "[]")); }
        catch (JSONException malformed) { return new JSONArray(); }
    }

    private void update(Plan plan) {
        List<Plan> plans = plans();
        plans.removeIf(item -> item.id().equals(plan.id()));
        plans.add(plan);
        writePlans(plans);
    }

    private void writePlans(List<Plan> plans) {
        JSONArray data = new JSONArray();
        try {
            SharedPreferences.Editor privateData = prefs == schedule ? null : prefs.edit();
            for (Plan plan : plans) {
                data.put(minimal(plan).json());
                if (privateData != null) privateData.putString("details." + plan.id(), plan.json().toString());
            }
            if (privateData != null) privateData.commit();
        }
        catch (JSONException impossible) { throw new IllegalStateException(impossible); }
        schedule.edit().putString(ALARMS, data.toString()).commit();
    }

    private void writeRings(List<Ringing> queue) {
        JSONArray data = new JSONArray();
        try { for (Ringing ringing : queue) data.put(
                new Ringing(ringing.token(), ringing.started(), ringing.elapsedStart(), minimal(ringing.plan())).json()); }
        catch (JSONException impossible) { throw new IllegalStateException(impossible); }
        schedule.edit().putString(QUEUE, data.toString()).commit();
    }

    private boolean register(Plan plan) {
        if (!canSchedule()) return false;
        PendingIntent show = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        try {
            manager.setAlarmClock(new AlarmManager.AlarmClockInfo(plan.when(), show),
                    operation(plan, PendingIntent.FLAG_IMMUTABLE));
            return true;
        } catch (SecurityException denied) {
            return false;
        }
    }

    private void cancel(Plan plan) {
        if (plan.when() == 0) return;
        PendingIntent pending = operation(plan, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
        if (pending != null) manager.cancel(pending);
    }

    private PendingIntent operation(Plan plan, int flags) {
        Intent intent = new Intent(context, AlarmReceiver.class).setAction(FIRE)
                .setData(Uri.parse("movealarm://fire/" + plan.id() + "/" + plan.when()))
                .putExtra(ID, plan.id()).putExtra(WHEN, plan.when());
        return PendingIntent.getBroadcast(context, 0, intent, flags);
    }
}
