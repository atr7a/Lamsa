---
name: lamsa-verify-build
description: Verify, research, analyze, and build changes for the Lamsa Android agent repository.
metadata:
  version: "1.0"
  project: atro779/Lamsa
  type: workflow
---

# Lamsa Verify → Analyze → Build

## Hard rules
1. Zero-Placebo: a visible capability must have a real execution path or a specific refusal.
2. Deny-by-default remains in force. Disabled capabilities are omitted or rejected in the executor.
3. For every non-trivial design, compare three concrete approaches, score correctness, minimal diff, UX honesty, testability, and safety, then implement one winner.
4. Runtime chooses among available interaction methods; builders must not hard-code one brittle path.
5. Verify source on the target branch before claims. A unit test is not proof of device behavior.
6. Do not claim a feature is complete without an end-to-end test.

## Workflow
### Verify
- Confirm main HEAD, open PRs, latest CI, and actual installed APK version if available.
- Trace each tool from UI/catalog through ToolSpec, capability gate, dispatcher, implementation, permissions, and runtime evidence.
- Classify: WORKING, PARTIAL, BLOCKED, BROKEN, PLACEBO, NOT TESTED.

### Analyze
For each P0 issue, compare:
- A: repair existing dependency/path.
- B: replace with a narrower supported implementation.
- C: remove/demote unsupported UX.
Choose one and explain why.

### Build
- Smallest end-to-end patch.
- Add regression tests for the reported failure.
- Update settings/status strings to runtime truth.
- Do not inflate MCP or skill counts without successful discovery/install evidence.
- Run testDebugUnitTest, lintDebug, and assembleDebug.

### Handoff
Record branch, base SHA, commit, files changed, tests and results, remaining blockers, and exact next steps.
