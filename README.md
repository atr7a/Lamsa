<div align="center">
  <img src="website/public/assets/brand/lamsa-logo.webp" alt="Lamsa Agent logo" width="112" />
  <h1>Lamsa Agent</h1>
  <p><strong>An open-source AI assistant and coding agent for Android.</strong></p>
  <p>Understand a task, inspect the screen or workspace, and use only the tools and permissions you choose.</p>
  <p>
    <a href="https://deepwiki.com/atr7a/Lamsa"><img src="https://deepwiki.com/badge.svg" alt="Ask DeepWiki" /></a>
  </p>
  <p>
    <a href="https://www.lamsa-agent.cv/">Official website</a> ·
    <a href="https://www.lamsa-agent.cv/docs/">Documentation</a> ·
    <a href="https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk">Official release APK</a> ·
    <a href="LICENSE">MIT license</a>
  </p>
</div>

Lamsa (`com.lamsa.mobile`) is a native Android application built with Kotlin and Jetpack Compose. It combines conversational AI with optional, user-authorized work on Android screens, local workspaces, and connected tools. Lamsa supports Arabic RTL and English interfaces and runs on Android 11 (API 30) or later on `arm64-v8a` devices.

## What Lamsa does

- **Chat and task routing:** keep short conversations lightweight; route requests involving files, projects, or actions to the work flow.
- **Plan and Build:** review a read-oriented plan before moving to supported local or connected actions. Sensitive operations remain subject to permission and confirmation checks.
- **Android assistance:** use the Android Accessibility service for screen understanding and supported UI actions. Shizuku is optional; root is not required.
- **Coding workspaces:** inspect and edit supported project files, review workspace changes, and use local checkpoints for recoverable file operations.
- **Model choice:** connect a supported provider or OpenAI-compatible endpoint using your own account and credentials.
- **Connectors:** install and connect MCP servers as needed. A catalog entry is a recipe, not a live integration; server tools are available only after connection and tool discovery succeed. Native Google integrations are separate from remote MCP authentication.
- **Everyday tools:** use supported files, voice input, routines, local memory, and Android quick-entry surfaces where available.

Lamsa does not promise that every action works in every app or on every device. Results depend on Android version, granted permissions, provider availability, network access, and which connectors are actually connected.

## Privacy and control

Lamsa requests Android permissions when a feature needs them. Accessibility and Shizuku are optional and have separate system-level authorization. API requests are sent to the model provider you configure; review that provider's data practices before use. Do not treat catalog listings as proof that an external service is connected.

## Install and update

Download the official signed release from [GitHub Releases](https://github.com/atr7a/Lamsa/releases/latest) or use the permanent [latest APK URL](https://github.com/atr7a/Lamsa/releases/latest/download/Lamsa.apk).

Requirements: Android 11 or later, `arm64-v8a`, and access to a supported model provider. Do not install a CI/debug APK over an official release: Android requires an update to use the same signing certificate. A normal official update keeps the package id `com.lamsa.mobile` and is designed to preserve app data.

## Build from source

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

The debug APK is for development and testing. Official release builds are signed and published only through the repository's release workflow; signing keys must never be committed.

## Project links

- [Arabic product site](https://www.lamsa-agent.cv/)
- [English product site](https://www.lamsa-agent.cv/en/)
- [Technical documentation](https://www.lamsa-agent.cv/docs/)
- [AI-readable project overview](https://www.lamsa-agent.cv/llms.txt)
- [Detailed AI-readable reference](https://www.lamsa-agent.cv/llms-full.txt)
- [Contributing guide](CONTRIBUTING.md)
- [Security policy](SECURITY.md)

## Contributing

Focused issues and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) before changing permissions, authentication, signing, or persisted user data. Report security issues through [SECURITY.md](SECURITY.md), not a public issue.

## License

Lamsa is distributed under the [MIT License](LICENSE).
