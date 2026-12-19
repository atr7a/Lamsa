<div align="center">
  <img src="website/public/assets/brand/lamsa-readme-hero.svg" alt="Lamsa Agent" width="760" />

  <p>
    <a href="https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk"><img src="https://img.shields.io/badge/Download-APK-7C3AED?style=flat-square&logo=android&logoColor=white" alt="Download APK" /></a>
    <a href="https://www.lamsa-agent.cv/"><img src="https://img.shields.io/badge/Website-lamsa--agent.cv-1A1231?style=flat-square" alt="Website" /></a>
    <a href="https://www.lamsa-agent.cv/en/docs/"><img src="https://img.shields.io/badge/Docs-EN%20%2F%20AR-1A1231?style=flat-square" alt="Documentation" /></a>
    <a href="https://github.com/atr7a/Lamsa/blob/main/LICENSE"><img src="https://img.shields.io/badge/License-MIT-0F0A22?style=flat-square" alt="MIT License" /></a>
    <img src="https://img.shields.io/badge/Android-11%2B%20(API%2030)-0F0A22?style=flat-square" alt="Android 11+" />
    <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-5B19BC?style=flat-square" alt="Kotlin and Jetpack Compose" />
  </p>

  <p>
    <a href="https://www.lamsa-agent.cv/">Arabic Site</a> ·
    <a href="https://www.lamsa-agent.cv/en/">English Site</a> ·
    <a href="https://www.lamsa-agent.cv/guides/">Guides</a> ·
    <a href="https://www.lamsa-agent.cv/en/docs/">Documentation</a> ·
    <a href="https://github.com/atr7a/Lamsa/releases/latest">Releases</a> ·
    <a href="#contact">Contact</a>
  </p>
</div>

<p align="center">
  <img src="website/public/assets/showcase/hero-v3.webp" alt="Lamsa Agent overview showcase" width="100%" />
</p>

**Lamsa Agent** (`com.lamsa.mobile`) is a native, open-source Android AI assistant, no-root phone automation agent, and mobile coding workspace built with Kotlin and Jetpack Compose. It pairs full Arabic RTL and English interfaces with user-configured AI providers (BYOK), optional Accessibility and Shizuku automation, and verified MCP tool connectors.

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
3. Optional: enable Android Accessibility (or Shizuku for elevated non-root actions) when you want screen inspection and guided UI automation.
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

## Documentation &amp; Guides

- **Arabic Website:** [lamsa-agent.cv](https://www.lamsa-agent.cv/)
- **English Website:** [lamsa-agent.cv/en](https://www.lamsa-agent.cv/en/)
- **Technical Docs:** [Arabic](https://www.lamsa-agent.cv/docs/) · [English](https://www.lamsa-agent.cv/en/docs/)
- **Technical Guides:** [Arabic Hub](https://www.lamsa-agent.cv/guides/) · [English Hub](https://www.lamsa-agent.cv/en/guides/)
- **AI-Readable Reference:** [llms.txt](https://www.lamsa-agent.cv/llms.txt) · [llms-full.txt](https://www.lamsa-agent.cv/llms-full.txt)
- **Repository Guides:** [CONTRIBUTING.md](CONTRIBUTING.md) · [SECURITY.md](SECURITY.md) · [CHANGELOG.md](CHANGELOG.md)

---

## Contact

Use the appropriate channel so your inquiry reaches the right place:

| Channel | Email | Purpose |
| --- | --- | --- |
| **Technical Support** | [support@lamsa-agent.cv](mailto:support@lamsa-agent.cv) | Installation help, Android permissions, Shizuku setup, BYOK providers, MCP connectors, and general bug reports. |
| **Security Vulnerability Reports** | [security@lamsa-agent.cv](mailto:security@lamsa-agent.cv) | Confidential disclosure of vulnerabilities, key exposure risks, or permission bypasses. Do not open public issues for security bugs. |
| **Business &amp; Partnerships** | [business@lamsa-agent.cv](mailto:business@lamsa-agent.cv) | Commercial collaborations, sponsorships, media inquiries, enterprise integrations, and partnership proposals. |

---

## License

Lamsa Agent is distributed under the [MIT License](LICENSE).
