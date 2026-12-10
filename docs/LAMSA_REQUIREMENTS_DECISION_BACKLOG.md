# LAMSA — REQUIREMENTS DECISION BACKLOG
Companion to `docs/LAMSA_COMPLETE_REQUIREMENTS_AUDIT.md` (audit commit `a84316c`, main).
Groups per directive PART M.2. Status update (continuation directive, stage 1): **FIX-1 and FIX-2 are fixed** (see `docs/LAMSA_IMPLEMENTATION_PROGRESS.md`); FIX-3 stays with the owner (secrets + first signed release); the rest await their stage.

## A. FIX (clear defects; await owner approval)

| ID | Finding | Evidence | Risk | Priority | Options |
|---|---|---|---|---|---|
| FIX-1 ✅ FIXED | ~~Restore message claims conversation-index restore that never happens~~ | Fixed in stage 1: full message-level import into `ChatRepository` (atomic, ids/timestamps preserved, verified counts) + schema-2 payload with legacy compatibility | Trust/dishonest-success | P0 | done — JVM tested; full round trip on device = DEVICE_TEST_REQUIRED |
| FIX-2 ✅ FIXED | ~~Native Google connection cannot be disconnected~~ | Fixed in stage 1: `GoogleAuth.disconnect()` clears `native`; 2 new tests prove disconnected → `connected=false` and reconnect works | User control/privacy | P0 | done — JVM tested; on-device lifecycle = DEVICE_TEST_REQUIRED |
| FIX-3 | Release APK unsigned; SHA-1 comparison impossible | `apksigner verify` fails on `app-release-unsigned.apk`; no keystore (by design gitignored) | Cannot ship; Google native auth needs matching SHA-1 | P0 | owner creates permanent keystore → CI secret (`RELEASE_*` env already supported in `app/build.gradle.kts:27–35`) → register SHA-1 in Google Cloud → re-verify cert fingerprint matches `3A:80:55:A1:93:12:35:44:EE:E9:B0:66:B2:CC:5E:5E:70:05:24:BB` |
| FIX-4 | Stale copy: Settings › "Not available on your device (2)" lists "Google account connectors — Requires account consent" although Google connectors are implemented | `SettingsScreen.kt:743–747` vs commits `b2cb579`,`5d5f211` | Misleading UI | P1 | update row to the real state (e.g., moves to connector screen as connect flow) |
| FIX-5 | "100 built-in & GitHub skills" is a static label, not a catalog count | `SettingsScreen.kt:610`; `LamsaSkillsHubScreen` title "Skills Vault · 100 Skills" | Misleading copy | P1 | real count from catalog, or drop the number |
| FIX-6 | Mid-restore partial apply without rollback | `DriveSyncCenter.restoreFromAppData` applies skills file-by-file then keys | Data mix on I/O failure | P2 | stage to temp dir → atomic swap; or report exact per-file outcomes |
| FIX-7 | Instrumentation test never runs (no emulator in CI) | `WebAutomationBridgeInstrumentedTest` exists; CI runs JVM only | Untested path | P2 | add emulator CI job, or mark DEVICE_TEST_REQUIRED explicitly |

## B. REDESIGN / REORGANIZE (needs design pass + approval)

| ID | Finding | Evidence | Dependencies | Priority | Options |
|---|---|---|---|---|---|
| RD-1 | Chat links: bare pasted URLs not clickable in either role | `Markdown.kt:46` (validator-only), `UserBubble` plain text (MessageList.kt:209) | Markdown parser + both renderers | P1 | autolink `https?://\S+` at inline parse (http(s) only, keep copy); user bubble via same parser or Linkify-compatible safe subset |
| RD-2 | Local file paths / SAF URIs not interactive in chat | no path detection exists | workspace registry, SAF permissions, scoped-storage rules | P1 | Phase-style plan: workspace paths → internal browser; shared storage → resolve or SAF picker; honest not-found; traversal guards |
| RD-3 | Live Thinking lacks task-specific panes (terminal/browser/file/MCP views) | `LiveThinkingTraceCard` = generic badges only; events already carry real durations/status | event payloads may need domain detail | P2 | build panes from existing `LiveToolBadgeEvent` + StepLog; group repeated low-level calls |
| RD-4 | Persisted post-run trace inspection limited | TaskLedger persists steps; no replay UI | ledger schema | P2 | conversation-attached trace viewer |
| RD-5 | Model library: hardcoded profiles, no live discovery/health, no verified context limits | model registry | provider APIs | P2 | fetch models where APIs allow; mark unverified honestly |
| RD-6 | No FTS5 memory search | `SqliteMemoryStore` without FTS | schema migration | P3 | add FTS5 table + rebuild path |

## C. REMOVE / HIDE (only after dependency analysis + owner approval)

| ID | Item | Why candidate | Risk if removed | Decision needed |
|---|---|---|---|---|
| RM-1 | Settings row "Not available on your device (2) → Google account connectors" | now false (feature shipped) | none identified | replace vs. delete row |
| RM-2 | Static "100" in skills copy | misleading | none | fix count or drop |
| RM-3 | Duplicated provider rows between Settings (OpenAI-compatible list, 21 providers) and Connectors | overlap in entry points for key entry | navigation habits | audit after FIX-4 |

Nothing has been hidden/removed — per directive, inventory only.

## D. FUTURE / EXPERIMENTAL (documented conflicts preserved)

| ID | Item | Conflict preserved | Notes |
|---|---|---|---|
| FU-1 | MCP stdio bridge (WP-5) vs. Android-hosted-only stance | WP-5 demanded stdio; later docs + current catalogue copy explicitly exclude stdio processes on Android | needs owner ruling: accept documented limitation or design a local bridge |
| FU-2 | Termux-style hidden runtime (WP-8) | partial: `OnDeviceRuntime.kt` mentions Termux; no bridge | large surface; needs own spec |
| FU-3 | VPN/adblock (Rethink/NetGuard ideas, WP-10) | `vpn` package exists; truthful-status issue was tracked in forensic findings F5 | separate phase |
| FU-4 | Multiple accounts per provider; per-profile temperature/max-tokens for compatible providers | single key per provider today | P3 |
| FU-5 | Skill versioning/rollback/export; per-skill permission prompts | install/delete exist | security-relevant; design pass |

## E. DEVICE TESTS REQUIRED (cannot be closed in this environment)

1. Native Google authorization round-trip (silent + consent) on a real device with matching SHA-1 signature.
2. Real Drive appDataFolder upload/restore + fresh-install restore after app-data clear.
3. Visible-Drive browser navigation/upload/download latency and correctness.
4. Terminal interactive session persistence across reconnects.
5. Media downloads on live network; WebView automation (`WebAutomationBridgeInstrumentedTest`).
6. Live voice/camera sessions (stages 9–12) end-to-end.
