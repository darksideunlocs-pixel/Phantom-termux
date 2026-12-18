import json, unittest
from pathlib import Path
from phantom_nightmare import __version__

class CoreTests(unittest.TestCase):
    def test_version(self):
        self.assertEqual(__version__, "0.2.0")
    def test_catalog_is_valid_and_has_distro_mappings(self):
        p = Path(__file__).parents[1] / "src/phantom_nightmare/catalog.json"
        data = json.loads(p.read_text())
        self.assertGreaterEqual(len(data), 15)
        for item in data:
            self.assertTrue(item["name"])
            self.assertTrue(item["kali"])
            self.assertTrue(item["arch"])
            self.assertTrue(item["parrot"])
    def test_no_duplicate_tool_names(self):
        p = Path(__file__).parents[1] / "src/phantom_nightmare/catalog.json"
        data = json.loads(p.read_text())
        names = [x["name"] for x in data]
        self.assertEqual(len(names), len(set(names)))

if __name__ == "__main__":
    unittest.main()
