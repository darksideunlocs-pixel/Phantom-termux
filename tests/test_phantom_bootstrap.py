import hashlib
import json
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
PACKAGER = ROOT / "scripts" / "package-phantom-bootstrap.py"
PATCHER = ROOT / "scripts" / "patch-phantom-bootstrap-source.py"
SOURCE_COMMIT = "f9cfade6b829b54de7090ceca85719ae47e0d68e"
ARCHES = ("aarch64", "arm", "i686", "x86_64")


class PhantomBootstrapPackagerTests(unittest.TestCase):
    def make_archives(self, directory: Path, unsafe: bool = False) -> None:
        directory.mkdir(parents=True, exist_ok=True)
        for arch in ARCHES:
            with zipfile.ZipFile(directory / f"{arch}.zip", "w") as archive:
                archive.writestr("bin/bash", f"bash-{arch}")
                archive.writestr("bin/apt", f"apt-{arch}")
                archive.writestr("SYMLINKS.txt", "bash←bin/bash\n")
                if unsafe and arch == "aarch64":
                    archive.writestr("../outside.txt", "must reject")

    def run_packager(self, source: Path, output: Path) -> subprocess.CompletedProcess:
        return subprocess.run(
            [
                sys.executable,
                str(PACKAGER),
                "--input",
                str(source),
                "--output",
                str(output),
                "--source-commit",
                SOURCE_COMMIT,
            ],
            capture_output=True,
            text=True,
            check=False,
        )

    def test_four_archives_are_packaged_with_sha256_manifest(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp)
            source = base / "input"
            output = base / "output"
            self.make_archives(source)

            result = self.run_packager(source, output)

            self.assertEqual(result.returncode, 0, result.stderr)
            manifest = json.loads((output / "manifest.json").read_text())
            self.assertEqual(manifest["application_id"], "com.phantom.termux")
            self.assertEqual(
                manifest["prefix"],
                "/data/data/com.phantom.termux/files/usr",
            )
            self.assertEqual(manifest["source_commit"], SOURCE_COMMIT)
            self.assertEqual(set(manifest["archives"]), set(ARCHES))
            for arch in ARCHES:
                archive = output / f"{arch}.zip"
                self.assertTrue(archive.is_file())
                self.assertEqual(
                    manifest["archives"][arch],
                    hashlib.sha256(archive.read_bytes()).hexdigest(),
                )

    def test_missing_architecture_is_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp)
            source = base / "input"
            output = base / "output"
            self.make_archives(source)
            (source / "arm.zip").unlink()

            result = self.run_packager(source, output)

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("Expected exactly one arm.zip", result.stderr)

    def test_archive_path_traversal_is_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp)
            source = base / "input"
            output = base / "output"
            self.make_archives(source, unsafe=True)

            result = self.run_packager(source, output)

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("unsafe archive path", result.stderr)

    def test_headless_source_overlay_disables_only_optional_tk(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            python_dir = root / "packages/python"
            python_dir.mkdir(parents=True)
            (python_dir / "build.sh").write_text(
                'TERMUX_PKG_BUILD_DEPENDS="tk"\n'
                'for module in _bz2 _curses _lzma _multiprocessing _sqlite3 _ssl _tkinter zlib _zstd; do\n',
                encoding="utf-8",
            )
            tkinter = python_dir / "python-tkinter.subpackage.sh"
            tkinter.write_text("optional tkinter subpackage\n", encoding="utf-8")

            result = subprocess.run(
                [sys.executable, str(PATCHER), str(root)],
                capture_output=True, text=True, check=False,
            )

            self.assertEqual(result.returncode, 0, result.stderr)
            build = (python_dir / "build.sh").read_text(encoding="utf-8")
            self.assertIn('TERMUX_PKG_BUILD_DEPENDS=""', build)
            self.assertNotIn("_tkinter", build)
            self.assertTrue((python_dir / "python-tkinter.subpackage.disabled").is_file())
            self.assertFalse(tkinter.exists())
            self.assertIn("phantom-minimal-bootstrap-v1", (root / "PHANTOM-BOOTSTRAP-PATCHES.md").read_text())

    def test_headless_source_overlay_fails_closed_on_upstream_drift(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            python_dir = root / "packages/python"
            python_dir.mkdir(parents=True)
            (python_dir / "build.sh").write_text("changed upstream\n", encoding="utf-8")
            (python_dir / "python-tkinter.subpackage.sh").write_text("optional\n", encoding="utf-8")

            result = subprocess.run(
                [sys.executable, str(PATCHER), str(root)],
                capture_output=True, text=True, check=False,
            )

            self.assertNotEqual(result.returncode, 0)
            self.assertIn("Expected exactly one patch target", result.stderr)

    def test_bootstrap_build_shell_scripts_parse(self):
        for path in (
            ROOT / "scripts" / "prepare-phantom-bootstrap-source.sh",
            ROOT / "scripts" / "build-phantom-bootstrap.sh",
            ROOT / "scripts" / "run-android-emulator-smoke.sh",
        ):
            result = subprocess.run(
                ["bash", "-n", str(path)],
                capture_output=True,
                text=True,
                check=False,
            )
            self.assertEqual(result.returncode, 0, f"{path}: {result.stderr}")


if __name__ == "__main__":
    unittest.main()
