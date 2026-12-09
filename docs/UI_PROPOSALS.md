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
