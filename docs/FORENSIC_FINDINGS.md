# FORENSIC FINDINGS — Phase 0 (Sovereign Recovery Directive)

Baseline commit: `89b50c3` · branch `main` · gate: 381 unit tests, 0 failures ·
debug APK 97,296,824 bytes (≈ 92.8 MiB) · CI green (run 48411374958).

Every finding below is anchored to a verified code location. States follow the
directive's zero-placeholder vocabulary. This file is the ground truth for
Phases 1–8; it supersedes impressionistic claims in earlier documents.

## F1. Skills Vault — misleading catalog and count  (FAILED / PLACEHOLDER in UI)

- `SettingsScreen.kt:926` renders a **hardcoded** title
  "Skills Vault · 100 Skills / خزنة المهارات · 100 مهارة". The number is a
  string literal, not a count of anything.
- `skills/GitHubSkillSourceRegistry.kt:44-45` self-describes "100 verifiable
  skills" of which **only 10 are real live GitHub entries** from
  `anthropics/skills` (lines 313-322: skill-creator, pdf, docx, xlsx, pptx, …);
  the rest are bundled local instruction packs surfaced under the same count.
- `skills/SkillInstaller.kt` exposes only `installMarkdown(rawMarkdown)`.
  There is no uninstall/update/validate path in the installer; enable/disable
  and hash verification live in `skills/SkillVault.kt` (stage 5) and are not
  wired to the catalog UI shown in the screenshot ("Install" buttons per row).
- Skills are prompt-level instruction packs (SKILL.md text fed to the model).
  There is no tool-level skill *execution* pathway; "installed" therefore means
  "downloaded and listed", which is exactly what the directive forbids.

**Required (Phase 2):** real lifecycle discover→download→hash→install→register→
activate→execute→verify; dynamic count; install state from disk+registry; agent
invocation path; uninstall/update; reject invalid SKILL.md.

## F2. File root sandbox — archive and search fail on real paths  (FAILED)

- `files/FileTools.kt:213` (`resolveInside`) throws
  `"path is outside the allowed root: $path"` for any absolute path outside its
  single `root`. Verified device failure: archive of
  `/storage/emulated/0/...` failed; the relative retry returned BLOCKED.
- `FileTools.search` (line 60) searches only under the same root; a file the
  agent just created in the bound workspace was not found by name
  (device-verified: `test_report_probe.txt`).

**Required (Phase 5 workspace rework):** single governed workspace root
(`/storage/emulated/0/Lamsa/Workspace/<project>`, user decision), SAF-persisted,
project isolation, post-write verification, search-over-created-files test.

## F3. Terminal/runtime — promised toolchains do not exist  (PARTIALLY_IMPLEMENTED)

- Device-verified: only basic `sh`; no python, java, node, git, ffmpeg; `/tmp`
  absent. `coding/SandboxTerminal.kt` runs the sh path; `coding/GitEngine.kt:84`
  silently degrades to a pseudo-git snapshot
  (`initialized = false, usingNativeGit = false`) — so the Git buttons are
  UI-only on stock Android.
- User decision recorded: **function first** — bundle real git, python, ffmpeg
  even if the APK exceeds the old 60–99 MB envelope; hide buttons until the
  capability probes true.

**Required (Phase 1/4):** real binary provisioning (or verified on-demand
download with checksum), `/tmp` provision, Git buttons gated by a real probe.

## F4. MCP — silent truncation and unproven "Connected" semantics  (PARTIALLY_IMPLEMENTED)

- `mcp/McpClient.kt:300` `MAX_RESULT_CHARS = 20_000` truncates tool results with
  **no indicator** (device-verified). User decision: truncated results must
  announce the cut and summarize; full content reachable via file tools.
- Streamable-HTTP client, tools/list, schema sanitizer, catalog honesty tags and
  a stdio bridge already exist and are unit-tested (stage 5). What is missing:
  a mandatory successful test `tools/call` before a server may display
  Connected, pagination, and reconnect hardening.

**Required (Phase 5):** truncation indicator + summary, verified-state gating.

## F5. VPN — status reports a setting, not reality  (FAILED state reporting)

- `tools/VpnControlTool.kt:124` reports `adblock=${conf.adblockEnabled}` — the
  **configuration flag** — while the tunnel may be down (device-verified:
  VPN off, adblock=true). The DNS engine itself is real and tested
  (`VpnDnsTcpV6Test`, `DnsProxyEngineTest`).

**Required (Phase 1):** status strings must derive from live tunnel state
(`VpnService` connection) + resolver state; never from config alone.

## F6. i18n — live Korean strings in production paths  (FAILED)

- 385 lines contain active Korean strings **outside** `tr()` fallbacks,
  including tool *outputs* the user sees: `core/AgentLoop.kt:823` ("입력"),
  `core/PhoneModule.kt:219,256` (alarm/contact results), `cards/CardActions.kt`
  (SAVE_EVENT_KO, ALBUM_ALL_KO button texts), `cards/CardSpec.kt:41-48`
  (validation messages), `core/FileModule.kt:66-67`, `core/ModelRetry.kt:75`.
- The composer placeholder can fall back to English depending on language
  source timing (device-verified).

**Required (Phase 1):** full sweep to `tr(en)` + ArabicStrings entries; compile
gate that scans for CJK outside the deprecated legacy argument.

## F7. PLAN/BUILD — conflict between U3 and the directive, resolved  (CONFLICT RECORDED)

- U3 shipped a compact segmented control + "Start execution" pill; R1 removed
  both entirely per the user's earlier decision.
- This directive (§3) supersedes R1: a **compact** PLAN/BUILD selector must live
  *inside the composer*, plans must render as ordinary conversation content
  (collapsible, never a blocking card), and BUILD must resume the saved
  TaskLedger task instead of restarting.
- Execution-layer read-only enforcement **already exists and is tested**
  (`ToolExecutor.PLAN_READ_ONLY` + `PlanModeGateTest`) — this is real, not
  prompt-level.

**Required (Phase 4):** re-introduce the selector in-composer (compact), plan-as-message,
BUILD resume path, state machine with QUEUED…CANCELLED surfaced from TaskLedger.

## F8. Today screen alarm/notification data  (DEVICE_TEST_REQUIRED)

- `today/TodayLoader.kt:45` reads the real next alarm via
  `phone/AndroidPersonalData.kt:146 AndroidAlarmSource.next()`. The screenshot's
  "00:00 غدًا فجرًا" is plausibly a genuine 00:00 alarm, but midnight formatting
  and the unread-count badge need on-device verification before declaring real.

## F9. WhatsApp control / power-capabilities screen  (PARTIALLY_IMPLEMENTED)

- Screenshot shows a mixed Arabic/English screen ("التحكم بالواتس" + English
  "Power capabilities"). Availability probing exists
  (`ui/settings/WorkingCapabilitiesModel.kt`, stage 7), but every toggle on that
  screen must be re-audited in Phase 6: any row without a real handler is hidden
  (zero-placebo), and the mixed language is an i18n failure (F6).

## F10. Google Drive — backup exists, restore is unproven  (IMPLEMENTED_NOT_INTEGRATED)

- `connectors/GoogleDriveBackupAndMcp.kt` contains **no restore path** (grep
  verified). Per the directive, a backup that has never completed a real
  restore test must not claim recovery. Restore + corruption detection +
  post-reinstall verification = Phase 5 work; until then the capability is
  classified UNAVAILABLE for restore.

## F11. What is verified real (do not rebuild)

AgentLoop with steering/doom-loop detection; ToolExecutor with confirm gates,
RiskJudge, third-party taint, permission modes, CapabilityResolver +
ZeroPlaceboCapabilityEnforcer (tested); TaskLedger + SqliteTaskLedgerStore with
checkpoints; screen perception/marks; phone/messaging/alarm modules; memory
AtomicFactStore (BM25, trust, edit/delete); document converters (PDF/DOCX/XLSX
+ 7z/rar); Open-Meteo weather; media download; GitHub research engine; Shizuku
backend + recover; VPN DNS engine; live voice (stage 11) and live camera glance
(stage 12); MCP HTTP client with schema sanitizer; settings hub (U2) with
per-page state; design tokens (U1); 381 unit tests green.

## F12. Empty-response handling  (PARTIALLY_IMPLEMENTED — Phase 1 target)

`model/ChatCompletionsClient.kt:331` handles `finish_reason` without `[DONE]`
and accumulates streamed tool calls. No dedicated test proves that an
empty final message after successful tool calls yields a truthful ledger-based
summary instead of an empty "success". That is a Phase 1 acceptance item
(directive §6.4).

---

## Phase 1 resolution status (commit evidence, gate: 385 tests / 0 failures / lintDebug + assembleDebug green)

- **F6 — RESOLVED (code-level).** All live Korean strings in production
  tool/validation paths converted to English:
  `AgentLoop.kt` (type_text tip), `PhoneModule.kt` (geocode, remind),
  `CardSpec.kt` (all validation reasons; Korean kept only in the functional
  `ParcelCard.LEGACY` stage map and comment docs), `CardJson.kt`
  (`ERROR_PREFIX` = "Card error: ", parse errors, card summaries),
  `GoogleTools.kt` (Gmail/Drive outputs and specs), `PhoneToolSpecs.kt`
  (alarm wording), `PeopleModule.kt` (example name), `FileModule.kt`
  (dead `TRASH_KO` removed), `ControlsTool.kt` (flashlight/volume/ringer/media/
  status outputs and enum labels), `PhotosTool.kt` (search/look/album/wallpaper
  outputs), `CalendarTool.kt` (normalize/list/save outputs).
  Kept deliberately (functional, not user-visible): `ChatUserGate`
  CONFIRM_YES/NO/HAND_OFF_DONE protocol tokens (buttons render via `tr()`
  in `CardViews.kt`/`OverlayUi.kt`), `ScreenBusy.LOADING_WORDS`,
  `FileModule.MORE_TAIL`, `McpRegistry` delete-detection, `AgentLoop`
  SECRET_FIELD regex, `JudgmentCheck`/`UnderstandPrompt` Korean-number
  parsing, `CardActions` SAVE_EVENT_KO/ALBUM_ALL_KO confirm-gate match sets,
  and all second (legacy) arguments of two-arg `tr(en, legacy)` calls, which
  the deprecated overload ignores. New static `tr()` keys added to
  `ArabicStrings.kt` (Typed / No results / No mail / No files / File cannot be
  read as text).
- **F5 — RESOLVED (code; device confirmation pending).** `LamsaVpnService`
  now exposes `@Volatile tunnelUp` (true only while the TUN interface is
  established and serving); `vpn_status` reports
  `tunnel=running|stopped`, `requested=on|off` and marks
  `adblock=... (inactive: tunnel is stopped)` when the tunnel is down —
  the misleading `VPN enabled` from the config flag alone is gone.
  `vpn_toggle` replies now say "requested" and point at `vpn_status`,
  never claiming a running state before the tunnel exists.
- **F12 — RESOLVED (unit-tested).** `TaskLedger.recoverySummary()` builds a
  truthful summary (succeeded/failed step counts, last verified step) from
  the ledger; `AgentLoop` finishes with it when the final reply is empty
  after tools ran (after the existing nudge + model-swap recovery), and still
  fails honestly when no tool ran. Tests:
  `TaskLedgerRecoveryTest` (4 cases: empty ledger → null, counts + last
  verified step, no-failure clause, failed-only truthfulness).

## Phase 2 resolution status (skills) — gate: 393 tests / 0 failures / lintDebug + assembleDebug green / APK 97,249,053 B

Directive §4. Root cause confirmed against code, then repaired:

- **F1 core — vault skills never reached the agent (RESOLVED).**
  The agent's prompt catalog read only `File(filesDir, "lamsa_skills")`
  (`AgentRunner`) while the Skills Vault UI installs into
  `.lamsa_internal/skills_vault` (`GitHubSkillSourceRegistry.INTERNAL_VAULT_RELATIVE_PATH`),
  so every vault install was invisible to the model. Fix:
  `SkillLoader.mergedCatalog(roots, max)` merges catalog entries across roots
  with case-insensitive deduplication and a bounded cap (24); `AgentRunner`
  now builds skills from both `lamsa_skills` and
  `GitHubSkillSourceRegistry.vaultDir(filesDir)`. Tests:
  `SkillsLifecycleTest.installedVaultSkillReachesTheAgentCatalog`,
  `uninstallRemovesTheSkillFromDiskAndCatalog`.
- **F1 count — hardcoded "Skills Vault · 100 Skills" (RESOLVED).**
  `SettingsScreen.kt` now derives the dialog title from real state:
  `tr("Skills Vault") + " · N installed · M available"` where N is the live
  `listInstalledSkills(filesDir).size` and M is
  `GitHubSkillSourceRegistry.SOURCES.size` (static keys used so `tr()` can
  translate each fragment). The settings row already showed the real count
  and is unchanged.
- **F1 trust — no unsafe-content gate on the install path (RESOLVED).**
  `SkillVault.unsafeReason()` moved to the companion object;
  `GitHubSkillSourceRegistry.unsafeSkillReason()` delegates to it and is now
  consulted by `installSkill` (bundled summary + downloaded SKILL.md, after
  the emptiness check) and by `createCustomSkill` (which also now rejects
  blank bodies with `require`). Rejected installs return
  `ok=false, "Skill rejected: …"` and write nothing to disk. Tests:
  `unsafeDownloadedSkillIsRejected` (local HttpServer serves an unsafe
  SKILL.md; install must refuse), `customSkillRejectsEmptyBodyAndUnsafeInstructions`.
- **F1 lifecycle — uninstall and update-in-place (RESOLVED).**
  `deleteSkill(slug, filesRoot)` removes the vault folder (slug sanitized,
  traversal-safe); re-installing an existing slug overwrites in place and
  `listInstalledSkills` still reports exactly one entry. Tests:
  `uninstallRemovesTheSkillFromDiskAndCatalog`, `duplicateSlugInstallUpdatesInPlace`.
- **Integrity + progressive catalog verified (existing behavior, now tested).**
  `vaultManifestVerifiesIntegrityByHash` proves `syncManifest()` recomputes
  SHA-256 for a tampered SKILL.md; `vaultEnableDisableGatesTheProgressiveCatalog`
  proves disabled skills leave the progressive catalog and return when
  re-enabled. `searchAndSuggestStayGroundedInTheRealCatalog` pins search to
  the real 100-entry catalog (`MediaMultimodalSkillsRouterTest` still passes:
  SOURCES.size == 100 unchanged).
- **Remaining for Phase 2 (next package):** update flow driven by vault
  manifest hashes surfaced in UI, inspect-before-install detail view,
  import-from-local-file entry point, and agent invocation proof beyond the
  catalog (slash-command path already reads the vault; a full
  discover→select→execute tool-loop test is planned with Phase 4
  orchestration tests).

## Phase 2 pkg 2 + Phase 3 resolution status — gate: 415 tests / 0 failures / lintDebug + assembleDebug green / APK debug 97,819,566 B

- **Update flow (RESOLVED).** `GitHubSkillSourceRegistry.updateSkill` compares the installed
  SKILL.md SHA-256 with the source content (bundled rebuild or HTTPS download); unchanged hash →
  truthful "already up to date" no-op; changed hash → unsafe-gate → atomic overwrite; not
  installed → honest refusal. Tests: `SkillUpdateImportTest.updateDetectsChangedRemoteContentByHash`
  (local HTTP server, two versions), `updateWithUnchangedContentIsANoOp`,
  `updateRejectsUnsafeRemoteContentAndKeepsTheInstalledFile`, `updateRefusesWhenSkillIsNotInstalled`.
  UI: Installed rows expose Update (SettingsScreen skills dialog).
- **Inspect-before-install (RESOLVED).** `inspectSkill/inspectText` report title/description/
  license/compatibility/repo/category/keywords/content-SHA-256/size from the real SKILL.md without
  writing to disk; unsafe content reports `ok=false`. UI: tapping a catalog row expands real
  catalog facts; Install stays an explicit action. Frontmatter keys follow the anthropics/skills
  spec (license, compatibility).
- **Local import (RESOLVED).** `importSkillFromFile` requires genuine frontmatter, enforces the
  download size cap, runs the unsafe gate, and saves into the vault. Tests: valid import reaches
  `mergedCatalog`; frontmatter-less and unsafe files are refused with reasons.
- **Agent invocation proof (RESOLVED).** `installedSkillIsInvocableByTheAgentBeyondTheCatalog`
  proves the full chain: install → `mergedCatalog` entry → `AgentPrompt.skillCatalog` contains
  name+description → `DynamicSlashCommandRegistry(root=filesRoot)` parses `/slug args` and
  `buildInjectedPrompt` injects the real instructions with the user arguments →
  `SkillLoader.matchForPrompt` matches by name. (Fixed a real contract trap: the registry provider
  takes the app files root, now documented + pinned by this test.)
- **Phase 3 multi-file intelligence (NEW, IMPLEMENTED_AND_TESTED).**
  `context/MultiFileIntelligence.kt`: ingestion with per-file refs (`ref-N`), MIME/extension guard,
  SHA-256, size caps, per-file failure recording (never silent); paragraph-aware chunking with
  overlap; budgeted term-overlap retrieval with per-document fairness; requirement consolidation
  (duplicates merged, all source citations kept); contradiction recording for conflicting
  `subject: value` pairs across documents (never silently resolved, priority = earlier ref unless
  stated); dependency edges from real cross-document references; unified execution specification
  with `[ref-N name]` citations, acceptance criteria, and conflict/dependency sections.
  12 tests in `MultiFileIntelligenceTest`, including PDF/DOCX/XLSX roundtrip through the existing
  verified formatters and the directive §5.5 three-document stress shape.
- **`analyze_documents` tool (NEW, IMPLEMENTED_NOT_INTEGRATED / DEVICE_TEST_REQUIRED).**
  `tools/AnalyzeDocumentsTool.kt` registered in `AndroidSovereignToolBridges` (single ToolExecutor
  pathway, DOCUMENT_FORMATS-gated, same path-traversal guards as `read_document`).
- **Expansion addendum integrated at dependency gates** — checkpoint + phase table:
  `docs/EXPANSION_INTEGRATION.md`; traceability rows appended in
  `docs/REQUIREMENTS_TRACEABILITY.md`; state now in `MIGRATION_STATE.md` (recovery section);
  fix history in `docs/ERROR_LEDGER.md`; rulings in `docs/DECISIONS.md`.

## Phase 4 resolution status (PLAN/BUILD orchestration) — tag `pre-recovery-5`

Findings closed this phase:
1. **`renderContextBlock()` had zero call sites** (Phase-4 audit critical gap) — now called in
   `AgentLoop.loop` (DeveloperText, first model call) whenever the restored ledger has subtasks
   or steps. Resumed BUILD runs see goal, plan, last 8 executed steps (OK/FAILED) and numeric facts.
2. **PLAN never persisted a plan** — `update_plan` was ephemeral and not in PLAN_READ_ONLY. Now
   `PlanPersistence` derives deterministic subtasks from the goal via `PlannerAgent.buildPlan` at
   PLAN-run end (`AgentRunner`, on `Finished`, `startMode == PLAN`) and saves them through
   `TaskLedgerStore`, keyed by the same goal text = same Task ID for BUILD.
3. **No mode selector in the UI** (removed during R1) — compact two-chip selector inside the
   composer pill, above the input, bound to `AppGraph.agentMode`; no overlay, no card, no
   obstruction (directive §3 "compact execution interface").
4. **`renderContextBlock` omitted the step trajectory** (found by the new tests) — fixed in
   `TaskLedger` (see ERROR_LEDGER row 9).

Security posture unchanged: PLAN remains read-only at the `ToolExecutor` layer
(§3 gate at ToolExecutor.kt:351, proven by `PlanModeGateTest`); the ledger context is injected as
a developer message, so the system instructions and the tool list stay byte-identical per run and
the prompt cache still hits.

Still open in Phase 4 scope (not claimed): skill tool-loop proof inside a live AgentLoop run
(catalog reachability + invocation registry proven in Phase 2; end-to-end scripted run pending);
all on-device items stay DEVICE_TEST_REQUIRED.

## Phase 5 resolution status (MCP + workspace, package 1) — tag `pre-recovery-6`

Closed this package:
1. **Skill tool-loop proof** (Phase-4 leftover): `SkillAgentToolLoopTest` — installed vault skill →
   agent prompt catalog → real tool execution through ToolExecutor → ledger record → skill-cited
   answer. A skill that cannot be invoked is no longer an open claim.
2. **MCP connection proof** (§7): `Connectors.verifyServer` adds the missing stronger proof beyond
   discovery: one real read-only `tools/call`. Three honest states; tested against a real
   stdio→loopback-HTTP server. UI surfacing deferred to Phase 6 (documented, not hidden).

Audited, already compliant (with evidence): pagination, session re-init, schema sanitization,
verified-only catalog offering, stdio loopback-only bridge, ConnectorStore secret sealing.
Workspace: `ProjectRegistryTest` + `ChatWorkspaceBindingTest` already cover creation/listing/deletion
and chat↔workspace binding; project isolation stays under file-tool path guards verified in Phase 2/3
(`resolveReadable` guards shared by `analyze_documents`).
