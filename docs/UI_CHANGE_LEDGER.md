# UI Change Ledger (FUNCTION LOCK record)

Every drawer/UI element that was moved, hidden, or deleted — with its old place, its real handler, the
decision, the new place, and the test that proves it still works.

## U1 — theme tokens, drawer bottom row

| Element | Old place | Handler (verified) | Decision | New place | Test |
|---|---|---|---|---|---|
| Settings row (icon + account/provider line) | Drawer bottom row (full width) | `onSettings` → `Screen.SETTINGS` | Moved (kept) | Same row, first 1f segment | `assembleDebug` + manual drawer tap |
| Theme switcher (3-state cycle) | Settings → Appearance → `ValueRow(Theme)` + dialog | `settings.setThemeMode(mode)` | Kept, and also exposed | Drawer bottom row: 40dp sun/moon round button cycling SYSTEM→DARK→LIGHT with a text toast | `assembleDebug`; cycle covered by `ThemeMode` enum + existing settings path |
| Language switcher (Arabic / English / System) | Settings → language section | `Lang.setUiLanguage` / `Lang.setFollowSystem` (immediate, persisted, no restart) | Kept, and also exposed | Drawer bottom row: 40dp globe round button + dialog | `check_strings.sh` + `assembleDebug`; same handlers as the settings path |
| Provider line (`account.summary`) | Drawer settings row | — | Kept | Same row, beside the gear | `assembleDebug` |

No element was deleted in U1. No "coming soon" element was touched.

## U1 — theme palette source

- All literal colours of the active theme moved from `Theme.kt` to `ui/theme/LamsaColors.kt`
  (`LamsaColors` object = the approved token table; `LightPu`/`DarkPu` are derived from it). The
  active theme reads only tokens; screens keep reading `pu.*`.
- Alternate activity themes (`LamsaStitchTheme`, `LamsaNeonTheme`, `StitchMinimalTheme`), the system
  widget (`widget/WidgetUi.kt`) and the overlay (`overlay/`) keep their own colours: they are separate
  surfaces outside this stage's lock; see `UI_PROPOSALS.md`.

## U2 — settings hub

| Element | Old place | Handler (verified) | Decision | New place | Test |
|---|---|---|---|---|---|
| All settings sections | One long `SettingsScreen` scroll | Same `SettingsStore` handlers | Moved | `SettingsPage` hub with search + 8 subpages (MODELS, MEMORY, PHONE, NOTIFY, CONNECTORS, APPEARANCE, PRIVACY, ADVANCED); scroll kept per page | `testDebugUnitTest` 378 + `assembleDebug` |
| "Backup destination preference" row | Settings scroll | None (placebo: no backup exists) | Hidden (ZERO-PLACEBO) | Recorded here; listed in `UI_PROPOSALS.md` until a real backup ships | `check_strings.sh` |
| Old explainer text block | Top of Settings | — | Moved | "Not available on your device (3)" list in ADVANCED | `assembleDebug` |

## U3 — composer row cleanup, live menu, Plan/Build

| Element | Old place | Handler (verified) | Decision | New place | Test |
|---|---|---|---|---|---|
| ⚡ permission bolt | Composer row (left of send) | `AppGraph.permissionMode` toggle (ASK_ALWAYS ↔ ALLOW_ALWAYS) | Moved (kept) | Settings → Advanced (permission mode rows) — same handler | `PlanModeGateTest` proves dispatch gating; mode rows unchanged in settings |
| 🎤 dictation mic | Composer row (beside send) | `rememberDraftVoiceInput(...).toggle()` | Moved (kept) | Attach sheet tile "Voice dictation" (closes the sheet, then toggles the same in-place dictation) | `assembleDebug`; same `voice.toggle` path |
| Live mic button | Composer row (beside send) | `LiveVoiceService.start(context, conversationId)` after mic permission | Moved (kept) | Top bar Live button (primary ring) → menu: "Voice chat" (same service + permission) · "Share camera" (`LiveVisionService.start`) | `liveVoiceReady()` gate kept; `assembleDebug` |
| "Share screen" entry | — (not implemented) | None | Hidden (ZERO-PLACEBO) | Not shown anywhere | `check_strings.sh` (no "share screen" string) |
| Plan/Build mode switch | — (new) | `AppGraph.agentMode` (BUILD default) | New | Segmented control above the composer; PLAN enforces `ToolExecutor.PLAN_READ_ONLY` before any module runs; "Start execution" pill switches to BUILD and re-sends the last user request | `PlanModeGateTest` (block in PLAN, whitelist allowed, same tool runs in BUILD) |
| Keyboard behaviour | MainActivity `adjustResize` (keyboard opened over the screen) | — | Changed | `stateHidden|adjustResize` + tap outside the composer dismisses the keyboard (`clearFocus` + `hideSoftInputFromWindow`) | DEVICE_TEST_REQUIRED (`adb shell dumpsys input_method \| grep mInputShown`) |

## R1 — field feedback round 1 (real-device report)

| Element | Old place | Handler (verified) | Decision | New place | Test |
|---|---|---|---|---|---|
| Plan/Build segmented switch + "Start execution" pill | Composer column (above the attach sheet) | `AppGraph.agentMode` / `vm.send(lastUser)` | Removed entirely (user decision: it obstructs daily use) | Gone from the UI; `AgentMode` stays in the engine (BUILD default) for a future optional setting | `assembleDebug`; no UI reference remains |
| "Last screen" attach tile | Attach sheet (+ menu) | screen-capture attachment launcher | Removed (user decision; the only tile they asked to drop) | Attach sheet is now: dictation · camera · album · video · file · workspace folder | `assembleDebug` |
| Tool-badge timings (e.g. 2895ms) | LiveThinkingTraceCard chip | — (rendered text) | Fixed: Latin timings/name wrapped in LTR isolation (U+2066..U+2069), no vertical shattering in RTL | Same place | visual (device) |
| Trajectory viewer `#n tool · 1234 ms` | TrajectoryViewerScreen rows | — | Same LTR isolation | Same place | visual (device) |

## Phase 6 (pkg 1) — Connectors screen reflects the real MCP proof

| Change | Reason | Evidence |
|---|---|---|
| Connectors screen status lines now come from `Connectors.verifyServer` via `verificationLabel()` (4 sites: add, screen-open check, token set, manual Test) | Directive §7: "$N tools" after a tools/list looked like Connected without proof. The label now states exactly what was proven: `Verified · N tools · test call: <tool>`, `Discovered only · N tools · test call failed: <tool>: <reason>` / `no safe read-only tool to test`, or `Connection failed: <reason>` | `McpVerificationLabelTest` (3) + `McpVerificationTest` (3, real loopback MCP server); Arabic catalogue entries for all 7 label fragments |
| `add()` runs a full verification after the add-time tools/list check | Add alone no longer claims anything beyond what was proven | same tests |

No removed features; the displayed state only became more precise.

## Website entry (settings About) — user request

- Added "Official Website — lamsa-agent.cv" to Settings → About, directly below the
  Open-source licenses row. Globe icon (existing `PuIcons.Language`) + external-link
  indicator (new `PuIcons.External` stroke icon, matching the icon set's convention).
- Tapping opens `https://lamsa-agent.cv/` via an external `ACTION_VIEW` (never a WebView);
  URL centralized in `AboutLinks.OFFICIAL_WEBSITE`; only https leaves the app; a missing
  browser answers with a toast. No new permissions or dependencies.
- Not added (no real destination exists — zero-placebo): "Privacy Policy" and
  "Contact & Support" rows. A "Source Code" row to the public repo is possible on request.
- New `AboutLinksTest` (3): https host correctness + scheme guard. External launch itself
  is a standard Android path: DEVICE_TEST_REQUIRED.

## 2026-12-11 — Remove remaining Quick Entry settings and standalone PIN Vault UI

- **Changed:** Removed the remaining Settings rows for `Digital assistant` and `See now (camera)`, including their settings-only disclosure/start-stop UI. Removed the standalone `Portable API Key Vault (PIN)` row and its PIN dialog.
- **Preserved:** Chat camera attachment and its permission/handler; the `LiveVisionService` engine and its other call sites; `PortableBackupCrypto`, encrypted provider-key backup/restore, and existing backup format.
- **Reason:** The user requested removal of these settings entry points, not removal of camera capture, live assistant capabilities used elsewhere, or backup cryptography.
- **Verification:** Source-level reference review performed. CI for the resulting `main` commit is pending; no device test has been performed.
