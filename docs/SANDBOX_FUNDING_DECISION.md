# Cloud Sandbox Funding & v0.5 Launch Decision

**Decision Date:** Sprint 0 (Locked prior to Sprint 1)  
**Selected Strategy:** **Option A — BYO Cloud Sandbox in `v0.5` + `Lamsa Cloud Pass` in Sprint 7**

## Rationale
- Launching `v0.5` with Lamsa-funded free cloud compute before monetization (Sprint 7) creates unbounded burn risk (e.g., 10,000 active users × 50 hrs/mo × $0.05/hr ≈ $25,000/month with $0 revenue).
- Conversely, shipping `v0.5` with zero local capability risks being dismissed as a thin cloud wrapper.

## Adopted Plan
1. **`v0.5` Positioning:** *"Cloud-powered. Local-ready."*
   - **Local Basic Mode (Built-in, $0 infrastructure cost):** Rust Core (`Tree-sitter` Repo-Map + `ripgrep` + `Git`), MCP tools, and optional Shizuku local shell.
   - **Cloud Sandbox (BYO Cloud):** Users can plug in their own E2B / self-hosted Docker sandbox key for heavy `Bash`, `Node`, `Python`, `Gradle`, and `Playwright` runs.
2. **`v1.0` (Sprint 6):** Adds full offline local execution via on-demand signed Alpine `PRoot` rootfs hosted on GitHub Releases / Cloudflare R2.
3. **SaaS Monetization (Sprint 7):** Introduces **Lamsa Cloud Pass** (managed cloud sandboxes, unified model credits, and cross-device sync) backed by recurring subscription revenue.
