# Korean Legacy Localization Audit & Policy

## Status (Sprint 0 — Verified on `codex/sovereign-sprint-0`)
- **Primary Default Locale:** English (`en`)
- **Secondary Locale:** Arabic (`ar`, full RTL)
- **Namespace:** `com.lamsa.agent` (upstream `com.phoneuse` directory removed in commit `0b092bf`).

## Strict Handling Protocol
Any future occurrences of Hangul (`[가-힣]`) discovered in `app/src/` must follow this three-case policy rather than blind deletion:

1. **Case A — Unused Fallback Strings** (e.g., `tr("English", "Korean")`):
   - Remove the Korean argument so calls use `tr("English")` and commit cleanly.
2. **Case B — Security / Classification Regex & Logic**:
   - Do **not** blindly delete. Translate to English/Arabic equivalents or preserve safely inside `/* legacy */` comments if still referenced by upstream compatibility rules.
3. **Case C — Build-Breaking or Feature-Coupled References**:
   - Leave intact rather than breaking compilation, and log the exact file path, line number, and rationale in the table below.

## Active Exceptions Registry
| File Path | Line(s) | Case | Rationale & Next Action |
| :--- | :--- | :--- | :--- |
| *(None currently logged after `0b092bf` namespace & `tr()` cleanup)* | — | — | Re-run `grep -rn "[가-힣]" app/src/` in CI/local shell before `v0.5` release to confirm zero unlogged entries. |
