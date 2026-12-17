# Contributing

Lamsa accepts focused changes that keep the Android package, signing identity, and user data intact.

## Before you start

- Read [README.md](README.md).
- Search existing issues before starting a large change.
- For permissions, accessibility, networking, or stored user data, describe the privacy impact in the pull request.
- Release and signing rules live in [docs/internal/RELEASE_CHECKLIST.md](docs/internal/RELEASE_CHECKLIST.md). Do not publish a release from a pull request.

## Development

1. Fork the repository and use a short-lived branch.
2. Keep the change scoped to one behavior.
3. Add or update a test when behavior changes.
4. Run:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

5. In the pull request, state what changed, why, and which checks ran.

A device-only path must be marked untested if it was not run on a device. Do not attach a debug or unsigned APK as a release.

## Pull request checklist

- Title states the user-visible or technical change.
- Implementation summary is short.
- Test results are listed, including checks that were not run.
- UI changes include screenshots.
- Permission, privacy, and update-compatibility notes are included when relevant.

## Security

Report vulnerabilities through [SECURITY.md](SECURITY.md). Do not post exploit details in a public issue.
