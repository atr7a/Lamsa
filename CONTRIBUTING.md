# Contributing to Lamsa

Thank you for your interest in improving Lamsa.

## Instructions for all contributors and coding agents

Before making changes, read [`AGENTS.md`](AGENTS.md). For any Android release or persisted-data change, also follow [`RELEASE_CHECKLIST.md`](RELEASE_CHECKLIST.md) and [`docs/ANDROID_SIGNING.md`](docs/ANDROID_SIGNING.md). These rules preserve the official signing identity, in-place update compatibility, and user data.

## Before you start

- Read the project overview in [README.md](README.md).
- Check the existing issues before starting substantial work.
- For changes involving Android permissions, accessibility, device control, networking, or user data, explain the security and privacy impact in the pull request.

## Development

1. Fork the repository and create a focused branch.
2. Make a small, clearly scoped change.
3. Add or update tests for changed behavior.
4. Run the relevant Gradle checks:

   ```bash
   ./gradlew testDebugUnitTest lintDebug assembleDebug
   ```

5. Describe what changed, why it changed, and how it was tested.

## Pull requests

A useful pull request includes:

- A concise title and problem statement.
- A summary of the implementation.
- Test results, including any checks that could not be run.
- Screenshots for user-interface changes.
- Notes about permission, privacy, or compatibility implications.

Do not claim that a feature works on a physical device unless it has been tested on one.

## Security issues

Do not publish exploitable vulnerability details in a public issue. Follow the instructions in [SECURITY.md](SECURITY.md).
