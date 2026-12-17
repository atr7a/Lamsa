# Lamsa Android App Signing

Lamsa production APKs must be signed with one persistent private keystore. Never generate a new production key in CI, commit a keystore, or publish an unsigned production APK.

## Important migration warning

The currently installed historical APK may have been signed with a temporary GitHub Actions debug key. A newly generated permanent key will **not** update that installation in place unless its certificate matches. Android requires the same signing identity for normal in-place updates. Preserve app data and plan a verified backup/migration before replacing an installation signed by a different key.

## One-time key creation

Create one upload/signing keystore on a trusted device with Java keytool:

```bash
keytool -genkeypair -v \
  -keystore lamsa-signing.jks \
  -alias lamsa-upload \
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

The CI workflow decodes the keystore into the ephemeral runner's temporary directory, validates the alias, and uses the same key for both Debug and Release APKs on `main`. It fails closed on `main` if any required secret is missing. Non-main and pull-request builds may use temporary keys for validation only; they must not be distributed as production updates.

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
3. Build and distribute the signed Release APK from `main`.
4. Verify the APK certificate SHA-256 before publishing.
5. Keep at least two encrypted backups of the keystore and retain its passwords.
6. Never publish a PR/temporary-debug APK as an update for production users.
