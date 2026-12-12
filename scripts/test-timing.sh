#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
src=app/src/main/java/net/oddship/movealarm
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -d "$classes" "$src/AlarmTimes.java" "$src/MorningRoutine.java" "$src/HabitDays.java" "$src/AssistantInput.java" "$src/PoseRound.java" scripts/TimingTest.java
java -ea -cp "$classes" net.oddship.movealarm.TimingTest
