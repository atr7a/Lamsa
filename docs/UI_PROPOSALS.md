# UI Proposals

Improvements noticed while working but NOT applied — the design lock says they need the user's approval
first. Each is one line: what, why, where.

- Unify `widget/WidgetUi.kt` and `overlay/OverlayUi.kt`/`TouchMarks.kt` onto `LamsaColors` — they still
  declare literal colours; they are remote-view/overlay surfaces, so the change needs a render check on a device.
- Merge the three alternate activity themes (`LamsaNeonTheme`, `LamsaStitchTheme`, `StitchMinimalTheme`)
  into the approved palette or delete them if their entry points are unused — needs an audit of
  `StitchMainActivity` usage first.
- Drawer nav chips (Project Explorer, Terminal, Diff Review, Task Queue, Artifacts, Audit Log) are plain
  text chips; the approved icon set would put a leading icon in each — a visual change, so it waits for approval.
- The drawer still uses the "✦" glyph for the Skills row; the approved set has a `sparkles` icon to replace it.

## U3 deferred

- Restore a real backup destination preference when cloud backup ships (hidden in U2, ZERO-PLACEBO).
- "Share screen" live entry when a screen-cast session is implemented (never shown as a placeholder).
- Persist the Plan/Build choice per conversation (currently a global session switch, BUILD by default).

## R1 field report — deferred to R2+ (grounded in code)

- Korean strings are LIVE in 385 production lines (tool outputs in PhoneModule/AgentLoop, CardActions
  SAVE_EVENT_KO/ALBUM_ALL_KO, CardSpec validation, FileModule TRASH_KO, ModelRetry message) — full
  Arabic sweep planned as R2.
- FileTools root sandbox blocks absolute paths ("path is outside the allowed root", FileTools.kt:213)
  and archives/search share it — single-workspace-root rework planned as R3.
- McpClient.MAX_RESULT_CHARS = 20_000 truncates silently — indicator+summary planned as R3.
- VpnControlTool reports the adblock *setting*, not the tunnel *state* — honest status planned as R2.
- Terminal has only sh (no python/git/ffmpeg) — real binaries planned as R4 (size-first decision).
