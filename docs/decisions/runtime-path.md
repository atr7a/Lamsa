# Decision: on-device runtime execution path (W^X) — stage 4

## Context

Android 10+ (targetSdk 29+) enforces W^X for app-private storage: `execve()` on any file inside
`filesDir/`, `cacheDir/` or external app storage is blocked by SELinux (`execute_no_denied`). The
WP-8 hidden runtime (`filesDir/runtime/`) therefore **cannot** `exec()` a downloaded binary placed
there. Any tool that claims "python3 installed to app storage and executed" is false on modern
Android.

The master plan (المرحلة 4، §5/§19/§21) requires: real runtime state files, binary verification,
real terminal sessions, and an honest size/developer story — without pretending a capability exists.

## Decision

Combinable paths, in this order:

- **Path A — native libs in `jniLibs/`**: any future binary shipped in the APK must land in
  `applicationInfo.nativeLibraryDir`, which is exec-allowed. Additions require a reviewed size and
  license check; no environment or agent is downloaded after installation.
- **Path C — privileged delegation**: Shizuku `rish` may be used for an explicitly enabled command
  when the user has installed and authorized Shizuku. Lamsa does not use PRoot or Termux.

Companions: **A+C** (A only for reviewed APK-native binaries, C only for user-authorized Shizuku).

**Explicitly rejected**: downloading executables into `filesDir/bin` and exec'ing them (blocked by
W^X), and shipping full python/node/git inside the APK (unacceptable APK-size impact for §21's
115 MiB budget).

## Honesty rules (enforced in code)

- A tool is reported "installed" **only** after `BinaryVerifier` passes: SHA-256, ABI,
  execute permission, non-empty version, path inside the runtime root
  (`coding/BinaryVerifier.kt`, tests in `RuntimeStateStoreTest`/`BinaryVerifierTest`).
- Python/Node/Git are **not shown as installed** unless the verified manifest
  (`runtime_manifest.json`) contains them.
- `SandboxTerminal` remains a controlled command runner (allowlist, secret-stripping, timeouts);
  it is **not** advertised as a full PTY terminal.

## Verification status

- SHA-256/ABI/exec/version/path verification + five state files
  (`installed_tools.json`, `media_index.json`, `runtime_manifest.json`,
  `runtime_install_history.json`, `runtime_sessions.json`): unit-tested, IMPLEMENTED_AND_TESTED.
- **W^X proof** (`adb shell run-as com.lamsa.agent ls -l files/runtime/bin` + exec attempt):
  DEVICE_TEST_REQUIRED — recorded in `docs/CAPABILITY_MATRIX.md`.
- **Real PTY sessions** (terminal-emulator, multi-session, stdin/stdout/stderr separated, Ctrl+C,
  session recovery across restart): DEVICE_TEST_REQUIRED; `runtime_sessions.json` already carries
  the recovery bookkeeping (`needsRecovery`).
