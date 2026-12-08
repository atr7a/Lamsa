<div align="center">

# Lamsa · لمسة

**Your phone, running your own AI agent.**

لَمسة — وكيلك الذكي الذي يستخدم هاتفك كما تستخدمه أنت: يقرأ الشاشة، يضغط الأزرار، يكتب الملفات، يفتح التطبيقات، ويحميك من الإعلانات. كل ذلك على الجهاز، بدون حاسوب وبدون روت.

[![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/about/versions/11)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![CI](https://img.shields.io/github/actions/workflow/status/atro779/Lamsa/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-0F172A?style=flat-square)](LICENSE)

[Download](#-install) · [How it works](#%EF%B8%8F-how-it-works) · [Tech](#%EF%B8%8F-technology) · [Contribute](#-contributing)

</div>

---

## What is Lamsa?

Lamsa is an open-source Android agent that turns your phone into a self-driving device.

Give it a goal in plain language — Arabic or English — and it plans the steps, picks the right tool, executes it on your device, and verifies the result. It can:

| | |
|---|---|
| 🧠 **Think & act** | Streams its reasoning live, calls real tools, confirms risky actions with you |
| 📱 **Operate the phone** | Taps, types, and navigates real apps through a 6-level control stack (Intents → Accessibility → Gestures → Vision → Shizuku → Web) |
| 👨‍💻 **Write code on-device** | Edits, greps, outlines, builds, and commits inside project workspaces — a coding agent with no laptop |
| 📂 **Work with files** | Converts PDF/DOCX/XLSX/EPUB/images/archives, downloads & caches media, organizes storage |
| 🛡️ **Protect you** | Built-in DNS VPN blocks ads & trackers over DoH, with per-app bypass |
| 🔌 **Extend endlessly** | Model Context Protocol (MCP) for remote and local tool servers, plus a skill system that grows with use |

No cloud dependency for control. No desktop bridge. Your keys, your device, your data.

## ⚙️ How it works

```mermaid
flowchart LR
    U["👤 Goal<br/>(text / voice)"] --> A["🧠 Agent Core<br/>plan · stream · verify"]
    A --> G{"Policy Gate<br/>deny-by-default"}
    G -->|allowed| T["🛠 Tools"]
    G -->|risky| C["✋ You confirm"]
    C -->|yes| T
    T --> S["📱 Android device<br/>files · apps · network · screen"]
    S --> V["👁 Verify result"] --> A
```

A single loop: **perceive → plan → act → verify → report**. Every tool behind it is gated, auditable, and revocable from Settings.

<details>
<summary><strong>System modules</strong></summary>

```mermaid
flowchart TB
    subgraph Core
        B["Multi-provider streaming engine<br/>OpenRouter · Groq · DeepSeek · Claude · Gemini · Ollama"]
        M["Distilled long-term memory<br/>+ skill loader"]
        P["Three-tier permission engine<br/>ask / sandbox / autonomy"]
    end
    subgraph Capabilities
        D["Mobile coding suite<br/>patch · grep · outline · git"]
        F["Universal file engine<br/>PDF · DOCX · XLSX · EPUB · zip"]
        N["No-root DNS VPN<br/>DoH · ad-block · bypass"]
        I["Device control<br/>L1→L6 interaction router"]
        X["MCP client<br/>remote + stdio bridge"]
    end
    Core --> Capabilities
```

</details>

## 🛠️ Technology

Chosen for one reason: **modern, on-device, no compromises.**

| Layer | Stack |
|-------|-------|
| Language | **Kotlin 2.x**, coroutines & Flow |
| UI | **Jetpack Compose** + Material You |
| Intelligence | Multi-provider streaming (SSE/NDJSON), **MCP** (Model Context Protocol) |
| Vision | **ML Kit** OCR, Set-of-Mark grounding, visual diffing |
| Media | **Media3 / ExoPlayer**, bundled **yt-dlp + FFmpeg** |
| Device control | **AccessibilityService**, **Shizuku** API v13.1 |
| Networking | **OkHttp**, DNS-over-HTTPS, native **VpnService** |
| Storage | DataStore, encrypted **AES-256-GCM** envelopes, Google Drive backup |
| Build & CI | Gradle 9, **GitHub Actions** — every push tested, linted, and packaged |

## 📲 Install

> **Android 11+** · No root · No ADB · Personal build (sideload)

**[⬇ Download the latest APK](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)**

1. Extract the ZIP and install `app-debug.apk`.
2. Open Lamsa → **Settings → API keys** → add one provider key.
3. Grant only the capabilities you want — everything is off by default.

**Build from source**

```bash
git clone https://github.com/atro779/Lamsa.git
cd Lamsa
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Requires JDK 21 + Android SDK. Output: `app/build/outputs/apk/debug/app-debug.apk`.

## 🧭 Roadmap

- [ ] Context compaction for marathon coding sessions
- [ ] One-tap checkpoints & undo for every edit
- [ ] Voice-first operator mode (hands-free, screen-reader friendly)
- [ ] Self-verify loop: run → read failure → fix → retry

## 🤝 Contributing

Contributions are welcome — code, skills, translations, and bug reports alike.

1. Fork → create a feature branch.
2. Keep the gate green: `./gradlew testDebugUnitTest lintDebug assembleDebug`.
3. Open a pull request describing the *why*, not just the *what*.

Found a security issue? Please report it privately via [Security Advisories](https://github.com/atro779/Lamsa/security/advisories/new) instead of a public issue.

## 📄 License & Credits

Released under the [MIT License](LICENSE).
Copyright © 2026 **atro779** & Lamsa Contributors.

Standing on the shoulders of: [Shizuku](https://github.com/RikkaApps/Shizuku) · [yt-dlp](https://github.com/yt-dlp/yt-dlp) · [FFmpeg](https://ffmpeg.org) · [Model Context Protocol](https://modelcontextprotocol.io) · [Rethink DNS](https://github.com/celzero/rethink-app) (concept) · [browser-use](https://github.com/browser-use/browser-use) (concept) · [OpenCode](https://github.com/opencode-ai/opencode) & [Claude Code](https://claude.com/claude-code) (inspiration).

---

<div align="center">
<sub>لمسة واحدة… وهاتفك يشتغل عنك.</sub><br/>
<sub><strong>One touch — and your phone works for you.</strong></sub>
</div>
