#!/usr/bin/env bash
set -euo pipefail
apk=Move-Alarm-v1.1.4.apk
asset=$(curl -fsSL --retry 3 'https://api.github.com/repos/oddship/move-alarm-android/releases/tags/v1.1.4' |
  jq -ce --arg apk "$apk" '.assets[] | select(.name == $apk)')
adb install --no-streaming app/build/outputs/apk/debug/app-debug.apk
adb install --no-streaming -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell am instrument -w   -e size "$(jq -r .size <<< "$asset")"   -e sha "$(jq -r '.digest | sub("^sha256:"; "")' <<< "$asset")"   net.oddship.movealarm.test/net.oddship.movealarm.UpdateNotificationCheck | tee update-test.log
grep -Fxq 'INSTRUMENTATION_RESULT: progress-check=passed' update-test.log
