import tempfile, unittest
from pathlib import Path
from phantom_nightmare.advisories import parse_requirements

class AdvisoryTests(unittest.TestCase):
    def test_parses_only_pinned_requirements(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"requirements.txt"
            p.write_text("# comment\nrequests==2.31.0\nflask>=2.0\nexample[extra]==1.2.3\n")
            self.assertEqual(parse_requirements(p),[("requests","2.31.0"),("example","1.2.3")])

if __name__ == "__main__":
    unittest.main()
