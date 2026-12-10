# DECISIONS — conflicts resolved, methodology rulings

Append-only. Each row: conflict, ruling, evidence. No invented middle grounds.

| # | Conflict / question | Ruling | Evidence |
|---|---|---|---|
| 1 | New methodology prompt's §9 says "execute Stage 1 only" while Phase 2/3 was mid-flight with a green local gate and uncommitted work | FIX MODE on the current package first (its own §3 rule: an active error blocks phase transitions); Stage-1 items that already exist (MIGRATION_STATE, capability docs, CapabilityResolver) are updated, not redone; remaining Stage-1-style audits stay scheduled. Progress preserved, nothing discarded. | `MIGRATION_STATE.md` (recovery section), `docs/ERROR_LEDGER.md` |
| 2 | Methodology tag scheme `pre-stage-N` vs directive scheme `pre-recovery-N` | Keep `pre-recovery-N` for recovery packages (already 1–4); legacy `pre-stage-*` tags remain untouched. `MIGRATION_STATE.md` records both. | `git tag` |
| 3 | Methodology hard limit 115 MB vs user acceptance ≤120 MB | Gate enforced at 115 MB (CI size gate already exists from stage 4); current debug APK 97.8 MB is under both. | stage-4 CI size gate; `MIGRATION_STATE.md` |
| 4 | `DynamicSlashCommandRegistry.vaultRootProvider` naming vs actual contract | Keep parameter name (avoid cross-file churn); document the real contract (app files root) at the definition; regression test pins the behavior. | `DynamicSlashCommandRegistry.kt` KDoc; `SkillUpdateImportTest` |
| 5 | Skills catalog cap (24) vs "no arbitrary count limit" (supplement §7) | Cap is a system-prompt token budget, not a storage limit; vault holds as many skills as storage allows. Recorded so the two are never conflated. | `SkillLoader.mergedCatalog`, `docs/EXPANSION_INTEGRATION.md` |
| 6 | net-merge (user-cited project) applicability | REFERENCE_ONLY: desktop/router-grade per-connection load balancer (Go, TUN, wintun); its Android app confirms the Android constraint "one VPN at a time", which Lamsa's own VPN/adblock claims must respect. No framework imported. | net-merge README (fetched 2026-12); supplement §12.4 |
| 7 | anthropics/skills frontmatter spec applicability | ADOPTED (subset): `license` + `compatibility` frontmatter parsing added to inspect-before-install; matches the de-facto open SKILL.md spec. | `GitHubSkillSourceRegistry.inspectText`; `SkillUpdateImportTest.inspectParsesLicenseAndCompatibilityFromRealFrontmatter` |
