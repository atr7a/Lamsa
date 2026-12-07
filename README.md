<div align="center">

# Lamsa · لمسة

<h3>The Sovereign, Local-First Android AI Agent & Mobile Coding Runtime</h3>

<sub>وكيل ذكاء اصطناعي شخصي مستقل لأندرويد — يعمل مباشرة على هاتفك دون حاسوب أو ADB</sub>

<br />

[![Android API 30+](https://img.shields.io/badge/Android-API%2030%2B%20(compileSdk%2037)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#get-started)
[![Kotlin Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#architecture)
[![Shizuku Ready](https://img.shields.io/badge/Shizuku-API%20v13.1-0EA5E9?style=for-the-badge&logo=gnubash&logoColor=white)](#6-level-control-router)
[![MCP Ecosystem](https://img.shields.io/badge/MCP-34%20Curated%20Entries-2563EB?style=for-the-badge&logo=openapiinitiative&logoColor=white)](#mcp--encrypted-cloud-sync)
[![MIT License](https://img.shields.io/badge/License-MIT-0F172A?style=for-the-badge&logo=opensourceinitiative&logoColor=white)](LICENSE)

<br />

[![Download Latest APK](https://img.shields.io/badge/Download_APK-lamsa--debug--apk.zip-111827?style=for-the-badge&logo=githubactions&logoColor=38BDF8)](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)
[![CI Status](https://img.shields.io/github/actions/workflow/status/atro779/Lamsa/ci.yml?branch=main&style=for-the-badge&label=Build%20%26%20Tests)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)

</div>

## Why Lamsa

**Lamsa** (`com.lamsa.mobile`) turns an Android phone into a self-contained AI engineering workstation and autonomous personal operator—with **no desktop bridge, no ADB cable, and zero bloated `.gguf` weights**.

Built natively in Kotlin and Jetpack Compose, Lamsa brings together **OpenCode / Claude Code / Codex-class developer tools**, a **6-level Android interaction controller** with official **Shizuku** integration, **inline playable video and photo cards**, **per-provider isolated API keys**, **live SSE/NDJSON thinking streams**, a **34-entry curated MCP directory**, and **AES-256-GCM encrypted Google Drive sync**.

## Architecture

```mermaid
flowchart TB
    Input["Chat · Voice · / Slash Command Chips · 20/20/20 Multimodal"]
    Brain["Multi-API Streaming Engine<br/>OpenRouter · Groq · DeepSeek · NVIDIA NIM · Claude · Gemini · LAN Ollama"]
    Trace["LiveThinkingTraceCard + Doom-Loop Guard<br/>Real-Time Thought Stream · Timer · Tool Badges · Instant Socket Cancel"]
    Policy["Deterministic Zero-Placebo Policy Gate<br/>Independent Per-Provider Keys · Deny-by-Default · Mandatory Risk Confirmations"]

    Dev["Mobile Coding Suite<br/>Patch Edit · Regex Grep · Glob · Symbol Outline · Todo · WebFetch · Git"]
    Control["6-Level Android Interaction Controller<br/>Intents -> Accessibility -> Gestures -> Hybrid Vision -> Shizuku -> Web"]
    Media["Rich In-Chat Cards<br/>Inline Video Player (SeekBar + Streams) · Photo Grid · Maps · Docs"]
    Cloud["Curated MCP Directory<br/>Native Tools · Remote HTTP · Self-Hosted OSS Recipes"]

    Input --> Brain
    Brain --> Trace
    Brain --> Policy
    Policy --> Dev
    Policy --> Control
    Policy --> Media
    Policy --> Cloud
```

## Highlights

### Mobile Coding Suite (Inspired by OpenCode, Claude Code & Codex)

- **`code_patch_edit`**: Exact search-and-replace surgical file edits with uniqueness checks and unified change summaries.
- **`code_grep_ast`**: Fast recursive regex search across workspace projects with surrounding context lines and file-extension filters.
- **`code_glob`**: Recursive glob file discovery (`**/*.kt`, `*.gradle.kts`) sorted by latest modification time.
- **`code_outline`**: Structural symbol outline extracting classes, objects, interfaces, and functions with exact line numbers for Kotlin, Java, Python, JS/TS, and Rust.
- **`code_todo_tracker`**: Persistent per-workspace engineering checklist (`.lamsa_todos.json`) tracking `pending`, `in_progress`, and `done` milestones.
- **`code_web_fetch_markdown`**: Clean HTTP/HTTPS documentation fetcher that strips HTML boilerplate into readable text/Markdown.
- **Controlled Sandbox Terminal & Git Engine**: Local project workspaces under `/Documents/Lamsa/workspaces` with `git status`, `git diff`, `git commit`, secret redaction, and ZIP export.

### 6-Level Control Router & Official Shizuku Binding

```mermaid
flowchart LR
    L1["L1 · Direct Intents<br/>& Deep Links"] --> L2["L2 · Accessibility<br/>ACTION_CLICK + Ancestor Climb"]
    L2 --> L3["L3 · Gestures<br/>Bounds Dispatch"]
    L3 --> L4["L4 · Hybrid Vision<br/>Set-of-Mark + AutoZoom 2x + OCR"]
    L4 --> L5["L5 · Shizuku SDK<br/>Official API v13.1 Binder"]
    L5 --> L6["L6 · Web Bridge<br/>Stream & Page Automation"]
```

- **Official Shizuku Integration**: Ships with `dev.rikka.shizuku:api` & `ShizukuProvider` (`moe.shizuku.manager.permission.API_V23`) so Lamsa registers cleanly inside Shizuku's authorized apps list.
- **Bounded Private Attachments**: User-selected chat photos/screens are stored under app-private `files/attachments` so the conversation can reopen them. A 256 MiB total quota and 20 MiB per-image limit reject new imports rather than deleting existing conversation files; orphaned unreferenced files are swept after 24 hours. Transient vision captures are handled separately.

### Inline Media Cards & Universal Documents

- **In-Chat Video Player (`VideoCardView`)**: Media3 ExoPlayer plays gallery `content://` URIs, direct progressive MP4 streams and HLS (`.m3u8`) in chat, with scrubbing, ±10s seek, Play/Pause and in-app fullscreen. `extract_video_stream` currently recognizes direct links and sources exposed in static HTML; JavaScript-only and DRM-protected sites may not expose a playable stream. The APK now bundles `youtubedl-android` 0.18.1 (yt-dlp + FFmpeg) for platform extraction and MP3 audio extraction; downloads are capped at 250 MiB per item and playlists are disabled.
- **Universal Document Engine**: On-device creation and reading across `PDF`, `DOCX`, `XLSX`, `CSV`, `JSON`, `Markdown`, `HTML`, `TXT`, and `ZIP` (including full Arabic filename & `/storage/emulated/0/Download` support).
- **20 / 20 / 20 Multimodal & Path Escalation**: Attach up to 20 documents, 20 images, and 20 audio/video files per prompt, with automatic restricted-path escalation (`DIRECT_POSIX` -> `SAF_DOCUMENT_TREE` -> `MEDIA_STORE` -> `SHIZUKU_BRIDGE`).

### Multi-API Engine, Isolated Keys & Live Thinking

- **Independent Per-Provider API Keys**: Every OpenAI-compatible preset (**OpenRouter**, **Groq**, **NVIDIA NIM**, **DeepSeek**, **Together**, **Mistral**, **Ollama**, **LM Studio**) keeps its own encrypted storage slot—switching providers never overwrites or leaks keys across endpoints.
- **Live Streaming & Auto-Fallback**: Native `SSE` and `NDJSON` parsing separates `reasoning_content`, `thinking`, and `<think>` into a collapsible `LiveThinkingTraceCard` with `RuntimeModelFallback` on HTTP `429` / `5xx` and automatic repetition-loop protection.

### MCP & Encrypted Cloud Sync

- **Curated MCP Directory (34 entries)**: Six native Lamsa tool groups, 19 hosted HTTP endpoint entries, and nine open-source self-hosting recipes. The two newest official read-only endpoints are Claude Academy and OpenAI Developer Docs; both remain unverified until the in-app connection test completes initialize and tools/list. Native tools are local Kotlin modules, not remote MCP servers. Notion appears once in the Accounts section. Remote endpoints are not marked working until Lamsa successfully lists their tools; stdio-only servers must be hosted behind HTTP/SSE before Android can connect.
- **Google Drive connector & encrypted-backup foundation**: Connect your Google account in **Connectors** to use Drive tools. `AutoSyncManager` and the AES-256-GCM portable envelope exist, but full app-state capture/restore (including conversation attachments) is not yet wired end-to-end; do not rely on it for reinstall recovery. Background periodic sync is not claimed by this build.
- **100 Skill Entries**: Ten upstream entries from `anthropics/skills` plus 90 Lamsa-bundled instruction packs, stored in `.lamsa_internal/skills_vault` and invoked in chat as `/` **Command Chips**. Bundled packs are not represented as external GitHub sources.

## Get Started

### Download Pre-Built APK

1. Download **[`lamsa-debug-apk.zip`](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)** (or open the **Actions** tab, select the latest green **CI** run on `main`, and download **`lamsa-debug-apk`**).
2. Extract `app-debug.apk` and install on Android 11+ (API 30 or higher).

### Build From Source

Requires **JDK 21** and Android SDK (`compileSdk = 37`, `minSdk = 30`):

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

Generated APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## License

Lamsa is released under the **MIT License** — see [`LICENSE`](LICENSE) for the full two-sentence terms. The software is provided "as is", without warranty of any kind.
