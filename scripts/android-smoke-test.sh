#!/usr/bin/env bash
# Android emulator smoke test for both editions. This does not replace physical-device acceptance.
set -euo pipefail

ADB="${ADB:-adb}"
PACKAGE="com.termux"
MAIN="$PACKAGE/com.termux.app.TermuxActivity"
CATALOG="$PACKAGE/com.termux.phantom.catalog.PackageCatalogActivity"
ASSISTANT="$PACKAGE/com.termux.phantom.assistant.PhantomAssistantActivity"
VAULT="$PACKAGE/com.termux.phantom.vault.PhantomVaultActivity"

run_adb() {
  timeout --signal=TERM --kill-after=5s 15s "$ADB" "$@"
}

run_adb_long() {
  timeout --signal=TERM --kill-after=5s 120s "$ADB" "$@"
}

wait_for_bootstrap() {
  local attempt
  local prefix="/data/data/$PACKAGE/files/usr"
  echo "Waiting for Termux bootstrap at $prefix (up to 10 minutes on software emulation)..."
  for attempt in $(seq 1 300); do
    # Use an absolute path: run-as does not promise a particular working directory.
    if run_adb shell run-as "$PACKAGE" sh -c "test -x '$prefix/bin/bash' && test -x '$prefix/bin/apt'" >/dev/null 2>&1; then
      echo "Bootstrap initialized after approximately $((attempt * 2)) seconds."
      return 0
    fi
    if (( attempt % 15 == 0 )); then
      echo "Bootstrap still initializing ($((attempt * 2)) seconds elapsed)."
      run_adb shell run-as "$PACKAGE" sh -c "ls -ld '$prefix' '$prefix/bin' 2>&1" || true
      timeout --signal=TERM --kill-after=5s 5s "$ADB" logcat -d -s TermuxInstaller:* AndroidRuntime:E 2>&1 | tail -n 30 || true
    fi
    sleep 2
  done
  echo "Bootstrap did not initialize within 10 minutes." >&2
  echo "Application data directory:" >&2
  run_adb shell run-as "$PACKAGE" sh -c "pwd; ls -la; ls -la '$prefix' '$prefix/bin' 2>&1" >&2 || true
  echo "Bootstrap-specific Android logs:" >&2
  timeout --signal=TERM --kill-after=5s 10s "$ADB" logcat -d -s TermuxInstaller:* AndroidRuntime:E 2>&1 | tail -n 160 >&2 || true
  return 1
}

start_activity() {
  local component="$1"
  local output
  output="$(run_adb_long shell am start -W -n "$component" 2>&1)" || {
    echo "$output" >&2
    return 1
  }
  echo "$output"
  grep -q "Status: ok" <<<"$output"
}

assert_component_absent() {
  local component="$1"
  local package_dump
  if ! package_dump="$(run_adb shell dumpsys package "$PACKAGE" 2>&1)"; then
    echo "Could not inspect CORE package components." >&2
    echo "$package_dump" >&2
    return 1
  fi
  if grep -Fq "$component" <<<"$package_dump"; then
    echo "Unexpected component in CORE: $component" >&2
    return 1
  fi
}

test_core() {
  local apk="$1"
  echo "=== CORE install and smoke test ==="
  run_adb_long uninstall "$PACKAGE" >/dev/null 2>&1 || true
  run_adb_long install "$apk"
  start_activity "$MAIN"
  wait_for_bootstrap
  start_activity "$CATALOG"
  assert_component_absent "PhantomAssistantActivity"
  assert_component_absent "PhantomVaultActivity"
  run_adb shell am force-stop "$PACKAGE"
  echo "CORE smoke test passed."
}

test_full() {
  local apk="$1"
  echo "=== FULL install and smoke test ==="
  run_adb_long uninstall "$PACKAGE" >/dev/null 2>&1 || true
  run_adb_long install "$apk"
  start_activity "$MAIN"
  wait_for_bootstrap
  start_activity "$CATALOG"
  start_activity "$ASSISTANT"
  start_activity "$VAULT"
  run_adb shell am force-stop "$PACKAGE"
  echo "FULL smoke test passed."
}

if [[ $# -ne 2 ]]; then
  echo "Usage: $0 CORE.apk FULL.apk" >&2
  exit 2
fi

timeout --signal=TERM --kill-after=5s 120s "$ADB" wait-for-device
test_core "$1"
test_full "$2"
echo "Both editions passed emulator install/launch smoke tests. Physical-device tests remain required."
