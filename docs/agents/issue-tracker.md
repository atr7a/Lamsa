# Issue tracking

Lamsa uses GitHub Issues in `atr7a/Lamsa` as the canonical planning and decision-tracking system for Wayfinder.

## Wayfinder map

- Maintain one canonical map issue for the current product direction. Apply the `wayfinder:map` label.
- The map is an index, not a specification. Keep it concise and maintain these sections:
  - **Destination** — the outcome and boundaries the project is moving toward.
  - **Notes** — constraints, context, and working assumptions.
  - **Decisions so far** — links to resolved decision tickets and their outcomes.
  - **Not yet specified** — unresolved areas that are still too vague to become useful tickets.
  - **Out of scope** — explicitly excluded work.
- Represent meaningful unresolved product or architecture choices as child decision issues. Link them to the map using GitHub sub-issues.
- Refer to issues by their titles in planning conversations and documents; do not rely on bare issue numbers without their titles.

## Decision ticket types

Use these labels to distinguish the kind of work needed to resolve a decision:

- `wayfinder:research` — research that can be completed independently, grounded in primary sources where possible.
- `wayfinder:prototype` — a hands-on experiment where the owner needs to inspect or choose between concrete outcomes.
- `wayfinder:grilling` — a decision that requires discussion with the owner before it can be settled.
- `wayfinder:task` — a bounded task that is necessary to unblock a decision; it is not a premature implementation breakdown.

Create labels when the map and its first tickets are approved. Do not create planning labels or issues speculatively.

## Dependencies and workflow

- Use GitHub's native sub-issue relationships to connect decision tickets to the map.
- Use GitHub's native blocking dependencies when one issue genuinely prevents another from being resolved.
- Treat the frontier as open, unassigned issues with no open blocking dependency.
- Assign a ticket to the developer before starting work on it.
- Keep the map current as decisions are resolved; put detailed reasoning and evidence in the relevant decision issue rather than duplicating it in the map.
- A session should normally resolve no more than one grilling decision. Research may proceed independently.
- Do not resolve decisions on the owner's behalf. Ask the owner, present trade-offs, and record the owner's decision.
- Do not create implementation tasks while the product direction is still being mapped. Once the map is complete, use the agreed progression: `/to-spec`, then `/to-tickets`, then `/implement`.

## Pull requests

Pull requests are not a substitute for the planning and decision surface. Use issues to capture the destination, unresolved decisions, research, and dependencies. Use pull requests for reviewed code changes after the relevant decisions and implementation scope are clear.
