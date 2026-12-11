# TEST EVIDENCE — Sovereign recovery

Every claim in this file is backed by a command run or a CI run id. Nothing is asserted from code
reading alone.

## CI runs (all `success`, branch main)

| Run | Commit | Phase | Result |
|---|---|---|---|
| 48422168037 | `68b4d76` | 1 | build + tests + lint + assemble green |
| 48448810930 | `75441e9` | 2 | green |
| 48459721414 | `e76b256` | 2+3 | build/tests green in-run; artifact-upload step failed on GitHub infra (`Failed to FinalizeArtifact`, HTML-as-JSON) — re-triggered |
| 48462835518 | `72a0867` | 2+3 | green |
| 48466800067 | `24ac130` | 4 | green |
| 48472064322 | `f5ebe9c` | 5 | green |
| 48579768129 | `f719080` | 6 | green |
| (Phase 7 run) | (final commit) | 7 | recorded in MIGRATION_STATE after push |

## Local gates (memory-constrained profile, per package)

Command: `./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain`
with `-Dorg.gradle.jvmargs="-Xmx1536m …"` + `-Dkotlin.daemon.jvm.options="-Xmx1280m" --max-workers=1`.

| Package | Tests | Failures | APK bytes |
|---|---|---|---|
| pre-recovery-2 (Phase 1) | 385 | 0 | 97,296,824 |
| pre-recovery-3 (Phase 2) | 393 | 0 | 97,249,053 |
| pre-recovery-4 (Phase 2+3) | 415 | 0 | 97,819,566 |
| pre-recovery-5 (Phase 4) | 421 | 0 | 97,819,566 |
| pre-recovery-6 (Phase 5) | 426 | 0 | 97,819,566 |
| pre-recovery-7 (Phase 6) | 429 | 0 | 97,819,566 |
| pre-recovery-8 (Phase 7) | 429 | 0 | 97,819,566 |

## Evidence-bearing test classes (new during recovery)

- `SkillsLifecycleTest` (8) — vault reachability, unsafe-content reject over a real local HTTP
  server, uninstall, update-in-place, SHA-256 integrity, enable/disable gating, grounded search.
- `SkillUpdateImportTest` (10) — inspect without writes, license parsing, update
  changed/unchanged/unsafe/not-installed, import valid/no-frontmatter/unsafe, invocation wiring.
- `SkillAgentToolLoopTest` (2) — installed skill → prompt catalog → real tool execution → ledger
  record → skill-cited reply; no-skills vault keeps the prompt unchanged.
- `MultiFileIntelligenceTest` (12) — refs+checksums, failure recording, unsupported format, no-loss
  chunking, retrieval citations, consolidation, contradictions, no false conflict, dependency edges,
  unified spec, PDF/DOCX/XLSX round-trips, 3-doc stress.
- `OrchestrationPlanBuildTest` (6) — resume-context injection, no injection on fresh ledger,
  persistence round-trip, no-overwrite/blank guards, goal-keyed BUILD reuse, IN_PROGRESS→PENDING.
- `McpVerificationTest` (3, real stdio→loopback-HTTP MCP server) — verified path, failing test call,
  stopped server.
- `McpVerificationLabelTest` (3) — honest status-line rendering for all three states.
- Phase 1: 4 resilience tests (empty-reply nudge/swap/fail), VPN live-state, ledger recovery summary.

## Security evidence

- `PlanModeGateTest` — write/terminal/click tools refused in PLAN at the executor layer.
- No sensitive values in Log calls (Phase 7 grep audit: only token *counts* and a UI string).
- Secrets sealed via SettingsStore read/write (Keystore); `GoogleConfig.toString()` redacts.
- CI: `ci.yml`, `labeler.yml`, `release-check.yml` are `contents: read`; `release.yml` is manual
  dispatch only and only creates a **draft** release (no commits); the auto-committing
  `unpack-source-and-build.yml` was removed (see DECISIONS row 10).

## Phase 8 (Live Assistant) — recovery

| Package | Commit | Tag | CI run | Tests | APK |
|---|---|---|---|---|---|
| pkg 1 — live wire protocol repair (`realtimeInput.audio/video` streams, setup transcription + reply-in-language instruction) | `1633261` | `pre-recovery-9` | 48593905644 success | 431 / 0 failures | 97,819,566 B |

## lamsa-agent agent pass — build verification (no device attached)

Environment: clean Linux sandbox, no Android SDK/adb preinstalled; Temurin JDK 21.0.13.1+2,
cmdline-tools + `platforms;android-37.0` + `build-tools;37.0.0` + `platform-tools` installed for
this pass. Branch `lamsa-agent`, base `341e3b6` (main), starting HEAD `46e4a47`.

| Command (exact) | Exit | Result |
|---|---|---|
| `bash scripts/check_strings.sh` | 0 | `check_strings ok` |
| `./gradlew testDebugUnitTest --no-daemon --console=plain --max-workers=1 -Dorg.gradle.jvmargs="-Xmx2048m …" -Dkotlin.daemon.jvm.options="-Xmx1024m"` | 0 | 109 suites / **491 tests, 0 failures, 0 errors, 0 skipped** |
| `./gradlew lintDebug --no-daemon …` (same memory flags) | 0 | **0 error-level lint issues** (was 48 error entries on entry) |
| `./gradlew assembleDebug --no-daemon …` | 0 | APK debug produced |

APK (after fixes): `app/build/outputs/apk/debug/app-debug.apk`
- bytes: 97,651,221 (limit 120,586,240 ✓)
- package: `com.lamsa.mobile`, versionCode 10, versionName 0.2.0, minSdk 30 / targetSdk 36
- SHA-256: `6e109fdc8c8f1092b2ddb535544cc746f7e5bafc76dccbeebcd322ad5165dba3`

Note: the first combined `testDebugUnitTest lintDebug assembleDebug` runs killed the Gradle daemon
(OOM at 4 GiB heap on a 5.9 GiB machine); every command above was then run separately at
`-Xmx2048m` and passed. This is a sandbox memory constraint, not a project failure.

Device testing: **NOT TESTED** — `adb devices -l` lists no device in this sandbox (platform-tools
r37.0.3 installed; daemon started, zero devices). Per the Zero-Placebo rule no device claims are
made; installation/smoke tests are handed to the owner below.

Lint repairs landed on this pass (each verified by the now-clean lint report):
- `MissingPermission` — added `<uses-permission android:name="android.permission.VIBRATE"/>`
  (`QuickButtonService` vibrates on drag).
- `NewApi` ×9 — API-33-only `InputStream.readNBytes` replaced by new `IoCompat.readUpTo`
  (5 sites) + `URLDecoder/URLEncoder` explicit `"UTF-8"` overloads (2 sites) + TileService
  startActivityAndCollapse stub-annotation note (`LamsaTileService`).
- `ThreadConstraint` — `AppShortcuts.push` (ShortcutManager is @WorkerThread) moved off the main
  thread via `lifecycleScope.launch(Dispatchers.Default)` in `MainActivity.onCreate`.
- `FullBackupContent` ×2 — removed redundant `attachments/` excludes (path was never included, so
  behavior is unchanged).
- `PermissionImpliesUnsupportedChromeOsHardware` — added
  `<uses-feature android:name="android.hardware.camera" android:required="false"/>`.
- `UnsafeOptInUsageError` ×10 — file-level `@androidx.annotation.OptIn(UnstableApi::class)` on
  `VideoCardView` (Media3 opt-in).
- `UseAppTint` ×13 — suppressed with `tools:ignore="UseAppTint"` on the five `widget_preview_*`
  layouts: they are static launcher-picker previews inflated without AppCompat, where `app:tint`
  would be ignored and android:tint is correct.

## Owner-test build (versionCode 11)

After owner approval, two small changes landed for the install/verify pass:
- `app/build.gradle.kts`: versionCode 10 → **11**, versionName → **0.2.1-agent** so the owner can
  confirm in Android Settings that the installed build is this branch.
- `.github/workflows/ci.yml`: push trigger now includes `lamsa-agent`, so GitHub Actions builds and
  uploads the `lamsa-debug-apk` artifact on every push to this branch (previously the branch name
  did not match `lamsa/**` and CI never ran on it).

Verified: `./gradlew testDebugUnitTest assembleDebug --no-daemon` (with the documented memory
flags) → BUILD SUCCESSFUL, 491 tests / 0 failures. New APK: 96,457,551 bytes,
SHA-256 `2fc2685034eafb23dad5d89ad69c891a92136f6d78ebd19a92e8e4db26dc8c75`,
package `com.lamsa.mobile` versionCode 11 versionName 0.2.1-agent. Device: still NOT TESTED.

## Final gate at 2ccdae0 + direct-download APK

Final all-green pass on the exact owner-test commit:
- `check_strings` ok; `testDebugUnitTest` 491/0; `lintDebug` 0 error-level; `assembleDebug` ok —
  APK reproducible at SHA-256 `2fc26850…dc8c75`, 96,457,551 bytes, versionCode 11 (0.2.1-agent).
- The owner requested the device-specific guide be merged into `README.md` (Install section, with
the direct APK link) instead of a separate `redmi.md` file, which was removed.
- Direct download for the owner: the debug APK is committed at `dist/Lamsa-0.2.1-agent-debug.apk`
  (force-added past `*.apk` gitignore; 96.5 MB is under GitHub's 100 MB limit) — raw URL:
  `https://github.com/atr7a/Lamsa/raw/lamsa-agent/dist/Lamsa-0.2.1-agent-debug.apk`.
  GitHub Releases creation is not permitted for the agent's credentials, so the in-repo artifact
  is the direct link. Remove `dist/` from the branch once the owner's device pass is recorded.
- Device testing remains **NOT TESTED** (no physical device in the agent environment).
