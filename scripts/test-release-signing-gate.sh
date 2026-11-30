#!/usr/bin/env bash
# Assert that a production Release task is blocked when owner signing secrets are absent.
set -euo pipefail
output_file="$(mktemp)"
trap 'rm -f "$output_file"' EXIT

set +e
env -u PHANTOM_KEYSTORE_PATH \
    -u PHANTOM_KEYSTORE_PASSWORD \
    -u PHANTOM_KEY_ALIAS \
    -u PHANTOM_KEY_PASSWORD \
    ./gradlew --no-daemon :app:verifyPhantomReleaseSigning >"$output_file" 2>&1
status=$?
set -e

if [[ "$status" -eq 0 ]]; then
    echo "ERROR: release signing preflight unexpectedly passed without owner keys." >&2
    cat "$output_file" >&2
    exit 1
fi
if ! grep -q "Release signing blocked: missing protected environment variables" "$output_file"; then
    echo "ERROR: release signing failed for an unexpected reason." >&2
    cat "$output_file" >&2
    exit 1
fi

set +e
./gradlew --no-daemon :app:verifyPhantomReleaseIdentity >"$output_file" 2>&1
identity_status=$?
set -e
if [[ "$identity_status" -eq 0 ]] || ! grep -q "Release blocked: both editions must use the migrated com.phantom.termux application ID" "$output_file"; then
    echo "ERROR: independent package identity release gate did not block the current com.termux build." >&2
    cat "$output_file" >&2
    exit 1
fi
echo "Release gates passed: production signing and the unmigrated package/bootstrap identity both block release packaging."
