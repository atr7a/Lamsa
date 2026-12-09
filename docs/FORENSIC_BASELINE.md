# FORENSIC BASELINE — Stage 1

Point-in-time audit of the repository state the master plan starts from.
Baseline commit: `0f4c365` (tag `pre-stage-1`), branch `main`.

## Facts verified on the baseline

- Branch `main` is the only branch in active use; all earlier work branches are gone.
- 478 Kotlin source files under `app/src/main/java`; single Gradle module `:app`;
  Kotlin 2.x, compileSdk 37, minSdk 30, Gradle 9.9.1.
- Unit-test gate at baseline: 265 tests, 0 failures; `assembleDebug` APK
  95,620,776 bytes (≈ 91 MiB); CI green on `main`
  (run 48181736505, artifact `lamsa-debug-apk`, 92 MB).
- `sqlite-jdbc` finding from the plan is **already fixed**: it is declared as
  `testImplementation` only (`app/build.gradle.kts`), so it never ships in the APK.

## Root junk files — removed in stage 1

`server.mjs`, `package.json`, `public/`, `metadata.json`, `llms.txt`, `rust/`
(`lamsa_core`), `core-rust/` were verified unreferenced before deletion:

- not in `settings.gradle.kts` or any Gradle build script;
- not in any GitHub Actions workflow (`.github/workflows/`);
- not referenced by any Kotlin/XML source (`grep` over `app/src`);
- not mentioned by `README.md`, `CITATION.cff` or CI scripts.

All were leftovers from an earlier web/preview scaffold and a Rust-core experiment
that never shipped. Deleted with `git rm -r` in the stage-1 commit.

## CI contents

Workflows under `.github/workflows/` are read-only from this session's perspective:
they build, test, lint and upload the debug APK artifact on push to `main`. No
workflow writes releases or secrets. The public install link serves the CI artifact
via `nightly.link`.

## Dispatch-path security model (verified)

1. `ZeroPlaceboCapabilityEnforcer` (Settings-backed): hides non-enabled tool specs
   from the model and denies runtime calls with `BLOCKED:` reasons
   (`policy/CapabilityAccessGate.kt`).
2. **New in stage 1:** `CapabilityResolver` (`core/CapabilityResolver.kt`) — a
   second, stateful gate consulted on *every* dispatch before a module runs, with
   outcome recording (`recordSuccess` / `recordFailure`). Registered tools cannot
   bypass it; unregistered tools remain covered by gate 1, confirmation gates and
   module registration. Proofs: `CapabilityResolverGateTest`.
3. Per-call confirmation gates (`ConfirmPolicyGate`, `RiskJudge`, `FixedSend`,
   three-tier `permissionMode`) remain unchanged and run in addition.
