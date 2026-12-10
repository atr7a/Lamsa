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
8. **Plan source for persistence = the goal text, not the plan's prose reply.** The saved subtasks
   come from `PlannerAgent.buildPlan(goal, tools)` (deterministic clause split + router), not from
   parsing the model's plan message. Rationale: deterministic, testable, verifiable post-conditions,
   stable across runs; the prose reply stays for the user, the ledger stays for the executor.
9. **Resume context is injected as `DeveloperText`, not as part of `instructions`.** Keeps the
   system prompt byte-identical across runs so the provider prompt cache still hits on resumed
   BUILD runs (input-budget compaction untouched).
10. **`unpack-source-and-build.yml` REMOVED (Phase 7 security).** The bootstrap workflow auto-committed
    and pushed to main on every push touching itself (contents: write + `git push origin HEAD:main`),
    violating directive §15 ("CI must remain read-only; no automatic commits from workflows") and the
    main-protection rule. Its extraction purpose was served long ago (the source tree is the repo).
11. **`release.yml` contents: write ACCEPTED as the only write exception.** Manual `workflow_dispatch`
    only, tag-gated, creates a **draft** release; it performs no commits. Every other workflow is
    `contents: read`. Recorded here so the exception is explicit, not silent.
