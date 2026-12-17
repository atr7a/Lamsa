<div align="center">
  <img src="website/public/assets/brand/lamsa-logo.webp" alt="Lamsa Agent Logo" width="120" />
  <h1>Lamsa Agent (لمسة)</h1>
  <p><strong>Your open-source AI agent for Android.</strong><br/>
  Screen understanding, multi-step planning, MCP &amp; Composio connectors, and optional rootless Shizuku automation.</p>
  <p>
    <a href="https://www.lamsa-agent.cv/"><img src="https://img.shields.io/badge/Website-lamsa--agent.cv-7829E8?style=flat-square" alt="Website"/></a>
    <a href="https://www.lamsa-agent.cv/docs/"><img src="https://img.shields.io/badge/Docs-lamsa--agent.cv%2Fdocs-A855F7?style=flat-square" alt="Docs"/></a>
    <a href="https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-validation-apk.zip"><img src="https://img.shields.io/badge/Download-Debug%20APK-140E26?style=flat-square" alt="Download APK"/></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-7C3AED?style=flat-square" alt="MIT License"/></a>
  </p>
</div>

## Preview

<p align="center">
  <img src="website/public/assets/showcase/hero-v3.webp" alt="Lamsa Agent Showcase Banner" width="100%" />
</p>

<table>
  <tr>
    <th align="center" width="33%">Today &amp; Quick Actions</th>
    <th align="center" width="33%">Live Task Execution</th>
    <th align="center" width="33%">Control &amp; Permissions</th>
  </tr>
  <tr>
    <td align="center" width="33%"><img src="website/public/assets/showcase/screen-home-v3.webp" width="240" alt="Today &amp; Quick Actions" /></td>
    <td align="center" width="33%"><img src="website/public/assets/showcase/screen-task-v3.webp" width="240" alt="Live Task Execution" /></td>
    <td align="center" width="33%"><img src="website/public/assets/showcase/screen-device-control-v3.webp" width="240" alt="Control &amp; Permissions" /></td>
  </tr>
</table>

## Architecture

```text
1. UNDERSTAND  →  parse UI tree & intent
2. PLAN        →  read-only step graph
3. EXECUTE     →  MCP, Composio & optional Shizuku
4. VERIFY      →  validate final state
```

- **Plan & Build Modes:** Separate read-only analysis (`Plan`) from active execution (`Build`).
- **BYOK Multi-Provider AI:** OpenRouter, Google Gemini, OpenAI, Anthropic, or OpenAI-compatible APIs.
- **MCP & Composio:** Connect GitHub, Google Drive, Telegram, and custom toolkits.
- **Permission-Aware Control:** Optional rootless Shizuku integration with explicit confirmation gates.

## Build from Source

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew assembleDebug
```

## License

Released under the [MIT License](LICENSE). See [`docs/KNOWN_LIMITATIONS.md`](docs/KNOWN_LIMITATIONS.md) for current verification status.
