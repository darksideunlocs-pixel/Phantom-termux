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
echo "Emulator DNS servers: $(adb -s "$SERIAL" shell getprop net.dns1 | tr -d '\r') $(adb -s "$SERIAL" shell getprop net.dns2 | tr -d '\r')"
: "${APK_PATH:?APK_PATH was not exported by the APK validation step}"
test -s "$APK_PATH"
timeout 360s adb -s "$SERIAL" install -r "$APK_PATH"
adb -s "$SERIAL" shell input keyevent 82 || true
timeout 60s adb -s "$SERIAL" shell am start -n com.termux/.app.phantom.PhantomDashboardActivity
LAUNCH_DEADLINE=$((SECONDS + 180))
while [ "$SECONDS" -lt "$LAUNCH_DEADLINE" ]; do
  PID="$(timeout 20s adb -s "$SERIAL" shell pidof com.termux 2>/dev/null | tr -d '\r' || true)"
  RESUMED="$(timeout 20s adb -s "$SERIAL" shell dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity' | grep -F 'com.termux/.app.phantom.PhantomDashboardActivity' || true)"
  if [ -n "$PID" ] && [ -n "$RESUMED" ]; then
    echo "PASS: package com.termux is running (PID $PID); PhantomDashboardActivity is resumed."
    adb -s "$SERIAL" logcat -c
    timeout 60s adb -s "$SERIAL" shell am start -n com.termux/.app.phantom.PhantomProviderDiagnosticsActivity
    DIAG_DEADLINE=$((SECONDS + 180))
    DIAGNOSTIC=""
    while [ "$SECONDS" -lt "$DIAG_DEADLINE" ]; do
      DIAGNOSTIC="$(timeout 20s adb -s "$SERIAL" logcat -d -s PhantomProviders:I 2>/dev/null || true)"
      if printf '%s' "$DIAGNOSTIC" | grep -Fq "PROVIDER_DIAGNOSTICS_COMPLETE"; then
        break
      fi
      sleep 5
    done
    if ! printf '%s' "$DIAGNOSTIC" | grep -Fq "PROVIDER_DIAGNOSTICS_COMPLETE"; then
      echo "::error::Live provider diagnostics did not finish within 180 seconds."
      printf '%s\\n' "$DIAGNOSTIC"
      exit 1
    fi
    printf '%s\\n' "$DIAGNOSTIC"
    for PROVIDER in "DuckDuckGo" "Bing RSS" "Google News RSS" "GDELT" "Wikipedia" "OpenAlex" "Crossref" "Internet Archive" "arXiv" "PubMed"; do
      if ! printf '%s' "$DIAGNOSTIC" | grep -Fq "$PROVIDER: OK"; then
        echo "::error::Provider $PROVIDER did not return a successful, parsed result."
        exit 1
      fi
    done
    echo "PASS: all ten built-in providers returned successful parsed results."
    exit 0
  fi
  sleep 5
done
echo "::error::PhantomDashboardActivity did not reach the resumed foreground state."
adb -s "$SERIAL" shell pidof com.termux || true
timeout 30s adb -s "$SERIAL" shell dumpsys activity activities | tail -n 120 || true
timeout 30s adb -s "$SERIAL" logcat -d -t 500 || true
exit 1
