#!/usr/bin/env bash
# Build a reproducible four-ABI PHANTOM-prefix bootstrap on a Linux host with Docker.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORKDIR="${PHANTOM_BOOTSTRAP_WORKDIR:-$HOME/phantom-bootstrap-build}"
COMMIT="${TERMUX_PACKAGES_COMMIT:-f9cfade6b829b54de7090ceca85719ae47e0d68e}"
SOURCE_DIR="$WORKDIR/termux-packages"
INPUT_DIR="$WORKDIR/bootstrap-input"
OUTPUT_DIR="$WORKDIR/phantom-prefix-bootstrap"

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker is required. Install/start Docker, then retry." >&2
  exit 2
fi
if ! docker info >/dev/null 2>&1; then
  echo "Docker daemon is not available to the current user." >&2
  exit 2
fi
if [[ -e "$SOURCE_DIR" ]]; then
  echo "Refusing to overwrite existing source checkout: $SOURCE_DIR" >&2
  echo "Choose a new PHANTOM_BOOTSTRAP_WORKDIR or move the existing directory first." >&2
  exit 2
fi

TERMUX_PACKAGES_COMMIT="$COMMIT" bash "$ROOT/scripts/prepare-phantom-bootstrap-source.sh" "$SOURCE_DIR"

(
  cd "$SOURCE_DIR"
  TERMUX_BUILDER_IMAGE_NAME="${TERMUX_BUILDER_IMAGE_NAME:-ghcr.io/termux/package-builder}" \
  CONTAINER_NAME="${CONTAINER_NAME:-phantom-package-builder}" \
    ./scripts/run-docker.sh ./scripts/build-bootstraps.sh \
      --architectures aarch64,arm,i686,x86_64 -f
)

mkdir -p "$INPUT_DIR"
for arch in aarch64 arm i686 x86_64; do
  archive="$SOURCE_DIR/bootstrap-$arch.zip"
  if [[ ! -s "$archive" ]]; then
    echo "Missing bootstrap archive: $archive" >&2
    exit 1
  fi
  cp "$archive" "$INPUT_DIR/$arch.zip"
done

python3 "$ROOT/scripts/package-phantom-bootstrap.py" \
  --input "$INPUT_DIR" \
  --output "$OUTPUT_DIR" \
  --source-commit "$COMMIT"

echo
echo "PHANTOM-prefix bootstrap bundle created:"
echo "  $OUTPUT_DIR"
echo "Archives:"
sha256sum "$OUTPUT_DIR"/*.zip
echo "Manifest:"
cat "$OUTPUT_DIR/manifest.json"
echo
echo "This bundle is not yet wired into the Android app. Complete the package/runtime identity migration and device acceptance before release."
