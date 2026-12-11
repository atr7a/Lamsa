<div align="center">

# Lamsa Agent · لمسة

### An Open-Source AI Agent for Android

**Lamsa Agent is an AI agent for Android that turns natural-language instructions into permission-aware actions, workflows, and development tasks on your phone.**

[**Official Website · lamsa-agent.cv**](https://lamsa-agent.cv) · [GitHub Repository](https://github.com/atr7a/Lamsa)

*Your phone, driven by your own AI agent.*

[![Android 11+](https://img.shields.io/badge/Android-11%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/about/versions/11)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-UI-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![CI](https://img.shields.io/github/actions/workflow/status/atr7a/Lamsa/ci.yml?branch=main&style=for-the-badge&label=Build)](https://github.com/atr7a/Lamsa/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-MIT-111827?style=for-the-badge)](LICENSE)

[Overview](#-overview) · [Features](#-key-capabilities) · [Architecture](#-architecture) · [Installation](#-installation) · [Contributing](#-contributing)

</div>

---

## ✦ Overview

**Lamsa Agent** is an open-source, Android-first personal AI agent designed to bridge the gap between conversational AI and practical action on mobile devices.

Traditional AI chatbots mainly respond with text. Lamsa is built around a different idea: connect AI models to a structured set of tools and Android capabilities so users can ask for outcomes, not just answers.

The agent is designed to interpret a goal, plan an approach, select available tools, request permission or confirmation when needed, execute supported actions, and verify the result.

<div align="center">

**UNDERSTAND → PLAN → ACT → VERIFY → RESPOND**

</div>

Lamsa brings together AI assistance, Android automation, mobile development workflows, file operations, and extensible integrations in one application.

| Project detail | Information |
|---|---|
| Project | Lamsa Agent (لمسة) |
| Category | Open-source Android AI agent |
| Platform | Android 11 and newer |
| Application ID | `com.lamsa.mobile` |
| Primary language | Kotlin |
| UI framework | Jetpack Compose |
| Interface languages | Arabic (RTL) and English |
| Maintainer | [@atr7a](https://github.com/atr7a) |
| Official website | [lamsa-agent.cv](https://lamsa-agent.cv) |

## ✦ Key Capabilities

### AI agent workflows
- Natural-language task instructions.
- Planning and execution-oriented workflows.
- Tool selection and orchestration.
- Streaming responses and execution feedback.
- Result checking before reporting completion.

### Android interaction
- Device and app interaction through supported Android interfaces.
- Accessibility-based interaction pathways.
- Supported phone and system tools.
- Permission-aware operations and confirmation controls.

### AI providers and integrations
- Extensible architecture for AI model providers.
- Support for connecting model capabilities to external tools.
- MCP (Model Context Protocol) integration pathways.
- Configurable integrations, subject to implementation and provider availability.

### Mobile development workspace
- Browse and inspect project files.
- Edit source files and review changes.
- Work with supported terminal and build operations.
- Use supported Git-based workflows.

### Files, media, and context
- File browsing and supported file operations.
- Archive and media workflows.
- Project-scoped instructions and context.
- Voice- and camera-oriented assistant experiences where configured.

### Privacy and user control
- Android permission controls.
- Confirmation policies for consequential operations.
- Encrypted data handling in supported workflows.
- Optional advanced integrations with their own setup requirements.

> **Capability note:** Lamsa is actively developed. Available features can vary by application build, Android version, device, granted permissions, configured AI provider, and integration setup. A listed integration should not be assumed to work on every device or in every release.

## ✦ Architecture

Lamsa separates the agent experience from tool execution and Android-specific integrations. This makes it possible to evolve model providers, tools, and device capabilities without treating the application as a single chatbot interface.

### Agent execution loop

```mermaid
flowchart TD
    U["User goal<br/>Text · Voice · Camera"] --> A["Agent Runtime"]
    A --> P["Understand and Plan"]
    P --> G{"Permission / Policy Gate"}
    G -->|"Allowed"| T["Select and Execute Tool"]
    G -->|"Needs approval"| C["Ask User"]
    C -->|"Approved"| T
    C -->|"Denied"| R["Return safe result"]
    T --> D["Android APIs / Integrations"]
    D --> V["Verify execution result"]
    V --> A
    R --> F["Final response"]
    V --> F
```

### Technology stack

| Layer | Technologies |
|---|---|
| Android application | Kotlin, Android SDK |
| User interface | Jetpack Compose, Material 3 |
| Async execution | Kotlin Coroutines, Flow |
| Networking | OkHttp |
| Local preferences | Android DataStore |
| AI and tools | AI provider integrations, MCP |
| Vision utilities | ML Kit and OCR-related utilities |
| Device integration | Android AccessibilityService, Shizuku |
| Media | AndroidX Media3 and supported media integrations |
| Build system | Gradle |
| Continuous integration | GitHub Actions |

## ✦ Installation

### Requirements

- Android 11 (API 30) or newer.
- ARM64-compatible Android device.
- Internet access for cloud-based model providers.
- JDK 21 and Android SDK if building from source.

The standard installation does not require root access. Some optional integrations may have additional requirements.

### Download

<div align="center">

[![Download latest CI APK](https://img.shields.io/badge/Download-Latest%20CI%20APK-2563EB?style=for-the-badge&logo=android&logoColor=white)](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)

[Open GitHub Actions](https://github.com/atr7a/Lamsa/actions)

</div>

The CI download is a build artifact, not necessarily a stable production release. Download the archive, extract the APK, and install it on a compatible Android device. Android may ask you to allow installation from the source you used.

### Build from source

Clone the repository:

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
```

Run the project checks and build the debug APK:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### First launch

1. Install and open Lamsa.
2. Configure an AI provider supported by your build.
3. Set up any integrations you intend to use.
4. Review permission requests and grant only what is necessary.
5. Start with a simple task and verify the result before relying on more complex workflows.

## ✦ Frequently Asked Questions

### What is Lamsa Agent?

Lamsa Agent is an open-source AI agent for Android. It connects natural-language instructions with supported mobile tools and device capabilities, allowing users to work with their phones through AI-assisted workflows.

### How is it different from a regular AI chatbot?

A conventional chatbot primarily generates responses. Lamsa is designed to orchestrate tools and supported Android operations, with permission checks and execution feedback as part of the workflow.

### Does Lamsa require root?

No. The standard application targets Android 11 and newer and does not require root for installation. Certain optional integrations may have separate requirements.

### Can I use different AI models?

Lamsa is designed with an extensible provider approach. Actual provider availability depends on the current application implementation and your configuration.

### Is Lamsa open source?

Yes. The source code is available in this repository. Contributions, issue reports, documentation improvements, and security feedback are welcome.

## ✦ Official Links

| Resource | Link |
|---|---|
| Official website | [https://lamsa-agent.cv](https://lamsa-agent.cv) |
| Source code | [github.com/atr7a/Lamsa](https://github.com/atr7a/Lamsa) |
| Build status and artifacts | [GitHub Actions](https://github.com/atr7a/Lamsa/actions) |
| CI workflow | [ci.yml](https://github.com/atr7a/Lamsa/actions/workflows/ci.yml) |
| Security reporting | [GitHub Security Advisories](https://github.com/atr7a/Lamsa/security/advisories/new) |
| Latest CI APK | [Download artifact](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip) |

## ✦ Contributing

Lamsa is an evolving open-source project. Contributions are welcome across Android engineering, AI integrations, tool development, testing, accessibility, localization, and documentation.

1. Fork the repository.
2. Create a focused feature branch.
3. Make your changes and run the relevant checks.
4. Open a pull request explaining the motivation, implementation, and verification.

For security-sensitive reports, please use [GitHub Security Advisories](https://github.com/atr7a/Lamsa/security/advisories/new) rather than disclosing vulnerabilities in a public issue.

## ✦ License

Lamsa is distributed under the **MIT License**. See [LICENSE](LICENSE) for details.

---

<div align="center">

### Lamsa Agent · لمسة

**Beyond chatbots. Toward useful AI on your phone.**

[Website](https://lamsa-agent.cv) · [GitHub](https://github.com/atr7a/Lamsa)

<sub>Built with Kotlin and a vision for more capable, user-controlled mobile AI.</sub>

</div>
