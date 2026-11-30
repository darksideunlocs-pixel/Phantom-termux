#!/usr/bin/env python3
"""Copy the canonical package catalog into the Android app's bundled assets."""
from pathlib import Path
import json

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "catalog" / "packages.json"
TARGET = ROOT / "app" / "src" / "main" / "assets" / "phantom" / "packages.json"

if not SOURCE.is_file():
    raise SystemExit(f"canonical catalog missing: {SOURCE}")
try:
    json.loads(SOURCE.read_text(encoding="utf-8"))
except json.JSONDecodeError as exc:
    raise SystemExit(f"canonical catalog is invalid JSON: {exc}") from exc

TARGET.parent.mkdir(parents=True, exist_ok=True)
TARGET.write_bytes(SOURCE.read_bytes())
print(f"Synchronized {SOURCE.relative_to(ROOT)} -> {TARGET.relative_to(ROOT)}")
