#!/usr/bin/env bash
# Generate production signing material locally. Never run this in CI or commit release-keys/.
set -euo pipefail
umask 077

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/release-keys"
mkdir -p "$OUT"
chmod 700 "$OUT"

if [[ -e "$OUT/phantom-release.jks" || -e "$OUT/phantom-ed25519-private.pem" ]]; then
  echo "Refusing to overwrite existing release keys in $OUT" >&2
  exit 1
fi

command -v keytool >/dev/null || { echo "keytool (JDK) is required" >&2; exit 1; }
command -v openssl >/dev/null || { echo "OpenSSL is required" >&2; exit 1; }

echo "Creating Android APK signing keystore. keytool will prompt for passwords."
keytool -genkeypair \
  -keystore "$OUT/phantom-release.jks" \
  -alias phantom-release \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=PHANTOM TERMUX Release"

echo
echo "Creating encrypted Ed25519 manifest-signing key. OpenSSL will prompt for a passphrase."
openssl genpkey -algorithm ED25519 -aes-256-cbc \
  -out "$OUT/phantom-ed25519-private.pem"
openssl pkey -in "$OUT/phantom-ed25519-private.pem" \
  -pubout -out "$OUT/phantom-ed25519-public.pem"

echo
echo "Public-key PEM SHA-256 pin:"
sha256sum "$OUT/phantom-ed25519-public.pem"
echo "APK certificate SHA-256 digest:"
keytool -exportcert -keystore "$OUT/phantom-release.jks" \
  -alias phantom-release | openssl dgst -sha256

chmod 600 "$OUT"/*
echo
echo "Keys created under $OUT. This directory is git-ignored."
echo "Back up the private files offline. Configure GitHub Actions secrets only after package identity migration and device acceptance pass."
