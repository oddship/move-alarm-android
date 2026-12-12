#!/usr/bin/env bash
set -euo pipefail
if [[ "$1" == build ]]; then
  # Build a disposable debug variant with sample data. No fixture in release sources.
  test ! -e app/src/debug
  mkdir -p app/src/debug/java
  trap 'rm -f app/src/debug/AndroidManifest.xml app/src/debug/java/CaptureActivity.java; rmdir app/src/debug/java app/src/debug' EXIT
  cat >app/src/debug/AndroidManifest.xml <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
 <application><activity android:name=".CaptureActivity" android:exported="true"/></application>
</manifest>
XML
  cat >app/src/debug/java/CaptureActivity.java <<'JAVA'
package net.oddship.movealarm;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import java.time.LocalDate;
public final class CaptureActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String screen = getIntent().getStringExtra("screen");
        if ("upgrade".equals(screen)) {
            try { verifyUpgrade(); }
            catch (Exception e) { throw new AssertionError(e); }
            return;
        }
        Class<?> activity = RoutineActivity.class;
        if ("practice".equals(screen)) {
            startActivity(new Intent(this, ChallengeActivity.class).putExtra(AlarmStore.PRACTICE, true)
                    .putExtra(AlarmStore.EXERCISE, Exercise.PUSH_UP.name()));
            finish();
            return;
        }
        if ("mirror".equals(screen)) {
            CameraCoach.play(this, "103420");
            finish();
            return;
        }
        if ("coach".equals(screen)) {
            CameraCoach.open(this);
            return;
        }
        if ("assistant".equals(screen) || "input".equals(screen)) {
            android.widget.LinearLayout page = Ui.column(this);
            page.setPadding(48, 100, 48, 48);
            page.addView(Ui.text(this, "Move Alarm", 30, Ui.WHITE));
            page.addView(Ui.text(this, "Menu preview · simulated availability", 16, Ui.MUTED));
            setContentView(page);
            MorningAssistant helper = new MorningAssistant(this);
            if ("input".equals(screen)) helper.briefing();
            else helper.menu(plan -> {});
            return;
        }
        if ("editor".equals(screen) || "setup".equals(screen)) activity = MainActivity.class;
        if ("home".equals(screen)) {
            AlarmStore store = new AlarmStore(this);
            store.migrate();
            for (AlarmStore.Plan old : store.plans()) store.delete(old);
            store.save(AlarmStore.Plan.draft().withClock(7, 30).withRepeatDays(31)
                    .withDetails("Morning stretch", "").withChallenge(Exercise.JACK, 10), true);
            activity = MainActivity.class;
        }
        if ("history".equals(screen)) {
            android.content.SharedPreferences.Editor sample = getSharedPreferences("movement", 0).edit();
            java.util.Random rng = new java.util.Random(7);
            for (int i = 0; i < 110; i++) {
                String day = LocalDate.now().minusDays(i) + "/";
                if (i == 6 || (i > 6 && rng.nextInt(4) == 0)) continue;
                sample.putInt(day + "JACK", 1);
                if (i == 0 || rng.nextBoolean()) sample.putInt(day + "routine", 1);
                if (i > 0 && rng.nextInt(4) == 0) sample.putInt(day + "DANCE", 1);
            }
            sample.apply();
            activity = HabitActivity.class;
        }
        startActivity(new Intent(this, activity));
        finish();
    }

    // Disposable install only. Seed the v1.1.9 credential-protected format.
    private void verifyUpgrade() throws Exception {
        AlarmStore.Plan plan = AlarmStore.Plan.draft().withClock(6, 45).withRepeatDays(31)
                .withDetails("private-label", "private-note").withAudio("content://private-uri", "private-title")
                .withVibration(true).withTime(0);
        long due = System.currentTimeMillis() - 15000;
        AlarmStore.Ringing first = new AlarmStore.Ringing(10, due, 0, plan.withTime(due));
        AlarmStore.Ringing second = new AlarmStore.Ringing(11, 0, -1, plan.withTime(due + 1000));
        getSharedPreferences("alarm", 0).edit()
                .putString("alarms", new org.json.JSONArray().put(plan.json()).toString())
                .putString("queue", new org.json.JSONArray().put(first.json()).put(second.json()).toString()).commit();
        AlarmStore store = new AlarmStore(this);
        store.migrate();
        store.migrate();
        String direct = createDeviceProtectedStorageContext().getSharedPreferences("schedule", 0).getAll().toString();
        if (!plan.equals(store.find(plan.id())) || direct.contains("private-") || store.active() != null
                || !store.missedTimes().equals(java.util.Arrays.asList(due + 1000, due)))
            throw new AssertionError("Upgrade did not preserve private data and interrupted alarms");
        if (!store.save(plan, true)) throw new AssertionError("Could not register migrated alarm");
        AlarmStore.Plan next = store.find(plan.id());
        if (!store.skip(next, false) || store.find(plan.id()).when() <= next.when()
                || !store.skip(store.find(plan.id()), true) || store.find(plan.id()).when() != next.when())
            throw new AssertionError("Skip and undo failed");
        store.delete(plan);
        getFilesDir().mkdirs();
        new java.io.File(getFilesDir(), "upgrade-ok").createNewFile();
        finish();
    }
}
JAVA
  sudo apt-get update -qq && sudo apt-get install -y imagemagick
  ./gradlew :app:assembleDebug
  exit
fi
[[ "$1" == capture ]]
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell appops set net.oddship.movealarm SCHEDULE_EXACT_ALARM allow
adb shell am start -W -S -n net.oddship.movealarm/.CaptureActivity --es screen upgrade
adb shell run-as net.oddship.movealarm ls files/upgrade-ok || {
  adb logcat -d -b crash
  exit 1
}
mkdir -p captures
for size in regular compact; do
  prefix=""
  if [[ "$size" == compact ]]; then
    prefix=compact-
    adb shell wm size 960x1800
    adb shell wm density 480
    adb shell settings put system font_scale 1.35
    sleep 2
  fi
  adb shell pm clear net.oddship.movealarm
  adb shell appops set net.oddship.movealarm SCHEDULE_EXACT_ALARM allow
  adb shell pm grant net.oddship.movealarm android.permission.POST_NOTIFICATIONS
for screen in setup history routine home editor assistant mirror coach input practice; do
  adb shell am start -W -S -n net.oddship.movealarm/.CaptureActivity --es screen "$screen"
  sleep 2
  if [[ "$screen" == editor || "$screen" == setup ]]; then
    adb shell uiautomator dump /sdcard/controls.xml
    adb exec-out cat /sdcard/controls.xml > /tmp/controls.xml
    read -r x y < <(python3 - "$screen" <<'PYTHON'
import sys, re, xml.etree.ElementTree as ET
target = 'Add alarm' if sys.argv[1] == 'editor' else 'Get started'
for el in ET.parse('/tmp/controls.xml').iter('node'):
    if target in [el.get('text'), el.get('content-desc')]:
        a,b,c,d = map(int,re.findall(r'\d+',el.get('bounds')))
        print((a+c)//2,(b+d)//2)
        break
PYTHON
)
    adb shell input tap "$x" "$y"
    sleep 1
  fi
  if [[ "$screen" == input ]]; then
    adb shell input text "Walk%sat%s7am"
    adb shell uiautomator dump /sdcard/form.xml
    adb shell cat /sdcard/form.xml | grep -qi "Walk at 7am"
  fi
  adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' || true
  adb exec-out screencap -p >"captures/$screen.png"
  convert "captures/$screen.png" -resize 640x -quality 88 "captures/$prefix$screen.webp"
done
done
adb shell wm size reset
adb shell wm density reset
adb shell settings put system font_scale 1.0
