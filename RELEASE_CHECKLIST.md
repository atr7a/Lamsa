# Release checklist

Official releases are cut by maintainers through the existing GitHub Actions release workflow.

Rules, in short:

- Package id remains `com.lamsa.mobile`.
- The production signing certificate does not change.
- `versionCode` only increases.
- The public asset is `Lamsa.apk` at the permanent latest-release URL.
- Updates install over the previous release and keep app data.

The full maintainer checklist is [docs/internal/RELEASE_CHECKLIST.md](docs/internal/RELEASE_CHECKLIST.md).
