#!/usr/bin/env python3
"""Validate PHANTOM's curated, defensive package catalog."""
import json
import sys
from pathlib import Path
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[1]
CATALOG_PATH = ROOT / "catalog/packages.json"
BUNDLED_PATH = ROOT / "app/src/main/assets/phantom/packages.json"
DATA = json.loads(CATALOG_PATH.read_text(encoding="utf-8"))
BUNDLED_DATA = json.loads(BUNDLED_PATH.read_text(encoding="utf-8"))
REQUIRED = {"id", "name", "source", "package", "compatibility", "purpose", "risk", "installable"}
ALLOWED_COMPAT = {"android-native", "proot-linux", "root-required", "desktop-only", "unknown"}
ALLOWED_RISK = {"low", "medium", "high"}

def fail(message):
    raise SystemExit("catalog validation failed: " + message)

if DATA != BUNDLED_DATA:
    fail("bundled app catalog is out of sync with catalog/packages.json")

if DATA.get("schema_version") != 1:
    fail("unsupported catalog schema_version")
if not isinstance(DATA.get("catalog_version"), str) or not DATA["catalog_version"]:
    fail("catalog_version is required")

sources = DATA.get("sources", [])
source_ids = {item.get("id") for item in sources}
if len(source_ids) != len(sources):
    fail("duplicate source id")
for source in sources:
    if not source.get("id") or not source.get("name"):
        fail("every source needs a non-empty id and name")
    if source.get("trust") not in {"official", "upstream-reference", "community"}:
        fail("invalid source trust classification: " + str(source.get("id")))
    if source.get("trust") == "community" and source.get("enabled_by_default") is not False:
        fail("community source must be opt-in: " + str(source.get("id")))
    parsed = urlparse(source.get("url", ""))
    if parsed.scheme != "https" or not parsed.netloc:
        fail("source URL must be HTTPS: " + str(source.get("id")))
packages = DATA.get("packages", [])
ids = [item.get("id") for item in packages]
if len(ids) != len(set(ids)):
    fail("duplicate package id")
for item in packages:
    missing = REQUIRED - item.keys()
    if missing:
        fail(str(item.get("id")) + " missing " + ", ".join(sorted(missing)))
    if not isinstance(item.get("installable"), bool):
        fail(str(item["id"]) + " installable must be boolean")
    if item["source"] not in source_ids:
        fail(str(item["id"]) + " references unknown source")
    if item["compatibility"] not in ALLOWED_COMPAT:
        fail(str(item["id"]) + " has invalid compatibility")
    if item["risk"] not in ALLOWED_RISK:
        fail(str(item["id"]) + " has invalid risk")
    if item["risk"] == "high" and not item.get("requires_authorization"):
        fail(str(item["id"]) + " high-risk entry must require authorization")
    if item.get("install_command") or item.get("auto_execute") or item.get("command"):
        fail(str(item["id"]) + " must not include executable command fields")
    if item["risk"] == "high" and item.get("compatibility") == "unknown":
        fail(str(item["id"]) + " high-risk entry cannot have unknown compatibility")
if DATA.get("policy", {}).get("community_repositories_opt_in") is not True:
    fail("community repositories must be opt-in")
print(f"Catalog valid: {len(packages)} entries, {len(sources)} sources")
