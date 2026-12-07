---
name: lamsa-zero-placebo
description: Audit and enforce Zero-Placebo and Deny-by-Default in Lamsa Settings, tool catalogs, MCP entries, and Skills Vault.
metadata:
  version: "1.0"
  project: atro779/Lamsa
  type: policy
---

# Lamsa Zero-Placebo

If a user can see a capability as available, the agent must either perform it or refuse with a specific reason.

## Checklist
1. Every setting toggle maps to a SettingsStore key read by the tool gate.
2. Policy-only rules must be informational, not fake switches.
3. Do not show Ready/plugin ready/Connected unless a runtime probe succeeded.
4. MCP states are Available, Connected (initialize + tools/list succeeded), or Error.
5. A skill is Installed only when a valid SKILL.md exists under the canonical vault directory.
6. Slash autocomplete lists only validated installed skills.
7. Disabled capabilities are omitted or explicitly rejected by the executor.
8. Notification summaries and notification tools use one source of truth.
9. Do not claim Auto-Sync without scheduling, complete payload coverage, and clean-install restore evidence.

## Required output
PLACEBO | location | claimed state | evidence | fix choice | regression test
