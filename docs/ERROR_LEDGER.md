# ERROR LEDGER — root causes, fixes, regression tests

One row per failure encountered during recovery execution. Never: delete a passing test to hide a
failure, @Ignore, lower lint, swallow with catch, or mock a failing implementation and call it done.

| # | Command / context | Error (class, exact anchor) | Layer | Root cause | Fix | Regression test | Status |
|---|---|---|---|---|---|---|---|
| 1 | Phase 2 pkg 2 gate, `compileDebugUnitTestKotlin` | `Unresolved reference 'length' on receiver of type Unit` at `SkillsLifecycleTest.kt:117` | test | test assigned `writeText(...)` result (Unit) to a val then read `.length` | capture content as String before overwrite; assert hash change only | (test corrected; same file) | FIXED |
| 2 | Phase 2 pkg 2 gate, `testDebugUnitTest` | `AssertionError` at `SkillsLifecycleTest.kt:87` | test | `first.file.readText()` read the file AFTER re-install overwrote it, so old==new | capture first body as String at capture time | `duplicateSlugInstallUpdatesInPlace` | FIXED |
| 3 | Phase 2 pkg 2+3 gate | `None of the candidates applicable: JsonPrimitive(JsonObject)` at `AnalyzeDocumentsTool.kt:45` | build | `JsonPrimitive(obj)` is not a factory for JSON objects inside `putJsonArray` | `putJsonArray("items") { add(buildJsonObject { ... }) }` | gate compile | FIXED |
| 4 | Phase 2 pkg 2+3 gate | `ComparisonFailure` trailing `\n` in `updateRejectsUnsafeRemoteContentAndKeepsTheInstalledFile` | test | install path trims downloaded content (`String(bytes).trim()`); test expected untrimmed | assert against `safe.trim()` (matches real persisted form) | same test | FIXED |
| 5 | Phase 2 pkg 2+3 gate | `assertNotNull(parsed)` failed in `installedSkillIsInvocableByTheAgentBeyondTheCatalog:214` | test (misleading API contract) | `DynamicSlashCommandRegistry.vaultRootProvider` must return the APP FILES ROOT (`context.filesDir`, as `AgentRunner` does); passing the vault dir itself made the registry look in `vault/.lamsa_internal/skills_vault` | test passes `root`; KDoc clarified on the constructor parameter | `installedSkillIsInvocableByTheAgentBeyondTheCatalog` (now proves the real wiring incl. this trap) | FIXED |
| 6 | Phase 2 pkg 2+3 gate | `AssertionError` at `documentsReferencingEachOtherProduceDependencyEdges:125` | test | doc A referenced `LAMSA_UI_REFINEMENT_PROMPT.md` while doc B was named `ui-prompt.md` — no real reference existed for the detector to find | doc A now genuinely references `ui-prompt.md` | same test | FIXED |
