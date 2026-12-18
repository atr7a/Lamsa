# Domain documentation

Lamsa is currently documented as one bounded context: the Android application and its integrated agent experience. Keep the domain model coherent in one place unless concrete product or technical evidence justifies a boundary split.

## Canonical documents

- `/GLOSSARY.md` — canonical domain vocabulary. Define terms that have specific meaning in Lamsa, especially terms used across product requirements, architecture, UI, and implementation.
- `/docs/adr/` — Architecture Decision Records (ADRs) for important technical decisions.

Create these documents lazily when there is meaningful content to record. Do not add empty files, placeholder terminology, or speculative ADRs merely to establish the directory structure.

## Glossary guidance

- Prefer one canonical term for each concept.
- Record concise definitions and distinguish terms that are easy to confuse.
- Update the glossary when an accepted product or architecture decision changes the meaning of a term.
- Do not use the glossary to store unresolved questions or implementation task lists.

## ADR guidance

Write an ADR when a decision has meaningful trade-offs, is difficult to reverse, or needs durable context for future maintainers.

Each ADR should include:

1. **Status** — proposed, accepted, superseded, or deprecated.
2. **Context** — the problem and constraints that led to the decision.
3. **Decision** — the chosen approach, including its scope.
4. **Consequences** — material benefits, costs, limitations, and follow-up implications.

Keep ADRs focused on decisions rather than narrating every implementation detail. Link related ADRs when a later decision supersedes or materially changes an earlier one.

## Boundaries

Do not split the current bounded context into multiple domain areas by default. Propose a boundary change only when ownership, invariants, data lifecycle, or independent evolution demonstrate a genuine need. Record the rationale in an ADR after the owner approves the decision.
