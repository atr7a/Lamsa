# MIGRATION_STATE — Lamsa master plan (8 stages)

Living status file. Update the table at the end of every stage; never start a stage
before the previous one shows `GATE PASSED`.

## Status: ALL 8 STAGES COMPLETE (v0.2.0) — 2025-12

## Protocol (per stage)

1. `git tag pre-stage-N` on the commit the stage starts from.
2. Do only that stage's work; defer everything the plan assigns to later stages.
3. Run the full gate locally: `testDebugUnitTest lintDebug assembleDebug` — 0 failures required.
4. Commit and push to `main` only after the gate passes.
5. Report the stage's done-message and **stop** until the user says continue.

## Current state

| Stage | Scope | State |
|---|---|---|
| 1 | Forensic audit, capability matrix, traceability docs, root cleanup, CapabilityResolver wired into every tool dispatch | **DONE (gate passed)** |
| 2 | TaskLedger integration, follow-up bubble (spec §10.2) | **DONE (gate passed)** — ledger in loop, scoped perms; UI bubble deferred to stage 7 |
| 3 | Real WebView instrumented test, 7z/rar via Commons Compress + junrar (spec issue #4) | **DONE (gate passed)** |
| 4 | Terminal & runtime & size & developer unit (§5/§19/§21): five runtime state files, BinaryVerifier, runtime-path ADR, CI size gate (115 MiB), DeveloperDiagnostics | **DONE (gate passed)** — W^X proof + real PTY sessions = DEVICE_TEST_REQUIRED |
| 5 | MCP & skills & working memory (§8/9/20): JSON Schema sanitizer, catalog honesty tags, stdio env/stderr/restart, SkillVault, GitHub research unit (§16), TaskContextCompactor | **DONE (gate passed)** |
| 6 | Long-term memory, network, app inspection: `NETWORK_VPN` ExtendedCapability (issue #5), IPv6 AAAA sinkhole + TC/TCP fallback (issue #6), `AtomicFactStore` BM25 memory | **DONE (gate passed)** |
| 7 | Settings show-only-working (issue #12: power-capability toggles section + honest availability probe), unified `+` attach button (already shipped: Composer `AttachButton` + `AttachSheet`), `/memory` slash command | **DONE (gate passed)** |
| 8 | Release hardening, final matrix refresh | **DONE (gate passed)** — R8 release APK verified locally (58.6 MiB vs 90.9 MiB debug), v0.2.0 (versionCode 10), CI builds & gates both APKs |

## Stage-1 outcome

- `CapabilityResolver` added as the single shared capability gate; `ToolExecutor.dispatch()`
  consults it **before every module run** and records each outcome back (success clears
  FAILED/DEGRADED, failure sets FAILED with a truncated reason). Proofs:
  `app/src/test/java/com/lamsa/agent/core/CapabilityResolverTest.kt`,
  `app/src/test/java/com/lamsa/agent/core/CapabilityResolverGateTest.kt`.
- Root junk removed: `server.mjs`, `package.json`, `public/`, `metadata.json`, `llms.txt`,
  `rust/`, `core-rust/` — see `docs/FORENSIC_BASELINE.md`.
- Baseline, capability classification and WP traceability live in
  `docs/FORENSIC_BASELINE.md`, `docs/CAPABILITY_MATRIX.md`,
  `docs/IMPLEMENTATION_TRACEABILITY.md`; per-reference-project decisions in `docs/decisions/`.

## Known deferred issues (do NOT fix before their stage)

| # | Issue | Stage |
|---|---|---|
| #4 | 7z/rar support via Commons Compress + junrar | 3 |
| #7 | WebAutomationBridge needs a real WebView instrumented test | 3 |
| #5 | ~~VpnControlTool gated by `AUTO_SYNC`~~ — CLOSED in stage 6: own `NETWORK_VPN` capability | ✅ |
| #6 | ~~DNS VPN is IPv4/UDP only~~ — CLOSED in stage 6: AAAA sinkhole + TC replies + DoH-failure TCP fallback | ✅ |
| #12 | ~~Settings must show only working switches~~ — CLOSED in stage 7: `WorkingCapabilitiesModel` + Power-capabilities section | ✅ |
| #13 | ~~Unified `+` attach button~~ — already shipped (Composer `AttachButton` → `AttachSheet`); verified in stage 7 | ✅ |
| — | MCP kotlin-sdk migration evaluation | 5 |

---

## Sovereign recovery (current execution, post-8-stages)

Living append-only section. Update at the end of every recovery work package.

| Work package | Commit / tag | Gate evidence |
|---|---|---|
| Phase 0 forensic baseline | `9beb30e` / `pre-recovery-1` | CI 48417931754 success; 381 tests |
| Phase 1 agent foundation (F5/F6/F12) | `68b4d76` / `pre-recovery-2` | CI 48422168037 success; 385 tests 0 failures; APK 97,296,824 B |
| Phase 2 pkg 1: vault→agent integration (F1 core) | `75441e9` / `pre-recovery-3` | CI 48448810930 success; 393 tests 0 failures; APK 97,249,053 B |
| Phase 2 pkg 2 + Phase 3: update/inspect/import + invocation proof + multi-file intelligence + `analyze_documents` tool | `pre-recovery-4` | local gate BUILD SUCCESSFUL; **415 tests 0 failures**; APK debug 97,819,566 B |

Expansion addendum (أوامر برومبت.md) merged at dependency gates: see
`docs/EXPANSION_INTEGRATION.md` + `docs/REQUIREMENTS_TRACEABILITY.md` (checkpoint section).
Conflicts and methodology decisions: `docs/DECISIONS.md`. Fix history: `docs/ERROR_LEDGER.md`.

Next: Phase 2/3 gate report → approval → Phase 4 (PLAN/BUILD compact UI + BUILD resume +
orchestration tests incl. skill tool-loop proof).

| Phase 4: PLAN/BUILD orchestration (resume-context injection + plan persistence + composer selector) | `24ac130` / `pre-recovery-5` | **CI 48466800067 success; 421 tests 0 failures**; lintDebug+assembleDebug green; APK 97,819,566 B |

Phase 4 scope executed (directive §3, §6.2, §13-A):
- `AgentLoop.loop` injects `TaskLedger.renderContextBlock()` as a `DeveloperText`
  (header `RESUMED_LEDGER_HEADER`) on the first model call whenever the restored
  ledger carries subtasks or steps — the critical Phase-4 audit gap (resumed runs
  started blind) is closed.
- `TaskLedger.renderContextBlock()` now also renders the executed-step trajectory
  (last 8, OK/FAILED) — previously subtasks+facts only, so "do not repeat completed
  steps" was unenforceable.
- `PlanPersistence.persistPlan(goal, ledger, store, tools)`: deterministic
  `PlannerAgent.buildPlan(goal)` → `setSubtasks` → store save; never overwrites an
  existing plan, never saves a blank goal. Called from `AgentRunner` on
  `AgentEvent.Finished` when `startMode == AgentMode.PLAN`, so the following BUILD
  run reuses the same Task ID (goal-keyed `SqliteTaskLedgerStore`).
- `Composer`: compact in-composer PLAN/BUILD selector (two chips, تخطيط/PLAN ·
  تنفيذ/BUILD, ArabicStrings entries added) bound to `AppGraph.agentMode` — no
  overlay, no card (directive §3 UI requirements).
- `OrchestrationPlanBuildTest` (6 tests): injection on resume + no injection on
  fresh ledger, persistence round-trip, no-overwrite/blank guards, goal-keyed
  BUILD reuse, IN_PROGRESS→PENDING resume semantics with completed steps visible
  in context.

| Phase 5 (pkg 1): MCP honest verification + skill tool-loop proof | `f5ebe9c` / `pre-recovery-6` | **CI 48472064322 success; 426 tests 0 failures**; lintDebug+assembleDebug green; APK 97,819,566 B |

Phase 5 scope executed (directive §4.3/§7/§13-B/§13-E):
- **Skill tool-loop proof closed (Phase-4 leftover)**: `SkillAgentToolLoopTest` proves the full
  chain on real classes — real vault install layout (`GitHubSkillSourceRegistry.vaultDir`) →
  `SkillLoader.mergedCatalog` (exactly as AgentRunner wires it) → `AgentPrompt.build` catalog →
  scripted model picks the skill → runs its instructed tool (`update_plan`) through `ToolExecutor`
  → `TaskLedger` records the verified step → skill-cited final reply. Also proves a vault with no
  skills keeps the prompt unchanged (no catalog header).
- **MCP honest verification (§7)**: new `Connectors.verifyServer(serverId)` → `McpVerification`
  (VERIFIED_WITH_TEST_CALL / DISCOVERED_ONLY / FAILED). After tools/list, one read-only tool
  (`readOnlyHint` + no risk category) gets a real `tools/call` with empty arguments; a server whose
  every tool can change data is reported DISCOVERED_ONLY with that exact reason — never "verified".
  `McpVerificationTest` drives a real stdio→loopback-HTTP MCP server (`LocalMcpHttpBridge`):
  verified path, failing test call, and a stopped server (FAILED).
- Existing MCP behavior audited and confirmed already directive-compliant (evidence, not claims):
  `tools/list` pagination via `nextCursor` (McpClient.listTools, MAX_PAGES cap), 404→session
  re-init retry, initialize → notifications/initialized before listing, `format`/`$schema`/nullable
  type-array schema sanitization (JsonSchemaSanitizer + tests), verified-only catalog offering
  (McpCatalogHonestyTest), stdio behind loopback-only HTTP bridge (W^X-safe, StdioProcessStage5Test).
- UI wiring of `verifyServer` into the Connectors screen states is Phase 6 (screen text today says
  "connection is tested on add", which matches `addServer`'s tools/list check; verifyServer adds the
  stronger proof for Phase 6 to surface).

Note: real-HTTP MCP tests must use `runBlocking`, not `runTest` (virtual time advances past OkHttp
timeouts; see ERROR_LEDGER row 10).

| Phase 6 (pkg 1): Connectors UI shows the real MCP proof | `f719080` / `pre-recovery-7` | **CI 48579768129 success; 429 tests 0 failures**; lintDebug+assembleDebug green; APK 97,819,566 B |

Phase 6 scope executed (directive §7 UI wiring + §10 honesty):
- Connectors screen status lines (add / screen-open check / token set / manual Test) now call
  `Connectors.verifyServer` and render `verificationLabel` — the line states exactly what was proven
  (Verified with the test-call tool name / Discovered only with the precise reason / Connection failed).
- `verificationLabel` is a pure function with its own unit tests; 7 Arabic catalogue fragments added
  (dynamic numerals stay language-neutral).
- Recorded in `docs/UI_CHANGE_LEDGER.md` (Phase 6 pkg 1 section). No feature removed.

| Phase 7: full regression + security audit + final report | `466aca1` / `pre-recovery-8` | **CI 48588382398 success; 429 tests 0 failures**; lintDebug+assembleDebug green; APK 97,819,566 B |

Phase 7 executed (directive §15, §17):
- Security audit: sensitive-log grep clean (only token counts + one UI string); 5 `<redacted>` guards;
  secrets sealed via Keystore-backed SettingsStore; manifest permissions reviewed (runtime-gated).
- CI workflows: 3 × `contents: read`; `release.yml` = manual dispatch, draft release only (DECISIONS 11);
  auto-committing `unpack-source-and-build.yml` removed (DECISIONS 10).
- APK analysis (debug, unzip -l): 1839 entries, uncompressed ≈175.4MB; top: libffmpeg.zip.so 35.6MB,
  libpython.zip.so 14.3MB (runtime-extracted on-demand), 26 DEX files; on-disk 97,819,566 B.
- Final report docs written: docs/RECOVERY_FINAL_REPORT.md, docs/TEST_EVIDENCE.md,
  docs/KNOWN_LIMITATIONS.md.

| Phase 8 pkg 1: live wire protocol repaired (mediaChunks → realtime audio/video streams; setup requests transcriptions + reply-in-user-language) | `pre-recovery-9` | **CI 48593905644 success; 431 tests 0 failures**; lintDebug+assembleDebug green; APK 97,819,566 B |

Phase 8 pkg 1 executed (LAMSA_LIVE_ASSISTANT_SPEC §1 + §11 requirements 1/7):
- The live voice/camera session sent every mic chunk and camera frame under `realtimeInput.mediaChunks` —
  the spec (verified against official docs) states this key is **ignored**, so the session would run mute.
  `LiveProtocol.audioChunk`/`videoChunk` now use the current realtime streams
  (`realtimeInput.audio{data,mimeType}` / `realtimeInput.video{data,mimeType}`).
- `setup` never requested written transcriptions even though the parser handled them — the server never
  sends `inputTranscription`/`outputTranscription` unless asked. `setup` now carries
  `inputAudioTranscription{}`, `outputAudioTranscription{}` and a `systemInstruction` (translated via
  ArabicStrings) telling the model to answer in the user's language. No `languageCodes` forced.
- Regression tests prove both fixes and that `mediaChunks` never reappears on the wire.
- Universal-provider design unchanged: model resolved at runtime (BestModelResolver), any provider key works;
  Gemini Live stays the live-socket transport while chat voice (`liveVoiceReady()` loop) remains provider-neutral.
- Device paths (mic capture on a real phone, AudioTrack playback, CameraX frames, barge-in audibility) remain
  DEVICE_TEST_REQUIRED — no device in this environment, no success claimed.
