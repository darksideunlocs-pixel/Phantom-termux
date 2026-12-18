import json
import tempfile
import unittest
from pathlib import Path

from phantom_nightmare.vault import (
    VaultError, delete_secret, get_secret, initialize, list_names, set_secret,
)


class VaultTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.path = Path(self.temp.name) / "private" / "vault.json"
        self.password = "correct horse battery staple"
        initialize(self.path, self.password)

    def tearDown(self):
        self.temp.cleanup()

    def test_round_trip_and_list(self):
        set_secret(self.path, self.password, "api-token", "secret-value-123")
        self.assertEqual(get_secret(self.path, self.password, "api-token"), "secret-value-123")
        self.assertEqual(list_names(self.path, self.password), ["api-token"])
        self.assertNotIn("secret-value-123", self.path.read_text())

    def test_wrong_passphrase_rejected(self):
        with self.assertRaises(VaultError):
            list_names(self.path, "this is the wrong passphrase")

    def test_tampering_rejected(self):
        doc = json.loads(self.path.read_text())
        doc["ciphertext"] = doc["ciphertext"][:-4] + "AAAA"
        self.path.write_text(json.dumps(doc))
        with self.assertRaises(VaultError):
            list_names(self.path, self.password)

    def test_delete(self):
        set_secret(self.path, self.password, "remove-me", "value")
        delete_secret(self.path, self.password, "remove-me")
        self.assertEqual(list_names(self.path, self.password), [])

    def test_invalid_names_and_short_passphrase(self):
        with self.assertRaises(VaultError):
            set_secret(self.path, self.password, "../escape", "value")
        with self.assertRaises(VaultError):
            initialize(self.path.parent / "short.json", "short")

    def test_refuses_symlink(self):
        link = self.path.parent / "linked.json"
        link.symlink_to(self.path)
        with self.assertRaises(VaultError):
            list_names(link, self.password)


if __name__ == "__main__":
    unittest.main()
