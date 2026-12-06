# Move Alarm

Move Alarm is a simple, free and open-source alarm for Android 8.0 and later. It has no ads, and you stop it by doing push-ups, jumping jacks, or dance.

[Documentation](https://oddship.github.io/move-alarm-android/) · [GitHub Releases](../../releases)

## Demo

<p>
  <a href="https://oddship.github.io/move-alarm-android/demo/"><img src="docs/_static/screenshots/alarms.webp" width="220" alt="Three sample alarms with their own challenges and switches"></a>
  <a href="https://oddship.github.io/move-alarm-android/demo/"><img src="docs/_static/screenshots/editor.webp" width="220" alt="Alarm editor showing the wake-up challenge, target, and Practice options"></a>
  <a href="https://oddship.github.io/move-alarm-android/demo/"><img src="docs/_static/screenshots/challenge-picker.webp" width="220" alt="Challenge picker with push-ups, jumping jacks, and dance"></a>
</p>

Screenshots from Move Alarm v1.1.2. [Open the walkthrough and try the illustrated exercise poses](https://oddship.github.io/move-alarm-android/demo/).

## Get started

Download the APK from the [documentation site](https://oddship.github.io/move-alarm-android/). The [setup guide](https://oddship.github.io/move-alarm-android/setup/) walks through installing, setting an alarm, and testing it on the lock screen. The [camera guide](https://oddship.github.io/move-alarm-android/camera/) shows where to put your phone for each challenge.

To choose music, open the alarm editor and use **Alarm sound → Choose audio file**. Spotify alarm playback requires written approval under [Spotify’s Developer Policy](https://developer.spotify.com/policy).

See the [release guide](docs/RELEASE.md) for version bumps, tags, and signing.

## Build

Open the project in Android Studio with Android SDK 35 and JDK 17 or newer. Alternatively, set `ANDROID_HOME` and run `./gradlew :app:assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## License

Move Alarm is available under the [MIT License](LICENSE).
