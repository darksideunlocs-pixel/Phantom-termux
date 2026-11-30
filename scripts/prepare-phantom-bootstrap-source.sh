#!/usr/bin/env bash
# Prepare a pinned upstream Termux package-builder checkout for a PHANTOM-prefix build.
set -euo pipefail
APP_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DESTINATION="${1:-termux-packages}"
COMMIT="${TERMUX_PACKAGES_COMMIT:-f9cfade6b829b54de7090ceca85719ae47e0d68e}"
REPOSITORY="https://github.com/termux/termux-packages.git"
if [[ ! "$COMMIT" =~ ^[0-9a-f]{40}$ ]]; then
  echo "TERMUX_PACKAGES_COMMIT must be a full 40-character commit SHA." >&2
  exit 2
fi
if [[ -e "$DESTINATION" ]]; then
  echo "Refusing to reuse existing destination: $DESTINATION" >&2
  exit 2
fi
git clone --filter=blob:none --no-checkout "$REPOSITORY" "$DESTINATION"
git -C "$DESTINATION" fetch --depth 1 origin "$COMMIT"
git -C "$DESTINATION" checkout --detach "$COMMIT"
python3 - "$DESTINATION/scripts/properties.sh" <<'PY'
from pathlib import Path
import sys
path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
old = 'TERMUX_APP__PACKAGE_NAME="com.termux"'
new = 'TERMUX_APP__PACKAGE_NAME="com.phantom.termux"'
count = text.count(old)
if count != 1:
    raise SystemExit(f"Expected exactly one upstream package-name assignment, found {count}; refusing ambiguous patch.")
path.write_text(text.replace(old, new), encoding="utf-8")
PY
grep -Fq 'TERMUX_APP__PACKAGE_NAME="com.phantom.termux"' "$DESTINATION/scripts/properties.sh"
python3 "$APP_ROOT/scripts/patch-phantom-bootstrap-source.py" "$DESTINATION"
git -C "$DESTINATION" diff --check
printf 'Prepared Termux package source at %s\n' "$COMMIT"
printf 'PHANTOM package id: com.phantom.termux\n'
