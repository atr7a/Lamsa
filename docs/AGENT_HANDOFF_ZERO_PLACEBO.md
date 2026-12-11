# Lamsa Agent Handoff — Zero-Placebo

## Assignment

Review the Lamsa Android application, build a fresh debug APK, install it on a physical Android phone, and perform end-to-end device testing. Do not merge this branch into `main` until the user has personally tried the installed app and accepted the result.

## Repository and branch

- Repository used: `atr7a/Lamsa`
- Target branch: `lamsa-agent`
- Base branch: `main`
- Base commit: `341e3b66e802bf3b49f0e37bf4cf3b08612f9a4b`
- Keep all work on `lamsa-agent`. Do not push implementation changes directly to `main`.

> Repository identity warning: the project documents mention `atro779/Lamsa`, while the accessible GitHub repository used for this handoff is `atr7a/Lamsa`. Confirm with the project owner that this is the intended repository before making code changes. Do not silently switch repositories.

## Mandatory Zero-Placebo rules

Follow `.github/skills/lamsa-zero-placebo/SKILL.md` and `.github/skills/lamsa-verify-build/SKILL.md`.

- A visible capability must have a real execution path or a specific refusal.
- Deny-by-default: disabled capabilities must be omitted or explicitly rejected by the executor.
- Never show Ready, plugin ready, or Connected unless the corresponding runtime probe succeeded.
- MCP is Connected only after initialize and tools/list both succeed.
- A skill is Installed only when a valid `SKILL.md` exists in the canonical vault directory; slash autocomplete must list only validated installed skills.
- Do not claim Auto-Sync without scheduling, complete payload coverage, and clean-install restore evidence.
- A unit test is not proof of device behavior. Do not mark a feature complete without an end-to-end test.
- For each non-trivial design decision, compare three concrete approaches and score correctness, minimal diff, UX honesty, testability, and safety.

## Required workflow

### 1. Verify before editing

1. Confirm repository, branch, HEAD SHA, open PRs, and latest CI.
2. Inspect the full diff and the current state of the source tree.
3. Read the two skills above, `docs/KNOWN_LIMITATIONS.md`, `docs/LAMSA_IMPLEMENTATION_PROGRESS.md`, and `docs/TEST_EVIDENCE.md`.
4. Trace affected capabilities end-to-end: UI/catalog → ToolSpec → capability gate → dispatcher → implementation → permissions → runtime evidence.
5. Classify findings as `WORKING`, `PARTIAL`, `BLOCKED`, `BROKEN`, `PLACEBO`, or `NOT TESTED`.

### 2. Review and build

1. Review the changes on this branch and identify regressions, security issues, and placebo UI.
2. Compare three approaches for each non-trivial issue; choose the smallest safe end-to-end fix.
3. Add regression tests for every repaired issue.
4. Run:
   - `bash scripts/check_strings.sh`
   - `./gradlew testDebugUnitTest --no-daemon`
   - `./gradlew lintDebug --no-daemon`
   - `./gradlew assembleDebug --no-daemon`
5. Record exact commands, exit codes, test counts, warnings, and artifact paths. If a command cannot run, record the precise blocker; never fabricate a pass.
6. Verify the generated APK exists, record its exact byte size, package ID, version name/code, and SHA-256. Check the project’s 115 MiB APK limit (120,586,240 bytes).

### 3. Install and test on a real phone

This stage is mandatory; emulator-only testing is insufficient.

1. Connect a physical Android device with the user's authorization and USB debugging enabled.
2. Record device model, Android version/API level, ABI, and connection state. Do not collect unrelated personal data.
3. Install the newly built APK using ADB. Record the exact install command and result.
4. Launch the app and perform smoke tests plus end-to-end tests for the changed/high-risk capabilities.
5. Verify permissions, runtime flows, persistence, restart behavior, network/tool failure handling, and deny-by-default behavior where applicable.
6. Capture sanitized logs/screenshots and record reproducible defects. Never claim installation or device testing if no physical device was actually connected.
7. If no physical phone is available to the agent, stop at the build stage and provide the user with the APK and exact installation/testing steps. Mark device validation `NOT TESTED`; do not imply completion.

### 4. Evidence and handoff

Update `docs/TEST_EVIDENCE.md`, `docs/KNOWN_LIMITATIONS.md`, and `docs/LAMSA_IMPLEMENTATION_PROGRESS.md` only with evidence actually obtained.

For every placebo finding, use this exact record shape:

`PLACEBO | location | claimed state | evidence | fix choice | regression test`

Final handoff must include:

- Repository, branch, base SHA, final commit SHA.
- Files changed and concise rationale.
- Exact build/test commands and results.
- APK path, size in bytes, package/version, SHA-256.
- Physical device model/API/ABI and actual install result.
- End-to-end test cases and pass/fail evidence.
- Remaining blockers and known limitations.
- Exact steps for the user to install/try the build and report feedback.

## User acceptance gate

The user will personally test the installed app and provide feedback. Until that feedback is received and reviewed:

- Keep the work isolated on `lamsa-agent`.
- Do not merge into `main`.
- Do not describe the release as accepted or production-ready.

## Current handoff status

This commit creates the handoff instructions only. It does not claim that the proposed code changes have been applied, that the APK has been built, or that a phone has been connected, installed, or tested. Confirm the repository identity warning before implementation.
