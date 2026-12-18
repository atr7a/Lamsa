# Maintainer rules for automated changes

Read this file before editing the repository. For a release, also read [docs/internal/RELEASE_CHECKLIST.md](docs/internal/RELEASE_CHECKLIST.md), [docs/ANDROID_SIGNING.md](docs/ANDROID_SIGNING.md), and the workflows under `.github/workflows/`.

## Release identity

- Public baseline: version `0.2.1`, `versionCode` `11`, tag `v0.2.1`.
- Keep `applicationId = com.lamsa.mobile`, namespace `com.lamsa.agent`, ABI `arm64-v8a`, and min SDK 30 unless the owner authorizes a change.
- Official updates use the existing production signing identity. The certificate SHA-256 is `bc1b95c147c21578e3c16f4b049af1cd2786cfd30fa410a5a62c84123ecfa1f0`.
- Signing secrets stay in GitHub Actions: `LAMSA_KEYSTORE_BASE64`, `LAMSA_KEYSTORE_PASSWORD`, `LAMSA_KEY_ALIAS`, `LAMSA_KEY_PASSWORD`. Never print or commit them.
- `versionCode` only increases. `versionName`, the git tag, and release metadata stay aligned.
- Updates install over the previous APK and keep accounts, preferences, databases, and user content.
- The only official APK name is `Lamsa.apk`. Permanent URL: `https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk`.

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

