<div align="center">

# Lamsa · لمسة

**Your phone, driven by your own AI agent.**

لَمْسَة — وكيل ذكاء اصطناعي يعمل على هاتفك مباشرة: يقرأ الشاشة، ينقر، يكتب، يفتح التطبيقات، يدير ملفاتك ومكالماتك ورسائلك، ويبرمج داخل مساحات عمل حقيقية — كل ذلك على الجهاز، بلا حاسوب وبلا روت.

[![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/about/versions/11)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![CI](https://img.shields.io/github/actions/workflow/status/atr7a/Lamsa/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/atr7a/Lamsa/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-0F172A?style=flat-square)](LICENSE)

[Install](#-install) · [Capabilities](#-capabilities) · [Architecture](#%EF%B8%8F-architecture) · [Technology](#%EF%B8%8F-technology) · [Contribute](#-contributing)

</div>

---

## ✨ Capabilities

Give Lamsa a goal in plain language — Arabic or English — and it plans, acts, verifies, and reports.

| | |
|---|---|
| 🧠 **Plan / Build agent** | A **Plan** mode that only looks, reads, and searches — refusing every acting tool before it runs — then a one-tap **Start execution** that turns the plan into a real Build task |
| 📱 **Operates the phone** | Taps, types, scrolls and navigates real apps through a 6-level control stack (Intents → Accessibility → Gestures → Vision → Shizuku → Web), with a live screen tree, set-of-mark grounding and settle-verification after every step |
| 🎙 **Live assistant** | Real-time voice and camera sessions (every provider, not just one): listen, ask, speak — with a glance at the camera when it helps |
| 💻 **On-device coding agent** | Edits, greps, outlines, patches, builds and commits inside real project workspaces, with diff review and audit logs |
| 🗂 **Files & media** | Converts PDF/DOCX/XLSX/EPUB/archives, downloads media, organizes storage — working folders bound per conversation |
| ☎ **Phone & messaging** | Calls, SMS, contacts, alarms, notifications — every send always asks |
| 🛡 **Privacy shield** | Built-in no-root DNS VPN blocks ads and trackers over DoH, with per-app bypass |
| 🔌 **Extensible** | MCP (remote + stdio), dynamic skills that load real capabilities at runtime, connectors for Google services |
| ♿ **For everyone** | Full Arabic (RTL) and English UI, screen-reader labels, voice-first flows — designed so people who cannot see the screen still own their phone |

## ⚙️ Architecture

```mermaid
flowchart LR
    U["👤 Goal<br/>(text / voice / camera)"] --> A["🧠 Agent Core<br/>plan · stream · verify"]
    A --> G{"Policy Gate<br/>deny-by-default"}
    G -->|allowed| T["🛠 Tools"]
    G -->|risky| C["✋ You confirm"]
    C -->|yes| T
    T --> S["📱 Android<br/>files · apps · network · screen"]
    S --> V["👁 Verify result"] --> A
```

One loop — **perceive → plan → act → verify → report** — with every tool gated, audited, and revocable from Settings.

<details>
<summary><strong>System modules</strong></summary>

```mermaid
flowchart TB
    subgraph Core
        B["Multi-provider streaming engine<br/>OpenRouter · Groq · DeepSeek · Claude · Gemini · Ollama"]
        M["Distilled long-term memory<br/>+ dynamic skill loader"]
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

## 🛠 Technology

Chosen for one reason: modern, on-device, no compromises.

| Layer | Stack |
|-------|-------|
| Language | **Kotlin 2.x**, coroutines & Flow |
| UI | **Jetpack Compose** + Material You, full RTL |
| Intelligence | Multi-provider streaming (SSE/NDJSON), **MCP** (Model Context Protocol) |
| Vision | **ML Kit** OCR, set-of-Mark grounding, visual diffing |
| Media | **Media3 / ExoPlayer**, bundled **yt-dlp + FFmpeg** |
| Device control | **AccessibilityService**, **Shizuku** API v13.1 |
| Networking | **OkHttp**, DNS-over-HTTPS, native **VpnService** |
| Storage | DataStore, encrypted **AES-256-GCM** envelopes |
| Build & CI | Gradle 9, **GitHub Actions** — every push tested, linted, and packaged |

## 📲 Install

> **Android 11+** · No root · No ADB

**[⬇ Download the latest APK](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)**

1. Extract the ZIP and install `app-debug.apk`.
2. Open Lamsa → **Settings** → add one provider key.
3. Grant only the capabilities you want — everything is off by default.

> **MIUI / HyperOS (Redmi, Xiaomi, POCO):** enable **Autostart** and set battery saver to
> **No restrictions** for Lamsa, and lock the app in Recents — otherwise the system kills its
> background services. If installation is blocked, choose *Install anyway*, or disable
> *USB app verification* in Developer options.

**Test build (development branch)**

The newest development build is published directly from the `lamsa-agent` branch:

**[⬇ Download Lamsa-0.2.1-agent-debug.apk](https://github.com/atr7a/Lamsa/raw/lamsa-agent/dist/Lamsa-0.2.1-agent-debug.apk)**

- Version `0.2.1-agent` (versionCode 11) · 96,457,551 bytes · SHA-256 `2fc2685034eafb23dad5d89ad69c891a92136f6d78ebd19a92e8e4db26dc8c75`
- Debug build for testing — not production-ready; verified by automated tests only.

**Build from source**

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Requires JDK 21 + Android SDK. Output: `app/build/outputs/apk/debug/app-debug.apk`.

## 🤝 Contributing

Contributions are welcome — code, skills, translations, and bug reports alike.

1. Fork → create a feature branch.
2. Keep the gate green: `./gradlew testDebugUnitTest lintDebug assembleDebug`.
3. Open a pull request describing the *why*, not just the *what*.

Found a security issue? Please report it privately via [Security Advisories](https://github.com/atr7a/Lamsa/security/advisories/new) instead of a public issue.

## 📄 License & Credits

Released under the [MIT License](LICENSE).
Copyright © 2026 **atr7a**.

Standing on the shoulders of: [Shizuku](https://github.com/RikkaApps/Shizuku) · [yt-dlp](https://github.com/yt-dlp/yt-dlp) · [FFmpeg](https://ffmpeg.org) · [Model Context Protocol](https://modelcontextprotocol.io) · [Rethink DNS](https://github.com/celzero/rethink-app) (concept) · [browser-use](https://github.com/browser-use/browser-use) (concept) · [OpenCode](https://github.com/opencode-ai/opencode) & [Claude Code](https://claude.com/claude-code) (inspiration).

---

<div align="center">
<sub>لمسة واحدة… وهاتفك يعمل عنك.</sub><br/>
<sub><strong>One touch — and your phone works for you.</strong></sub>
</div>
