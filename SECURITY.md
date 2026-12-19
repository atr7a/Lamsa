# Security Policy

## Supported versions

Security fixes are applied to the current public release line.

| Version | Supported |
| --- | --- |
| 0.2.x | Yes |
| < 0.2 | No |

Install updates from [the latest release](https://github.com/atr7a/Lamsa/releases/latest). Do not sideload an APK whose signer does not match the official release.

## Reporting a vulnerability

Do not open a public issue for a security report.

Report vulnerabilities privately via email at **[security@lamsa-agent.cv](mailto:security@lamsa-agent.cv)** or through [GitHub private vulnerability reporting](https://github.com/atr7a/Lamsa/security/advisories/new).

Include:

- affected version and `versionCode`
- steps to reproduce
- impact (data exposure, unintended device action, key leakage, or similar)
- whether the issue needs a specific provider, Shizuku, or a rooted device

You will receive an acknowledgement when the report is triaged. Accepted issues are fixed in a release before public disclosure. Declined reports get a short reason.

## Scope

In scope: the Android app, its permission gates, local key storage, connector authentication, and the official release pipeline.

Out of scope: vulnerabilities in third-party model providers, Composio, or Shizuku itself, and issues that require the user to grant a permission and then use it as designed.
