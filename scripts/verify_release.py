#!/usr/bin/env python3
"""Strict PHANTOM release verifier. Requires OpenSSL and Android apksigner."""
import argparse
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

HEX64 = re.compile(r"^[0-9a-f]{64}$")
SIGNER_RE = re.compile(r"Signer #(\d+) certificate SHA-256 digest: ([0-9a-fA-F:]+)")

def run(args):
    return subprocess.run(args, check=True, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True).stdout

def sha256_file(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()

def verify(public_key, manifest, signature, apk, trusted_public_key_sha256, apksigner):
    public_key, manifest, signature, apk = map(Path, (public_key, manifest, signature, apk))
    if not HEX64.fullmatch(trusted_public_key_sha256 or ""):
        raise ValueError("a trusted public-key SHA-256 pin is required")
    if sha256_file(public_key) != trusted_public_key_sha256:
        raise ValueError("public key does not match the trusted SHA-256 pin")

    raw = manifest.read_bytes()
    run(["openssl", "pkeyutl", "-verify", "-pubin", "-inkey", str(public_key),
         "-sigfile", str(signature), "-rawin", "-in", str(manifest)])
    def reject_duplicate_keys(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError("duplicate release manifest key: " + key)
            result[key] = value
        return result

    data = json.loads(raw.decode("utf-8"), object_pairs_hook=reject_duplicate_keys)
    if not isinstance(data, dict):
        raise ValueError("release manifest must be a JSON object")
    required_fields = {"version", "apk_file", "apk_sha256", "signer_cert_sha256"}
    if set(data) != required_fields:
        raise ValueError("release manifest must contain exactly: " + ", ".join(sorted(required_fields)))

    version = data.get("version")
    apk_file = data.get("apk_file")
    expected_apk = data.get("apk_sha256")
    expected_cert = data.get("signer_cert_sha256")
    if not isinstance(version, str) or not version.strip():
        raise ValueError("manifest version is required")
    if not isinstance(apk_file, str) or not apk_file or Path(apk_file).name != apk_file:
        raise ValueError("manifest apk_file must be a simple filename")
    if apk.name != apk_file:
        raise ValueError("provided APK filename does not match signed manifest")
    if not isinstance(expected_apk, str) or not HEX64.fullmatch(expected_apk):
        raise ValueError("manifest apk_sha256 must be 64 lowercase hexadecimal characters")
    if not isinstance(expected_cert, str) or not HEX64.fullmatch(expected_cert):
        raise ValueError("manifest signer_cert_sha256 must be 64 lowercase hexadecimal characters")

    if sha256_file(apk) != expected_apk:
        raise ValueError("APK SHA-256 does not match signed manifest")

    if not apksigner:
        raise ValueError("Android apksigner is required for release verification")
    output = run([apksigner, "verify", "--print-certs", str(apk)])
    matches = SIGNER_RE.findall(output)
    if len(matches) != 1 or matches[0][0] != "1":
        raise ValueError("APK must have exactly one signer certificate")
    actual_cert = matches[0][1].replace(":", "").lower()
    if actual_cert != expected_cert:
        raise ValueError("APK signer certificate does not match signed manifest")
    return version

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--public-key", required=True)
    parser.add_argument("--trusted-public-key-sha256", required=True,
                        help="SHA-256 of the trusted PEM public-key file, obtained via a separate trusted channel")
    parser.add_argument("--manifest", required=True)
    parser.add_argument("--signature", required=True)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--apksigner", required=True)
    args = parser.parse_args()
    try:
        version = verify(args.public_key, args.manifest, args.signature, args.apk,
                         args.trusted_public_key_sha256, args.apksigner)
        print("Verified PHANTOM release", version)
    except (OSError, ValueError, subprocess.CalledProcessError, json.JSONDecodeError) as exc:
        print("Release verification FAILED:", exc, file=sys.stderr)
        return 1
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
