"""Encrypted local secrets vault. Secrets never leave this device.

Requires the 'cryptography' package. The vault uses scrypt for key derivation
and AES-256-GCM for authenticated encryption. A forgotten passphrase cannot
be recovered.
"""
from __future__ import annotations

import base64
import json
import os
import re
import secrets
import tempfile
from pathlib import Path
from typing import Dict

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

MAGIC = "PHANTOM-VAULT"
VERSION = 1
AAD = b"phantom-nightmare-vault:v1"
NAME_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")
MAX_FILE_BYTES = 1_048_576


class VaultError(Exception):
    """Raised for invalid vault state, credentials, or input."""


def default_vault_path() -> Path:
    override = os.environ.get("PHANTOM_VAULT_PATH")
    if override:
        return Path(override).expanduser()
    return Path.home() / ".config" / "phantom" / "vault.json"


def _derive(passphrase: str, salt: bytes) -> bytes:
    if not isinstance(passphrase, str) or len(passphrase) < 12:
        raise VaultError("Passphrase must contain at least 12 characters.")
    import hashlib
    return hashlib.scrypt(passphrase.encode("utf-8"), salt=salt, n=2**14, r=8, p=1, dklen=32)


def _validate_name(name: str) -> None:
    if not NAME_RE.fullmatch(name or ""):
        raise VaultError("Entry name must be 1-64 characters: letters, numbers, dot, underscore, hyphen.")


def _read(path: Path) -> dict:
    if path.is_symlink():
        raise VaultError("Refusing to open a symlink as the vault.")
    try:
        if path.stat().st_size > MAX_FILE_BYTES:
            raise VaultError("Vault file is larger than the allowed limit.")
        doc = json.loads(path.read_text(encoding="utf-8"))
    except FileNotFoundError as exc:
        raise VaultError("Vault not initialized. Run: phantom vault init") from exc
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        raise VaultError(f"Cannot read vault: {exc}") from exc
    if not isinstance(doc, dict) or doc.get("magic") != MAGIC or doc.get("version") != VERSION:
        raise VaultError("Unsupported or invalid vault file.")
    return doc


def _decrypt(path: Path, passphrase: str) -> Dict[str, str]:
    doc = _read(path)
    try:
        salt = base64.b64decode(doc["salt"], validate=True)
        nonce = base64.b64decode(doc["nonce"], validate=True)
        ciphertext = base64.b64decode(doc["ciphertext"], validate=True)
        key = _derive(passphrase, salt)
        clear = AESGCM(key).decrypt(nonce, ciphertext, AAD)
        values = json.loads(clear.decode("utf-8"))
    except VaultError:
        raise
    except Exception as exc:
        raise VaultError("Vault authentication failed. Check the passphrase or file integrity.") from exc
    if not isinstance(values, dict) or not all(isinstance(k, str) and isinstance(v, str) for k, v in values.items()):
        raise VaultError("Vault contents are invalid.")
    return values


def _write(path: Path, values: Dict[str, str], passphrase: str, salt: bytes | None = None) -> None:
    path = path.expanduser()
    if path.is_symlink():
        raise VaultError("Refusing to overwrite a symlink as the vault.")
    salt = salt or secrets.token_bytes(16)
    nonce = secrets.token_bytes(12)
    key = _derive(passphrase, salt)
    ciphertext = AESGCM(key).encrypt(nonce, json.dumps(values, sort_keys=True).encode("utf-8"), AAD)
    doc = {
        "magic": MAGIC,
        "version": VERSION,
        "kdf": "scrypt-n16384-r8-p1",
        "cipher": "AES-256-GCM",
        "salt": base64.b64encode(salt).decode("ascii"),
        "nonce": base64.b64encode(nonce).decode("ascii"),
        "ciphertext": base64.b64encode(ciphertext).decode("ascii"),
    }
    path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    try:
        os.chmod(path.parent, 0o700)
    except OSError:
        pass
    fd, temp_name = tempfile.mkstemp(prefix=".phantom-vault-", dir=str(path.parent))
    try:
        os.fchmod(fd, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as stream:
            json.dump(doc, stream, separators=(",", ":"))
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temp_name, path)
        try:
            os.chmod(path, 0o600)
        except OSError:
            pass
    finally:
        try:
            os.unlink(temp_name)
        except FileNotFoundError:
            pass


def initialize(path: Path, passphrase: str) -> None:
    if path.exists():
        raise VaultError("Vault already exists. Use vault set to add entries.")
    _write(path, {}, passphrase)


def set_secret(path: Path, passphrase: str, name: str, value: str) -> None:
    _validate_name(name)
    if not isinstance(value, str) or not value:
        raise VaultError("Secret value cannot be empty.")
    values = _decrypt(path, passphrase)
    values[name] = value
    _write(path, values, passphrase)


def get_secret(path: Path, passphrase: str, name: str) -> str:
    _validate_name(name)
    values = _decrypt(path, passphrase)
    if name not in values:
        raise VaultError(f"No vault entry named '{name}'.")
    return values[name]


def list_names(path: Path, passphrase: str) -> list[str]:
    return sorted(_decrypt(path, passphrase))


def delete_secret(path: Path, passphrase: str, name: str) -> None:
    _validate_name(name)
    values = _decrypt(path, passphrase)
    if name not in values:
        raise VaultError(f"No vault entry named '{name}'.")
    del values[name]
    _write(path, values, passphrase)
