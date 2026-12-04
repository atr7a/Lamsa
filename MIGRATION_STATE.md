# Lamsa Sovereign Architecture — Migration State

**Specification:** Lamsa Sovereign Architecture Skill v2.0.0  
**Target:** `com.lamsa.agent` / `com.lamsa.mobile`  
**Working branch:** `feat/sovereign-architecture-phase0`  
**Baseline:** `main`  
**Status:** In progress — repository inspection completed; implementation gates not yet passed.

> This file is the durable execution ledger. A phase is complete only after its implementation, tests, lint, debug assembly, and phase commit have all been verified. Never mark a phase complete from source inspection alone.

## Global quality gate

- [ ] Run `./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain` after each phase.
- [ ] Fix every failure before advancing.
- [ ] Commit each completed phase independently.
- [ ] Keep upstream MIT license and attribution notices intact.
- [ ] No placeholder implementations or unverified completion claims.

## Phase tracker

| Phase | Scope | Status |
|---|---|---|
| 0 | Complete decoupling, package migration, identity and i18n | [/] |
| 1 | User autonomy policy, capability grants and human takeover | [ ] |
| 2 | Multi-agent core, TaskLedger, planner, executor, critic and reflection | [ ] |
| 3 | Hybrid control, Shizuku and game input | [ ] |
| 4 | Pixel-perfect vision, OCR, grid, crop and visual diff | [ ] |
| 5 | LAN tools, headless web, file/shell workbench and device info | [ ] |
| 6 | Universal model hub, role routing and failover | [ ] |
| 7 | Persistent episodic/procedural memory and skill routing | [ ] |
| 8 | Live context providers and TTL cache | [ ] |
| 9 | HUD, trajectory viewer, secure storage and telemetry | [ ] |
| 10 | Unit/integration/E2E acceptance, documentation and final verification | [ ] |

## Baseline inspection

- [x] Confirmed repository: `atro779/Lamsa`.
- [x] Confirmed default branch: `main`.
- [x] Confirmed Android/Kotlin application module and existing CI workflow badge.
- [x] Confirmed current namespace is `com.phoneuse`; applicationId is `com.lamsa.mobile`.
- [x] Confirmed manifest still references `.PhoneUseApp` and multiple `PhoneUse*` components.
- [x] Confirmed upstream lineage is documented in `UPSTREAM.md`; MIT license retained.
- [ ] Enumerate all source/resource/test references before package migration.
- [ ] Record initial Gradle test/lint/build results from CI or a reproducible local build.

## Phase 0 — execution checklist

- [ ] Enumerate all Kotlin, Java, XML, Gradle, ProGuard, test and resource references to `com.phoneuse`.
- [ ] Migrate production and test package trees to `com.lamsa.agent`.
- [ ] Rename application/session/voice/service classes and update manifest references.
- [ ] Update namespace while preserving applicationId.
- [ ] Establish structured Arabic (RTL), English and French resource coverage.
- [ ] Add/update attribution notice without removing upstream copyright.
- [ ] Run phase quality gate and record exact results.
- [ ] Commit Phase 0 only after all gates pass.

## Implementation log

### 2026-12-04 — initialization
- Created this migration ledger on a dedicated feature branch.
- Repository inspection found an existing substantial Android app; migration must preserve its current capabilities.
- No Gradle build has been run by this GitHub-only session. Build status is therefore **unverified**, not passed.
