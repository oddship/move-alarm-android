# Move Alarm

A free, open-source Android alarm with no ads. Stop it by doing push-ups, jumping jacks, or dancing. Continue with a seven-minute routine and track active days on your phone.

[Download for Android](https://oddship.github.io/move-alarm-android/#download) · [Setup guide](https://oddship.github.io/move-alarm-android/setup/) · [Demo and exercise examples](https://oddship.github.io/move-alarm-android/demo/)

<a href="https://oddship.github.io/move-alarm-android/demo/"><img src="docs/_static/screenshots/alarm-sheet.webp" width="240" alt="Move Alarm editor with weekday buttons and a wake-up challenge"></a>

[Camera coach](docs/02-camera.md#camera-coach) · [Movement history](docs/01-setup.md#track-a-habit) · [Optional Gemini Nano features](docs/01-setup.md#use-the-on-device-assistant)

## Build

Use JDK 17 and Android SDK 35. Open the project in Android Studio or set `ANDROID_HOME` and run:

```sh
./gradlew :app:assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. See the [release guide](docs/RELEASE.md) for signing and publishing. [MIT License](LICENSE).
