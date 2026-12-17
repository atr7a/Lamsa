<div align="center">
  <img src="website/public/assets/brand/lamsa-logo.webp" alt="Lamsa Agent Logo" width="110" />
  <h1>Lamsa Agent (لمسة)</h1>
  <p><strong>Your open-source AI agent for Android.</strong><br/>
  Understands your screen, plans before acting, and connects to MCP, Composio, and optional Shizuku under your permission.</p>

  <p>
    <a href="https://www.lamsa-agent.cv/"><img src="https://img.shields.io/badge/Website-lamsa--agent.cv-7829E8?style=flat-square" alt="Website"/></a>
    <a href="https://www.lamsa-agent.cv/docs/"><img src="https://img.shields.io/badge/Docs-lamsa--agent.cv%2Fdocs-A855F7?style=flat-square" alt="Docs"/></a>
    <a href="https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip"><img src="https://img.shields.io/badge/Download-Debug%20APK-151025?style=flat-square" alt="Download APK"/></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-7C3AED?style=flat-square" alt="MIT License"/></a>
  </p>
</div>

---

## Screenshots

| Today & Quick Actions | Live Task Execution | Device Control & Permissions |
| :---: | :---: | :---: |
| <img src="website/public/assets/screen-home.webp" width="260" alt="Today workspace"/> | <img src="website/public/assets/screen-task.webp" width="260" alt="Live task"/> | <img src="website/public/assets/screen-device-control.webp" width="260" alt="Device control"/> |

## How It Works

```text
UNDERSTAND  →  PLAN  →  EXECUTE  →  VERIFY
(intent/UI)   (safe)   (MCP/app)   (real check)
```

- **Plan vs Build:** Separate read-only planning (`Plan`) from active execution (`Build`).
- **Multi-Provider AI (BYOK):** Configure OpenRouter, Google Gemini, OpenAI, or Anthropic.
- **MCP & Composio:** Connect GitHub, Telegram, Google Drive, and external toolkits.
- **Optional Shizuku:** Expand Android automation without root access.
- **Zero-Placebo Policy:** Unverified states are never faked — see [`docs/KNOWN_LIMITATIONS.md`](docs/KNOWN_LIMITATIONS.md).

## Install & Build

- **Direct APK (CI):** [Download latest Debug APK](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip) (app name: `Lamsa`, package: `com.lamsa.mobile`)
- **Build from source:**
  ```bash
  git clone https://github.com/atr7a/Lamsa.git
  cd Lamsa
  ./gradlew assembleDebug
  ```

## Documentation

- [Official Website (AR)](https://www.lamsa-agent.cv/) · [English Site](https://www.lamsa-agent.cv/en/)
- [Technical Docs Portal](https://www.lamsa-agent.cv/docs/)
- [Known Limitations](docs/KNOWN_LIMITATIONS.md)
- [Google Setup](docs/GOOGLE_SETUP.md)
- [Architecture Diagram](docs/media/architecture.svg)

## Contributing & License

Contributions are welcome — please read [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md).
Released under the [MIT License](LICENSE). Originally forked from [OpenPhoneUse](https://github.com/search?q=OpenPhoneUse).
