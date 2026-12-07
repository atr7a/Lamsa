<div align="center">

# Lamsa · لمسة

**Sovereign, Local-First Android Personal AI Agent — Runs Directly on Your Phone Without a PC or ADB**

<sub>وكيل ذكاء اصطناعي شخصي مستقل لأندرويد — يعمل مباشرة على هاتفك دون حاسوب  ADB</sub>

<br />

[![Android](https://img.shields.io/badge/Android-API%2030%2B%20(compileSdk%2037)-3DDC84?style=flat-square&logo=android&logoColor=white)](#installation)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#architecture)
[![Security](https://img.shields.io/badge/Policy-Zero--Placebo%20%2B%20Deny--by--Default-0F172A?style=flat-square&logo=shield&logoColor=white)](#security-model)
[![MCP](https://img.shields.io/badge/MCP%20Catalog-610%20Servers-2563EB?style=flat-square&logo=openapiinitiative&logoColor=white)](#mcp-ecosystem--encrypted-sync)
[![License](https://img.shields.io/badge/License-MIT-1E293B?style=flat-square&logo=opensourceinitiative&logoColor=white)](LICENSE)

<br />

[![Download Debug APK](https://img.shields.io/badge/Download-lamsa--debug--apk.zip-0EA5E9?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)

</div>

## Overview

**Lamsa** (`com.lamsa.mobile`) is an independent, on-device Android personal AI agent written in Kotlin and Jetpack Compose. It unifies multi-provider streaming reasoning, deterministic capability gating, a 6-level Android control router, a 610-server MCP ecosystem, encrypted Google Drive backup, multimodal attachments, and GitHub-backed slash skills into a single lightweight application—with **no desktop bridge, no ADB cable, and zero bundled `.gguf` weights**.

## Architecture

```mermaid
flowchart TB
    User["User Input · Voice · / Slash Command Chips · 20/20/20 Multimodal"]
    Stream["Unified Multi-API Streaming Engine<br/>Cloud Providers + LAN Ollama / LM Studio · SSE & NDJSON · Auto-Fallback"]
    Trace["LiveThinkingTraceCard<br/>Real-Time Thought Stream · Timer · Tool & MCP Badges · Instant Cancel"]
    Gate["Zero-Placebo Policy Gate (Deny-by-Default)<br/>SettingsStore -> ToolSpec Filter -> ToolExecutor / SovereignLoop"]

    Control["6-Level Smart Control Router"]
    MCP["610-Server MCP + Google Drive"]
    Vault["AES-256-GCM Sync & Local Workspace"]
    Media["Universal Docs · Media · Path Escalation"]

    User --> Stream
    Stream --> Trace
    Stream --> Gate
    Gate --> Control
    Gate --> MCP
    Gate --> Vault
    Gate --> Media
```

## Core Capabilities

### 6-Level Smart Control Router

Lamsa never defaults to blind screen tapping. Every device action flows through a graduated router with post-action verification, escalating only when a lighter, faster layer cannot complete the task:

```mermaid
flowchart LR
    L1["L1 · Direct Intents<br/>& Deep Links"] --> L2["L2 · Accessibility<br/>ACTION_CLICK + Ancestor Climb"]
    L2 --> L3["L3 · Gesture<br/>Dispatch on Bounds"]
    L3 --> L4["L4 · Hybrid Vision<br/>Set-of-Mark + AutoZoom 2x + OCR"]
    L4 --> L5["L5 · Shizuku<br/>Capability-Gated"]
    L5 --> L6["L6 · Web Bridge<br/>Automation"]
    L6 -. "Verify Result" .-> L1
```

### Live Thinking & Multi-API Engine

- **Real-Time Streaming:** Native `SSE` and `NDJSON` parsing via `ThinkingStreamParser` separates `reasoning_content`, `thinking`, and `<think>` blocks live into a collapsible `LiveThinkingTraceCard` with an active timer, real-time tool/MCP status badges, and an instant **Stop** control that aborts the OkHttp socket.
- **Cloud & LAN Providers:** First-class templates for **OpenRouter**, **NVIDIA NIM**, **Groq**, **DeepSeek**, **Together**, **Mistral**, **Anthropic**, **Gemini**, and local-network **Ollama / LM Studio** (`/api/tags`, `num_ctx`, `keep_alive`).
- **Operational Controls:** Built-in **Fetch Models**, **Test + Tools**, `temperature`, `max_tokens`, `reasoning_effort`, and automatic `RuntimeModelFallback` on HTTP `429` or `5xx`.

### MCP Ecosystem & Encrypted Sync

- **610-Server MCP Catalog:** Prioritizes zero-auth auto-enabled tools (`autoEnabled = true`) including Open-Meteo Weather, Web Fetch, Context7, DeepWiki, and Universal Documents alongside remote HTTP/SSE servers.
- **Google Drive MCP & Auto-Sync:** Direct folder browsing, file reading, and automatic backup to `Lamsa Backups` (with GitHub Private Gist and SAF export options).
- **Portable AES-256-GCM Vault:** Settings, workspaces, and API keys are encrypted via `AES-256-GCM` + `PBKDF2WithHmacSHA256` using your chosen PIN or passphrase for frictionless reinstall recovery.
- **Universal Document Engine:** On-device read, creation, and conversion across `PDF`, `DOCX`, `XLSX`, `CSV`, `JSON`, `Markdown`, `HTML`, `TXT`, and `ZIP` (with Zip-Slip protection).

### Multimodal Attachments, Media & Path Escalation

- **20 / 20 / 20 Attachments:** Send up to **20 documents**, **20 images**, and **20 audio or video files** per prompt, automatically adapted to the active model's capabilities.
- **Safe Media Downloads:** `MediaDownloadTool` handles direct downloads with filename sanitization, size bounds, and `MediaStore` integration.
- **Restricted Path Escalation:** Resolves Android storage boundaries transparently across four tiers:

```mermaid
flowchart LR
    P1["DIRECT_POSIX"] --> P2["SAF_DOCUMENT_TREE"] --> P3["MEDIA_STORE"] --> P4["SHIZUKU_BRIDGE"]
```

### Interactive `/` Skills & Sovereign ToolKit

- **100 Curated GitHub Skill Sources:** Starting with `anthropics/skills`, installed cleanly inside `.lamsa_internal/skills_vault` and managed from Settings.
- **Structured Command Chips:** Typing `/` opens live skill autocomplete and converts selections into colored **Command Chips** with an `x` dismiss control, injecting skill instructions directly into task context.
- **10 First-Party Sovereign Tools:** `LanHttpTool`, `WifiScannerTool`, `FileWorkbenchExtensions`, `NotificationBrainTool`, `ClipboardMemoryTool`, `DirectIntentTool`, `DeviceAndContextTool`, `RoutineEngineTool`, `OpenMeteoWeatherTool` (explicit coordinates, no API key), and `ShizukuPowerTool`.

## Security Model

- **Zero-Placebo + Deny-by-Default:** Every toggle in `SettingsStore` directly controls both model visibility (`ToolSpec` filtering) and execution enforcement inside `ToolExecutor`, `SovereignLoop`, and `SovereignToolKitExecutor`. Disabled capabilities return `BLOCKED_DISABLED`.
- **Untrusted Data Boundary:** Screen text, notifications, web pages, OCR output, files, and MCP payloads are strictly treated as untrusted data and can never escalate privileges or alter policy.
- **Secret Hygiene:** Credentials, OTPs, PINs, and private keys are redacted from logs and excluded from ordinary memory; portable exports require PIN-derived `AES-256-GCM` encryption.
- **Lightweight Footprint:** Zero local `.gguf` model weights are bundled in the APK.

## Installation

### Download Pre-Built APK

1. Click **[Download `lamsa-debug-apk.zip`](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)** (or open the **Actions** tab, select the latest successful **CI** run on `main`, and download **`lamsa-debug-apk`**).
2. Extract `app-debug.apk` and install it on Android 11+ (API 30 or higher).

### Build Locally

Requires **JDK 21** and Android SDK (`compileSdk = 37`, `minSdk = 30`):

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

Output APK path:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## License

Lamsa is released under the **MIT License** — see [`LICENSE`](LICENSE) for the full two-sentence terms. The software is provided "as is", without warranty of any kind.

ATR
