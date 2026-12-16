<div align="center">

# Lamsa · لمسة

### Open-Source AI & Coding Agent for Android

**Lamsa is an Android-native AI agent and mobile coding workspace—bringing OpenCode and Claude Code-class agentic engineering, 45+ MCP tool connectors, and permission-aware phone automation directly to your pocket.**

> **Installed App Name:** `Lamsa` (`com.lamsa.mobile`) · **Languages:** Arabic (Full RTL) & English

[![Download Latest APK](https://img.shields.io/badge/Download-Latest%20APK%20(No%20Login)-0284C7?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)
[![Official Website](https://img.shields.io/badge/Website-lamsa--agent.cv-6F61E8?style=for-the-badge&logo=googlechrome&logoColor=white)](https://lamsa-agent.cv)
[![CI Builds](https://img.shields.io/github/actions/workflow/status/atr7a/Lamsa/ci.yml?branch=main&style=for-the-badge&label=GitHub%20Actions)](https://github.com/atr7a/Lamsa/actions)
[![License: MIT](https://img.shields.io/badge/License-MIT-0F7F5E?style=for-the-badge)](LICENSE)

[Overview](#-overview) · [Key Capabilities](#-key-capabilities) · [Comparison](#-why-lamsa) · [Architecture](#-architecture) · [Design System](#-design-system) · [Installation](#-installation)

</div>

---

## ✦ Overview

**Lamsa** is an open-source, Android-first personal AI and coding agent built with Kotlin and Jetpack Compose. Instead of limiting mobile AI to passive chat bubbles, Lamsa turns natural-language goals into structured plans, surgical code edits, MCP tool executions, and permission-gated Android actions.

Whether you need a **mobile coding agent** comparable to **OpenCode** or **Claude Code** on desktop, or a **sovereign phone assistant** capable of automating workflows across apps, files, and cloud services, Lamsa unifies both in a single native Android application.

| Specification | Details |
|---|---|
| **App Name (Installed)** | **Lamsa** (`com.lamsa.mobile`) |
| **Category** | Open-Source Android AI & Coding Agent |
| **Platform** | Android 11 (API 30) and newer · ARM64 |
| **Core Stack** | Kotlin 2.x · Jetpack Compose · Material 3 · Coroutines & Flow |
| **Interface Languages** | Arabic (Full RTL) & English |
| **Themes** | Light Mode (White & Sky Blue) & Dark Mode (Glassmorphic Midnight) |
| **Official Website** | [https://lamsa-agent.cv](https://lamsa-agent.cv) |
| **Maintainer** | [@atr7a](https://github.com/atr7a) |

---

## ✦ Key Capabilities

### 1. Plan & Build Modes + Unified Skills
- **Plan Mode & Build Mode:** Switch cleanly between **Plan** (read-only exploration, architecture design, and task breakdown) and **Build** (surgical file patching, Git operations, and command execution) with dedicated mode iconography.
- **Unified Skills Screen:** Manage, inspect, and toggle agent skills from a single, cohesive interface.
- **Sidebar Project Management:** Create, switch, and organize multi-project workspaces directly from the navigation drawer with project-scoped context and instructions.
- **Workspace Checkpointing:** Automatic and manual workspace checkpoints let you snapshot file state before risky edits and roll back safely at any point.

### 2. Expanded MCP Catalog (45 Tools & Connectors)
- **45 Built-in & Curated Connectors:** Native support for the **Model Context Protocol (MCP)**, including **Composio**, GitHub, Vercel, Google Workspace, Notion, Slack, databases, and developer utilities.
- **Real Vector `BrandIcons` & Smart Filters:** Every connector is rendered with crisp vector brand icons and filterable by category so you can enable, inspect, and route tools in seconds.

### 3. Arabic-First Reasoning, Safety & Reporting
- **Arabic Live Thinking:** Streamed reasoning steps in natural Arabic (as well as English) so you can follow the agent's logic in real time.
- **Arabic Safety Confirmations:** High-impact actions trigger explicit confirmation dialogs with clear Arabic safety explanations detailing what will run and why.
- **Structured Closing Reports:** Every completed workflow concludes with a concise, verified summary report of actions taken, modified files, and outputs.

### 4. Android Control & Privacy
- **Multi-Layer Device Interaction:** Combines Android Accessibility pathways, system intents, file/media tools, and optional Shizuku integration within strict user-granted permissions.
- **Local-First & Encrypted:** Sensitive credentials, preferences, and backup/sync workflows are protected locally without forcing cloud lock-in.

---

## ✦ Why Lamsa?

| Capability | Traditional Mobile Chatbots | Desktop Coding Agents (OpenCode / Claude Code) | **Lamsa (Android)** |
|---|---|---|---|
| **Native Mobile Experience** | Text chat only | Desktop / Terminal only | **Native Kotlin & Compose on Android** |
| **Plan & Build Coding Modes** | Not supported | Supported | **Supported with Workspace Checkpointing** |
| **MCP Ecosystem & Composio** | None or limited plugins | CLI / Config-based | **45+ Visual MCP Connectors + `BrandIcons`** |
| **Phone & App Automation** | Not supported | Not supported | **Permission-gated Android & Accessibility actions** |
| **Arabic RTL, Thinking & Safety** | Partial translation | English-first CLI | **Native Arabic RTL, Live Thinking & Safety Dialogs** |
| **Cost & License** | Closed / Subscription | Mixed / Proprietary | **100% Open Source (MIT)** |

---

## ✦ Architecture

Lamsa separates natural-language orchestration from tool execution, safety verification, and Android system bridges:

```mermaid
flowchart TD
    U["User Goal (Arabic RTL / English)"] --> M{"Mode Selector"}
    M -->|"Plan Mode"| PL["Explore & Architect (Read-Only)"]
    M -->|"Build Mode"| BD["Execute & Patch Workspace"]
    PL --> LT["Live Thinking Stream"]
    BD --> LT
    LT --> CP["Workspace Checkpointing"]
    CP --> MCP["MCP Hub (45+ Tools & Composio) / Android Tools"]
    MCP --> SG{"Arabic Safety Confirmation Gate"}
    SG -->|"Approved"| EX["Execute Tool / Patch / Device Action"]
    SG -->|"Denied"| SAFE["Safe Abort & Report"]
    EX --> VER["Verify Result"]
    VER --> REP["Structured Closing Report"]
    SAFE --> REP
```

### Technology Stack

| Layer | Technologies |
|---|---|
| **Application & UI** | Kotlin, Jetpack Compose, Material 3, Adaptive Light & Dark Themes |
| **Concurrency & Network** | Kotlin Coroutines, StateFlow, OkHttp |
| **Storage & Security** | Android DataStore, Encrypted Local Storage, Workspace Checkpointing |
| **Agent & Protocol** | Multi-Provider AI Routing, MCP (45+ Connectors & Composio), Unified Skills |
| **Device & Media** | Android AccessibilityService, Shizuku Bridge, ML Kit / OCR, Media3 |
| **Build & CI** | Gradle, GitHub Actions, Automated Nightly APK |

---

## ✦ Design System

Lamsa ships with two cohesive, high-contrast visual themes synchronized across the Android app and [lamsa-agent.cv](https://lamsa-agent.cv):

| Token | Light Mode (White & Sky Blue) | Dark Mode (Glassmorphic Midnight) |
|---|---|---|
| **Background** | `#FFFFFF` / `#F0F9FF` | `#0E0D1A` / `#120F22` |
| **Cards & Surfaces** | `#F4FAFF` | `#181629` |
| **Borders & Dividers** | `#BAE6FD` (Accent `#7DD3FC`) | `#2A2745` (Accent `#6F61E8`) |
| **Primary & Accent** | `#0284C7` / `#0EA5E9` (Soft `#E0F2FE`) | `#9A8CFF` (Soft `#231F3B`) |
| **Text (Primary / Secondary)** | `#0F172A` / `#475569` | `#ECEAF7` / `#A19DBE` |
| **Success / Alert** | `#0F7F5E` / `#C2334D` | `#4FD1A5` / `#FF7A90` |

---

## ✦ Installation

### Requirements
- **Android 11 (API 30)** or newer on an **ARM64** device (no root required).
- Internet access for cloud AI providers and remote MCP connectors.
- **JDK 21** and Android SDK if building from source.

### Direct APK Download (No Login Required)

<div align="center">

[![Download Latest APK](https://img.shields.io/badge/Download-Lamsa%20Latest%20APK-0284C7?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)

[**GitHub Actions Builds**](https://github.com/atr7a/Lamsa/actions) · [**Official Website (lamsa-agent.cv)**](https://lamsa-agent.cv)

</div>

Download the ZIP archive, extract the APK, and install it on your device. The app installs under the name **Lamsa**.

### Build from Source

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Output APK path: `app/build/outputs/apk/debug/app-debug.apk`

---

## ✦ Official Links

| Resource | Link |
|---|---|
| **Official Website** | [https://lamsa-agent.cv](https://lamsa-agent.cv) |
| **Direct APK Download** | [nightly.link/atr7a/Lamsa/.../lamsa-debug-apk.zip](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip) |
| **CI Build Pipeline** | [https://github.com/atr7a/Lamsa/actions](https://github.com/atr7a/Lamsa/actions) |
| **Source Repository** | [https://github.com/atr7a/Lamsa](https://github.com/atr7a/Lamsa) |
| **Security Advisories** | [Report a Vulnerability](https://github.com/atr7a/Lamsa/security/advisories/new) |

---

## ✦ Contributing & License

Contributions are welcome across Android engineering, MCP integrations, UI/UX, localization, and documentation. See [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md) for guidelines.

Distributed under the **MIT License** — see [LICENSE](LICENSE).