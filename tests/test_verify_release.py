import hashlib
import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

from scripts.verify_release import verify, sha256_file

class ReleaseVerifierTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.private = self.root / "private.pem"
        self.public = self.root / "public.pem"
        self.manifest = self.root / "manifest.json"
        self.signature = self.root / "manifest.sig"
        self.apk = self.root / "phantom-test.apk"
        self.fake_apksigner = self.root / "apksigner"
        subprocess.run(["openssl", "genpkey", "-algorithm", "ED25519", "-out", str(self.private)], check=True)
        subprocess.run(["openssl", "pkey", "-in", str(self.private), "-pubout", "-out", str(self.public)], check=True)
        self.apk.write_bytes(b"test-apk-payload")
        self.cert = "a" * 64
        self.fake_apksigner.write_text(
            "#!/bin/sh\nprintf 'Signer #1 certificate SHA-256 digest: %s\\n' '" + self.cert + "'\n",
            encoding="utf-8")
        self.fake_apksigner.chmod(0o755)
        self.data = {
            "version": "0.2.0",
            "apk_file": self.apk.name,
            "apk_sha256": sha256_file(self.apk),
            "signer_cert_sha256": self.cert
        }
        self.write_signed_manifest()

    def tearDown(self):
        self.temp.cleanup()

    def write_signed_manifest(self):
        self.manifest.write_text(json.dumps(self.data, separators=(",", ":")), encoding="utf-8")
        subprocess.run(["openssl", "pkeyutl", "-sign", "-inkey", str(self.private), "-rawin",
                        "-in", str(self.manifest), "-out", str(self.signature)], check=True)

    def verify(self, pin=None, signer=None, apk=None):
        return verify(self.public, self.manifest, self.signature, apk or self.apk,
                      pin or sha256_file(self.public), signer or str(self.fake_apksigner))

    def test_valid_signature_apk_hash_and_certificate(self):
        self.assertEqual("0.2.0", self.verify())

    def test_tampered_apk_is_rejected(self):
        self.apk.write_bytes(b"tampered")
        with self.assertRaisesRegex(ValueError, "APK SHA-256"):
            self.verify()

    def test_wrong_public_key_pin_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "trusted SHA-256 pin"):
            self.verify(pin="0" * 64)

    def test_wrong_apk_signer_is_rejected(self):
        self.fake_apksigner.write_text(
            "#!/bin/sh\nprintf 'Signer #1 certificate SHA-256 digest: %s\\n' '" + "b" * 64 + "'\n",
            encoding="utf-8")
        self.fake_apksigner.chmod(0o755)
        with self.assertRaisesRegex(ValueError, "signer certificate"):
            self.verify()

    def test_wrong_apk_filename_is_rejected(self):
        other = self.root / "renamed.apk"
        other.write_bytes(self.apk.read_bytes())
        with self.assertRaisesRegex(ValueError, "filename"):
            self.verify(apk=other)

    def test_unknown_manifest_field_is_rejected(self):
        self.data["unexpected"] = "not allowed"
        self.write_signed_manifest()
        with self.assertRaisesRegex(ValueError, "exactly"):
            self.verify()

    def test_duplicate_manifest_key_is_rejected(self):
        raw = (
            '{"version":"0.2.0","version":"0.2.1",'
            '"apk_file":"' + self.apk.name + '",'
            '"apk_sha256":"' + sha256_file(self.apk) + '",'
            '"signer_cert_sha256":"' + self.cert + '"}'
        )
        self.manifest.write_text(raw, encoding="utf-8")
        subprocess.run([ "openssl", "pkeyutl", "-sign", "-inkey", str(self.private),
                         "-rawin", "-in", str(self.manifest), "-out", str(self.signature) ], check=True)
        with self.assertRaisesRegex(ValueError, "duplicate"):
            self.verify()

    def test_multiple_apk_signers_are_rejected(self):
        script = "\\n".join([
            "#!/bin/sh",
            "printf 'Signer #1 certificate SHA-256 digest: %s\\\\n' '" + self.cert + "'",
            "printf 'Signer #2 certificate SHA-256 digest: %s\\\\n' '" + "b" * 64 + "'",
            ""
        ])
        self.fake_apksigner.write_text(script, encoding="utf-8")
        self.fake_apksigner.chmod(0o755)
        with self.assertRaisesRegex(ValueError, "exactly one signer"):
            self.verify()

    def test_tampered_manifest_signature_is_rejected(self):
        self.manifest.write_text(self.manifest.read_text() + " ", encoding="utf-8")
        with self.assertRaises(subprocess.CalledProcessError):
            self.verify()

if __name__ == "__main__":
    unittest.main()
