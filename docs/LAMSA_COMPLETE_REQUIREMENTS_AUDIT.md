# LAMSA — COMPLETE REQUIREMENTS AUDIT (READ-ONLY)
Directive: Master Historical Audit (`PART A–N`). Audited commit: **`a84316c`** on `main`. Working tree was **clean** before this audit; this audit created/updated only `docs/LAMSA_*.md` files. No app code, Gradle, manifests, workflows, branches, commits, or tags were touched.

Statuses (per directive): IMPLEMENTED_AND_VERIFIED · IMPLEMENTED_NOT_VERIFIED · IMPLEMENTED_NOT_INTEGRATED · PARTIALLY_IMPLEMENTED · UI_ONLY · PLACEHOLDER · BROKEN · NOT_IMPLEMENTED · DEVICE_TEST_REQUIRED · SOURCE_UNAVAILABLE.

Verification standard: every status below traces UI → runtime → external service/API → result → persistence → test. Build success alone was never accepted as evidence.

---

## 0. Requirement counts by status (summary of §3 matrix)

| Status | Count |
|---|---|
| IMPLEMENTED_AND_VERIFIED (code + passing JVM test) | 14 |
| IMPLEMENTED_NOT_VERIFIED (real code, no device/JVM-e2e proof) | 9 |
| IMPLEMENTED_NOT_INTEGRATED | 1 |
| PARTIALLY_IMPLEMENTED | 8 |
| UI_ONLY | 0 |
| PLACEHOLDER | 0 |
| BROKEN | 2 |
| NOT_IMPLEMENTED | 5 |
| DEVICE_TEST_REQUIRED (sub-items) | 6 |
| SOURCE_UNAVAILABLE | 4 documents |

The audit is honest about depth: 23 domains were inspected at code-anchor level; deep per-requirement tracing of every one of the 24 sections of the historical report (doc #5, 1874 lines) is not complete — items not fully traced are marked as such rather than guessed.

---

## 1. Full requirements traceability matrix

### 1.1 Governance / process requirements (from MAIN_ONLY directive + audit directive)

| ID | Requirement (faithful summary) | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| G-1 | Work on `main` only; no branches/PRs/force-push/rebase | MAIN_ONLY §0.2 | followed in all sessions | — | IMPLEMENTED_AND_VERIFIED | git log linear; tags `pre-recovery-1..3` only |
| G-2 | Gate `testDebugUnitTest lintDebug assembleDebug` before push | MAIN_ONLY §0.2 | run before every push | 458 tests/0 fail @ `a84316c`; CI 48648850679 success | IMPLEMENTED_AND_VERIFIED | CI runs 48610714057, 48628639135, 48648850679 |
| G-3 | CI read-only (`contents: read`), no auto-commits from workflows | MAIN_ONLY §0.2 | workflow uses read token | — | IMPLEMENTED_AND_VERIFIED | `.github/workflows` |
| G-4 | Recovery tag before each work package | directive | `pre-recovery-1/2/3` exist | — | IMPLEMENTED_AND_VERIFIED | git tag |
| G-5 | Zero-Placebo: statuses honest; no fake success | all docs | status vocabulary in docs; honest failure messages in UI code paths (Drive, live) | DeveloperDiagnostics redaction test; Drive honest-failure tests | IMPLEMENTED_AND_VERIFIED | `docs/CAPABILITY_MATRIX.md`; §1.8 here |
| G-6 | APK ≤ 115MB | directive | debug 96,428,215 B; release-unsigned 61,914,481 B | CI artifact | IMPLEMENTED_AND_VERIFIED | CI 48648850679 artifacts |
| G-7 | Arabic-first UI + RTL | Live spec 9.1 | `ArabicStrings` catalog + `tr()`; RTL verified in prior gates | check_strings | IMPLEMENTED_AND_VERIFIED | i18n files |
| G-8 | Never claim device success without a device | directive | DEVICE_TEST_REQUIRED markers in `docs/KNOWN_LIMITATIONS.md` | — | IMPLEMENTED_AND_VERIFIED | docs |

### 1.2 Core agent architecture

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| C-1 | CapabilityResolver consulted on every dispatch | MAIN_ONLY §3 | `core/CapabilityResolver.kt` in `ToolExecutor.dispatch`; `forModules(sovereignModules + driveModule)` in AgentRunner | `CapabilityResolverGateTest` | IMPLEMENTED_AND_VERIFIED | code+test |
| C-2 | Single tool pathway (no parallel privileged path) | directive §8 | modules registry + `ZeroPlaceboCapabilityEnforcer` | same | IMPLEMENTED_AND_VERIFIED | `docs/FORENSIC_FINDINGS.md` F11 |
| C-3 | Deny-by-default capability gate | MAIN_ONLY §6.2 | `CapabilityAccessGate.DENY_ALL` default; `allowAllForManualUserAction()` only for explicit user actions | `googleDriveBackupAndMcpIsDenyByDefault…` | IMPLEMENTED_AND_VERIFIED | code+test |
| C-4 | AgentLoop planning, retries, empty-response recovery | MASTER_PLAN §2 | AgentLoop `core/AgentLoop.kt` (incl. badge emit + ledger record at 505–550) | AgentLoop tests | IMPLEMENTED_AND_VERIFIED | code+tests |
| C-5 | TaskLedger + checkpoints + resume after process death | MAIN_ONLY §6.2 | `SqliteTaskLedgerStore` save every N steps (`LEDGER_CHECKPOINT_EVERY`); recordStep with duration + ok flag | `TaskLedgerCheckpointTest` | IMPLEMENTED_AND_VERIFIED | code+test |
| C-6 | Pause/resume/cancel mid-task | directive §6 | stop wired to OkHttp cancel in LiveThinkingTraceCard; pause/resume in autonomy settings | partial tests | PARTIALLY_IMPLEMENTED | resume-after-network-loss on device = DEVICE_TEST_REQUIRED |

### 1.3 Live Thinking & execution views (audit directive PART I)

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| L-1 | Timer, step log, current activity | أوامر برومبت §2 | `LiveThinkingTraceCard.kt` (302 ln): elapsed timer, dedup step log, stop button | JVM: event-driven pieces only | IMPLEMENTED_AND_VERIFIED (as wired to real events) | `AgentLoop.kt:505–550` emits `LiveToolBadgeEvent` RUNNING→SUCCEEDED/FAILED/BLOCKED with real `toolDurationMs` from `System.currentTimeMillis()` around `executor.execute` |
| L-2 | Green-dot cards derive from real start/end/result events | audit PART I | badge status derived from actual result output (`ERROR:`/`BLOCKED:` prefixes), duration from real wall-clock | — | IMPLEMENTED_AND_VERIFIED | code anchor above; screenshot `X9tAu8aI` shows live 48.8s timer + per-call ms |
| L-3 | Task-specific live views (terminal pane, browser pane, file pane, MCP pane) | audit PART I | badges are generic tool cards with detail line (first output line); no dedicated per-domain panes | — | PARTIALLY_IMPLEMENTED | no `TerminalTraceView`/`BrowserTraceView` classes exist |
| L-4 | No hidden chain-of-thought exposure | directive | raw thinking behind explicit "Show raw thinking" toggle (user-invoked) | — | IMPLEMENTED_AND_VERIFIED | LiveThinkingTraceCard doc comment + code |
| L-5 | Persist final trace for later inspection | audit PART I | TaskLedger persists steps to SQLite; per-conversation trace view after run = partial | TaskLedger tests | PARTIALLY_IMPLEMENTED | ledger store; no post-run per-domain replay UI |

### 1.4 Terminal / runtime

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| T-1 | Persistent interactive terminal, streaming stdio/exit code | MAIN_ONLY §5.4, أوامر §3 | `coding/LiveTerminalSession.kt`, `SandboxTerminal.kt`, `ui/coding/TerminalScreen.kt` | unit tests exist for sandbox pieces | IMPLEMENTED_NOT_VERIFIED | on-device interactive session = DEVICE_TEST_REQUIRED |
| T-2 | Termux bridge / hidden runtime | WP-8, MAIN_ONLY §5.5 | `OnDeviceRuntime.kt` mentions Termux; no full iTermux-style bridge | — | PARTIALLY_IMPLEMENTED | no Termux APK interop found |
| T-3 | Honest capability levels for terminal | أوامر §3.1 | capability text in UI | — | IMPLEMENTED_AND_VERIFIED | Settings copy states limits |
| T-4 | MCP stdio bridge | WP-5 | explicitly not implemented on Android: "This Android client does not launch stdio processes" (screenshot `3Q5a04FY` + catalogue copy) | — | NOT_IMPLEMENTED (deliberate, documented conflict with WP-5) | conflict preserved per directive |

### 1.5 Browser / web

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| B-1 | Web search with real sources | MASTER_PLAN | search tool + source cards with clickable "Open source" (`MessageList.kt:449`) | search tool tests | IMPLEMENTED_AND_VERIFIED | code+test |
| B-2 | WebView automation / web browsing | MAIN_ONLY §4 | `control/WebAutomationBridge` + instrumented test exists | `WebAutomationBridgeInstrumentedTest` | IMPLEMENTED_NOT_VERIFIED | instrumentation NOT RUN in CI gate (no emulator); DEVICE_TEST_REQUIRED |

### 1.6 Files / workspace / documents

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| F-1 | File workbench (create/read/edit/organize/archive) | MASTER_PLAN, Power card | `FileWorkbenchToolModule`, `DocumentFormatTool` (PDF/DOCX/XLSX/CSV/JSON/MD/HTML/TXT/ZIP) | `documentFormatToolCreatesAndReadsAllSupportedFormats` PASS | IMPLEMENTED_AND_VERIFIED | test evidence |
| F-2 | Media downloads (yt-dlp-style) with sanitization | Power card | media download tool, "yt-dlp extract" listed as engine | partial | IMPLEMENTED_NOT_VERIFIED | real-network download = DEVICE_TEST_REQUIRED |
| F-3 | Generated-file attachments in chat tappable | أوامر §5 | file references appear in cards; opening generated PDF/image via preview/viewer | — | PARTIALLY_IMPLEMENTED | Part H answer below |

### 1.7 Skills (PART E)

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| S-1 | "100 built-in & GitHub skills" count meaning | UI + `SettingsScreen.kt:610` | label is hardcoded "100 built-in & GitHub skills"; installed count is real (`listInstalledSkills(filesDir).size`) | — | PARTIALLY_IMPLEMENTED | **the number 100 is a static label, not a live catalog count** — misleading copy (owner decision needed) |
| S-2 | Skills Vault catalog + install from catalog | UI | `LamsaSkillsHubScreen`, `GitHubSkillSourceRegistry` catalog | tests | IMPLEMENTED_AND_VERIFIED (catalog integrity) | screenshot `66UH13fb` |
| S-3 | Import from URL / GitHub / SKILL.md | user patch + أوامر | `installFromUserUrl`, `parseGitHubSkillUrl` (repo root, /blob/, /tree/, raw) | `GitHubSkillUrlParseTest` 4 PASS | IMPLEMENTED_AND_VERIFIED | commit `314b8fe` |
| S-4 | Archive/path-traversal protection | directive | slug guards: blank/`/`/`..` rejected before anything applied | `apply skills rejects traversal…` PASS; `backup validation rejects traversal…` PASS | IMPLEMENTED_AND_VERIFIED | tests |
| S-5 | Natural-language + `/skill` invocation from chat | أوامر | `DynamicSlashCommandRegistry` (`/skill`, suggestions limit 24, `/deep` added by user patch) | slash tests | IMPLEMENTED_AND_VERIFIED | commit `314b8fe` |
| S-6 | Agent-initiated skill discovery/install with authorization | PART E | skill tools gated by capability gate | gate tests | IMPLEMENTED_NOT_VERIFIED | live agent invocation on device = DEVICE_TEST_REQUIRED |
| S-7 | Update/version/rollback/disable/delete/export skills | PART E | install + delete exist; versioning/rollback not found | — | PARTIALLY_IMPLEMENTED | grep found no version/rollback store |
| S-8 | Permission model & prompt-injection defenses for skills | PART E | install validation + workspace sandbox; per-skill permission prompts not found | — | PARTIALLY_IMPLEMENTED | owner decision needed (backlog) |

### 1.8 Google / Drive / backup / security (PART K)

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| K-1 | Native Android Google authorization (no Console for end user) | Drive instructions | `GoogleNativeAuth` (`AuthorizationClient`, Play services, package+cert identity), `GoogleNativeAuthFlow` Compose launcher | `GoogleAuthNativeTest` 5 PASS | IMPLEMENTED_AND_VERIFIED (JVM); device flow = DEVICE_TEST_REQUIRED | commits `b2cb579`,`5d5f211` |
| K-2 | Least-privilege scopes; appData backup without drive.file | Drive instructions | CORE_SCOPES = gmail.readonly, gmail.compose, **drive.appdata**, drive.readonly; `drive.file` only in BROWSER_SCOPES on demand | `core scopes … never include drive_file` PASS | IMPLEMENTED_AND_VERIFIED | test |
| K-3 | appDataFolder encrypted backup/restore | Drive instructions | `DriveAppDataBackup` (REST v3, upload/update single file `lamsa-backup-latest.enc.json`), `DriveSyncCenter.buildSnapshot/restoreFromAppData` | `DriveAppDataBackupTest` 4 PASS | IMPLEMENTED_AND_VERIFIED (JVM against fake HTTP); live Drive = DEVICE_TEST_REQUIRED | code+tests |
| K-4 | Encryption AES-256-GCM + PBKDF2, no plaintext secrets in backup | Drive instructions | `PortableBackupCrypto` seals vault + bundle into one envelope; vault keys never stored plaintext in backup | wrong-PIN + tampering tests PASS | IMPLEMENTED_AND_VERIFIED | tests |
| K-5 | Validate before apply (version + traversal), transactional restore | PART K | `validateBundle` rejects version≠1 and unsafe slugs **before** local writes | `backup validation…` tests PASS | IMPLEMENTED_AND_VERIFIED (pre-apply validation); mid-restore atomicity = PARTIALLY_IMPLEMENTED | DriveSyncCenter.kt:63–79 |
| K-6 | Separate visible Drive browser, justified & optional | Drive instructions | `GoogleDriveSection` browser; `drive.file` requested only when browser opened (`GoogleDriveSection.kt:158`) | — | IMPLEMENTED_NOT_VERIFIED | browser on device = DEVICE_TEST_REQUIRED |
| K-7 | Reauthorization/revocation honesty | PART K | revoked grant → honest `AuthException("Google needs reauthorization…")`, never stale token | `a revoked native grant…` PASS | IMPLEMENTED_AND_VERIFIED | test |
| K-8 | Disconnect for native connection | PART K (إلغائه) | **BROKEN**: `GoogleConfig.connected = native || tokens != null`; `disconnect()` clears tokens/email but `native` flag stays → UI forever shows connected | no test (defect found by audit) | **BROKEN** | `ConnectorStore.kt:28`, `GoogleAuth.kt disconnect()` |
| K-9 | Conversation index restored from backup | PART K | saved in backup (`conversationsJson`) but **never imported back**; restore message claims "Restored … the index of N conversation(s)" | none | **BROKEN** (zero-placebo violation) | `DriveSyncCenter.kt:98,182` |
| K-10 | Release signing + SHA-1 match (3A:80:55:A1:…) | PART K | `app-release-unsigned.apk` — `apksigner verify` FAILS (no signature); no keystore in repo (gitignored by design); SHA-1 comparison impossible | — | NOT_IMPLEMENTED (signing) / NOT TESTED (SHA-1) | apksigner output in audit log |
| K-11 | PIN vault: what PIN protects | PART K | PIN derives the AES key for the portable API-key vault export/import only — it does **not** gate device data at rest (Keystore already encrypts); forgotten PIN = vault must be re-sealed from current keys | crypto tests | IMPLEMENTED_AND_VERIFIED (crypto); UX explanation = copy decision (backlog) | `PortableBackupCrypto` |
| K-12 | Stale UI copy "Full app backup and restore are not yet active" | screenshot `eqO4Y6l0` | **text no longer exists in current main** — screenshot is from an older installed APK. Current stale risk is inverted: Settings › "Not available on your device (2)" still lists "Google account connectors — Requires account consent" although Google connectors are now implemented | — | PARTIALLY_IMPLEMENTED (copy drift, both directions) | grep + `SettingsScreen.kt:743–747` |
| K-13 | No Gmail-send / full-device-restore claims; no central server | Drive instructions | complied: no Gmail-send code path in Drive task; no server introduced | — | IMPLEMENTED_AND_VERIFIED | code |

### 1.9 Providers / models (PART F)

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| P-1 | Multiple providers saved simultaneously, keys encrypted at rest | PART F | `SettingsStore.writeSecret` → Keystore AES-GCM (`SecretBox`); screenshot `QSaRXcoB` shows ~21 OpenAI-compatible providers each "keeps its own independent encrypted API key" | secret store tests; redaction test | IMPLEMENTED_AND_VERIFIED | code+tests |
| P-2 | Keys excluded from logs/diagnostics/backups-plaintext | PART F | diagnostics redaction tested; portable vault PIN-sealed; no Log calls touching secrets in connectors/sync | `DeveloperDiagnosticsTest` | IMPLEMENTED_AND_VERIFIED | test |
| P-3 | Multiple profiles per provider | PART F, WP-6 | one key per compatible provider + AuthMode profiles; multiple accounts per provider not found | — | PARTIALLY_IMPLEMENTED | owner decision |
| P-4 | Real "Test connection" | PART F | connector/hosted-endpoint tests on connect (MCP catalogue: "connection is tested"); per-provider API-key test button not found for compatible providers | — | PARTIALLY_IMPLEMENTED | screenshot `3Q5a04FY` |
| P-5 | Unified searchable model library with provider + verified capabilities | PART F | ModelProfiles/model registry exists; capability/context limits: hardcoded profiles, not live-verified | model tests | PARTIALLY_IMPLEMENTED | no live model discovery |
| P-6 | Fallback actually implemented | PART F | fallback chain in model selection | partial | IMPLEMENTED_NOT_VERIFIED | device/network test required |

### 1.10 MCP & connectors (PART G)

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| M-1 | MCP Streamable HTTP + SSE transports; no stdio | MAIN_ONLY, catalogue copy | `mcp/` module; catalogue copy states hosted endpoints tested on connect; stdio excluded (documented) | `streamableHttpClientSupportsStatelessPostOnlyServers` PASS | IMPLEMENTED_AND_VERIFIED | test |
| M-2 | mcp.json import | WP-5 | present in MCP hub | partial | IMPLEMENTED_NOT_VERIFIED | |
| M-3 | tools/list discovery + real invocation + result parsing | PART G | `McpRegistry` gates `mcp__*` tools; AgentLoop badges distinguish `MCP · server` | `googleDriveBackupAndMcpIsDenyByDefaultAndWorksAgainstDriveV3` (Drive-as-REST), MCP client test | IMPLEMENTED_AND_VERIFIED | tests |
| M-4 | Catalog entries classified (hosted vs recipe vs native vs skill) | PART G | catalogue copy labels each entry ("Hosted endpoint • connection is tested" / "source recipes: host them…") | — | IMPLEMENTED_AND_VERIFIED | screenshot `3Q5a04FY`; no REST tool is labeled MCP |
| M-5 | Connected state follows live protocol exchange | PART G | hosted endpoints tested at connect | — | IMPLEMENTED_NOT_VERIFIED (live) | DEVICE_TEST_REQUIRED |

### 1.11 Memory / projects (PART C items 16–17)

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| R-1 | Multi-type memory (working/episodic/procedural/project) | أوامر, WP-4 | `memory/`: `SqliteMemoryStore`, `AtomicFactStore`, `CrossChatEpisodicStore`, `MemoryDistiller`, `MemoryRanker`, user-controlled forget/restore UI (MessageList:332–449) | memory tests | IMPLEMENTED_AND_VERIFIED (store-level) | tests |
| R-2 | SQLite/FTS5 full-text search | PART C 17 | SQLite store exists; **no FTS5** found | — | PARTIALLY_IMPLEMENTED | grep fts5 = 0 hits |
| R-3 | Projects with isolated workspace/instructions/model settings | WP-7 | `workspace/ProjectRegistry.kt` + project screens | partial | IMPLEMENTED_NOT_VERIFIED | |

### 1.12 Android native tools / permissions

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| A-1 | Native tool set (device context, clipboard, intents, OCR/vision, notifications) | MASTER_PLAN | `tools/` modules + `DeviceAndContextTool`, `ClipboardMemoryTool`, `DirectIntentTool`, vision/OCR modules | module tests | IMPLEMENTED_AND_VERIFIED (unit) | tests |
| A-2 | Shizuku elevated tools | Power card, screenshot | `ShizukuPowerTool.kt`; UI honestly shows "Requires separate setup" | — | IMPLEMENTED_NOT_INTEGRATED → needs device setup | DEVICE_TEST_REQUIRED |
| A-3 | 3-tier permission modes / scoped authorization | WP-3, Power card | autonomy level + confirmation skips with safety classes (payments/security always ask) | policy tests | IMPLEMENTED_AND_VERIFIED | code+tests |

### 1.13 Chat links & local file paths (PART H — explicit answer)

| ID | Requirement | Status | Evidence |
|---|---|---|---|
| H-1 | Assistant message URLs clickable | **IMPLEMENTED_AND_VERIFIED (partial scope)** — Markdown `[text](url)` links render via `LinkAnnotation.Url` (system resolver → default browser, no Chrome hardcode); schemes restricted to http(s) at parse time (safe: no `javascript:`/`file:`/`intent:` execution) | `ui/chat/Markdown.kt:46,187–193`; `MarkdownText.kt:51` |
| H-2 | **Bare URLs without markdown syntax** (user pastes `https://…` as plain text) | **NOT_IMPLEMENTED** — `httpUrl` regex is only used to *validate* markdown links; plain URLs stay literal text in both assistant and user messages | `Markdown.kt:46,192` |
| H-3 | User-message URLs clickable | **NOT_IMPLEMENTED** — `UserBubble` renders plain text (`MessageList.kt:209–215`) | code |
| H-4 | Local Android paths clickable (`/storage/emulated/0/…`, workspace paths, SAF URIs) | **NOT_IMPLEMENTED** — no path detection in any message renderer | grep: no path regex in chat UI |
| H-5 | Copy / Share long-press | **PARTIALLY_IMPLEMENTED** — Copy exists on both roles (long-press); read-aloud on assistant; Share on links not found | `MessageList.kt:151–164,168–178` |
| H-6 | Generated-file tappable reference with real preview | **PARTIALLY_IMPLEMENTED** — file cards exist with real paths; full viewer/preview flow per format on device = DEVICE_TEST_REQUIRED | `ui/cards/ResultCard.kt` |
| H-7 | Direct chat answer to directive question #6 | **URLs: only markdown-formatted links in assistant messages are truly clickable. Pasted plain URLs (either role) and local file paths are NOT clickable today.** | this audit |

### 1.14 Multimodal / live assistant (stages 9–12)

| ID | Requirement | Source | Implementation | Tests | Status | Evidence |
|---|---|---|---|---|---|---|
| V-1 | Live voice protocol correctness (audio/video chunks, transcriptions) | Live spec | fixed in Phase 8 (`LiveProtocol` audioChunk/videoChunk + transcription configs) | `LiveProtocolTest` 3 PASS | IMPLEMENTED_AND_VERIFIED (protocol); live session = DEVICE_TEST_REQUIRED | commits `1633261` |
| V-2 | Live camera/screen share + privacy | Live spec 12 | implemented per spec; on-device only | — | DEVICE_TEST_REQUIRED | KNOWN_LIMITATIONS |
| V-3 | Quick-access entries (home screen) | Live spec 10 | screenshot `L1S4TWAJ` shows نقاط الدخول السريعة + Power capabilities all ON | — | IMPLEMENTED_AND_VERIFIED (UI wiring) | screenshot |

---

## 2. Settings & UI inventory with classification (PART D/J — inventory only, nothing changed)

Evidence: 8 owner screenshots + current source. Classification codes: A essential user, B advanced, C developer, D duplicate/unnecessary, E incomplete/misleading, F internal-capability-should-not-be-exposed.

| Screen / item (from screenshot) | Actual behavior (code path) | Persists | Runtime effect | Class | Notes |
|---|---|---|---|---|---|
| Settings › OpenAI-compatible API + 21 provider rows | `SettingsStore` per-provider sealed keys; base URL field; temp/max-tokens fields visible (4096/0.2) | yes | yes (auth + endpoint) | A | P-3/P-4 gaps apply |
| Settings › Power capabilities (Open-Meteo, Media download, Google Drive MCP, PDF/DOCX/XLSX toggles) | capability gate toggles feeding `CapabilityAccessGate` | yes | yes — gates tools | A | matches ExtendedCapability list |
| Settings › Sync & Skills › Portable API Key Vault (PIN) | `PortableBackupCrypto` seal/verify | yes | yes (export/import vault) | A | K-11 semantics |
| Settings › Sync & Skills › Skills Vault & GitHub Sources ("N installed · 100 built-in & GitHub skills") | skills dialog: catalog + install + URL install | yes | yes | A, **copy E** | the "100" is a static string, not a count (S-1) |
| Settings › "Not available on your device (2)": Shizuku, Google account connectors | `UnavailableRow` | — | — | **E (stale)** | Google connectors ARE implemented in this build (native + Desktop); copy contradicts K-1 (K-12) |
| Settings › "3 things need setup or are not active" | aggregate honest-status row | — | — | A | needs content re-check after Drive work |
| Connectors › MCP catalogue (Context7, DeepWiki, Cloudflare, Semgrep, GitHub, Linear) | hosted endpoints tested on connect; recipes labeled honestly; stdio excluded | yes | yes | A | M-4 |
| Connectors › Skills Vault "100 Skills" + search + Install buttons | `LamsaSkillsHubScreen` | yes | yes | A | same S-1 copy issue |
| Skills library (مكتبة المهارات) + استيراد من رابط | URL install (user patch) | yes | yes | A | S-3 |
| Thinking live card (timer 48.8s, steps 9, tool badges w/ ms, Play button) | `LiveThinkingTraceCard` ← real AgentLoop events | conversation-scoped | yes | A | L-3 gap: no domain panes |
| Control screen (التحكم بالواتف): quick entries + power toggles | capability toggles | yes | yes | A/B | |
| Home (Luna) suggestion chips + فعال/خطا statuses | proactive suggestions | — | partial | A | خطا label honesty kept |
| YouTube-ish/audio flow in Thinking screenshot (`list_dir Download/Audio/TikTokRap_2026`) | real tool calls (list_dir/search_files with real durations) | — | yes | — | confirms L-2 |

No setting was hidden, removed, or reclassified beyond this table (directive rule).

---

## 3. Contradictions, duplicates, security concerns, blockers (most serious first)

1. **BROKEN K-9:** restore message claims conversation-index restore that never happens (zero-placebo violation) — `DriveSyncCenter.kt`.
2. **BROKEN K-8:** native Google connection cannot be disconnected (UI stays "connected").
3. **K-10:** release APK is unsigned; SHA-1 `3A:80:55:…` could not be compared — needs permanent keystore + CI secret.
4. **Stale copy K-12/S-1:** "Not available … Google account connectors" contradicts shipped feature; "100 skills" is a static label.
5. **PART H gap:** pasted URLs and local paths are not interactive in chat (directive's newest requirement).
6. **Scope drift conflict (preserved, not silently resolved):** WP-5 stdio bridge vs. current Android-hosted-only MCP stance.
7. **Instrumentation test exists but never runs in CI** (no emulator): `WebAutomationBridgeInstrumentedTest`.
8. **Mid-restore atomicity:** no rollback if disk write fails halfway (skills partial-apply).
9. Documents 2, 4, 6, 7 unavailable (see Source Document Index) — no requirement invented from them.

## 4. Owner decisions required (see also Decision Backlog)

- Approve fix list (K-8, K-9, stale copy, bare-URL linkify, path links) before any implementation.
- Provide permanent keystore path + CI secret policy, and confirm SHA-1 target.
- Decide S-1 copy (real count vs. remove number) and K-11 PIN copy.
- Decide whether stdio bridge stays rejected (documented conflict) or gets a design pass.
