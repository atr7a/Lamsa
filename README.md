<div align="center">

<img src="docs/assets/lamsa-logo.svg" alt="Lamsa — Autonomous Android AI Agent" width="760" />

# Lamsa

**An independent, local-first Android AI Agent & Pocket OS — engineered from the ground up to think, code, research, and operate directly on your smartphone.**

[![Download Latest APK](https://img.shields.io/badge/Download_APK-Latest_Build-16A34A?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atro779/Lamsa/workflows/ci/main/app-lamsa-apk.zip)
[![CI Build](https://img.shields.io/github/actions/workflow/status/atro779/Lamsa/ci.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=CI%20Build)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Rust UniFFI](https://img.shields.io/badge/Rust-UniFFI_Core-DEA584?style=for-the-badge&logo=rust&logoColor=black)](rust/lamsa_core)
[![License: MIT](https://img.shields.io/badge/License-MIT-8C7BFF?style=for-the-badge)](LICENSE)

</div>

---

## Vision

**Lamsa** (`com.lamsa.mobile`) was created and engineered independently by **Mohamed Zerkani (`@atro779`)** to answer a simple question: *Why should true autonomous AI agents and coding workspaces live only on desktop computers?*

Lamsa turns an Android device into a sovereign, self-contained **Pocket OS**—capable of multi-step reasoning, direct device orchestration, live web research, full workspace coding with visual Diff/Rewind, dynamic skill loading, and visual screen grounding—while keeping your data, keys, and control strictly in your hands.

---

## Direct Download

| Channel | Package | Action |
| :--- | :--- | :--- |
| **Latest Automated Build (`main`)** | `app-lamsa-apk.zip` | [**Download APK Directly**](https://nightly.link/atro779/Lamsa/workflows/ci/main/app-lamsa-apk.zip) |
| **GitHub Actions History** | CI Artifacts | [**View All Builds**](https://github.com/atro779/Lamsa/actions/workflows/ci.yml) |

> **Quick Start:** Extract `app-debug.apk`, install on Android 11+ (`minSdk 30`), add your preferred LLM API key in **Settings** (OpenRouter, Gemini, OpenAI, Claude, Grok, or a local Ollama/LM Studio server), and start issuing real multi-step tasks.

---

## What Sets Lamsa Apart

- **Autonomous Multi-Step Execution:** Hierarchical planning, verification, doom-loop protection, and automatic model fallback (`HTTP 429` / `5xx` recovery) built for long-running mobile tasks.
- **On-Device Coding & Visible Workspaces:** Create, inspect, search, and patch projects directly in user-visible storage (`/Documents/Lamsa/workspaces`) or link a custom folder per conversation via Android SAF, backed by instant **Shadow Checkpoints** and visual **Diff / Rewind**.
- **Dynamic `SKILL.md` Ecosystem:** Import custom skills from local storage or HTTPS URLs without rebuilding the app, stored locally with instant hot-reload into the Skills Library.
- **Precision Visual Grounding:** Combines Accessibility tree inspection, on-device OCR, Set-of-Mark coordinate grids, and `Auto-Zoom 2×` verification for reliable screen interaction.
- **Open Standards & Connectivity:** Native support for **MCP (Model Context Protocol)**, Android **AppFunctions**, optional user-authorized **Shizuku** tooling, and a **Rust UniFFI** native indexing core.
- **Privacy & Safety by Architecture:** 100% BYOK (Bring Your Own Key), local persistent memory, automatic secret redaction in terminal logs, and strict confirmation gates on financial, destructive, and credential actions.
- **Native Bilingual Experience:** Instant in-app **English / Arabic (`RTL`)** interface switching independent of system language.

---

## Visual Identity

<div align="center">
<img src="docs/assets/lamsa-palette.svg" alt="Lamsa Design System Palette" width="760" />
</div>

---

## Build From Source

```bash
# Requirements: JDK 17 + Android SDK (compileSdk 37)
./gradlew testDebugUnitTest assembleDebug --console=plain
```

The installable APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Author & License

Designed and built independently by **Mohamed Zerkani** ([@atro779](https://github.com/atro779)).  
Released under the **MIT License** — see [`LICENSE`](LICENSE) for details.
