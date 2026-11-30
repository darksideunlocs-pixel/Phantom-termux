#!/usr/bin/env python3
"""Apply PHANTOM's minimal-bootstrap policy to a pinned Termux source checkout."""
from __future__ import annotations
import argparse
from pathlib import Path

def replace_once(path: Path, old: str, new: str) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    if count != 1:
        raise SystemExit(f"Expected exactly one patch target in {path}, found {count}; refusing ambiguous patch.")
    path.write_text(text.replace(old, new), encoding="utf-8")

def patch_source(root: Path) -> None:
    python_build = root / "packages/python/build.sh"
    replace_once(python_build, 'TERMUX_PKG_BUILD_DEPENDS="tk"', 'TERMUX_PKG_BUILD_DEPENDS=""')
    replace_once(
        python_build,
        "for module in _bz2 _curses _lzma _multiprocessing _sqlite3 _ssl _tkinter zlib _zstd; do",
        "for module in _bz2 _curses _lzma _multiprocessing _sqlite3 _ssl zlib _zstd; do",
    )
    # Keep optional subpackage metadata so third-party dependency resolution can
    # still resolve packages that declare python-tkinter. The headless bootstrap
    # does not install this GUI-only subpackage.
    tkinter_subpackage = root / "packages/python/python-tkinter.subpackage.sh"
    if not tkinter_subpackage.is_file():
        raise SystemExit(f"Expected optional Tk subpackage metadata not found: {tkinter_subpackage}")

    (root / "PHANTOM-BOOTSTRAP-PATCHES.md").write_text(
        "# PHANTOM bootstrap source overlays\n\n"
        "- Patch set: phantom-minimal-bootstrap-v1\n"
        "- Base: pinned Termux source commit f9cfade6b829b54de7090ceca85719ae47e0d68e\n"
        "- Python: omit the optional Tk build dependency and _tkinter hard requirement. "
        "The Android terminal bootstrap is headless; Python CLI, SSL, SQLite, compression "
        "and other required modules remain mandatory. The optional python-tkinter GUI "
        "subpackage metadata is retained for dependency resolution but is not included in the headless bootstrap.\n"
        "- Applied by the versioned PHANTOM preparation script; patching fails closed "
        "if upstream targets change.\n",
        encoding="utf-8",
    )

def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("source_root", type=Path)
    args = parser.parse_args()
    patch_source(args.source_root)
    print("Applied PHANTOM minimal-headless-bootstrap-v1 source overlays.")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
