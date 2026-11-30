#!/usr/bin/env bash
# Guard against changing the Android package ID before the bootstrap/runtime
# has been rebuilt for a PHANTOM-specific private prefix.
set -euo pipefail

GRADLE_FILE="app/build.gradle"
MANIFEST_FILE="app/src/main/AndroidManifest.xml"

test -f "$GRADLE_FILE"
test -f "$MANIFEST_FILE"

# Both editions must keep the official Termux ID until a PHANTOM-prefix
# bootstrap is supplied and validated. A Gradle-only rename breaks $PREFIX.
count="$(grep -Ec 'applicationId "com\.termux"' "$GRADLE_FILE")"
if [[ "$count" -ne 2 ]]; then
  echo "ERROR: expected CORE and FULL to retain applicationId com.termux until bootstrap migration is complete." >&2
  exit 1
fi

grep -Fq 'manifestPlaceholders.TERMUX_PACKAGE_NAME = "com.termux"' "$GRADLE_FILE"
grep -Fq 'android:sharedUserId="\${TERMUX_PACKAGE_NAME}"' "$MANIFEST_FILE"
grep -Fq 'android:authorities="\${TERMUX_PACKAGE_NAME}.files"' "$MANIFEST_FILE"
grep -Fq 'android:authorities="\${TERMUX_PACKAGE_NAME}.documents"' "$MANIFEST_FILE"

if grep -R -n --include='*.gradle' 'applicationId "com.phantom.termux"' app; then
  echo "ERROR: PHANTOM package ID was enabled without the coordinated bootstrap migration." >&2
  exit 1
fi

echo "Package identity guard passed: both editions remain on com.termux pending a PHANTOM-prefix bootstrap."
