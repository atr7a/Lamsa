# RECOVERY FINAL REPORT — Sovereign Agent Recovery (Phases 0–7)

Scope of this report: the sovereign-recovery execution that started at `pre-recovery-1`
(R1 field feedback had already shipped; see `MIGRATION_STATE.md` for the full history).

## Bounds

- **Starting SHA**: `89b50c3` (tag `pre-recovery-1`), tree clean, main only throughout.
- **Final SHA**: see the last row of `MIGRATION_STATE.md` "Sovereign recovery" table (this document
  is written at Phase 7; the table records each phase's commit + CI run).
- **Recovery tags**: `pre-recovery-1` … `pre-recovery-8`, one per independently recoverable package.
- **Branch policy**: work only on `main`; no branches, no PRs, no force-push, no rebase, no squash.

## Work packages executed

| Phase | Commit | CI run (all success) | Tests | APK (debug, bytes) |
|---|---|---|---|---|
| 1 — agent foundation (F5/F6/F12) | `68b4d76` | 48422168037 | 385 | 97,296,824 |
| 2 — vault→agent integration | `75441e9` | 48448810930 | 393 | 97,249,053 |
| 2 pkg2 + 3 — update/inspect/import + multi-file intelligence | `e76b256` | 48462835518 | 415 | 97,819,566 |
| 4 — PLAN/BUILD orchestration | `24ac130` | 48466800067 | 421 | 97,819,566 |
| 5 pkg1 — MCP verification + skill tool-loop | `f5ebe9c` | 48472064322 | 426 | 97,819,566 |
| 6 pkg1 — Connectors UI proof | `f719080` | 48579768129 | 429 | 97,819,566 |
| 7 — regression + security + final report | (this commit) | (see MIGRATION_STATE) | 429 | 97,819,566 |

## Root causes discovered and fixed (full detail: docs/ERROR_LEDGER.md)

Engine-level (main code):
1. Skills vault unreachable by the agent: catalog read `filesDir/lamsa_skills` while installs landed
   in `.lamsa_internal/skills_vault` — fixed with `SkillLoader.mergedCatalog(roots)` (dedup, cap 24).
2. `TaskLedger.renderContextBlock()` had zero call sites: resumed runs started blind — now injected
   as a developer message on the first model call of every resumed run (AgentLoop).
3. `renderContextBlock()` never showed the executed-step trajectory — fixed (last 8 steps, OK/FAILED).
4. PLAN mode never persisted a plan — fixed with `PlanPersistence` (goal-keyed, never overwrites).
5. MCP "connected" was provable by tools/list alone — fixed with `verifyServer` (real read-only
   test call) and surfaced in the Connectors UI (`verificationLabel`).
6. VPN status reported the config flag, not the live tunnel (F-series, Phase 1).
7. Empty final model reply after executed tools failed instead of a truthful ledger summary (F12).
8. Korean strings on live tool/validation paths (F6, de-Koreaned; Arabic catalogue maintained).
9. Empty replies now nudge → swap model → fail with `empty_reply` code, never fake success.

Harness/test-level (documented, no production behavior changed): rows 1–5, 8, 10, 11 of the ledger.

## Verified capabilities (evidence-backed)

- **PLAN is read-only at the executor layer** (`ToolExecutor` §3 gate; `PlanModeGateTest`).
- **BUILD reuses the same goal-keyed Task ID** and resumes from the saved plan
  (`OrchestrationPlanBuildTest`).
- **TaskLedger persists and resumes** (`SqliteTaskLedgerStore`; checkpoint every 5 steps + at end;
  IN_PROGRESS→PENDING on recovery — `TaskLedgerCheckpointTest`, `TaskLedgerRecoveryTest`).
- **Skills**: install/uninstall/update/inspect/import with SHA-256 integrity, unsafe-content gate,
  atomic writes; agent invocation proven end-to-end (`SkillAgentToolLoopTest`,
  `SkillsLifecycleTest`, `SkillUpdateImportTest`).
- **Multi-file intelligence**: refs + checksums, chunking, budgeted retrieval, requirement
  consolidation, contradiction detection, dependency edges, source-cited unified spec, PDF/DOCX/XLSX
  round-trips (`MultiFileIntelligenceTest`, 12 tests), exposed as `analyze_documents`.
- **MCP**: pagination, 404 session re-init, schema sanitization, verified-only catalog, stdio behind
  a loopback-only bridge, honest verification with a real test call (`McpVerificationTest`,
  `McpCatalogHonestyTest`, `StdioMcpBridgeTest`, `StdioProcessStage5Test`).
- **Security**: permissions by capability/risk through ToolExecutor; secrets sealed in Keystore
  (ConnectorStore read/write), `<redacted>` toString guards (5 sites); no sensitive values in logs
  (audit at Phase 7); PLAN gate cannot be bypassed by prompt (enforced below the model).

## Build results

- Gate on every push: `testDebugUnitTest lintDebug assembleDebug` — 429 tests, 0 failures.
- APK (debug, on-disk): 97,819,566 B (< 115MB hard limit). Uncompressed ~175MB; largest entries:
  libffmpeg.zip.so (35.6MB) and libpython.zip.so (14.3MB) — runtime-extracted per the master plan's
  on-demand strategy; 26 DEX files.

## Device-test boundary (honest)

Everything marked DEVICE_TEST_REQUIRED in `MIGRATION_STATE.md` / `docs/CAPABILITY_MATRIX.md` remains
unproven on hardware: `analyze_documents` on-device, VPN tunnel behavior, Live stages 9–12,
W^X/PTY runtime, connectedAndroidTest. No device success has ever been claimed without a device.
