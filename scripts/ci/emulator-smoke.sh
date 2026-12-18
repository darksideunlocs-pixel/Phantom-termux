#!/usr/bin/env bash
set -Eeuo pipefail

SERIAL="${ANDROID_SERIAL:-emulator-5554}"
export ANDROID_SERIAL="$SERIAL"
echo "Using Android emulator: $SERIAL"
adb devices -l
timeout 90s adb -s "$SERIAL" wait-for-device

BOOT_DEADLINE=$((SECONDS + 600))
until [ "$(timeout 20s adb -s "$SERIAL" shell getprop sys.boot_completed | tr -d '\r\n')" = "1" ]; do
  if [ "$SECONDS" -ge "$BOOT_DEADLINE" ]; then
    echo "::error::Emulator did not complete boot within 600 seconds."
    adb devices -l
    timeout 30s adb -s "$SERIAL" logcat -d -t 300 || true
    exit 1
  fi
  sleep 5
done
echo "Android boot completed."

: "${APK_PATH:?APK_PATH was not exported by the APK validation step}"
test -s "$APK_PATH"

# sys.boot_completed can become 1 before PackageManager is registered.
# Wait for the package service and retry streamed installs on transient
# framework startup failures (for example, "Can't find service: package").
INSTALL_DEADLINE=$((SECONDS + 240))
installed=false
while [ "$SECONDS" -lt "$INSTALL_DEADLINE" ]; do
  if timeout 20s adb -s "$SERIAL" shell cmd package list packages >/dev/null 2>&1; then
    if timeout 90s adb -s "$SERIAL" install -r "$APK_PATH"; then
      installed=true
      break
    fi
  else
    echo "PackageManager is not ready yet; waiting before retry."
  fi
  sleep 10
done

if [ "$installed" != true ]; then
  echo "::error::Android PackageManager did not become ready and install the APK within 240 seconds."
  timeout 30s adb -s "$SERIAL" shell service list || true
  timeout 30s adb -s "$SERIAL" logcat -d -t 500 || true
  exit 1
fi

adb -s "$SERIAL" shell input keyevent 82 || true
timeout 60s adb -s "$SERIAL" shell am start -n com.termux/.app.phantom.PhantomDashboardActivity

LAUNCH_DEADLINE=$((SECONDS + 180))
while [ "$SECONDS" -lt "$LAUNCH_DEADLINE" ]; do
  PID="$(timeout 20s adb -s "$SERIAL" shell pidof com.termux 2>/dev/null | tr -d '\r' || true)"
  RESUMED="$(timeout 20s adb -s "$SERIAL" shell dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity' | grep -F 'com.termux/.app.phantom.PhantomDashboardActivity' || true)"
  if [ -n "$PID" ] && [ -n "$RESUMED" ]; then
    echo "PASS: package com.termux is running (PID $PID); PhantomDashboardActivity is resumed."
    exit 0
  fi
  sleep 5
done

echo "::error::PhantomDashboardActivity did not reach the resumed foreground state."
adb -s "$SERIAL" shell pidof com.termux || true
timeout 30s adb -s "$SERIAL" shell dumpsys activity activities | tail -n 120 || true
timeout 30s adb -s "$SERIAL" logcat -d -t 500 || true
exit 1
