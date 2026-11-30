#!/usr/bin/env python3
"""Verify a signed PHANTOM release manifest and its APK. Requires OpenSSL; apksigner is optional unless --require-apksigner is set."""
import argparse
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

HEX64 = re.compile(r"^[0-9a-f]{64}$")

def run(args):
    return subprocess.run(args, check=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True).stdout

def verify(public_key, manifest, signature, apk, apksigner=None, require_apksigner=False):
    public_key, manifest, signature, apk = map(Path, (public_key, manifest, signature, apk))
    raw = manifest.read_bytes()
    run(["openssl", "pkeyutl", "-verify", "-pubin", "-inkey", str(public_key),
         "-sigfile", str(signature), "-rawin", "-in", str(manifest)])
    data = json.loads(raw.decode("utf-8"))
    expected = data.get("apk_sha256", "")
    if not isinstance(expected, str) or not HEX64.fullmatch(expected):
        raise ValueError("manifest apk_sha256 must be 64 lowercase hexadecimal characters")
    actual = hashlib.sha256(apk.read_bytes()).hexdigest()
    if actual != expected:
        raise ValueError("APK SHA-256 does not match signed manifest")
    expected_cert = data.get("signer_cert_sha256")
    if require_apksigner and not apksigner:
        raise ValueError("--require-apksigner requires --apksigner")
    if apksigner:
        output = run([apksigner, "verify", "--print-certs", str(apk)])
        match = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-fA-F:]+)", output)
        if not match:
            raise ValueError("apksigner did not report signer certificate digest")
        actual_cert = match.group(1).replace(":", "").lower()
        if not isinstance(expected_cert, str) or not HEX64.fullmatch(expected_cert):
            raise ValueError("manifest signer_cert_sha256 must be 64 lowercase hexadecimal characters")
        if actual_cert != expected_cert:
            raise ValueError("APK signer certificate does not match signed manifest")
    elif expected_cert and not HEX64.fullmatch(expected_cert):
        raise ValueError("manifest signer_cert_sha256 is malformed")
    return data.get("version", "unknown")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--public-key", required=True)
    parser.add_argument("--manifest", required=True)
    parser.add_argument("--signature", required=True)
    parser.add_argument("--apk", required=True)
    parser.add_argument("--apksigner")
    parser.add_argument("--require-apksigner", action="store_true")
    args = parser.parse_args()
    try:
        version = verify(args.public_key, args.manifest, args.signature, args.apk,
                         args.apksigner, args.require_apksigner)
        print("Verified PHANTOM release", version)
    except (OSError, ValueError, subprocess.CalledProcessError, json.JSONDecodeError) as exc:
        print("Release verification FAILED:", exc, file=sys.stderr)
        return 1
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
