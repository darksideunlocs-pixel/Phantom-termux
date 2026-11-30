# PHANTOM vault backup envelope

Status: cryptographic format and unit tests are implemented. The FULL vault screen does not yet expose import/export actions; do not treat this as a completed recovery workflow.

## Purpose

The local vault is encrypted with an Android Keystore key bound to strong biometric authentication. That key is device-local and may be invalidated after biometric enrollment changes or device replacement. The portable envelope is a separate owner-controlled format that can protect an exported vault payload with a passphrase.

## Format v1

The binary envelope is:

| Field | Size |
|---|---:|
| Magic: PHVLTB01 | 8 bytes |
| Version (big-endian integer) | 4 bytes |
| PBKDF2 iteration count (big-endian integer) | 4 bytes |
| Random salt | 16 bytes |
| Random AES-GCM IV | 12 bytes |
| AES-256-GCM ciphertext and 128-bit tag | variable |

The 44-byte header is authenticated as AES-GCM additional authenticated data. A wrong passphrase, modified header, or modified ciphertext must fail authentication.

## Cryptographic parameters

- Key derivation: PBKDF2-HMAC-SHA256, 310,000 iterations, 256-bit output.
- Encryption: AES-256-GCM, 96-bit random IV, 128-bit authentication tag.
- Salt: 128 random bits.
- Passphrase: minimum 12 characters.
- Supported iteration bounds when reading: 100,000 to 1,000,000.
- Maximum plaintext: 16 MiB.
- Maximum envelope size: plaintext limit plus header and GCM tag.

Derived key bytes, salt, IV, and intermediate ciphertext buffers are cleared after use where practical. Callers remain responsible for clearing their passphrase char arrays and decrypted plaintext buffers.

## Recovery workflow still required

The next UI integration must:
1. Require strong biometric authentication before decrypting the local vault for export.
2. Encrypt the plaintext into this portable envelope using an owner-entered passphrase.
3. Write the envelope through Android's Storage Access Framework; never upload it automatically.
4. For import, decrypt and authenticate the envelope first, then require strong biometric authentication to encrypt it under the current device's Keystore key.
5. Write the new local vault atomically and clear plaintext/passphrase buffers on success, cancellation, or error.
6. Never delete the existing local vault until the imported replacement has been successfully written and verified.

The passphrase is not recoverable. If it is lost, the portable backup cannot be decrypted. This envelope does not replace the device-bound local vault or Android's biometric prompt.
