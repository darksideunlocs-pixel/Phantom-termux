#!/usr/bin/env bash
# Android emulator smoke test for both editions. This does not replace physical-device acceptance.
set -euo pipefail

ADB="${ADB:-adb}"
PACKAGE="com.termux"
MAIN="$PACKAGE/com.termux.app.TermuxActivity"
CATALOG="$PACKAGE/com.termux.phantom.catalog.PackageCatalogActivity"
ASSISTANT="$PACKAGE/com.termux.phantom.assistant.PhantomAssistantActivity"
VAULT="$PACKAGE/com.termux.phantom.vault.PhantomVaultActivity"

wait_for_bootstrap() {
  local attempt
  for attempt in $(seq 1 60); do
    if "$ADB" shell run-as "$PACKAGE" sh -c 'test -x files/usr/bin/bash' >/dev/null 2>&1; then
      echo "Bootstrap initialized."
      return 0
    fi
    sleep 2
  done
  echo "Bootstrap did not initialize in time." >&2
  timeout 20s "$ADB" logcat -d -t 300 | tail -n 120 >&2 || true
  return 1
}

start_activity() {
  local component="$1"
  local output
  output="$("$ADB" shell am start -W -n "$component" 2>&1)" || {
    echo "$output" >&2
    return 1
  }
  echo "$output"
  grep -q "Status: ok" <<<"$output"
}

assert_component_absent() {
  local component="$1"
  if "$ADB" shell dumpsys package "$PACKAGE" | grep -Fq "$component"; then
    echo "Unexpected component in CORE: $component" >&2
    return 1
  fi
}

test_core() {
  local apk="$1"
  echo "=== CORE install and smoke test ==="
  "$ADB" uninstall "$PACKAGE" >/dev/null 2>&1 || true
  "$ADB" install "$apk"
  start_activity "$MAIN"
  wait_for_bootstrap
  start_activity "$CATALOG"
  assert_component_absent "PhantomAssistantActivity"
  assert_component_absent "PhantomVaultActivity"
  "$ADB" shell am force-stop "$PACKAGE"
  echo "CORE smoke test passed."
}

test_full() {
  local apk="$1"
  echo "=== FULL install and smoke test ==="
  "$ADB" uninstall "$PACKAGE" >/dev/null 2>&1 || true
  "$ADB" install "$apk"
  start_activity "$MAIN"
  wait_for_bootstrap
  start_activity "$CATALOG"
  start_activity "$ASSISTANT"
  start_activity "$VAULT"
  "$ADB" shell am force-stop "$PACKAGE"
  echo "FULL smoke test passed."
}

if [[ $# -ne 2 ]]; then
  echo "Usage: $0 CORE.apk FULL.apk" >&2
  exit 2
fi

timeout 120s "$ADB" wait-for-device
test_core "$1"
test_full "$2"
echo "Both editions passed emulator install/launch smoke tests. Physical-device tests remain required."
