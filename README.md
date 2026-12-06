# Move Alarm

Move Alarm is an Android 8.0+ alarm clock that uses the front camera to count exercise. Install the updated APK over the previous APK to migrate the existing alarm into the alarm list.

[Documentation](https://oddship.github.io/move-alarm-android/) · [GitHub Releases](../../releases)

## Demo

<p align="center">
  <img src="docs/_static/screenshots/alarms.png" width="246" alt="Move Alarm listing three sample alarms with individual switches">
  <img src="docs/_static/screenshots/editor.png" width="246" alt="The alarm editor showing time, exercise, target, and sound options">
</p>

Screenshots captured on an Android emulator with sample alarms.

## Set and test an alarm

- On the alarm list, **Add alarm** opens the editor. Tap an existing time to edit it, or use its switch to enable or disable it. Each alarm can ring once or repeat daily.
- In the editor, set the time, challenge, target, and sound. Use **Practice** to check framing before arming. **Choose audio file** lets you pick a file available through Android's document picker. The built-in tone starts immediately and continues if the file is unavailable. A selected track loops at alarm volume while the challenge is active.
- Allow **Alarms & reminders** and notifications when prompted. On supported Android versions, enable full-screen alerts to have the challenge open from the lock screen. You can also tap the ringing notification.
- Tap **Start camera**. The full-screen preview shows a large counter and exercise cue. **Pose overlay** switches the confidence-filtered joint markers and lines on or off. This preference carries over between practice and alarm challenges.
- Reach the target to silence the alarm. **Alarm help** offers an emergency stop. Hold for five seconds and release, or type `STOP` and confirm. Ringing times out after ten minutes. Simultaneous alarms queue, with each alarm keeping its own challenge and sound.

| Challenge | Camera setup |
| --- | --- |
| Push-ups | Put the phone low in front of your head, or low to one side. For a frontal view keep both arms in frame. For a side view keep the near shoulder, arm, hip, and ankle visible. |
| Jumping jacks | Face the camera and step back until both feet and both hands fit at the widest point. |
| Dance | Face the camera and keep shoulders, hips and wrists in view. The movement timer pauses when you stop moving. |

The interface uses Oddship's Doordarshan dark palette with a large amber count, dark control surfaces, and native Material controls. CameraX and the bundled ML Kit model run locally. Camera frames are neither stored nor uploaded.

Spotify playback as an alarm requires Spotify's written approval under its Developer Policy. Custom alarm audio in this build uses files chosen through the Android document picker.

## Check on your phone

Run Practice once for each push-up angle and try toggling the overlay. Set a near-term alarm, lock the phone, check that the chosen sound plays, and complete the challenge. After reboot, the app restores future alarms after the phone is unlocked.

## Download and release

Download a tagged APK from [GitHub Releases](../../releases). See the [release guide](docs/RELEASE.md) for version bumps, tags, and signing.

## Build

Open the project in Android Studio with Android SDK 35 and JDK 17 or newer. Alternatively, set `ANDROID_HOME` and run `./gradlew :app:assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## License

Move Alarm is available under the [MIT License](LICENSE).
