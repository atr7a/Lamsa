<div align="center">

<img src="docs/assets/lamsa-logo.svg" alt="Lamsa Pocket OS Banner" width="760" />

# Lamsa · Pocket OS & Native Android Coding Agent

**An autonomous, local-first Android AI agent and mobile software engineering workspace — built natively in Kotlin, Jetpack Compose, and Rust.**

[![Download Latest APK](https://img.shields.io/badge/Download_APK-Latest_Build-16A34A?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atro779/Lamsa/workflows/ci/main/app-lamsa-apk.zip)
[![GitHub Actions CI](https://img.shields.io/github/actions/workflow/status/atro779/Lamsa/ci.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=CI%20Build)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Rust UniFFI](https://img.shields.io/badge/Rust-UniFFI_Core-DEA584?style=for-the-badge&logo=rust&logoColor=black)](rust/lamsa_core)
[![License: MIT](https://img.shields.io/badge/License-MIT-8C7BFF?style=for-the-badge)](LICENSE)

[English](README.md) · [العربية](README.en.md) · [Security Model](docs/SECURITY_MODEL_AR.md) · [Roadmap](docs/ROADMAP_AR.md) · [Korean Legacy Policy](docs/KOREAN_LEGACY.md)

</div>

---

## Overview

**Lamsa** (`com.lamsa.mobile`) transforms an Android smartphone into a self-contained **Pocket OS & Coding Agent** inspired by modern agentic engineering systems. Instead of acting as a thin chat wrapper, Lamsa combines a minimalist chat-centric interface with a real multi-step execution loop, live multi-provider LLM tool calling, Storage Access Framework (SAF) project indexing, instant shadow checkpoints with visual Diff/Rewind, dynamic `SKILL.md` loading, and official Android `AppFunctions` / MCP integration.

> **Security-First Design:** Lamsa operates exclusively through official Android APIs (`SAF`, `AccessibilityService`, `Intents`, `AppFunctions`, and user-authorized `Shizuku`). It never bypasses SELinux, never requires Root, and always enforces explicit user confirmation before financial, destructive, credential, or security-sensitive actions.

---

## Quick Download & Install

| Distribution Channel | Format | Link |
| :--- | :--- | :--- |
| **Direct Latest Build (Recommended)** | `.zip` → `app-debug.apk` | [**Download `app-lamsa-apk.zip`**](https://nightly.link/atro779/Lamsa/workflows/ci/main/app-lamsa-apk.zip) |
| **GitHub Actions Artifacts (`main`)** | Signed CI Artifact | [**Browse CI Builds**](https://github.com/atro779/Lamsa/actions/workflows/ci.yml) |

### Installation Steps
1. Download **`app-lamsa-apk.zip`** using the button above and extract **`app-debug.apk`**.
2. Install on Android 11+ (`minSdk 30`, `targetSdk 36`).
3. Open the side drawer → **Settings** to enter your API key (OpenRouter, Gemini, OpenAI, Claude, Grok, or a local Ollama / LM Studio endpoint).
4. Tap **Select Project Folder** in the drawer to mount any workspace directory via Android SAF.

---

## Core Architecture

```mermaid
flowchart TB
    UI["Stitch Minimalist UI (Jetpack Compose M3)<br/>Floating Glass Bar · Flow/Ask Pill · Diff Viewer & Rewind"]
    LOOP["SovereignLoop + AdkOrchestrator<br/>Planner · Executor · VerifierCritic"]
    RES["Resilience Layer<br/>DoomLoopDetector · RuntimeModelFallback (429) · Context Compaction"]
    LLM["LamsaLiveLlmPlanner (OkHttp)<br/>OpenRouter · Gemini · OpenAI · Claude · Grok · Local"]
    TOOLS["SovereignToolKitExecutor & Native Tools<br/>read_file · edit_file · search_workspace · run_command · MCP · AppFunctions"]
    WS["Workspace & Rust UniFFI Core<br/>PosixWorkspaceManager · .lamsaignore · SafGitSync · ShadowCheckpoints"]

    UI --> LOOP
    LOOP <--> RES
    LOOP <--> LLM
    LOOP --> TOOLS
    TOOLS --> WS
```

---

## Flagship Capabilities

| Module | Icon | Description |
| :--- | :---: | :--- |
| **Stitch Minimalist UI** | 🎨 | Chat-centric Dark Charcoal (`#121212`) & Soft Violet (`#8C7BFF`) / Light (`#F9F9FB` / `#5C3BFE`) themes, 24dp line-art icons, floating glassmorphism input bar, and haptic feedback. |
| **Live Multi-Provider LLM** | ⚡ | Real `/chat/completions` tool-calling engine reading your saved provider & API key from `SettingsStore` with automatic **HTTP 429 / 5xx** model rotation (`RuntimeModelFallback`). |
| **Flow & Ask Autonomy Modes** | 🛡️ | **Flow** auto-executes reversible read/search/edit loops with pre-edit checkpoints; **Ask** requires explicit approval before every mutation. High-risk actions always require confirmation. |
| **Real Executable Coding Tools** | 🛠️ | `read_file`, `edit_file` (exact patch + automatic `ShadowCheckpoint`), `search_workspace` (Regex respecting `.lamsaignore`), sandboxed `run_command`, `list_workspace_files`, `find_media_files`, and `inspect_archive`. |
| **Visual Diff Viewer & Rewind** | ⏪ | Every file edit surfaces a clickable artifact card in chat opening a Red (`-`) / Green (`+`) Diff Viewer with 1-tap **Rewind** to restore the previous snapshot instantly. |
| **Slash Skills & Dynamic `SKILL.md`** | 📜 | Built-in `/research`, `/translate`, `/reverse`, and `/fix` prompt directives plus `SkillLoader` for zero-rebuild progressive disclosure of external `SKILL.md` packages. |
| **Official MCP & AppFunctions** | 🔌 | Standard `mcp.json` configuration loader (GitHub, Supabase, Playwright, Filesystem), JSON-RPC 2.0 `McpClient`, and Android `res/xml/lamsa_app_functions.xml` declarations. |
| **Rust UniFFI Core** | 🦀 | Native `rust/lamsa_core` crate (`Cargo.toml` + `lamsa_core.udl`) for high-speed local AST symbol Repo Maps and directory search. |
| **Bilingual Localization** | 🌍 | **English** default codebase and UI with full **Arabic (`RTL`)** support. |

---

## Visual Identity & Design System

<div align="center">
<img src="docs/assets/lamsa-palette.svg" alt="Lamsa Color Palette" width="760" />
</div>

---

## Build From Source

### Requirements
- **JDK 17** (Temurin / Hotspot)
- **Android SDK** (`compileSdk 37`, `minSdk 30`, `targetSdk 36`)
- **Gradle Wrapper** (bundled in repository)

### Commands
```bash
# Run full unit test suite & assemble debug APK
./gradlew testDebugUnitTest assembleDebug --console=plain

# Output APK location
ls -lh app/build/outputs/apk/debug/app-debug.apk
```

### Rust Native Core Tests (Optional)
```bash
cd rust/lamsa_core && cargo test
```

---

## Project Structure

```text
Lamsa/
├── app/src/main/java/com/lamsa/agent/
│   ├── core/          # SovereignLoop, AdkOrchestrator, DoomLoopDetector, DeepResearchOrchestrator
│   ├── models/        # LamsaLiveLlmPlanner, RuntimeModelFallback, ProviderCatalog, RoleBasedModelRouter
│   ├── tools/         # SovereignToolKitExecutor, CodingTools, LanHttpTool, WifiScannerTool, ShizukuPowerTool
│   ├── workspace/     # PosixWorkspaceManager (.lamsaignore + Repo Map + Checkpoints), SafGitSync
│   ├── integrations/  # McpClient (JSON-RPC 2.0), McpConfigLoader (mcp.json)
│   ├── skills/        # SkillLoader (dynamic SKILL.md), AppCardStore
│   ├── policy/        # UserAutonomyPolicy, UntrustedDataEnvelope
│   └── ui/            # StitchMainActivity, StitchPocketOsScreen, StitchChatChrome, LamsaStitchTheme
├── rust/lamsa_core/   # UniFFI Rust crate for fast local symbol indexing & workspace search
├── docs/              # Brand SVGs, Security Model, Roadmap, Korean Legacy Policy
└── .github/workflows/ # Continuous Integration & APK artifact publishing
```

---

## License & Legal Notices

Distributed under the **MIT License**. See [`LICENSE`](LICENSE) for full terms and [`NOTICE.md`](NOTICE.md) for third-party and upstream legal attributions.
