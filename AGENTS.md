# Maintainer rules for automated changes

Read this file before editing the repository. For a release, also read [docs/internal/RELEASE_CHECKLIST.md](docs/internal/RELEASE_CHECKLIST.md), [docs/ANDROID_SIGNING.md](docs/ANDROID_SIGNING.md), and the workflows under `.github/workflows/`.

## Release identity

- Current source baseline: version `0.2.8`, `versionCode` `18` (matching `app/build.gradle.kts` on `main`). The currently published release remains `v0.2.7` until a separately validated release is published.
- Keep `applicationId = "com.lamsa.mobile"`, `namespace = "com.lamsa.agent"`, `compileSdk = 37`, `targetSdk = 36`, `minSdk = 30`, and `abiFilters = ["arm64-v8a"]` unless the owner authorizes a change.
- Official updates use the existing production signing identity. The certificate SHA-256 is `bc1b95c147c21578e3c16f4b049af1cd2786cfd30fa410a5a62c84123ecfa1f0`.
- Signing secrets stay in GitHub Actions: `LAMSA_KEYSTORE_BASE64`, `LAMSA_KEYSTORE_PASSWORD`, `LAMSA_KEY_ALIAS`, `LAMSA_KEY_PASSWORD`. Never print or commit them.
- `versionCode` only increases. `versionName`, the git tag, and release metadata stay aligned.
- Updates install over the previous APK and keep accounts, preferences, databases, and user content.
- The only official APK name is `Lamsa.apk`. Permanent URL: `https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk`.

## Compatibility invariants

Per [Lamsa — Consolidated Product & Engineering Spec (from Wayfinder)](https://github.com/atr7a/Lamsa/issues/34), these invariants are non-negotiable for all updates:

- **Secrets & storage:** Keep `AndroidKeyStore` alias `"phoneuse_secrets"` (`KeystoreSecretBox`), DataStore name `"settings"`, raw SQLite database `chat.db` (`VERSION = 12`, zero Room), and encrypted Drive backup filename `lamsa-backup-latest.enc.json`.
- **Agent architecture:** Single primary agent only (no sub-agents).
- **Navigation & UI:** 5-tab bottom bar (`الرئيسية`, `المحادثات`, `المشاريع`, `المهارات`, `الإعدادات`) with no central `L` button, a single collapsible unified inline execution card, and zero mock/fake data or undocumented features.
- **MCP & tools:** `com.lamsa.agent.mcp` is the canonical MCP package. Retry at most **1 automatic retry for read-only network failures only**; **0 silent retries** for mutating or side-effect calls.
- **Terminal & recovery:** Isolate `TMPDIR`, env, history, and `.log` per session; stopped sessions surface as `stopped / needs recovery` without automatic re-execution.

## Change rules

1. Inspect the current branch, docs, tests, and workflows before editing.
2. Keep the diff focused. Add tests for changed behavior. Do not add placeholder features.
3. Run the relevant Gradle checks and report each one as passed, failed, or not run.
4. Do not add a second CI or release workflow, and do not bypass failing checks.
5. A release goes through the existing pipeline only after the gates in the internal checklist pass.
6. Do not tell users to uninstall as a normal update step.

## Report

After a meaningful change, separate: code done, tests, signed APK, GitHub publication, and in-place update result. State unresolved risks. Do not describe a step as done unless it was actually run.

## Agent skills

### Issue tracker

GitHub Issues in `atr7a/Lamsa` are the canonical planning tracker. Wayfinder maps use a parent issue with child decision tickets and native blocking dependencies. See [`docs/agents/issue-tracker.md`](docs/agents/issue-tracker.md).

### Domain docs

Document Lamsa as a single bounded context unless evidence justifies splitting it. Use the root `GLOSSARY.md` for canonical domain vocabulary and `docs/adr/` for durable architecture decisions. See [`docs/agents/domain.md`](docs/agents/domain.md).
## Git Commits & Attribution
- Do NOT add `Co-authored-by:` trailers or any AI tool attribution to commit messages or pull requests.
