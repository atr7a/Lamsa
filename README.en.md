<div align="center">

<img src="docs/assets/lamsa-logo.svg" alt="Lamsa — لمسة" width="640" />

<br/><br/>

[![Download APK](https://img.shields.io/badge/Download-APK-8B5CF6?style=for-the-badge&logo=android&logoColor=white)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![CI Status](https://img.shields.io/badge/GitHub_Actions-CI-6366F1?style=for-the-badge&logo=githubactions&logoColor=white)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-C084FC?style=for-the-badge&logo=kotlin&logoColor=white)](#build)
[![License: MIT](https://img.shields.io/badge/License-MIT-312852?style=for-the-badge)](LICENSE)

[العربية](README.md) · [English](README.en.md) · [Security Model](docs/SECURITY_MODEL_AR.md) · [Roadmap](docs/ROADMAP_AR.md) · [Migration State](MIGRATION_STATE.md)

</div>

---

## ✨ What is Lamsa?

**Lamsa (`com.lamsa.mobile`)** is an independent, on-device Android AI agent built with **Kotlin & Jetpack Compose** — designed to operate directly on your phone with **zero external app dependencies**. It combines multi-provider AI chat, a **Direct-First Execution Engine**, **10 built-in native Kotlin tools**, pixel-accurate visual grounding (`0..1000` grid + `2x` zoom), and a **Neon-Violet Dark Glass UI** with live **Thinking Mode** visibility.

<div align="center">
  <img src="docs/assets/lamsa-palette.svg" alt="Lamsa Neon-Violet Dark Glass Palette" width="720" />
</div>

---

## 🛠️ 10 Built-in Native Kotlin Tools (`com.lamsa.agent.tools`)

| # | Icon | Module | Built-in Capability |
|---|---|---|---|
| 1 | 🌐 | `LanHttpTool.kt` | Direct LAN/router `GET`/`POST` (`192.168.1.1`) with Basic/Cookie Auth, Jsoup HTML table/form parsing & TCP Ping |
| 2 | 📶 | `WifiScannerTool.kt` | SSID, Gateway IP, signal (`dBm`), and 2.4 GHz channel (`1/6/11`) congestion recommendations |
| 3 | 📁 | `FileWorkbenchExtensions.kt` | Zip-Slip-safe `extractZip`, recursive `searchRegex`, and streaming `SHA-256` duplicate detection |
| 4 | 🔔 | `NotificationBrainTool.kt` | Notification summaries, English/Arabic OTP extraction, and `RemoteInput` direct replies |
| 5 | 📋 | `ClipboardMemoryTool.kt` | Read/write clipboard with opt-in local history and automatic secret/OTP redaction |
| 6 | ⚡ | `DirectIntentTool.kt` | 1-step launch for apps, Android system settings, dial, SMS, URLs, and sharing |
| 7 | ⚙️ | `RoutineEngineTool.kt` | English/Arabic automation rules + 4 instant profiles (`Sleep`, `Focus`, `Gaming`, `Power Saver`) |
| 8 | 📱 | `DeviceAndContextTool.kt` | Volume, brightness, flashlight, DND, battery/storage + free `OpenMeteoWeatherProvider` (`<live_context>`) |
| 9 | 👁️ | `FloatingVisionTool.kt` | On-demand screen OCR, translation/explanation, `0..1000` `PixelGridOverlay`, `2x` `RegionZoomCropper`, `GameInputEngine` |
| 10 | 🛡️ | `ShizukuPowerTool.kt` | Optional built-in Shizuku backend (no Root, no Termux) with allowlist & automatic Accessibility fallback |

---

## 🧠 Cognitive Core, ModelHub & Transparency

- **Neon-Violet UI & Live Thinking (`LamsaNeonTheme`, `ThinkingModePanel`, `LamsaOnboardingScreen`, `LamsaSkillsHubScreen`):** Dedicated Thinking toggle button + collapsible real-time thought trace card above replies.
- **ModelHub (`ProviderCatalog` + `RoleBasedModelRouter`):** 13 ready presets (OpenAI, Claude, Gemini, DeepSeek, Grok, OpenRouter, Groq, DashScope `GUI-Owl-1.5`, Zhipu `AutoGLM-Phone-9B`, HuggingFace, Ollama/LM Studio LAN, On-Device GGUF) with role-based routing & Auto-Failover.
- **Multi-Agent Core:** `TaskLedger` (Zero-Loss Numeric Preservation), `PlannerAgent`, `VerifierCritic`, `ExecutionDecisionRouter`, `SovereignToolKit`.
- **Memory & HUD:** `CrossChatEpisodicStore` (Auto-Recall, JSON export, Bulk Delete, Audit JSONL), `FloatingAgentHud` (Pause/Resume), `TrajectoryViewerScreen`.
- **Localization:** English is the primary default; Arabic (`RTL`) is the optional secondary locale.

---

## 📦 Build

Requirements: `JDK 17` and Android SDK (`compileSdk 37`, `minSdk 30`).

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk` (also published in **GitHub Actions → Artifacts → `app-lamsa-apk`**).

---

## 📄 License

MIT License. Upstream attribution notices are preserved in [`NOTICE.md`](NOTICE.md) and [`LICENSE`](LICENSE).
