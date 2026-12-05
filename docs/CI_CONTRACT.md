# CI Contract

- CI workflows are strictly **read-only** (`permissions: contents: read`).
- No workflow may commit or push back to the repository.
- Any violation of this contract is a release blocker.
