# REQUIREMENTS TRACEABILITY — Sovereign Recovery Directive

Maps the directive's requirements to source documents, implementation, tests,
and actual status. Statuses: `IMPLEMENTED_AND_TESTED`, `IMPLEMENTED_NOT_INTEGRATED`,
`PARTIALLY_IMPLEMENTED`, `UI_ONLY`, `PLACEHOLDER`, `DEVICE_TEST_REQUIRED`,
`UNAVAILABLE`, `FAILED`. Evidence = code anchor or test. This table is updated
per phase; nothing is marked complete because its documentation exists.

## Phase 0 — Forensic baseline

| Req | Source | Implementation | Test | Status | Evidence |
|---|---|---|---|---|---|
| Read 3 source docs | Directive §0 | Master plan §1–24 audited in stage 1 (`docs/CAPABILITY_MATRIX.md`); U1–U5 gates executed (commits `6308313`, `23e6b5a`, `fe4bfb8`); stages 9–12 executed (`1cfc537`, `0c77f94`, `8db06ef`, `4bb267e`) | existing gates 381 tests | IMPLEMENTED_AND_TESTED | git log; this file |
| Resolve doc overlaps | Directive §0 | Master plan = architecture; UI doc = U-gates; Live spec = stages 9–12; directive = integration/forensics | — | DONE | `docs/UI_CHANGE_LEDGER.md`, this file |
| Forensic audit | Directive §2 | `docs/FORENSIC_FINDINGS.md` F1–F12, each anchored | — | DONE | findings file |
| Execution map | Directive §2 | `docs/EXECUTION_GRAPH.md` | — | DONE | graph file |
| Zero-placeholder classification | Directive §1.2 | `docs/CAPABILITY_MATRIX.md` + Phase-0 appendix below | — | DONE | matrix |
| Baseline tests/APK | Directive §2 | 381 tests / 0 failures; APK 97,296,824 B | CI 48411374958 green | DONE | CI |

## Phase 1 — Agent foundation (next phase, pending approval)

| Req | Source | Implementation | Test | Status | Evidence |
|---|---|---|---|---|---|
| CapabilityResolver on every dispatch | Master §1, Directive §6.2 | `core/CapabilityResolver.kt` consulted in `ToolExecutor.dispatch` | `CapabilityResolverGateTest` | IMPLEMENTED_AND_TESTED | code+test |
| ToolExecutor single pathway | Directive §8 | modules registry + enforcer; no parallel privileged path found in Phase 0 | same | IMPLEMENTED_AND_TESTED | findings F11 |
| Empty-response recovery | Directive §6.4 | `finish_reason` w/o `[DONE]` handled; no ledger-summary fallback | none yet | PARTIALLY_IMPLEMENTED | F12 → Phase 1 |
| VPN truthful status | Directive §10 | reports config flag | none | FAILED | F5 → Phase 1 |
| i18n Korean sweep | Directive §10 | 385 active Korean lines | check_strings only | FAILED | F6 → Phase 1 |
| TaskLedger persistence | Directive §6.2 | SqliteTaskLedgerStore load/save in run loop | `TaskLedgerCheckpointTest` | IMPLEMENTED_AND_TESTED | code+test |

## Phases 2–8 — requirement rows recorded, work not started

| Req | Source | Status | Evidence |
|---|---|---|---|
| Skills real lifecycle | Directive §4 | PARTIALLY_IMPLEMENTED → rebuild in Phase 2 | F1 |
| Skill tests (13 scenarios) | Directive §4.5 | UNAVAILABLE | none exist |
| Multi-file pipeline | Directive §5 | PARTIALLY_IMPLEMENTED (formats exist; no cross-document analysis) | F11, Phase 3 |
| 3-doc stress test | Directive §5.5 | UNAVAILABLE | Phase 3 |
| PLAN/BUILD compact UI + BUILD resume | Directive §3 | PARTIALLY_IMPLEMENTED (engine gate real; UI conflict resolved → Phase 4) | F7 |
| Compact execution states | Directive §3 | PARTIALLY_IMPLEMENTED (trace card + trajectory exist; no full state machine surfacing) | Phase 4 |
| MCP truncation indicator | Directive §7 | FAILED | F4 → Phase 5 |
| Workspace single root + isolation | Directive §9 | FAILED (root sandbox breaks real use) | F2 → Phase 5 |
| Drive restore proof | Directive §12 | UNAVAILABLE | F10 → Phase 5 |
| UI: no obstruction, real rows | Directive §10 | PARTIALLY_IMPLEMENTED (U1–U5+R1 done; settings rows re-audit pending) | F9 → Phase 6 |
| Live stages 9–12 preserved | Directive §11 | IMPLEMENTED_AND_TESTED + DEVICE_TEST_REQUIRED | stages 9–12 commits; do not duplicate |
| Full regression + final report | Directive §13, §17 | PENDING | Phases 7–8 |

## Phase mapping to existing verified work (no duplication)

- Directive Phase 0 ≈ master-plan stage 1 (done, now superseded by this file).
- Directive Phase 1 ≈ stages 1–2 + §1.2 gate (largely done; F5/F6/F12 remain).
- Directive Phase 4 (PLAN/BUILD engine) ≈ U3 gate (done, tested); UI part lands in Phase 4/6.
- Directive Phase 8 ≈ stages 9–12 (done; re-verify only).
- Directive Phases 2, 3, 5 are genuinely new engineering surface.

## Supplementary directive merge (checkpoint `pre-recovery-4`, SHA base 75441e9)

Source: "LAMSA — PERSONAL AI AGENT PLATFORM EXPANSION". Full mapping + checkpoint:
`docs/EXPANSION_INTEGRATION.md`. Rows landed in this work package:

| Req | Source | Implementation | Test | Status | Evidence |
|---|---|---|---|---|---|
| Inspect-before-install (license/compatibility frontmatter) | Supplement §7.1, anthropics/skills spec | `GitHubSkillSourceRegistry.inspectSkill/inspectText`, nothing written to disk | `SkillUpdateImportTest.inspect*` | IMPLEMENTED_AND_TESTED | code+test |
| Skill update driven by SHA-256, no fake progress | Supplement §7.2 / Directive §4.2 | `updateSkill` (hash compare, unsafe gate, up-to-date no-op) | `SkillUpdateImportTest.update*` | IMPLEMENTED_AND_TESTED | code+test |
| Import skill from local file (untrusted until validated) | Supplement §7.2/§7.4 | `importSkillFromFile` (frontmatter required, size cap, unsafe gate) | `SkillUpdateImportTest.import*` | IMPLEMENTED_AND_TESTED | code+test |
| Agent invocation beyond catalog (`/skill` + prompt injection + trigger match) | Supplement §7.3 | `AgentPrompt.skillCatalog` + `DynamicSlashCommandRegistry` (provider = files root) + `SkillLoader.matchForPrompt` | `SkillUpdateImportTest.installedSkillIsInvocableByTheAgentBeyondTheCatalog` | IMPLEMENTED_AND_TESTED | code+test |
| No arbitrary skill-count limit | Supplement §7 | vault size storage-bounded only; catalog cap 24 = prompt budget | existing lifecycle tests | IMPLEMENTED_AND_TESTED | code |
| Multi-file pipeline (refs/checksums/chunking/retrieval) | Directive §5.1–5.3 | `context/MultiFileIntelligence.kt` | `MultiFileIntelligenceTest` | IMPLEMENTED_AND_TESTED | code+test |
| Consolidation + contradiction recording + dependency graph | Directive §5.2 | `MultiFileIntelligence.analyze` | `MultiFileIntelligenceTest.duplicate*/contradictions*/dependencies*` | IMPLEMENTED_AND_TESTED | code+test |
| Source-cited unified specification | Directive §5.4 | `buildSpec` with `[ref-N name]` citations + acceptance criteria | `MultiFileIntelligenceTest.unifiedSpec*/directiveStyle*` | IMPLEMENTED_AND_TESTED | code+test |
| Agent tool for multi-file analysis | Directive §5 | `analyze_documents` ToolModule, DOCUMENT_FORMATS-gated, path-guarded | registered in `AndroidSovereignToolBridges` | IMPLEMENTED_NOT_INTEGRATED (device run pending) | code |
| Live Thinking rebuild, terminal levels, message actions, file viewers, memory/settings/projects/MCP UX, ecosystem research docs | Supplement §2–§6, §8–§12 | see phase table | — | SCHEDULED (Phase 4–7) | `docs/EXPANSION_INTEGRATION.md` |
