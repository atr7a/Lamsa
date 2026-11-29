---
name: lamsa-production-data-continuity
description: Release Lamsa safely and maintain correct local data lifecycle, backups, and recovery claims. Use for app release engineering, data persistence, migrations, export, recovery, and account continuity.
---

# Lamsa Production Release & Data Continuity

## First inspect; never assume
1. Inspect the persistence layer, auth, backend configuration, build variants, signing setup, CI and privacy disclosure.
2. Classify each record as local-only, user-exported, synced, or OS-backed up.
3. Do not assume a cloud backend is available or active.
4. Do not introduce backend infrastructure or migrate user data without a reviewed design and verified access.

## Data lifecycle
- Preserve the current SQLite schema and add forward-only migrations.
- Temporary data must have a visible retention policy and must not be silently moved into permanent history or long-term memory.
- Do not promise recovery of data that was never synchronized or exported.
- Keep API keys and provider tokens encrypted locally with Android Keystore; never sync them by default.
- Use stable IDs, idempotent writes, retries, tombstones, and deterministic conflict handling if sync is implemented.
- Account identity must be server-verified. Never trust a client-supplied owner ID.
- Account deletion must cover local data, server records, attachments, and backup retention where those systems are active.

## Security
- Use TLS and scoped authorization.
- Keep service-role/admin secrets server-side.
- Enforce per-user access controls for every server-side read/write.
- Avoid logging conversation contents, prompts, tokens, or sensitive metadata.
- Test cross-account denial, partial restore, duplicate retry, migrations, and deletion propagation.

## Release
- Verify application ID, namespace, version, SDK levels, permissions, licenses, manifest and privacy disclosures.
- Keep signing keys/passwords outside the repository and CI logs.
- Test unit tests, lint, debug and release builds.
- Verify the APK/AAB file, package identity, signature state and checksum before delivery.
- Do not publish to Play Store, alter production data, or deploy backend migrations without explicit approval.

## Reporting
Separate implementation from setup requirements. List changed files, actual test commands/results, artifact locations, and unresolved limitations.
