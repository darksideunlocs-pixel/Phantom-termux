# PHANTOM REAPER NIGHTMARE GOD — v0.3 Security Suite

Android/Termux-first defensive security workspace, designed to run alongside the existing Phantom-termux fork. This is a modular integration layer, not a replacement Kali/BlackArch/Parrot distribution.

## v0.3 milestone
- **HAUNT Intelligence:** local inventory, structured findings, JSON output.
- **NIGHTMARE Security Armory:** curated tool registry with Kali/Debian and Arch package hints; detects tools already installed.
- **Phantom Forge:** generates defensive validation scripts for a local lab (no weaponized exploit generation).
- **Particle Vault:** encrypted local secrets vault using scrypt key derivation and AES-256-GCM authenticated encryption. Passphrases are prompted without echo; vault files are written with restrictive permissions where supported.
- **Phantom Remote:** remains a future integration point for explicitly paired, authenticated, user-approved administration. No hidden access or backdoor.
- **OSV dependency audit:** checks pinned Python dependencies against the public OSV advisory service.

## Install in Termux
```sh
pkg update && pkg upgrade -y
pkg install python git openssl -y
git clone https://github.com/darksideunlocs-pixel/Phantom-termux.git
cd Phantom-termux
git checkout phantom-reaper/v0.2-security-suite
cd phantom-reaper-nightmare-god
python -m pip install -e .
phantom doctor
phantom catalog
```

## Particle Vault commands
```sh
phantom vault init
phantom vault set api-token
phantom vault get api-token
phantom vault list
phantom vault delete api-token
```
The vault prompts for its passphrase and secret values without echoing them. You may set `PHANTOM_VAULT_PATH` to choose a vault location, or pass `--path /private/path/vault.json` to each command. Use a unique passphrase of at least 12 characters. A forgotten passphrase cannot be recovered. Back up the encrypted vault file securely; do not put it in Git. This Python vault is not Android Keystore or biometric-backed storage; biometric integration remains a native Android milestone.

## Other commands
```sh
phantom inventory
phantom url-check https://example.com
phantom code-audit ./your-source
phantom forge headers-check --output ./headers_check.py
phantom dep-audit requirements.txt --output findings.json
python -m unittest discover -s tests -v
```

## Tool ecosystem integration
Kali Linux, BlackArch, and Parrot package sets are too large and have different dependency, architecture, license, and support constraints to safely bundle wholesale. This project keeps a searchable catalog and package hints. Install tools from their official distribution repositories, review licenses, and install only what you need. The catalog is intentionally curated, not a claim to contain every package.

## Security boundaries
Use only on systems and applications you own or have written permission to assess. Current checks are passive HTTP/TLS posture checks, local source-code heuristics, and dependency advisory lookups. The Forge template is a harmless validation script. No payloads, persistence, credential theft, stealth, mass exploitation, or arbitrary-device exploit chains are generated. Any future active lab checks must require an explicit target allowlist, isolated lab, logging, and rollback.

## Verification status
The GitHub-hosted Python CI can validate package tests, CLI startup, and catalog output. It does not establish Android APK compatibility or device behavior. The Particle Vault is encrypted at the Python layer; Android Keystore, face/fingerprint prompt integration, APK packaging, and physical-device tests remain separate milestones.
