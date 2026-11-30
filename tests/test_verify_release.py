import hashlib
import json
import subprocess
import tempfile
import unittest
from pathlib import Path

from scripts.verify_release import verify

class ReleaseVerifierTests(unittest.TestCase):
    def test_signature_and_apk_digest(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            private, public = root/"private.pem", root/"public.pem"
            manifest, signature, apk = root/"manifest.json", root/"manifest.sig", root/"app.apk"
            apk.write_bytes(b"test-apk-payload")
            subprocess.run(["openssl","genpkey","-algorithm","ED25519","-out",str(private)],check=True)
            subprocess.run(["openssl","pkey","-in",str(private),"-pubout","-out",str(public)],check=True)
            data={"version":"0.2.0","apk_sha256":hashlib.sha256(apk.read_bytes()).hexdigest()}
            manifest.write_text(json.dumps(data,separators=(",",":")),encoding="utf-8")
            subprocess.run(["openssl","pkeyutl","-sign","-inkey",str(private),"-rawin",
                            "-in",str(manifest),"-out",str(signature)],check=True)
            self.assertEqual("0.2.0",verify(public,manifest,signature,apk))
            apk.write_bytes(b"tampered")
            with self.assertRaises(ValueError):
                verify(public,manifest,signature,apk)

if __name__ == "__main__":
    unittest.main()
