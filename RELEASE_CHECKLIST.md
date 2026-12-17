# Lamsa Official Release Checklist

This checklist is mandatory for every official Android release. Do not publish if any required release gate fails. The first public compatibility baseline is `v0.2.1` / `versionCode 11` / `com.lamsa.mobile`.

## Before implementation or release

- [ ] Read [`AGENTS.md`](AGENTS.md), [`docs/ANDROID_SIGNING.md`](docs/ANDROID_SIGNING.md), and inspect the actual CI/release workflows.
- [ ] Confirm this is a meaningful, approved release milestone; documentation-only or cosmetic changes do not trigger a release by themselves.
- [ ] Confirm the official package ID remains `com.lamsa.mobile` and the production signing certificate remains SHA-256 `bc1b95c147c21578e3c16f4b049af1cd2786cfd30fa410a5a62c84123ecfa1f0`.
- [ ] Confirm versionName follows `X.Y.Z`, versionCode is strictly greater than the latest official version, and the tag matches `vX.Y.Z`. Never reuse a published versionCode/tag or downgrade.
- [ ] For database or persisted-data changes, provide forward migration tests and a recovery/backup strategy. Verify accounts, authentication state, settings, encrypted data, and user-created content remain compatible.

## Automated quality gates

- [ ] Run the existing CI checks, unit tests, Android Lint, hard-coded strings validation, and Release APK build.
- [ ] Verify the APK is a production Release build, intact, within configured size limits, and signed.
- [ ] Verify the APK signature against the expected permanent certificate fingerprint above; reject debug, unsigned, or unexpected-signer APKs.
- [ ] Verify package ID, versionName, versionCode, tag, architecture, and minimum SDK against the release plan.
- [ ] Verify the version is newer than the previous official release and no release/tag collision exists.
- [ ] Do not bypass failed checks or expose signing secrets in logs, artifacts, source, or commits.

## In-place update and data preservation test

Use a dedicated emulator or test device, never the user's personal installation.

- [ ] Install the currently published official APK and verify its signer and package identity.
- [ ] Create representative test data: an account/session where safely possible, preferences, database records, and user-created content.
- [ ] Install the candidate production-signed APK directly over the old APK, without uninstalling or clearing storage.
- [ ] Confirm Android accepts the update and the app launches.
- [ ] Confirm the app reports the new version and retains the data, preferences, database records, authentication state, and content.
- [ ] Exercise relevant existing functionality and database migrations.
- [ ] Record device/emulator details and results. If the test was not run, report it as **not verified**; never claim full update compatibility.

## Publication and permanent download

- [ ] Use the existing `.github/workflows/release.yml`; do not add a competing release workflow.
- [ ] Publish only after required automated gates pass and the signing/update checks are satisfied.
- [ ] Keep the official APK asset filename exactly `Lamsa.apk` and publish its `Lamsa.apk.sha256` checksum.
- [ ] Keep the permanent public URL unchanged: <https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk>.
- [ ] Verify GitHub confirms the release and its assets. Download from the permanent URL and confirm it is the new signed release; verify its checksum.
- [ ] Ensure all website and documentation download buttons use the permanent URL, not a version-specific link.

## Release record

Report separately: changes made; bugs fixed; test/CI status; versionName and versionCode; APK signing result; GitHub Release URL (only if published); permanent download verification; in-place update/data-preservation result; and unresolved issues. State clearly which steps were not performed.
