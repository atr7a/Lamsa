# Lamsa Sovereign v5 — Architectural & Execution Blueprint

> **Tagline:** *Cloud-powered. Local-ready.* — Open-Source Pocket Coding & OS Agent for Android (No PC, No Termux, No Setup).
> **License:** MIT (App & Rust Core) | Separate Binary Notice for GPLv2 (`PRoot`, `Git` in v1.0 offline rootfs — see `NOTICE.md`).
> **Languages:** English (Default) + Arabic (Secondary, Full RTL).

---

## 1. Six-Layer Sovereign Stack

1. **UI & Trust Layer (`Kotlin + Jetpack Compose`):**
   - `ChatScreen` with Per-Chat Workspace Binding.
   - `Artifacts Panel` (Plan, Todos, Diff Viewer, Test Logs).
   - `Trajectory Viewer` + One-Tap **Rewind** (Git Shadow Checkpoints).
   - `/` Skills Palette, One-Click MCP Hub, Unified Provider & Attachment Bar.
2. **Sovereign Orchestration Engine (`Kotlin Coroutines` → `Rust Core`):**
   - Sovereign Agent Loop (no framework lock-in; ADK used only as optional scaffolding where helpful).
   - Root Planner + Isolated Subagents (`Coder`, `Researcher`, `Ops`).
   - Context Compaction (Sliding Window + Structured Summary).
   - Execution Modes: `Ask` | `Flow` (Default Smart Auto) | `Sandbox`.
   - Layered Memory: `LAMSA.md` (Project) + `SQLite FTS5` (User & Task Memory).
3. **Code Intelligence & Workspace Layer (`Rust Core` via `UniFFI`):**
   - `Tree-sitter` Repo-Map (< 30MB RAM, multi-language AST).
   - Embedded `ripgrep` for fast regex and symbol search.
   - Unified Diff / Patch Engine + Git Shadow Checkpoints.
   - Internal POSIX Workspace + Git-Backed SAF Sync (see `docs/WORKSPACE.md`).
   - Universal Ingestion: PDF (text + page renders), Images, Uncompressed Folders, Audio, Codebases.
4. **Dual-Tier Execution Runtime:**
   - **v0.5 (`Cloud-powered. Local-ready.`):**
     - **Local Basic Mode:** Rust Core (`Tree-sitter` + `ripgrep` + `Git`) + MCP tools + optional Shizuku shell.
     - **Cloud Sandbox (BYO Cloud / E2B):** Isolated MicroVM/Docker for heavy `Bash`, `Node`, `Python`, `Gradle`, `Playwright`, and optional LSP.
   - **v1.0 (Local Offline Mode):**
     - On-Demand Signed Alpine `PRoot` rootfs hosted on GitHub Releases / Cloudflare R2 (`SHA-256` verified).
     - `ForegroundService (FOREGROUND_SERVICE_SPECIAL_USE)` + Android 15+ `16KB page size` alignment.
5. **Open Ecosystem Layer:**
   - MCP Client (`Streamable HTTP/SSE` + `stdio`) + standard `mcp.json` import.
   - Pre-configured 1-Tap Hub (GitHub, Playwright, Brave/Tavily, Supabase, Postgres, Notion, Google Drive, Filesystem).
   - Skills Engine (`SKILL.md` standard) with 10 built-in skills + `/skill install <github-url>`.
   - Unified Provider Catalog: BYOK (OpenRouter, NVIDIA NIM, Gemini API, OpenAI, Anthropic, Groq, DeepSeek, Poe, Ollama) + Official OAuth only where officially offered + `Lamsa Cloud Pass` (Sprint 7).
6. **Android Native Control Layer:**
   - Atomic Device Tools + `Shizuku` API (ADB-level, no root) + `AccessibilityService` + Vision Grounding (`Verify After Act`).

---

## 2. Roadmap (Sprint 0 → Sprint 7)

> **Release Gate:** Every Sprint must end with a green CI run, an installable APK, and a 15–30s real-device demo video.

| Sprint | Milestone | Key Deliverables |
| :--- | :--- | :--- |
| **Sprint 0** | Foundation, Governance & CI | Clean repo (EN default, AR RTL, no Korean), green CI APK, `NOTICE.md`, `docs/SECURITY.md`, `docs/WORKSPACE.md`, `docs/SANDBOX_FUNDING_DECISION.md`, contributor templates. |
| **Sprint 1** | Sovereign Loop + Workspace + Git Sync | Kotlin Coroutines `SovereignLoop` (`Flow`/`Ask`), internal POSIX workspace per chat, Git-backed SAF sync with `.lamsaignore`, Shadow Checkpoints + Rewind, PDF/Image/Folder ingestion. |
| **Sprint 2** | Rust Core (`Tree-sitter` + `ripgrep`) | `core-rust` via `UniFFI` (`arm64-v8a` + `x86_64`), < 30MB RAM Repo-Map, embedded `ripgrep`, unified diff/patch engine, `LAMSA.md` + SQLite FTS5 memory. |
| **Sprint 3** | Providers + MCP + `/skills` | Unified Provider Catalog (BYOK + Official OAuth), MCP Client (`HTTP/SSE` + `mcp.json` + 1-click Hub), `/skills` engine with 10 built-in skills + GitHub URL import. |
| **Sprint 4** | UX Trust Layer + Cloud Sandbox (`v0.5`) | Artifacts Panel, Diff Viewer, Trajectory Viewer, Local Basic Mode + BYO Cloud Sandbox (E2B/Docker), public `v0.5` launch with English `README.md` and 45s demo. |
| **Sprint 5** | Shizuku Hybrid Phone Agent | Upgrade device control layer with Shizuku API + Vision Grounding verification loop for reliable cross-app `/phone-flow`. |
| **Sprint 6** | Local Offline PRoot Runtime (`v1.0`) | 16KB-aligned Alpine rootfs on GitHub Releases/R2 (`SHA-256`), `ForegroundService (specialUse)`, local `stdio` MCP, GPLv2 compliance verification. |
| **Sprint 7** | SaaS Monetization & Registry | `Lamsa Cloud Pass` (managed credits & sandboxes), Cloud Sync (Mobile ↔ Desktop/Web), public Skills & MCP Marketplace. |
