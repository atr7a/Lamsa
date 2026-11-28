# Lamsa Release & APK Build Workflow

## Policy on APK Claims
Lamsa strictly follows a **no-fake-APK** rule:
- An APK is **never** claimed to be built unless an actual `.apk` binary artifact is produced by Gradle with the Android SDK and verified with a SHA-256 checksum.
- On devices or offline environments without the Android SDK, Lamsa's `ArtifactManager` accurately reports `canBuildLocally = false` and offers **Project ZIP** export instead.

## Building Locally (Developer Machine with Android SDK)
```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```
Debug APK output:
`app/build/outputs/apk/debug/app-debug.apk`

For a signed release APK, configure `~/.lamsa/keystore.properties` (outside git):
```properties
storeFile=/path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```
Then run:
```bash
./gradlew assembleRelease
```

## Automated CI/CD (GitHub Actions)
- `.github/workflows/ci.yml`: Runs unit tests (`testDebugUnitTest`), Android Lint (`lintDebug`), and builds `assembleDebug` on every push/PR.
- `.github/workflows/release.yml`: Triggered on `v*` tags, verifies `versionName` against `CHANGELOG.md`, signs the release APK using `RELEASE_*` repository secrets, generates `SHA256SUMS.txt`, and publishes downloadable APK artifacts to GitHub Releases.
