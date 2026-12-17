# Lamsa Android App Signing

Lamsa production APKs must be signed with one persistent private keystore. Never generate a new production key in CI, commit a keystore, or publish an unsigned production APK.

## Important migration warning

The currently installed historical APK may have been signed with a temporary GitHub Actions debug key. A newly generated permanent key will **not** update that installation in place unless its certificate matches. Android requires the same signing identity for normal in-place updates. Preserve app data and plan a verified backup/migration before replacing an installation signed by a different key.

## One-time key creation

Only create a key before the first production release. If an APK has already been distributed, reuse its original signing key; generating a replacement breaks Android's in-place update signature check.

Create one upload/signing keystore on a trusted device with Java keytool:

```bash
keytool -genkeypair -v \
  -keystore lamsa-signing.jks \
  -alias lamsa-upload \
  -storetype JKS \
  -keyalg RSA -keysize 4096 -validity 10000
```

Keep the keystore and passwords in a secure password manager or encrypted offline backup. Never commit the keystore to Git.

Encode the keystore as one Base64 line:

```bash
base64 -w 0 lamsa-signing.jks
```

## Required GitHub Actions secrets

In GitHub: repository **Settings → Secrets and variables → Actions → New repository secret**.

Create these four secrets:

| Secret | Value |
|---|---|
| `LAMSA_KEYSTORE_BASE64` | One-line Base64 output of the JKS file |
| `LAMSA_KEYSTORE_PASSWORD` | Keystore password |
| `LAMSA_KEY_ALIAS` | `lamsa-upload` (or the alias actually created) |
| `LAMSA_KEY_PASSWORD` | Password for that key |

The CI workflow builds Debug APKs with a separate temporary debug key and never consumes release secrets or publishes a production APK. The manually triggered Release workflow requires all four secrets, validates the keystore, alias, store password, private-key password, and approved certificate, then runs tests, lint, builds and verifies the Release APK before publishing it. A missing or invalid secret blocks the Release; it never falls back to Debug signing.

The Release workflow also requires the repository variable `LAMSA_RELEASE_CERT_SHA256`, set to the independently verified SHA-256 certificate fingerprint of the permanent keystore. Before publishing, it compares the key and resulting APK against that fingerprint and checks that the current `latest` APK uses the same certificate and that `versionCode` increases.

## Local builds and other coding agents

An authorized local build agent must receive the same keystore file securely and configure these environment variables:

- `RELEASE_STORE_FILE`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

Alternatively, create `~/.lamsa/keystore.properties` with:

```properties
storeFile=/absolute/secure/path/lamsa-signing.jks
storePassword=YOUR_KEYSTORE_PASSWORD
keyAlias=lamsa-upload
keyPassword=YOUR_KEY_PASSWORD
```

Do not put passwords in prompts, source files, logs, or commits. A coding agent should use the existing configured signing identity and must never generate a replacement key.

## Release rules

1. Keep `applicationId` equal to `com.lamsa.mobile`.
2. Increment `versionCode` for every distributed update.
3. Keep `versionName` unique for each GitHub Release tag.
4. On `main`, run **Lamsa release** with `check_only` disabled. The workflow tests, lints, builds, verifies, uploads the artifact, publishes the versioned release, then refreshes the `latest` APK.
5. Install the new APK over the previous one only when the installed app uses the same signing certificate; the workflow checks the latest published APK, but cannot inspect a user's device.
6. Keep at least two encrypted backups of the keystore and retain its passwords.
7. Never publish a PR/temporary-debug APK as an update for production users.
