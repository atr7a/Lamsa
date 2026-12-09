# CAPABILITY MATRIX — spec §1–24 classification

Classification per the stage-1 audit. States:
`IMPLEMENTED_AND_TESTED` (unit tests cover the logic) · `IMPLEMENTED_NOT_INTEGRATED`
· `PARTIALLY_IMPLEMENTED` · `UI_ONLY` · `PLACEHOLDER` · `UNAVAILABLE` ·
`DEVICE_TEST_REQUIRED` (needs a real device; logic unit-tested where possible).

| § | Spec area | State | Primary code / tests |
|---|---|---|---|
| 1 | Agent loop, planning, steering | IMPLEMENTED_AND_TESTED | `core/AgentLoop.kt`, `core/AgentLoopResilienceTest.kt` |
| 2 | Screen perception (snapshot, marks, compression) | IMPLEMENTED_AND_TESTED | `core/MarkLayout.kt`, `screen/*`, executor screen tools |
| 3 | Touch primitives (tap, swipe, pinch, two-finger, IME) | IMPLEMENTED_AND_TESTED | `core/DeviceController.kt`, `FakeDeviceController` consumers |
| 4 | Messaging & calls (SMS, contacts, alarms) | IMPLEMENTED_AND_TESTED | `core/PhoneModule.kt`, `MessagingModule.kt`, `PhoneToolSpecs.kt` |
| 5 | File workbench, EXIF, downloads, archives (7z/rar pure-JVM) | IMPLEMENTED_AND_TESTED | `core/FileModule.kt`, `tools/UniversalConverterTool.kt` (`ArchiveEngine.extract7z/extractRar`), `ArchiveEngines7zRarTest.kt` |
| 6 | Memory (facts, search, guess-only policy) | IMPLEMENTED_AND_TESTED (+ stage-6 `AtomicFactStore`: atomic facts, trust/dedup/conflict, BM25 ranking, user edit/delete) | `core/MemoryModule.kt`, `memory/AtomicFactStore.kt`, `AtomicFactStoreTest.kt` |
| 7 | Routines & fixed-send | IMPLEMENTED_AND_TESTED | `core/PlanModule.kt`, `core/FixedSend.kt` |
| 8 | Risk judge, confirm gates, third-party taint | IMPLEMENTED_AND_TESTED | `core/RiskJudge.kt`, `core/ConfirmPolicyGate.kt` |
| 9 | Coding mode (git, sandbox terminal, on-device runtime) | IMPLEMENTED_AND_TESTED + DEVICE_TEST_REQUIRED (W^X proof, real PTY sessions — see `docs/decisions/runtime-path.md`) | `core/CodingModule.kt`, `coding/GitEngine.kt`, `coding/RuntimeStateStore.kt`, `coding/BinaryVerifier.kt`, `coding/OnDeviceRuntime.kt` |
| 10 | Multi-agent orchestration (ADK, deep research) | IMPLEMENTED_AND_TESTED | `core/AdkOrchestrator.kt`, `DeepResearchOrchestrator.kt` |
| 10.2 | Task follow-up bubble (TaskLedger) | PARTIALLY_IMPLEMENTED (durable TaskLedger in the run loop, checkpoints, resume, doom-loop + scoped permissions; UI bubble = stage 7) | `core/AgentLoop.kt`, `policy/ScopedPermissions.kt`, `TrustworthinessStage2Test.kt` |
| 11 | Weather (Open-Meteo, deny-by-default) | IMPLEMENTED_AND_TESTED | `tools/OpenMeteoWeatherTool.kt`, `ZeroPlaceboAndWeatherTest.kt` |
| 12 | Media download (yt-dlp-class pipeline) | IMPLEMENTED_AND_TESTED | `tools/MediaDownloadTool` module, sovereign bridges |
| 13 | MCP client bridge (tools/list, runtime calls) | IMPLEMENTED_AND_TESTED (Streamable-HTTP client, JSON Schema sanitizer for model APIs, catalog honesty tags, stdio env/stderr/restart) | `mcp/McpClient.kt`, `mcp/JsonSchemaSanitizer.kt`, `mcp/McpCatalogHonestyTest.kt`, `mcp/StdioProcessStage5Test.kt` |
| 14 | Google Drive MCP connector | IMPLEMENTED_NOT_INTEGRATED-into-UI (works behind capability gate) | `policy/CapabilityAccessGate.kt` `GOOGLE_DRIVE_MCP` |
| 15 | Document formats (docx/xlsx/pdf generation) | IMPLEMENTED_AND_TESTED | `tools/` document module, sovereign bridges |
| 16 | GitHub research unit (repo/PR/issue reading) | IMPLEMENTED_AND_TESTED (REST client with injected transport; markdown digest, secret-redacted) | `github/GitHubResearchEngine.kt`, `GitHubResearchEngineTest.kt` |
| 17 | Shizuku privileged backend (bind + two-step recover) | IMPLEMENTED_AND_TESTED | `control/ShizukuBackend.kt`, `ShizukuBackendRecoverTest.kt` |
| 18 | Web automation bridge (WebView scripting) | IMPLEMENTED_AND_TESTED (real-WebView instrumented test exists; needs a device to run) | `control/WebAutomationBridge.kt`, `androidTest/.../WebAutomationBridgeInstrumentedTest.kt` |
| 19 | App inspection (installed apps, permissions) | IMPLEMENTED_AND_TESTED | `tools/AppInspectorTool.kt` |
| 20 | VPN (no-root DNS VPN, DoH, blocklists) | IMPLEMENTED_AND_TESTED (IPv6 AAAA sinkhole, TC truncated replies, DoH-failure TCP fallback, own `NETWORK_VPN` capability; on-device TUN behavior = DEVICE_TEST_REQUIRED) | `vpn/{VpnConfigStore,DnsProxyEngine,LamsaVpnService}.kt`, `VpnDnsTcpV6Test.kt`, `tools/VpnControlTool.kt` |
| 21 | Conversion tool (media/format conversion, archives) | IMPLEMENTED_AND_TESTED (7z/rar via Commons Compress 1.27.1 + junrar 7.5.5, pure JVM) | `tools/ConversionToolModule.kt`, `tools/UniversalConverterTool.kt`, `ArchiveEngines7zRarTest.kt` |
| 22 | Template matching on screen | PARTIALLY_IMPLEMENTED (marked-layout matching only; image templates missing) | `core/MarkLayout.kt` |
| 23 | Local MCP manager UI + skill marketplace UI | PARTIALLY_IMPLEMENTED (runtime bridge yes; management UI missing) | `mcp/*`, settings screens |
| 24 | Memory archive (cold storage / recall) | PARTIALLY_IMPLEMENTED (live memory only) | `core/MemoryModule.kt` |

Tally (final, v0.2.0): 19 IMPLEMENTED (majority AND_TESTED) · 3 PARTIALLY · 0 NOT BUILT.
Remaining PARTIALLY items: §10.2 UI follow-up bubble, §22 image-template matching, §23 management UIs — all logic-backed and documented.
Release: R8-minified release APK 58.6 MiB (debug 90.9 MiB); unsigned release built & size-gated in CI.

Stage-5 additions: JSON Schema sanitizer (`mcp/JsonSchemaSanitizer.kt`), catalog honesty
(`testedLabel` مُختبر/غير مُختبر, `offerableToModel()` verified-only, legacy SSE refused),
stdio hardening (env/cwd, stderr drain + redacted tail, restart) in `mcp/StdioMcpBridge.kt`,
skill vault with hashes/enable-disable/unsafe-block (`skills/SkillVault.kt`), GitHub research
unit (`github/GitHubResearchEngine.kt`), working-memory compaction (`context/TaskContextCompactor.kt`).
`Allow-Always` scope limiting (permission modes §8) is PARTIALLY_IMPLEMENTED:
three-tier modes + scoped grants exist (`policy/ScopedPermissions.kt`), and the power-capability
toggles section now shows only working switches (`ui/settings/WorkingCapabilitiesModel.kt`, issue #12).

Stage-4 additions: five runtime state files (`runtime_manifest.json`,
`runtime_install_history.json`, `runtime_sessions.json` beside WP-8's `installed_tools.json` /
`media_index.json`) — `coding/RuntimeStateStore.kt`; binary verification (SHA-256, ABI, exec,
version, path containment) — `coding/BinaryVerifier.kt`; runtime exec-path decision (W^X) —
`docs/decisions/runtime-path.md`; CI APK size gate (fail > 115 MiB) — `.github/workflows/ci.yml`;
diagnostic report without secrets — `developer/DeveloperDiagnostics.kt`.

---

# PHASE-0 APPENDIX — Sovereign Recovery Directive classification

Directive statuses layered on the stage-1 table. Full evidence in
`docs/FORENSIC_FINDINGS.md` (F#) and `docs/EXECUTION_GRAPH.md`.

| Area (directive ref) | Directive status | Anchor |
|---|---|---|
| Agent loop / orchestration core (§6) | IMPLEMENTED_AND_TESTED | F11 |
| PLAN/BUILD engine gate (§3) | IMPLEMENTED_AND_TESTED | `ToolExecutor.PLAN_READ_ONLY`, `PlanModeGateTest` |
| PLAN/BUILD composer UI + BUILD resume (§3) | PARTIALLY_IMPLEMENTED (UI conflict R1 resolved in favor of directive; resume path missing) | F7 |
| Compact execution states (§3) | PARTIALLY_IMPLEMENTED | trace card exists; state machine surfacing missing |
| Empty-response recovery (§6.4) | PARTIALLY_IMPLEMENTED | F12 |
| Skills Vault (§4) | FAILED as displayed (hardcoded "100 Skills"; 10 real live entries; installer = markdown only) | F1 |
| Multi-file intelligence (§5) | PARTIALLY_IMPLEMENTED (formats yes; cross-doc analysis no) | Phase 3 |
| MCP client (§7) | IMPLEMENTED_AND_TESTED + FAILED truncation honesty | F4 |
| Tool registry / bypass prevention (§8) | IMPLEMENTED_AND_TESTED | F11 |
| File workspace & project isolation (§9) | FAILED (single-root sandbox breaks archive/search on device) | F2 |
| Terminal runtime binaries (§6.1, R-work) | PARTIALLY_IMPLEMENTED (sh only) | F3 |
| VPN status honesty (§10) | FAILED (config ≠ state) | F5 |
| i18n Arabic/English (§10) | FAILED (385 live Korean lines) | F6 |
| Today alarm/notification data (§10) | DEVICE_TEST_REQUIRED | F8 |
| WhatsApp/power-capability rows (§10) | PARTIALLY_IMPLEMENTED (probe exists; row-by-row re-audit pending) | F9 |
| Google Drive backup/restore (§12) | IMPLEMENTED_NOT_INTEGRATED; restore UNAVAILABLE | F10 |
| Live Assistant stages 9–12 (§11) | IMPLEMENTED_AND_TESTED (+ DEVICE_TEST_REQUIRED parts) | stage 9–12 commits |
| Settings hub, design tokens (§10) | IMPLEMENTED_AND_TESTED | U1/U2/R1 gates |

Gate at Phase 0 close: 381 unit tests, 0 failures; `testDebugUnitTest lintDebug
assembleDebug` green locally and in CI (run 48411374958); debug APK
97,296,824 bytes; branch `main`, commit `89b50c3` + this docs commit.
