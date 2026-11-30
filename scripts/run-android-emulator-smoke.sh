#!/usr/bin/env bash
# Entrypoint passed as one command to android-emulator-runner's script runner.
set -euo pipefail

WORKSPACE="\${GITHUB_WORKSPACE:-$(cd "$(dirname "\${BASH_SOURCE[0]}")/.." && pwd)}"
cd "$WORKSPACE"
APK_ROOT="$WORKSPACE/app/build/outputs/apk"

echo "Smoke-test workspace: $WORKSPACE"
echo "APK output tree:"
if [[ -d "$APK_ROOT" ]]; then
  find "$APK_ROOT" -maxdepth 4 -type f -name '*.apk' -print
else
  echo "APK output directory does not exist: $APK_ROOT" >&2
  exit 1
fi

find_apk() {
  local edition="$1"
  local apk_dir="$APK_ROOT/$edition/debug"
  local found=""
  if [[ -d "$apk_dir" ]]; then
    found="$(find "$apk_dir" -type f -name '*universal-debug.apk' -print -quit)"
    if [[ -z "$found" ]]; then
      # The emulator is x86_64, so the architecture-specific split is a valid fallback.
      found="$(find "$apk_dir" -type f -name '*x86_64-debug.apk' -print -quit)"
    fi
  fi
  printf '%s' "$found"
}

CORE_APK="$(find_apk core)"
FULL_APK="$(find_apk full)"
if [[ -z "$CORE_APK" || -z "$FULL_APK" ]]; then
  echo "Could not locate both CORE and FULL APKs under $APK_ROOT." >&2
  echo "CORE candidate: \${CORE_APK:-<missing>}" >&2
  echo "FULL candidate: \${FULL_APK:-<missing>}" >&2
  exit 1
fi

echo "CORE APK: $CORE_APK"
echo "FULL APK: $FULL_APK"
exec bash "$WORKSPACE/scripts/android-smoke-test.sh" "$CORE_APK" "$FULL_APK"
