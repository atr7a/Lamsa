<div align="center">
  <img src="website/public/assets/brand/lamsa-readme-hero.svg" alt="Lamsa Agent" width="100%" />

  <p><strong>Open-source AI phone agent, no-root Android automation &amp; coding workspace.</strong></p>

  <p>
    <a href="https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk"><img src="https://img.shields.io/badge/Download-APK-7C3AED?style=flat-square&logo=android&logoColor=white" alt="Download APK" /></a>
    <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.lamsa.mobile%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fatr7a%2FLamsa%22%2C%22author%22%3A%22atr7a%22%2C%22name%22%3A%22Lamsa%20Agent%22%7D"><img src="https://img.shields.io/badge/Obtainium-Auto--Update-7C3AED?style=flat-square" alt="Obtainium Auto-Update" /></a>
    <a href="https://www.lamsa-agent.cv/"><img src="https://img.shields.io/badge/Website-lamsa--agent.cv-8B5CF6?style=flat-square&logo=googlechrome&logoColor=white" alt="lamsa-agent.cv" /></a>
    <a href="https://github.com/atr7a/Lamsa/blob/main/LICENSE"><img src="https://img.shields.io/badge/License-MIT-0F0A22?style=flat-square" alt="MIT" /></a>
    <img src="https://img.shields.io/badge/Android-11%2B-0F0A22?style=flat-square" alt="Android 11+" />
    <img src="https://img.shields.io/badge/Kotlin-Compose-5B19BC?style=flat-square" alt="Kotlin and Jetpack Compose" />
  </p>
</div>

<p align="center">
  <img src="website/public/assets/showcase/hero-v3.webp" alt="Lamsa Agent overview showcase" width="100%" />
</p>

**Lamsa Agent** (`com.lamsa.mobile`) is a native Kotlin and Jetpack Compose app with Arabic RTL and English interfaces, BYOK multi-model support, optional Accessibility and Shizuku automation, and verified MCP connectors.

---

## Screenshots

<table>
  <tr>
    <td align="center" width="33%">
      <img src="website/public/assets/showcase/screen-home-v3.webp" alt="Lamsa Agent Home" width="100%" /><br />
      <sub><strong>Home &amp; Assistant</strong></sub>
    </td>
    <td align="center" width="33%">
      <img src="website/public/assets/showcase/screen-device-control-v3.webp" alt="Lamsa Agent Device Control" width="100%" /><br />
      <sub><strong>No-Root Device Control</strong></sub>
    </td>
    <td align="center" width="33%">
      <img src="website/public/assets/showcase/screen-task-v3.webp" alt="Lamsa Agent Tasks and Plan/Build" width="100%" /><br />
      <sub><strong>Tasks &amp; Plan / Build</strong></sub>
    </td>
  </tr>
</table>

---

## Quick Start

Connect your preferred AI provider and step straight into your device:

1. Download and install the official signed release: **[Lamsa.apk](https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk)** (Android 11+, `arm64-v8a`).
2. Add your API key (**BYOK**) in Settings — OpenRouter, Google Gemini, OpenAI, Anthropic, or any OpenAI-compatible endpoint.
3. Optional: enable Android Accessibility (or Shizuku for elevated non-root actions) for screen inspection and guided UI automation.
4. Choose **Plan** mode to analyze safely in read-only mode, or **Build** mode to execute supported local workspace and tool operations.

---

## Capabilities

- **AI Phone Agent &amp; Task Routing** — Lightweight multi-turn chat for quick questions, routing file, project, and action requests into dedicated workflows.
- **No-Root Phone Management** — Optional screen understanding and supported UI actions through Android Accessibility and optional Shizuku. Root is never required.
- **Plan &amp; Build Coding Workspaces** — Inspect and edit supported local workspace files, review planned steps before applying changes, and rely on local checkpoints for recovery.
- **Bring Your Own Key (BYOK)** — Connect directly to your chosen model provider or OpenAI-compatible endpoint using your own credentials.
- **MCP Connectors** — Configure external MCP servers and expose their tools only after connection initialization and tool discovery succeed. Catalog entries are setup recipes, not pre-connected services.
- **Bilingual by Design** — Full Arabic RTL and English interfaces with explicit system-level permission gates.

Capabilities depend on Android version, granted permissions, configured providers, and verified server connections.

---

## Installation &amp; Update Safety

- Always install updates from **[GitHub Releases](https://github.com/atr7a/Lamsa/releases/latest)**.
- Official APKs share the package ID `com.lamsa.mobile` and permanent release signing certificate to support in-place updates that preserve app data.
- Do **not** install CI/debug artifacts over an official release build.

### Build from Source

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

Debug builds are intended for development and testing only.

---

## Contact

- **Support:** [support@lamsa-agent.cv](mailto:support@lamsa-agent.cv)
- **Security:** [security@lamsa-agent.cv](mailto:security@lamsa-agent.cv)
- **Also on:** [DEV.to](https://dev.to/atr7a/i-built-lamsa-agent-an-open-source-ai-phone-agent-and-coding-workspace-for-android-no-root-2g5j) · [Hashnode](https://lamsa.hashnode.dev/) · [SourceForge](https://sourceforge.net/projects/lamsa-agent/)

<p align="center"><sub><a href="LICENSE">MIT License</a> · Copyright © 2026 Lamsa Contributors</sub></p>
