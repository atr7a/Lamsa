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
