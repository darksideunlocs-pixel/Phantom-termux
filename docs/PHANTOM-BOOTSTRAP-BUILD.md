# Building the PHANTOM-prefix bootstrap

The PHANTOM Android package needs its own bootstrap. A Gradle-only application ID change is unsafe because Termux packages embed the application data path into binaries and scripts.

## Build on Linux

Requirements:
- Linux host with Git, Python 3, and Docker installed and running.
- Enough free disk space for the Termux package-builder image, package source/build caches, and four ABI outputs.
- Permission to run Docker as the current user.

From the PHANTOM repository root:

\`\`\`bash
bash scripts/build-phantom-bootstrap.sh
\`\`\`

The script:
1. Checks that Docker is available.
2. Fetches the pinned Termux package-source commit \`f9cfade6b829b54de7090ceca85719ae47e0d68e\`.
3. Changes only the package-builder's app package name to \`com.phantom.termux\`; the Java namespace remains \`com.termux\`.
4. Applies the versioned headless-bootstrap overlay: it omits the optional Tk build dependency and keeps optional python-tkinter package metadata for dependency resolution while excluding that GUI-only package from the headless bootstrap. Python's command-line runtime and required core modules remain in the bootstrap; desktop Tk GUI support is intentionally not part of the Android terminal base image.
5. Uses the upstream \`scripts/build-bootstraps.sh\` builder in the official package-builder container.
6. Builds \`aarch64\`, \`arm\`, \`i686\`, and \`x86_64\` archives.
7. Validates the archives and writes a manifest with SHA-256 hashes.

Default output directory:

\`$HOME/phantom-bootstrap-build/phantom-prefix-bootstrap/\`

To choose a different work directory:

\`\`\`bash
PHANTOM_BOOTSTRAP_WORKDIR="$HOME/builds/phantom-bootstrap" bash scripts/build-phantom-bootstrap.sh
\`\`\`

The script refuses to overwrite an existing source checkout. Choose a new work directory for a fresh build rather than deleting an existing build automatically.

## GitHub Actions build

The same pinned source and four-ABI build are available in the [PHANTOM bootstrap workflow](../.github/workflows/phantom-bootstrap.yml). It uploads a combined \`phantom-prefix-bootstrap-four-abi\` artifact after all four archives pass validation.

## Important status

The bootstrap bundle is a build artifact, not an installable Android APK. It is **not yet integrated into the app runtime**. The app still needs the coordinated package identity, namespace, component-name, manifest authority, bootstrap embedding, and update/import-export changes, followed by Android coexistence and device acceptance tests. Do not rename the Gradle application ID or install an APK over official Termux as a substitute for that migration.
