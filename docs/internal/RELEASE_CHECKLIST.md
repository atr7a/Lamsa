# Release checklist

Required for every official Android release. Stop if a gate fails.

Last published baseline: `v0.2.7`, `versionCode` 17, package `com.lamsa.mobile`., package `com.lamsa.mobile`.

## Identity

- Package id stays `com.lamsa.mobile`.
- Production certificate SHA-256 stays `bc1b95c147c21578e3c16f4b049af1cd2786cfd30fa410a5a62c84123ecfa1f0`.
- `versionName` is `X.Y.Z`. `versionCode` is strictly higher than the last published release. Tag is `vX.Y.Z`.
- Signing material stays in GitHub Actions secrets only.
- The published asset name is `Lamsa.apk`. Permanent URL: `https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk`.

## Gates

- CI, unit tests, lint, and the signed release build pass.
- Signature, package id, version, ABI, and min SDK match this checklist.
- No debug or unsigned APK is published.
- Persisted-data changes include a forward migration and are installed over the previous official APK without clearing storage.
- Use `.github/workflows/release.yml` only.

## Record

Note the version, signing result, release URL, checksum of the permanent download, and whether the in-place update test was run.
