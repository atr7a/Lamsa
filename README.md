<div align="center">

# Lamsa · لمسة

**Lamsa Agent is an open-source Android AI agent that helps people operate, understand, and build on their phones.**

Official website: **https://lamsa-agent.cv** · Repository: **https://github.com/atr7a/Lamsa**

**Your phone, driven by your own AI agent.**

لَمْسَة — وكيل ذكاء اصطناعي يعمل على هاتف Android مباشرة: يفهم الأهداف المكتوبة أو الصوتية، يخطط، ينفّذ إجراءات على الجهاز، ويتحقق من النتائج. كما يوفّر أدوات للعمل على الملفات ومساحات البرمجة وربط مزوّدي النماذج والخدمات.

[![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/about/versions/11)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![CI](https://img.shields.io/github/actions/workflow/status/atro779/Lamsa/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-0F172A?style=flat-square)](LICENSE)

[Official website](https://lamsa-agent.cv) · [Install](#-install) · [Capabilities](#-capabilities) · [Architecture](#%EF%B8%8F-architecture) · [Technology](#%EF%B8%8F-technology) · [Contribute](#-contributing)

</div>

---

## Overview

Lamsa Agent is an Android-first personal AI agent built to turn natural-language goals into controlled actions on a mobile device. It combines a multi-provider AI runtime, Android device-control interfaces, file and media tools, coding workspaces, memory, and extensible integrations.

Lamsa is designed around a verifiable action loop: **perceive → plan → act → verify → report**. Tool execution is governed by permission checks and confirmation policies; actions with external or sensitive consequences should not be treated as silently authorized.

- **Platform:** Android 11 and newer.
- **Primary implementation:** Kotlin and Jetpack Compose.
- **Interaction:** Text, voice, camera, accessibility and visual/device-control pathways.
- **Languages:** Arabic (RTL) and English.
- **Project type:** Open-source Android AI agent.
- **Maintainer / developer:** atr7a.
- **Official website:** https://lamsa-agent.cv
- **Source code:** https://github.com/atr7a/Lamsa

## Key Features

| Capability | Description |
|---|---|
| Plan and Build modes | Plan tasks before execution, then start a separate execution flow. |
| Android device interaction | Interact with apps and the screen through a layered control router. |
| Live assistant | Voice and camera-oriented assistant sessions, subject to configured providers and device permissions. |
| On-device coding workspaces | Inspect and edit project files, review diffs, run supported build commands and use Git workflows. |
| Project-scoped memory | Keep workspace instructions and project context separated. |
| Files and media | Work with supported document, archive and media workflows. |
| Phone tools | Access supported calls, SMS, contacts, alarms and notifications, with confirmation controls for consequential actions. |
| Privacy controls | Permission settings and a no-root DNS VPN capability. |
| Extensibility | MCP integrations, skills and external model providers. |
| Accessibility and localization | Arabic RTL and English interfaces, with accessibility-oriented interaction paths. |

Feature availability depends on the installed build, Android version, permissions, configured provider credentials and the capability's implementation status. Consult the current source and release notes before assuming a capability is available on every device.

## Architecture

```mermaid
flowchart LR
    U["User goal<br/>text / voice / camera"] --> A["Agent runtime<br/>plan · stream · verify"]
    A --> G{"Permission and policy gate"}
    G -->|allowed| T["Tools and integrations"]
    G -->|confirmation required| C["User confirmation"]
    C -->|approved| T
    T --> D["Android device<br/>apps · files · screen"]
    D --> V["Result verification"]
    V --> A
```

The architecture separates the agent runtime from tools and device-control backends. The policy layer is intended to constrain tool execution, request confirmation where required, and preserve an auditable path for actions.

### Main technology

| Layer | Stack |
|---|---|
| Language | Kotlin 2.x, coroutines and Flow |
| UI | Jetpack Compose and Material You |
| Intelligence | Multi-provider streaming, MCP (Model Context Protocol) |
| Vision | ML Kit OCR and visual grounding utilities |
| Media | Media3 / ExoPlayer, yt-dlp and FFmpeg integrations |
| Device control | Android AccessibilityService and Shizuku |
| Networking | OkHttp, DNS-over-HTTPS and Android VpnService |
| Storage | DataStore and AES-256-GCM encrypted data envelopes |
| Build and CI | Gradle and GitHub Actions |

## Installation & Usage

**Requirements:** Android 11 or newer. Root is not required.

**Download:** [Latest CI APK artifact](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)

1. Download and extract the APK archive.
2. Install the APK. Android may ask you to allow installation from the source you used.
3. Open Lamsa and configure a supported model provider.
4. Grant only the Android permissions and capabilities you intend to use.

**Build from source**

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Requires JDK 21 and the Android SDK. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Frequently Asked Questions

### What is Lamsa Agent?

Lamsa Agent is an open-source Android AI agent that helps users operate their phones, work with files, use supported device capabilities and build software in mobile workspaces through natural-language instructions.

### How does Lamsa Agent work?

The user provides a goal through text or supported voice/camera flows. The agent runtime interprets the request, selects available tools, applies permission and confirmation policies, performs supported actions through Android interfaces, and checks the result before reporting back. Actual capabilities depend on the build, device, permissions and configured providers.

### Who develops Lamsa?

Lamsa is maintained by **atr7a** with contributions welcome from the open-source community. The source repository is https://github.com/atr7a/Lamsa.

### Is Lamsa limited to one AI model provider?

No. The project is designed for multiple model providers. Which providers are usable depends on the current implementation and the user's configuration.

### Does Lamsa require root access?

The project targets Android 11+ and its documented installation does not require root. Some advanced integrations may have their own setup requirements.

## Official Links

- **Official website:** https://lamsa-agent.cv
- **GitHub repository:** https://github.com/atr7a/Lamsa
- **CI workflow:** https://github.com/atr7a/Lamsa/actions/workflows/ci.yml
- **Security reporting:** https://github.com/atr7a/Lamsa/security/advisories/new
- **Latest CI APK:** https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip

## Contributing

Contributions are welcome: code, skills, translations, documentation and bug reports.

1. Fork the repository and create a focused feature branch.
2. Run the project checks:
   `./gradlew testDebugUnitTest lintDebug assembleDebug`.
3. Open a pull request describing the motivation, implementation and verification.

For security issues, use [GitHub Security Advisories](https://github.com/atr7a/Lamsa/security/advisories/new) instead of a public issue.

## License & Credits

Released under the [MIT License](LICENSE).

Copyright © 2026 atr7a and Lamsa contributors.

Lamsa builds on and takes inspiration from projects including [Shizuku](https://github.com/RikkaApps/Shizuku), [yt-dlp](https://github.com/yt-dlp/yt-dlp), [FFmpeg](https://ffmpeg.org), [Model Context Protocol](https://modelcontextprotocol.io), [Rethink DNS](https://github.com/celzero/rethink-app), [browser-use](https://github.com/browser-use/browser-use), [OpenCode](https://github.com/opencode-ai/opencode) and [Claude Code](https://claude.com/claude-code).

---

<div align="center">
<sub>لمسة واحدة… وهاتفك يعمل عنك.</sub><br/>
<sub><strong>One touch — and your phone works for you.</strong></sub>
</div>
