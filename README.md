<div align="center">
  <img src="website/public/assets/brand/lamsa-logo.webp" alt="Lamsa Agent" width="120" />
  <h1>Lamsa Agent</h1>
  <p><strong>Open-source AI agent for Android.</strong></p>
  <p>Screen understanding, multi-step plans, and tool execution on the phone — with your own model key.</p>
  <p>
    <a href="https://www.lamsa-agent.cv/"><img src="https://img.shields.io/badge/Website-lamsa--agent.cv-111111?style=flat-square" alt="Website" /></a>
    <a href="https://www.lamsa-agent.cv/docs/"><img src="https://img.shields.io/badge/Docs-lamsa--agent.cv%2Fdocs-111111?style=flat-square" alt="Docs" /></a>
    <a href="https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk"><img src="https://img.shields.io/badge/Download-Lamsa.apk-111111?style=flat-square" alt="Download APK" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-111111?style=flat-square" alt="MIT License" /></a>
    <img src="https://img.shields.io/badge/Platform-Android-111111?style=flat-square" alt="Android" />
    <img src="https://img.shields.io/badge/Language-Kotlin-111111?style=flat-square" alt="Kotlin" />
  </p>
</div>

Lamsa is an Android application (`com.lamsa.mobile`) that turns a written request into a checked sequence of actions. It reads the current interface, builds a plan, runs tools only after confirmation, then verifies the result.

No root is required. [Shizuku](https://shizuku.rikka.app/) is optional and used only for advanced automation the user explicitly allows.

## Preview

<p align="center">
  <img src="website/public/assets/showcase/hero-v3.webp" alt="Lamsa Agent on Android" width="100%" />
</p>

<table>
  <tr>
    <th align="center" width="33%">Today</th>
    <th align="center" width="33%">Task</th>
    <th align="center" width="33%">Control</th>
  </tr>
  <tr>
    <td align="center" width="33%"><img src="website/public/assets/showcase/screen-home-v3.webp" width="240" alt="Today and quick actions" /></td>
    <td align="center" width="33%"><img src="website/public/assets/showcase/screen-task-v3.webp" width="240" alt="Live task execution" /></td>
    <td align="center" width="33%"><img src="website/public/assets/showcase/screen-device-control-v3.webp" width="240" alt="Control and permissions" /></td>
  </tr>
</table>

## What it does

| Capability | Detail |
| --- | --- |
| Screen understanding | Reads the UI tree and the user's intent before acting. |
| Plan and Build | Plan is read-only. Build runs tools only after the plan is accepted. |
| Bring your own key | OpenRouter, Gemini, OpenAI, Anthropic, and any OpenAI-compatible endpoint. |
| Connectors | MCP and Composio toolkits, including GitHub, Drive, and custom servers. |
| Device control | Optional rootless Shizuku, gated by an explicit confirmation. |
| Stack | Kotlin, Jetpack Compose, Gradle. MIT license. |

## How a task runs

```text
UNDERSTAND  →  read the UI tree and the request
PLAN        →  read-only step graph
EXECUTE     →  MCP, Composio, or optional Shizuku
VERIFY      →  check the final state
```

Sensitive actions stay behind a confirmation. Keys stay on the device and go directly to the provider you choose.

## Install

Current public release: [Lamsa.apk](https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk).

Requirements: Android 11 (API 30) or newer, arm64-v8a, and a model API key.

Build from source:

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew assembleDebug
```

Official updates keep the package id `com.lamsa.mobile` and install over the previous release without clearing app data.

## Documentation

- Product site: [lamsa-agent.cv](https://www.lamsa-agent.cv/)
- Docs: [lamsa-agent.cv/docs](https://www.lamsa-agent.cv/docs/)
- Contributing: [CONTRIBUTING.md](CONTRIBUTING.md)
- Security reports: [SECURITY.md](SECURITY.md)

## Contributing

Issues and focused pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a change that touches permissions, signing, or persisted data.

## License

[MIT](LICENSE).
