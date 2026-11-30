# PHANTOM production signing key setup

Production signing keys belong to the repository owner. Do not generate them in ChatGPT, CI, or a public repository. Run this only on your trusted Linux computer:

```bash
bash scripts/create-release-keys.sh
```

The script creates two separate keys in the git-ignored `release-keys/` directory:
- `phantom-release.jks`: Android APK signing key.
- `phantom-ed25519-private.pem`: detached release-manifest signing key, encrypted with a passphrase.
- `phantom-ed25519-public.pem`: public verification key.

It prints:
- SHA-256 of the public PEM file. This is the trusted pin required by `scripts/verify_release.py`.
- SHA-256 of the Android signing certificate. This is the signer digest included in each signed release manifest.

Keep at least two offline backups of both private keys and their passwords. Do not upload the private files to this repository, a chat, an issue, or an artifact. The public key and its SHA-256 pin must be distributed through a separate trusted channel.

## GitHub Actions secrets (only after release gates pass)

If/when a production release workflow is enabled, configure these repository Actions secrets yourself:
- `PHANTOM_KEYSTORE_BASE64`: base64-encoded JKS file.
- `PHANTOM_KEYSTORE_PASSWORD`
- `PHANTOM_KEY_ALIAS`
- `PHANTOM_KEY_PASSWORD`
- `PHANTOM_ED25519_PRIVATE_KEY_BASE64`: base64-encoded encrypted PEM.
- `PHANTOM_ED25519_PRIVATE_KEY_PASSWORD`
- `PHANTOM_ED25519_PUBLIC_KEY_SHA256`: SHA-256 of the PEM public-key file.

Never use the existing upstream Termux test/debug keystore for a production release. The current PHANTOM builds still use the `com.termux` application ID and are not eligible for a side-by-side production release. Key generation does not remove that blocker.

## Local release build configuration

After the package/bootstrap identity migration and device acceptance are complete, set these variables in a private shell on the trusted Linux computer:

```bash
export PHANTOM_KEYSTORE_PATH="$HOME/secure/phantom-release.jks"
export PHANTOM_KEYSTORE_PASSWORD='(enter privately; do not paste into shell history)'
export PHANTOM_KEY_ALIAS='phantom-release'
export PHANTOM_KEY_PASSWORD='(enter privately; do not paste into shell history)'
```

Then build the matching release variant, for example:

```bash
./gradlew :app:assembleFullRelease
```

The Gradle release task refuses to package without all four values and an existing keystore file. Debug builds use the machine-local Android Gradle debug keystore and do not read production signing secrets. The previously committed untrusted test keystore and its custom Gradle signing configuration have been removed from the current tree. Do not configure GitHub Actions production secrets or publish release variants while the package identity gate remains blocked.
