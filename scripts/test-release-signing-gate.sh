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
echo "Release signing gate passed: production signing is blocked without owner-supplied keys."
