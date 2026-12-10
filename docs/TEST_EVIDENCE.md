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
