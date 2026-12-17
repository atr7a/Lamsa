# Lamsa Agent Instructions

These instructions apply to every AI coding agent and automated contributor working anywhere in this repository. Read this file before making changes. For Android releases, also read [`RELEASE_CHECKLIST.md`](RELEASE_CHECKLIST.md), [`docs/ANDROID_SIGNING.md`](docs/ANDROID_SIGNING.md), and the existing `.github/workflows/ci.yml`, `.github/workflows/release.yml`, and `.github/workflows/release-check.yml` before editing release-related code.

## Product identity and update compatibility — release blockers

- Lamsa's official public baseline is version `0.2.1`, Android `versionCode` `11`, Git tag `v0.2.1`.
- Preserve `applicationId = com.lamsa.mobile`, namespace `com.lamsa.agent`, ABI `arm64-v8a`, and minimum Android SDK 30 unless the owner explicitly authorizes a deliberate change. Never change the application ID as part of ordinary development.
- Every official update must use the same original production signing identity. The expected SHA-256 signing-certificate fingerprint is `bc1b95c147c21578e3c16f4b049af1cd2786cfd30fa410a5a62c84123ecfa1f0` (case-insensitive, without colons when compared). Never create or substitute a production keystore, alias, or certificate.
- Production signing material belongs only in the existing GitHub Actions Secrets: `LAMSA_KEYSTORE_BASE64`, `LAMSA_KEYSTORE_PASSWORD`, `LAMSA_KEY_ALIAS`, and `LAMSA_KEY_PASSWORD`. Never request secrets in chat, put them in source/config files, print them, or commit them. If secrets are unavailable or fail verification, stop the official release; do not use a debug or unsigned APK as a workaround.
- Every distributed release must have a strictly increasing, never-reused `versionCode`; keep `versionName`, tag `vX.Y.Z`, and release metadata consistent. Do not downgrade users.
- Ordinary updates must install over the previous official APK without uninstalling, preserve app data, and retain accounts, authentication state, preferences, databases, encryption compatibility, and user content. Do not clear app storage or introduce destructive database migrations. Implement and test safe, recoverable migrations when needed.
- The only official APK asset name is `Lamsa.apk`. The permanent public download URL is `https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk`. Do not switch the website or documentation to version-specific links or other asset names.

## Required behavior for every task

1. Inspect the actual repository state, current branch, relevant architecture/docs, tests, and existing workflows before editing. Continue from the real state; do not assume versions, secrets, signatures, or workflow results.
2. Make focused changes, preserve existing functionality, add/update appropriate tests, and review security/privacy impacts. Never add fake or placeholder functionality.
3. Run the relevant tests and checks. For Android changes use the existing Gradle setup and CI; report each check as passed, failed, or not run. Do not claim device/emulator testing unless it actually occurred.
4. Do not create duplicate/conflicting CI or release workflows. Do not bypass branch protection, reviews, or failed checks. Do not publish documentation-only, comment-only, or irrelevant cosmetic changes.
5. A meaningful, approved development milestone may warrant an official release. Follow the existing release pipeline and checklist; never treat a successful build as proof of publication or update compatibility. Publishing requires passing gates and verified GitHub confirmation. Stop on any signature, package, version, data migration, or compatibility uncertainty.
6. Never tell users to uninstall the app as a routine update step. If the new APK cannot be verified as compatible, do not represent it as an ordinary update.

## Required final report after meaningful work

Clearly distinguish development completion, test/CI status, signed APK build, GitHub publication, and in-place update compatibility. State what changed, bugs fixed, tests and checks (including unavailable checks), version and `versionCode` if applicable, signing verification, release URL and permanent download URL if actually published, compatibility test result, and unresolved risks. Never claim an event occurred without evidence.
