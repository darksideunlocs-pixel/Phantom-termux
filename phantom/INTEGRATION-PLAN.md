# PHANTOM TERMUX Android integration — v0.1

This branch is the first integration layer on top of the supplied Termux app fork.

## Confirmed repository baseline
- Upstream-derived Termux app with Gradle modules `:app`, `:termux-shared`, `:terminal-emulator`, and `:terminal-view`.
- App module currently uses namespace and application identity `com.termux`.
- Bootstrap artifacts are fetched from the Termux packages release and are compiled for a fixed Termux prefix.
- Android minimum SDK is 21; compile SDK is 36; Gradle wrapper is 9.2.1.

## v0.1 changes
- Add AndroidX Biometric dependency.
- Add an Android Keystore AES-256-GCM vault primitive. Callers must pass its Cipher to AndroidX BiometricPrompt via CryptoObject and use the Cipher only after successful authentication.
- Keep the vault primitive isolated from terminal startup until UI, recovery, and instrumentation tests are added.

## Important package identity / bootstrap constraint
Do not change the app ID or Termux shared-user identity as a simple Gradle flavor rename. The bootstrap binaries embed the Termux prefix, and Termux plugins rely on coordinated package identity and signing. A separate installable CORE and FULL pair requires a deliberate bootstrap strategy (rebuilding bootstrap for a PHANTOM prefix or using a single shared app identity with mutually exclusive build artifacts), manifest/authority review, and migration tests. This is not safe to guess in this first commit.

## Security scope
- Strong biometric authentication is requested by the Keystore key policy; Android decides which enrolled biometric modalities meet `BIOMETRIC_STRONG`. This code does not promise face and fingerprint both in sequence.
- Android Keystore protects key material, not plaintext while the app is unlocked or a compromised/rooted OS.
- No silent remote control, hidden persistence, or background code modification. Device pairing and remote changes must be authenticated, visible, and approved on the receiving device.
- Never commit signing keys, passwords, or release credentials. Release signing must use owner-controlled GitHub Actions secrets.

## Build
Use the repository's Gradle wrapper and Android SDK/NDK versions declared in `gradle.properties`. The existing Termux build may download bootstrap archives during the build. Verify checksums and inspect workflow artifacts before installing any APK.

## v0.2 edition targets
- Added Gradle `core` and `full` product flavors.
- CORE has no assistant source or assistant manifest component.
- FULL includes a voice-input command helper with a small safe command allowlist; it only suggests/copies commands and never executes them.
- Both flavors currently retain application ID `com.termux` because Termux constants and bootstrap binaries are hard-coded for that package/prefix. Android will allow only one flavor to be installed at a time; installing one replaces the other. Side-by-side installation is blocked until a PHANTOM-specific bootstrap is rebuilt and the Termux shared constants, permissions, authorities, app-data paths, and migrations are updated together.
- Debug APKs are unsigned beyond the repository's test debug key and are for testing only, not trusted production releases.
