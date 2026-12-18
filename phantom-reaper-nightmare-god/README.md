# PHANTOM REAPER NIGHTMARE GOD — v0.2 Security Suite

Android/Termux-first defensive security workspace, designed to run alongside the existing Phantom-termux fork. This is a modular integration layer, not a replacement Kali/BlackArch/Parrot distribution.

## v0.2 modules
- **HAUNT Intelligence:** local inventory, structured findings, JSON output.
- **NIGHTMARE Security Armory:** curated tool registry with Kali/Debian and Arch package hints; detects tools already installed.
- **Phantom Forge:** generates defensive validation scripts for a local lab (no weaponized exploit generation).
- **Particle Vault:** reserved integration point for encrypted local project secrets; v0.2 does not store credentials.
- **Phantom Remote:** reserved for explicitly paired, authenticated, user-approved remote administration; no hidden access or backdoor.
- **Search:** optional future adapter for metasearch; not required for local security checks.

## Current commands
```sh
python -m pip install -e .
phantom doctor
phantom catalog
phantom inventory
phantom url-check https://example.com
phantom code-audit ./your-source
phantom forge headers-check --output ./headers_check.py
pytest
```

## Android / Termux bootstrap
```sh
pkg update && pkg upgrade -y
pkg install python git openssl -y
git clone https://github.com/darksideunlocs-pixel/Phantom-termux.git
cd Phantom-termux/phantom-reaper-nightmare-god
python -m pip install -e .
phantom doctor
```
If the project is checked out on another branch, switch to `phantom-reaper/v0.2-security-suite`.

## Tool ecosystem integration
Kali Linux, BlackArch, and Parrot package sets are too large and have different dependency, architecture, license, and support constraints to safely bundle wholesale. This project keeps a searchable catalog and package hints. Install tools from their official distribution repositories, review licenses, and install only what you need. The catalog is intentionally curated, not a claim to contain every package.

## Scope and safety
Use only on systems and applications you own or have written permission to assess. v0.2 provides passive HTTP/TLS posture checks and local source-code heuristics. It does not generate payloads, persistence, credential theft, stealth, mass exploitation, or arbitrary-device exploit chains. The Forge template is a harmless validation script. Any future active lab checks must require an explicit target allowlist, isolated lab, logging, and rollback.

## Status
Source scaffolding committed on an isolated feature branch. Unit tests and Android build/device tests must run in CI/on a real device before calling this release validated. No APK is included in this commit.
