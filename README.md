<div align="center">

<img src="website/public/favicon.svg" width="68" height="68" alt="Lamsa Logo">

# Lamsa · لمسة

### Open-Source AI & Mobile Coding Agent for Android

**Lamsa is a native Android AI assistant and coding workspace—bringing agentic software engineering, 45+ MCP tool connectors, and permission-aware phone automation directly to your device.**

> **Installed App Name:** `Lamsa` (`com.lamsa.mobile`) · **Languages:** Arabic (Full RTL) & English

[![Download Latest APK](https://img.shields.io/badge/Download-Latest%20APK%20(No%20Login)-0284C7?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)
[![Official Website](https://img.shields.io/badge/Website-lamsa--agent.cv-6F61E8?style=for-the-badge&logo=googlechrome&logoColor=white)](https://lamsa-agent.cv)
[![CI Builds](https://img.shields.io/github/actions/workflow/status/atr7a/Lamsa/ci.yml?branch=main&style=for-the-badge&label=GitHub%20Actions)](https://github.com/atr7a/Lamsa/actions)
[![License: MIT](https://img.shields.io/badge/License-MIT-0F7F5E?style=for-the-badge)](LICENSE)

<br>

<img src="website/public/assets/screen-home.webp" width="210" alt="Lamsa Home Screen">
&nbsp;&nbsp;
<img src="website/public/assets/screen-task.webp" width="210" alt="Lamsa Task Execution">
&nbsp;&nbsp;
<img src="website/public/assets/screen-device-control.webp" width="210" alt="Lamsa Device Control">

</div>

---

## Overview

**Lamsa** is an open-source, Android-first personal AI and coding agent built with **Kotlin** and **Jetpack Compose**. Rather than limiting mobile AI to passive text chat, Lamsa turns natural-language goals into structured plans, surgical code edits, MCP tool executions, and permission-gated Android actions.

| Specification | Details |
|---|---|
| **Installed App Name** | **Lamsa** (`com.lamsa.mobile`) |
| **Category** | Open-Source Android AI & Coding Agent |
| **Platform** | Android 11 (API 30) and newer · ARM64 |
| **Core Stack** | Kotlin 2.x · Jetpack Compose · Material 3 · Coroutines & Flow |
| **Interface Languages** | Arabic (Full RTL) & English |
| **Visual Themes** | Light Mode (White & Sky Blue) & Dark Mode (Glassmorphic Midnight) |
| **Official Website** | [https://lamsa-agent.cv](https://lamsa-agent.cv) |

---

## Key Capabilities

- **Plan & Build Coding Modes:** Switch between **Plan** (read-only exploration and architecture design) and **Build** (surgical file patching, Git workflows, and execution) with dedicated iconography and a unified Skills management screen.
- **45+ MCP Tools & Composio:** Expanded Model Context Protocol hub connecting GitHub, Vercel, Google Workspace, Notion, Slack, databases, and Composio integrations with real vector `BrandIcons` and category filters.
- **Workspace Checkpointing & Sidebar Projects:** Snapshot workspace state before major edits for safe rollback, and manage multi-project contexts directly from the sidebar.
- **Arabic-First Intelligence & Safety:** Streamed live thinking in Arabic, explicit Arabic safety explanations in confirmation dialogs before sensitive actions, and structured closing reports.
- **Rootless Android Automation:** Interact with apps, files, and system intents through Android Accessibility and optional Shizuku—strictly within user-granted permissions.
- **Dual Adaptive Design System:** High-contrast White & Sky-Blue Light Mode paired with a Glassmorphic Dark Mode.

---

## Comparison

| Capability | Traditional Mobile Chatbots | Desktop CLI Coding Agents | **Lamsa (Android)** |
|---|---|---|---|
| **Native Mobile Experience** | Text chat only | Desktop / Terminal only | **Native Kotlin & Compose** |
| **Plan & Build Modes** | Not supported | Supported | **Supported + Checkpointing** |
| **MCP & Composio Hub** | Limited or closed | Text / JSON config | **45+ Visual Connectors + `BrandIcons`** |
| **Phone & App Automation** | Not supported | Not supported | **Permission-gated Android Actions** |
| **Arabic RTL & Safety** | Partial translation | English-first CLI | **Full RTL, Live Thinking & Arabic Safety** |

---

## Architecture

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

---

## Design System

| Token | Light Mode (White & Sky Blue) | Dark Mode (Glassmorphic Midnight) |
|---|---|---|
| **Background** | `#FFFFFF` / `#F0F9FF` | `#0E0D1A` / `#120F22` |
| **Cards & Surfaces** | `#F4FAFF` | `#181629` |
| **Borders & Dividers** | `#BAE6FD` (Accent `#7DD3FC`) | `#2A2745` (Accent `#6F61E8`) |
| **Primary & Accent** | `#0284C7` / `#0EA5E9` (Soft `#E0F2FE`) | `#9A8CFF` (Soft `#231F3B`) |
| **Text (Primary / Secondary)** | `#0F172A` / `#475569` | `#ECEAF7` / `#A19DBE` |
| **Success / Alert** | `#0F7F5E` / `#C2334D` | `#4FD1A5` / `#FF7A90` |

---

## Installation & Build

### Direct APK Download (No Login Required)

<div align="center">

[![Download Latest APK](https://img.shields.io/badge/Download-Lamsa%20Latest%20APK-0284C7?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)

[**GitHub Actions Builds**](https://github.com/atr7a/Lamsa/actions) · [**Official Website (lamsa-agent.cv)**](https://lamsa-agent.cv)

</div>

Download the ZIP archive, extract the APK, and install it on Android 11+ (ARM64). No root required. The app installs under the name **Lamsa**.

### Build from Source

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew testDebugUnitTest lintDebug assembleDebug
```

---

## Attribution & License

Lamsa is distributed under the **MIT License** (see [LICENSE](LICENSE)) and builds upon foundational concepts from **OpenPhoneUse** (MIT).

---

<div align="center">

**Support & Community**

[![Instagram](https://img.shields.io/badge/-Instagram-E4405F?style=for-the-badge&logo=instagram&logoColor=white)](https://instagram.com/atr7a)
[![TikTok](https://img.shields.io/badge/-TikTok-000000?style=for-the-badge&logo=tiktok&logoColor=white)](https://tiktok.com/@atr7a)
[![Facebook](https://img.shields.io/badge/-Facebook-1877F2?style=for-the-badge&logo=facebook&logoColor=white)](https://facebook.com/atr7a)
[![Telegram](https://img.shields.io/badge/-Telegram-26A5E4?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/atr7a)
[![WhatsApp](https://img.shields.io/badge/-WhatsApp-25D366?style=for-the-badge&logo=whatsapp&logoColor=white)](https://wa.me/213554990936)
[![Email Support](https://img.shields.io/badge/-Support-0284C7?style=for-the-badge&logo=gmail&logoColor=white)](mailto:arkano.cloud@gmail.com)

</div>