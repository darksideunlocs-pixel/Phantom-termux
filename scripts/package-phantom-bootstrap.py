#!/usr/bin/env python3
"""Package four verified PHANTOM-prefix bootstrap archives into one manifest bundle."""
from __future__ import annotations
import argparse
import hashlib
import json
import shutil
import zipfile
from pathlib import Path

ARCHES = ("aarch64", "arm", "i686", "x86_64")
APP_ID = "com.phantom.termux"
PATCH_SET = "phantom-minimal-bootstrap-v1"
PREFIX = "/data/data/com.phantom.termux/files/usr"

def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()

def validate_archive(path: Path) -> None:
    with zipfile.ZipFile(path) as archive:
        names = [entry.filename for entry in archive.infolist()]
        normalized = {name.removeprefix("./").rstrip("/") for name in names}
        if not any(name in normalized for name in ("bin/bash", "usr/bin/bash")):
            raise SystemExit(f"{path}: missing bash executable")
        if not any(name in normalized for name in ("bin/apt", "usr/bin/apt")):
            raise SystemExit(f"{path}: missing apt executable")
        for name in names:
            normalized_name = name.removeprefix("./")
            if normalized_name.startswith("/") or ".." in Path(normalized_name).parts:
                raise SystemExit(f"{path}: unsafe archive path: {name!r}")
        if not any(name.endswith("SYMLINKS.txt") for name in names):
            raise SystemExit(f"{path}: missing Termux SYMLINKS.txt metadata")

def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--source-commit", required=True)
    args = parser.parse_args()
    if len(args.source_commit) != 40 or any(c not in "0123456789abcdef" for c in args.source_commit):
        raise SystemExit("--source-commit must be a full lowercase commit SHA")
    args.output.mkdir(parents=True, exist_ok=True)
    archive_hashes: dict[str, str] = {}
    for arch in ARCHES:
        candidates = list(args.input.rglob(f"{arch}.zip"))
        if len(candidates) != 1:
            raise SystemExit(f"Expected exactly one {arch}.zip, found {len(candidates)}")
        source = candidates[0]
        validate_archive(source)
        destination = args.output / f"{arch}.zip"
        shutil.copyfile(source, destination)
        archive_hashes[arch] = sha256(destination)
    manifest = {
        "application_id": APP_ID,
        "prefix": PREFIX,
        "source_repository": "https://github.com/termux/termux-packages",
        "source_commit": args.source_commit,
        "patch_set": PATCH_SET,
        "archives": archive_hashes,
    }
    (args.output / "manifest.json").write_text(
        json.dumps(manifest, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )

if __name__ == "__main__":
    main()
