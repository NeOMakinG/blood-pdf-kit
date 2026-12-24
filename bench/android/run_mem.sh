#!/usr/bin/env bash
# Runs the memory probe N times per engine/mode, each in a fresh process. Needs adb + built APKs.
set -euo pipefail
N=${N:-9}; APK=app/build/outputs/apk
for f in platform pdfium; do
  adb install -r -t $APK/$f/debug/app-$f-debug.apk >/dev/null
  adb install -r -t $APK/androidTest/$f/debug/app-$f-debug-androidTest.apk >/dev/null
  adb shell rm -f /sdcard/Android/data/dev.bloodkit.bench/files/*.jsonl
  for m in ${MODES:-memAlloc memReuse}; do
    for i in $(seq $N); do
      adb shell am force-stop dev.bloodkit.bench
      adb shell am instrument -w -e class bench.Bench#$m dev.bloodkit.bench.test/androidx.test.runner.AndroidJUnitRunner | grep -q "^OK" || { echo "instrument failed" >&2; exit 1; }
    done
  done
  adb shell cat /sdcard/Android/data/dev.bloodkit.bench/files/*-$f*.jsonl
  adb uninstall dev.bloodkit.bench.test >/dev/null; adb uninstall dev.bloodkit.bench >/dev/null
done
