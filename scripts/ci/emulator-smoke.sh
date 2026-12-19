#!/usr/bin/env bash
set -Eeuo pipefail

SERIAL="${ANDROID_SERIAL:-emulator-5554}"
export ANDROID_SERIAL="$SERIAL"
echo "Using Android emulator: $SERIAL"

# The emulator runner can start the virtual device before the host ADB daemon
# is accepting connections. Restart the daemon after emulator startup, then
# explicitly recover any transport left in the offline state.
adb kill-server || true
adb start-server
adb devices -l
BOOT_DEADLINE=$((SECONDS + 600))
DEVICE_READY=false
until [ "$SECONDS" -ge "$BOOT_DEADLINE" ]; do
  DEVICE_STATE="$(timeout 20s adb -s "$SERIAL" get-state 2>/dev/null | tr -d '\r\n' || true)"
  if [ "$DEVICE_STATE" = "device" ]; then
    DEVICE_READY=true
    break
  fi
  echo "Waiting for ADB transport $SERIAL (state: ${DEVICE_STATE:-unavailable}); requesting reconnect."
  adb reconnect offline >/dev/null 2>&1 || true
  sleep 5
done
if [ "$DEVICE_READY" != true ]; then
  echo "::error::ADB transport did not reach device state within 600 seconds."
  adb devices -l
  exit 1
fi

until [ "$(timeout 20s adb -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')" = "1" ]; do
  if [ "$SECONDS" -ge "$BOOT_DEADLINE" ]; then
    echo "::error::Emulator did not complete boot within 600 seconds."
    adb devices -l
    timeout 30s adb -s "$SERIAL" logcat -d -t 300 || true
    exit 1
  fi
  sleep 5
done
echo "Android boot completed."

# The emulator can boot with Wi-Fi disabled or airplane mode enabled on
# hosted runners. DNS properties alone cannot help until Android has a default
# network, so enable connectivity and wait for a real validated network first.
adb -s "$SERIAL" shell settings put global airplane_mode_on 0 || true
adb -s "$SERIAL" shell cmd connectivity airplane-mode disable || true
# Hosted Android emulators can expose an AndroidWifi SSID without associating
# it. Bring up the emulator's virtual cellular modem as a deterministic
# fallback; this gives Android a default route through emulator NAT.
adb -s "$SERIAL" emu gsm voice home || true
adb -s "$SERIAL" emu gsm data home || true
adb -s "$SERIAL" shell svc data enable || true
adb -s "$SERIAL" shell settings put global mobile_data 1 || true
adb -s "$SERIAL" shell svc wifi enable || true
adb -s "$SERIAL" shell settings put global wifi_on 1 || true
adb -s "$SERIAL" shell settings put global private_dns_mode off || true
adb -s "$SERIAL" emu network speed full || true
adb -s "$SERIAL" emu network delay none || true
NETWORK_DEADLINE=$((SECONDS + 120))
DEFAULT_NETWORK=""
while [ "$SECONDS" -lt "$NETWORK_DEADLINE" ]; do
  CONNECTIVITY="$(timeout 20s adb -s "$SERIAL" shell dumpsys connectivity 2>/dev/null || true)"
  DEFAULT_NETWORK="$(printf '%s' "$CONNECTIVITY" | grep -E 'Active default network:' | head -n 1 || true)"
  if [ -n "$DEFAULT_NETWORK" ] && ! printf '%s' "$DEFAULT_NETWORK" | grep -Fq 'none'; then
    break
  fi
  sleep 5
done
echo "Emulator default network: ${DEFAULT_NETWORK:-<not reported>}"
if [ -z "$DEFAULT_NETWORK" ] || printf '%s' "$DEFAULT_NETWORK" | grep -Fq 'none'; then
  echo "::error::Android emulator has no active default network after Wi-Fi/airplane-mode recovery."
  timeout 30s adb -s "$SERIAL" shell dumpsys wifi || true
  timeout 30s adb -s "$SERIAL" shell dumpsys connectivity || true
  exit 1
fi
echo "Emulator connectivity snapshot:"
timeout 30s adb -s "$SERIAL" shell dumpsys connectivity | grep -E 'Active default network|NetworkAgentInfo|LinkProperties' | head -n 60 || true

: "${APK_PATH:?APK_PATH was not exported by the APK validation step}"
test -s "$APK_PATH"

# sys.boot_completed=1 and a registered package binder service do not prove
# that PackageInstaller's storage dependencies are initialized. Exercise the
# same install-session creation path as a real install, then abandon the probe.
INSTALL_SESSION_DEADLINE=$((SECONDS + 240))
storage_ready=false
last_probe_output=""
while [ "$SECONDS" -lt "$INSTALL_SESSION_DEADLINE" ]; do
  if last_probe_output="$(timeout 30s adb -s "$SERIAL" shell pm install-create 2>&1)" \
      && [[ "$last_probe_output" == *"Success"* ]]; then
    session_id="$(printf '%s' "$last_probe_output" | grep -oE '\[[0-9]+\]' | tr -d '[]' | head -n 1)"
    if [ -n "$session_id" ]; then
      adb -s "$SERIAL" shell pm install-abandon "$session_id" >/dev/null 2>&1 || true
    fi
    storage_ready=true
    break
  fi
  echo "PackageInstaller is not ready; retrying install-session probe: ${last_probe_output:-<no output>}"
  sleep 5
done

if [ "$storage_ready" != true ]; then
  echo "::error::PackageInstaller/storage services did not become ready within 300 seconds."
  echo "Last install-session probe: ${last_probe_output:-<none>}"
  timeout 30s adb -s "$SERIAL" shell service list || true
  timeout 30s adb -s "$SERIAL" logcat -d -t 500 || true
  exit 1
fi
echo "PackageInstaller and storage services are ready."

# Transfer the APK as a file first, then ask Android's package manager to
# install that on-device file. This avoids adb install's streaming install
# session being interrupted on slow hosted emulator runners.
REMOTE_APK="/data/local/tmp/phantom-search-v0.5.apk"
echo "Local APK size: $(stat -c '%s bytes' "$APK_PATH")"
if ! timeout 360s adb -s "$SERIAL" push "$APK_PATH" "$REMOTE_APK"; then
  echo "::error::APK file transfer to the Android emulator failed."
  adb -s "$SERIAL" shell ls -l "$REMOTE_APK" || true
  exit 1
fi
REMOTE_SIZE="$(timeout 30s adb -s "$SERIAL" shell stat -c '%s' "$REMOTE_APK" | tr -d '\r')"
LOCAL_SIZE="$(stat -c '%s' "$APK_PATH")"
echo "Transferred APK size: $REMOTE_SIZE bytes"
if [ "$REMOTE_SIZE" != "$LOCAL_SIZE" ]; then
  echo "::error::APK transfer size mismatch (local=$LOCAL_SIZE remote=$REMOTE_SIZE)."
  exit 1
fi

INSTALL_DEADLINE=$((SECONDS + 600))
installed=false
last_install_output=""
while [ "$SECONDS" -lt "$INSTALL_DEADLINE" ]; do
  if last_install_output="$(timeout 240s adb -s "$SERIAL" shell pm install -r "$REMOTE_APK" 2>&1)" \
      && [[ "$last_install_output" == *"Success"* ]]; then
    echo "$last_install_output"
    installed=true
    break
  fi
  echo "On-device package install did not complete successfully: ${last_install_output:-<no output>}"
  sleep 10
done

if [ "$installed" != true ]; then
  echo "::error::APK installation did not succeed within 600 seconds after file transfer."
  echo "Last package-manager output: ${last_install_output:-<none>}"
  timeout 30s adb -s "$SERIAL" shell ls -l "$REMOTE_APK" || true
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
    adb -s "$SERIAL" logcat -c
    timeout 60s adb -s "$SERIAL" shell am start -n com.termux/.app.phantom.PhantomProviderDiagnosticsActivity
    DIAG_DEADLINE=$((SECONDS + 240))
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
      printf '%s\n' "$DIAGNOSTIC"
      exit 1
    fi
    printf '%s\n' "$DIAGNOSTIC"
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
