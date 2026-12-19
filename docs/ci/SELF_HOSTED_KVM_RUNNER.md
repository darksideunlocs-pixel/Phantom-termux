# Self-hosted Android/KVM runner setup

This repository's Android emulator workflow currently uses GitHub-hosted `ubuntu-latest`. Run #97 demonstrated that this hosted runner exposed a working `/dev/kvm` device, so a dedicated runner is optional rather than a prerequisite for the current v0.5 pipeline.

Use this guide only on a Linux x86_64 machine you own or administer. Do not register a personal workstation as a runner for untrusted pull requests: repository workflows execute code on the runner. Prefer a dedicated, disposable VM with no personal credentials or sensitive files.

## 1. Host prerequisites

- x86_64 Linux with CPU virtualization enabled in firmware and exposed to the guest VM.
- KVM kernel modules loaded; `/dev/kvm` exists.
- At least 4 vCPU, 12 GB RAM, and 40 GB free disk for Android SDK, NDK, Gradle caches, and emulator images.
- Java 21, Git, curl, unzip, and standard build tools.
- Network access to GitHub, Android SDK repositories, Maven mirrors, and public provider APIs.

Check the host before registering:

```bash
uname -m
test -c /dev/kvm
ls -l /dev/kvm
id
sudo apt-get update
sudo apt-get install -y qemu-kvm libvirt-daemon-system libvirt-clients bridge-utils cpu-checker
sudo usermod -aG kvm "$USER"
```

Log out and back in after changing group membership, then verify:

```bash
test -r /dev/kvm && test -w /dev/kvm
kvm-ok || true
```

Do not use `chmod 666 /dev/kvm` as a permanent host configuration. Prefer the `kvm` group and narrowly scoped device permissions.

## 2. Register the runner

In GitHub, open **Settings → Actions → Runners → New self-hosted runner**. Choose Linux and x64, then follow the current GitHub-provided download and configuration commands on the host. The registration token is short-lived and must be copied directly from GitHub; never commit it, paste it into chat, or store it in the repository.

During configuration, add the custom label `phantom-kvm`.

Install the runner as a service using GitHub's displayed commands. Confirm the runner appears **Idle** under repository Actions runners before changing workflow routing.

## 3. Route the workflow only after runner validation

The current workflow intentionally remains on `ubuntu-latest`. After the runner is registered, tested, and available, change this line in `.github/workflows/phantom-v04-android.yml`:

```yaml
runs-on: ubuntu-latest
```

to:

```yaml
runs-on: [self-hosted, linux, x64, phantom-kvm]
```

Keep the KVM preflight in the workflow. It must verify that the runner process can read and write `/dev/kvm` before starting the emulator. Do not silently fall back to software emulation for this CI gate.

## 4. Validate before relying on it

1. Confirm runner status is Idle.
2. Dispatch the Android workflow on the v0.5 branch.
3. Confirm the job was assigned to the `phantom-kvm` runner.
4. Confirm the KVM preflight passes as the runner service account.
5. Confirm Android 15 x86_64 boots with hardware acceleration.
6. Confirm APK install and dashboard launch.
7. Confirm each of the ten provider diagnostics reports non-empty parsed results.
8. Confirm artifact upload, then independently verify APK SHA-256 and signing metadata.
9. Keep the hosted runner workflow available as a fallback until the self-hosted route has passed repeated clean runs.

## Security and operations

- Use a dedicated machine or VM, not a daily-use workstation.
- Do not expose the runner to public-fork pull requests.
- Keep runner software, OS packages, Java, Android SDK, and NDK patched.
- Restrict who can edit workflows and trigger jobs on the runner.
- Use ephemeral runners for higher-risk workloads where practical.
- Never put signing keys, personal SSH keys, cloud credentials, or long-lived tokens on the runner.
- This workflow currently builds a **debug APK**. A debug build is not a production release and should not be described as a production-signed release.