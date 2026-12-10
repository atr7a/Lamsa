# EXPANSION INTEGRATION — Supplementary Directive Checkpoint & Roadmap Merge

Supplementary directive ("LAMSA — PERSONAL AI AGENT PLATFORM EXPANSION") integrated into the
sovereign recovery roadmap per its own §0 and §15: nothing from the in-progress Phase 2/3 work
was discarded, and every new requirement is scheduled at its dependency gate.

## 0. Mandatory checkpoint (recorded before integration)

- **Last pushed commit SHA (Phase 2 package 1):** `75441e9967619a4fce13171d19f58b8d0b7b802f` (main, CI 48448810930 success).
- **Recovery tag before this work package:** `pre-recovery-4` (local).
- **Working-tree state at integration time (uncommitted, preserved):**
  - `skills/GitHubSkillSourceRegistry.kt` — inspect-before-install (`inspectSkill`/`inspectText`,
    license/compatibility frontmatter per the anthropics/skills spec), hash-driven update
    (`updateSkill`), local import (`importSkillFromFile`), shared `resolveSourceContent` fetch.
  - `context/MultiFileIntelligence.kt` — NEW Phase 3 engine (refs+SHA-256, paragraph-aware
    chunking with overlap, budgeted retrieval, requirement consolidation, contradiction recording,
    dependency edges, source-cited unified specification).
  - `tools/AnalyzeDocumentsTool.kt` — NEW `analyze_documents` ToolModule, DOCUMENT_FORMATS-gated,
    path-guarded like `read_document`; registered in `AndroidSovereignToolBridges`.
  - `ui/settings/SettingsScreen.kt` — Skills Vault dialog: tap-to-inspect expansion (real catalog
    facts), Update action on installed rows (hash-driven), Install kept explicit.
  - `i18n/ArabicStrings.kt` — new keys (Update / Category / Source / Keywords / install-behavior note).
  - Tests: `SkillUpdateImportTest` (10), `MultiFileIntelligenceTest` (12).
- **Phase 2 completed so far:** package 1 (agent↔vault integration F1-core, unsafe gate, dynamic
  count, uninstall) — committed `75441e9`, 393 tests green.
- **Phase 2 in progress (this package):** update/inspect/import + agent-invocation proof
  (`AgentPrompt.skillCatalog`, `DynamicSlashCommandRegistry` parse+injection, `matchForPrompt`).
- **Phase 3 in progress (same work package):** multi-file engine + tool + tests incl. the §5.5
  three-document stress shape.
- **Not started from Phase 2 remainder:** none blocking; skill-executor full tool-loop proof is
  scheduled with Phase 4 orchestration tests (needs the PLAN/BUILD harness).

## Roadmap merge (dependency-ordered; nothing random)

| Supplement § | Requirement group | Mapped phase | Rationale / dependency |
|---|---|---|---|
| §0 | Checkpoint + traceability update | NOW (this file) | mandated before integration |
| §7.3–7.4 | Skill invocation + untrusted-instruction safety | Phase 2 remainder (invocation path) / Phase 4 (tool-loop proof) | engine already exists (`/skill`, slash commands, `matchForPrompt`); executor-loop proof needs Phase 4 harness |
| §7.1–7.2 | Skill editor UI (create/edit/duplicate/export/version) | Phase 4 (after PLAN/BUILD UI) | `createCustomSkill`/`importSkillFromFile`/vault manifest already real; editor is UI over them; no count limit exists — catalog cap (24) is a prompt budget, not a storage limit |
| §3 | Terminal honest capability levels L1–L5 + UI truth | Phase 5 (runtime/workspace) | F3 root-cause fix lands there; levels become the classification matrix |
| §8 | Memory & custom instructions expansion | Phase 6 (existing `SqliteMemoryStore`, `MemoryDistiller`, personalization) | preserve, don't rebuild; retrieval already selective |
| §4, §5, §6 | Message actions, generated-file attachments + viewers, links/paths | Phase 6 (UI integration) | depends on stable engine + workspace root fix (F2) |
| §2 | Live Thinking → operational activity trace (3 separated concepts, real states) | Phase 4/6 | states derive from TaskLedger events (Phase 4 state machine first) |
| §10 | Projects as real workspaces | Phase 5 | `ProjectRegistry`/`ChatWorkspaceBindingStore` exist; F2 single-root fix is the dependency |
| §11 | Connectors/MCP manager UX + honest state | Phase 5 | F4 truncation indicator + verified-connected semantics land there |
| §9 | Settings control center (A–J) + search | Phase 6 | after capability states come from CapabilityResolver everywhere |
| §12 | Ecosystem research docs (`AGENT_ECOSYSTEM_RESEARCH.md`, `ARCHITECTURE_ADOPTION_DECISIONS.md`, `ANDROID_FEASIBILITY_MATRIX.md`, `DEPENDENCY_AND_LICENSE_AUDIT.md`) | Phase 5+/7, rolling | research started already: net-merge (REFERENCE_ONLY — desktop/router-grade multi-adapter balancer; its Android app confirms Android allows one VPN at a time, which constrains Lamsa's own VPN claims) and anthropics/skills (ADOPTED — SKILL.md frontmatter spec incl. license/compatibility now parsed in `inspectText`); full matrix scheduled as a dedicated package |
| §13 | UX consistency / information architecture | Phase 6 | after feature surface stabilizes |
| §14 | Security & resource limits | continuous; enforced at every gate | existing ToolExecutor/capability gates are the mechanism |
| §16 | Acceptance tests A–I | distributed per phase (already: F( skills invocation) in `SkillUpdateImportTest`) | each phase lands its own rows |
| §17 | Documentation deliverables | Phase 7 (final report package) | single writing pass avoids drift |

## Rules kept from the supplement

- No arbitrary skill-count limit introduced anywhere (vault size bounded only by storage;
  prompt catalog stays capped for token budget, per §14's quota allowance).
- Imported skills remain untrusted: unsafe-pattern gate runs on install, update, and import paths.
- No fake states: Update reports "already up to date" by hash; inspect writes nothing.
- No external framework imported (§12.4): research is adopt/adapt/reference-only decisions.

## Status of this integration

`IMPLEMENTED_AND_TESTED` for the Phase 2-remainder + Phase 3 rows once the current gate
(`testDebugUnitTest lintDebug assembleDebug`) is green; everything else in the table above is
`SCHEDULED` at its named phase and recorded in `docs/REQUIREMENTS_TRACEABILITY.md`.
