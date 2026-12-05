# Lamsa Sovereign Migration State

## Sprint 0 — IN VERIFICATION
- Namespace migration (`com.lamsa.agent`): completed, pending CI on `codex/sovereign-sprint-0`.
- CI posture: read-only (`contents: read`); auto-commit step and `scripts/sovereign_sprint0.py` removed.
- Test suite: legacy upstream tests were removed by the migration script; 33 `*Test.kt` files remain.
- Lint status: `lintDebug` currently runs with `abortOnError=false` (from `21aa8ae`) pending full lint cleanup.
- Sprints 1–7: **Not started / Unverified** (gated on Sprint 0 green CI + installable APK).
