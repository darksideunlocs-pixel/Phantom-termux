# PHANTOM package identity migration plan

## Status

**Not yet implemented.** CORE and FULL currently build with Android application ID
`com.termux`. Do not change only the Gradle `applicationId`: the current
Termux bootstrap binaries and shared runtime constants assume the
`/data/data/com.termux/files/usr` prefix.

The current debug APKs are suitable for build validation, not as a side-by-side
install with official Termux. Back up existing Termux data before replacing
anything.

## Target identity

Use one PHANTOM application ID for both editions so CORE and FULL remain
mutually exclusive editions of PHANTOM but can coexist with official Termux:

- Proposed application ID: `com.phantom.termux`
- Proposed runtime prefix: `/data/data/com.phantom.termux/files/usr`
- Proposed shared files authority: `com.phantom.termux.files`
- Proposed RUN_COMMAND permission: `com.phantom.termux.permission.RUN_COMMAND`

CORE and FULL should share the same application ID and runtime prefix. They
should not be separately installable from each other unless a deliberate
separate-data migration is designed.

## Required coordinated work

1. **Inventory all identity-dependent values**
   - `app/build.gradle`: namespace, applicationId, manifest placeholders.
   - `TermuxConstants.java`: package name, private data path, prefix/home paths,
     app-specific authorities, permissions, component names, preferences names.
   - Main and flavor manifests: shared UID declaration, providers, authorities,
     services, receivers, exported components and intent filters.
   - `strings.xml`, resource XML, shortcuts, notification and deep-link intents.
   - Any plugin integration or scripts that refer to `com.termux`.
2. **Build a PHANTOM bootstrap**
   - Rebuild every supported architecture for the PHANTOM prefix.
   - Rebuild native libraries and any binaries with a compiled-in Termux prefix.
   - Verify bootstrap archive checksums and record provenance.
   - Do not rename or patch existing bootstrap ZIP paths; binaries must actually
     be built for the new prefix.
3. **Coordinate app constants and manifests**
   - Define one build-time package identity and derive authorities/permissions
     from it where supported.
   - Keep Java source namespaces separate from Android application ID; do not
     bulk-rename `com.termux.*` Java packages as a shortcut.
   - Remove the shared-UID declaration unless a specifically reviewed,
     supported use case requires it. Android shared UIDs are deprecated and
     cannot be used to share data with official Termux without matching signing.
4. **Preserve user data safely**
   - Treat the new prefix as a fresh installation initially.
   - Add an explicit, user-approved import/export path for home files and
     package lists; do not attempt privileged copying from another app's
     private data directory.
   - Never silently delete or overwrite an existing Termux installation.
5. **Automated validation**
   - Build CORE and FULL for both bootstrap variants and all supported ABIs.
   - Assert the merged manifest package, provider authorities and permission
     names match the PHANTOM identity.
   - Inspect each bootstrap archive and verify its embedded prefix.
   - Run install/start/session/package-manager smoke tests on a clean emulator.
   - Verify official Termux and PHANTOM can both remain installed.
   - Test upgrades, uninstall behavior, backup/restore, and failure recovery.

## Release gates

Do not mark side-by-side installation as supported until all of the following
are true:

- PHANTOM-prefix bootstrap archives exist for every shipped architecture.
- No runtime executable still expects the official Termux prefix.
- Merged manifests and Android authorities are unique to PHANTOM.
- CORE and FULL install and launch on a clean Android test device.
- Official Termux remains installed and launches independently.
- Data import/export is documented and has a tested recovery path.
- Release APKs are signed with a stable owner-controlled key; private signing
  material is stored only in protected CI secrets, never in the repository.

## Current safe next milestone

Complete the identity inventory and bootstrap build pipeline first. Until then,
keep `applicationId "com.termux"` and clearly label current APKs as debug-only
and mutually exclusive with official Termux.
