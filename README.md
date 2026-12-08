<div align="center">

# Lamsa · لمسة

<h3>The Sovereign, Local-First Android AI Agent & Mobile Coding Runtime</h3>

<sub>وكيل ذكاء اصطناعي شخصي مستقل لأندرويد — يعمل مباشرة على هاتفك دون حاسوب أو ADB، ويتحكم في الجهاز والملفات والشبكة نيابة عنك</sub>

<br />

[![Android API 30+](https://img.shields.io/badge/Android-API%2030%2B%20(compileSdk%2037)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#get-started)
[![Kotlin Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](#architecture)
[![Shizuku Ready](https://img.shields.io/badge/Shizuku-API%20v13.1-0EA5E9?style=for-the-badge&logo=gnubash&logoColor=white)](#6-level-control-router)
[![No-Root VPN](https://img.shields.io/badge/No--Root-VPN%20%2B%20Ad--Block-E11D48?style=for-the-badge&logo=shield&logoColor=white)](#no-root-vpn--ad-block)
[![MCP Ecosystem](https://img.shields.io/badge/MCP-34%20Curated%20Entries-2563EB?style=for-the-badge&logo=openapiinitiative&logoColor=white)](#mcp--encrypted-cloud-sync)
[![MIT License](https://img.shields.io/badge/License-MIT-0F172A?style=for-the-badge&logo=opensourceinitiative&logoColor=white)](LICENSE)

<br />

[![Download Latest APK](https://img.shields.io/badge/Download_APK-lamsa--debug--apk.zip-111827?style=for-the-badge&logo=githubactions&logoColor=38BDF8)](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)
[![CI Status](https://img.shields.io/github/actions/workflow/status/atro779/Lamsa/ci.yml?branch=main&style=for-the-badge&label=Build%20%26%20Tests)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)

</div>

---

## Table of Contents

- [Why Lamsa](#why-lamsa)
- [Architecture](#architecture)
- [Capability Map](#capability-map)
- [User Guide](#user-guide)
  - [First Run in 5 Minutes](#first-run-in-5-minutes)
  - [Everyday Scenarios](#everyday-scenarios)
  - [Advanced Scenarios (Power Users)](#advanced-scenarios-power-users)
  - [Example Prompts (Arabic & English)](#example-prompts-arabic--english)
- [Developer Guide](#developer-guide)
  - [Build From Source](#build-from-source)
  - [Project Layout](#project-layout)
  - [Adding a Tool Module](#adding-a-tool-module)
  - [Testing & Quality Gates](#testing--quality-gates)
- [No-Root VPN & Ad-Block](#no-root-vpn--ad-block)
- [6-Level Control Router](#6-level-control-router)
- [Security & Trust Model](#security--trust-model)
- [Get Started](#get-started)
- [License](#license)

---

## Why Lamsa

**Lamsa** (`com.lamsa.mobile`) turns an Android phone into a self-contained AI engineering workstation and autonomous personal operator — with **no desktop bridge, no ADB cable, and zero bloated `.gguf` weights**.

Built natively in Kotlin and Jetpack Compose, Lamsa combines **OpenCode / Claude Code / Codex-class developer tools**, a **6-level Android interaction controller** with official **Shizuku** integration, a **no-root DNS-filtering VPN with DoH and ad-blocking**, a **universal on-device file converter & archive engine**, **34-entry curated MCP directory**, **saved per-model profiles**, **sidebar projects & workspaces**, **distilled long-term memory & 100 skills**, and **AES-256-GCM encrypted Google Drive sync**.

One chat box. One phone. Code, files, device control, media and networking — all executed on-device.

## Architecture

```mermaid
flowchart TB
    Input["Chat · Voice · / Slash Command Chips · 20/20/20 Multimodal"]
    Brain["Multi-API Streaming Engine<br/>OpenRouter · Groq · DeepSeek · NVIDIA NIM · Claude · Gemini · LAN Ollama<br/>+ Saved Model Profiles (WP-6)"]
    Trace["LiveThinkingTraceCard + Doom-Loop Guard<br/>Real-Time Thought Stream · Timer · Tool Badges · Instant Socket Cancel"]
    Policy["Deterministic Zero-Placebo Policy Gate<br/>Three-Tier Permission Mode (WP-3) · Deny-by-Default · ConfirmPolicyGate"]
    Memory["Distilled Long-Term Memory + Skill Loader (WP-4)<br/>Jaccard conflict dedup · 6-skill prompt injection"]
    Runtime["On-Device Runtime (WP-8)<br/>installed_tools.json · media_index.json · bundled yt-dlp/ffmpeg"]

    Dev["Mobile Coding Suite<br/>Patch Edit · Regex Grep · Glob · Outline · Todo · WebFetch · Git · Projects (WP-7)"]
    Files["Universal Files & Media (WP-8/WP-9)<br/>convert_file · archive_tool · media download/cache · PDF/DOCX/XLSX/EPUB · images · zip/tar/gz"]
    Control["6-Level Android Interaction Controller (WP-10)<br/>Intents → Accessibility → Gestures → Vision → Shizuku → Web · App Inspector"]
    Network["No-Root DNS VPN (WP-10)<br/>DoH presets · Ad-block · Per-app bypass"]
    Cloud["Curated MCP Directory (WP-5)<br/>Remote HTTP · Local stdio bridge (mcp.json import)"]

    Input --> Brain
    Brain --> Trace
    Brain --> Memory
    Brain --> Policy
    Policy --> Dev
    Policy --> Files
    Policy --> Control
    Policy --> Network
    Policy --> Cloud
    Runtime --> Files
    Runtime --> Dev
```

Everything above runs inside the app sandbox. The only things that cross a system boundary are the capabilities the user explicitly granted in **Settings → Capabilities** — each is enforced by a deny-by-default `CapabilityAccessGate`.

## Capability Map

Lamsa's upgrade roadmap was delivered as ten work packages (WP-1 → WP-10). Each maps to concrete, testable features in the codebase:

| WP | Feature | What you get | Key entry points |
|----|---------|--------------|------------------|
| WP-1/2 | **Foundation** | Chat core, multi-provider streaming, coding suite, sandbox terminal, git engine | `AgentRunner`, `CodingAccess` |
| WP-3 | **Three-tier permissions** | `PermissionMode` (ask / sandbox / autonomy) wired through `ConfirmPolicyGate`, `SandboxTerminal` and `ToolExecutor`; bolt toggle in the composer; redesigned live thinking trace | `policy/PermissionMode.kt`, `core/ConfirmPolicyGate.kt` |
| WP-4 | **Memory & skills** | 32k-char memory budget, `MemoryDistiller` (Jaccard ≥ 0.5 conflict dedup), `SkillLoader` with `catalog()` and 6-skill prompt injection | `memory/MemoryDistiller.kt`, `skills/SkillLoader.kt` |
| WP-5 | **Real MCP bridge** | JSON-RPC over stdio (`StdioMcpBridge`) + loopback HTTP endpoints, `mcp.json` import in Connectors | `mcp/StdioMcpBridge.kt`, `integrations/McpConfigLoader.kt` |
| WP-6 | **Model profiles** | Save/switch named per-provider profiles (effort, temperature, max tokens, custom system prompt, own secret slot) | `models/ModelProfile.kt`, Settings → Saved model profiles |
| WP-7 | **Sidebar projects** | OpenCode-style projects: SAF-picked workspace folders, doc/link/repo sources, per-chat workspace binding, previous-chat browsing | `workspace/ProjectRegistry.kt`, Drawer → Projects |
| WP-8 | **On-device runtime** | `installed_tools.json` + `media_index.json` registries, bundled yt-dlp/ffmpeg recorded without spawning, PATH prepend for the sandbox terminal, download cache & resume-by-URL | `coding/OnDeviceRuntime.kt`, `tools/MediaDownloadTool.kt` |
| WP-9 | **Universal converter** | `convert_file` + `archive_tool`: PDF/DOCX/XLSX/CSV/EPUB/HTML/MD/TXT cross-conversion, image resize/compress to target KB, zip/tar/gz create & extract (zip-slip blocked, UTF-8/Arabic names), 7z/rar extract via binaries | `tools/UniversalConverterTool.kt` |
| WP-10 | **VPN + multi-method control** | No-root DNS-filtering VPN with DoH presets, ad-block sinkhole, per-app bypass; `inspect_app_activities` / `search_installed_apps`; Shizuku auto-recovery; WebView DOM-numbering automation bridge | `vpn/`, `tools/VpnControlTool.kt`, `tools/AppInspectorTool.kt`, `control/WebAutomationBridge.kt` |

## User Guide

### First Run in 5 Minutes

1. **Install** — Android 11+ (API 30+). Get the APK from [Releases/CI](#get-started).
2. **Add a brain** — Settings → API keys. Paste one key for any provider (OpenRouter, Groq, DeepSeek, NVIDIA NIM, Together, Mistral, Claude, Gemini, or a LAN Ollama/LM Studio endpoint). Keys are stored isolated per provider.
3. **Grant capabilities** — Settings → Capabilities. Everything is **off** by default; turn on only what you need (files, notifications, direct intents, VPN control…). When the permission mode is *Ask*, every sensitive tool run shows a confirmation card first.
4. **Talk** — Type or speak a task. The agent plans, picks tools, streams its thinking, and shows results as cards (files, media, terminal output, diffs).

### Everyday Scenarios

| You want | Say (Arabic) | Say (English) |
|----------|--------------|---------------|
| Convert a file | «حوّل ملف PDF إلى EPUB واحفظه في Download» | "Convert the PDF to EPUB and save it in Download" |
| Download media | «حمّل الأغنية من يوتيوب وحوّلها MP3» | "Download this YouTube song as MP3" |
| Block ads | «فعّل حجب الإعلانات على VPN وخلّي واتساب يمر خارجها» | "Enable VPN ad-blocking but keep WhatsApp outside it" |
| Open device things | «افتح إعدادات واي فاي» | "Open Wi-Fi settings" |
| Code on-device | «أنشئ مشروع Kotlin جديد في workspace وجرّب يبني» | "Create a new Kotlin project in the workspace and try building" |
| Organize files | «اكتشف الملفات المكررة في Download وأرشفها zip» | "Find duplicate files in Download and zip them" |

### Advanced Scenarios (Power Users)

- **Projects & workspaces (WP-7):** Drawer → **+ New Project**. Pick a SAF folder once; Lamsa persists it, groups the project's chats under it, and pins a "Go to folder" chip in Workspace. Add doc/link/repo sources so the agent always knows the context.
- **Saved model profiles (WP-6):** Settings → Saved model profiles. Store a "fast" profile (low temperature, small max tokens) and a "deep reasoning" profile (high effort, custom system prompt) for the same provider and switch in one tap. Each profile gets its own secret slot — switching never leaks keys.
- **Local MCP servers (WP-5):** Connectors → **Import mcp.json**. Stdio servers declared in your desktop config are bridged through `StdioMcpBridge` over loopback HTTP, so Android can talk to local tooling without root.
- **Autonomy mode (WP-3):** Settings → Permission mode → *Autonomy*. The agent runs whitelisted, sandboxed tools without per-action confirmations. Risky operations (delete, network push, VPN changes) still go through `ConfirmPolicyGate` risk checks.
- **Long-running memory (WP-4):** The agent keeps distilled facts (deduplicated at Jaccard ≥ 0.5) and injects the 6 most relevant skills into every prompt. Say «تذكّر أن مفاتيحي في المجلد السري» once — it persists.
- **Device inspection (WP-10):** Ask "which apps can open PDF links?" — the agent runs `search_installed_apps` then `inspect_app_activities` and reasons over exported activities and launch components before touching anything.

### Example Prompts (Arabic & English)

Copy-paste ready. These exercise multiple tools in one turn:

1. «حمّل الفيديو من الرابط التالي بحجم أقصى 250 ميقا، حوّله MP3، ثم أرشف الملفات في مجلد Music» — media download → ffmpeg convert → archive, all on-device.
2. «جهّز لي تقرير: اقرأ xlsx المبيعات، استخرج الأعمدة، أنشئ PDF ملخص بالعربي واحفظه في Documents» — WP-9 document engine end-to-end.
3. «افتح تطبيق واتساب وأرسل رسالة لأحمد: "وصلت للبيت"» — L1 intent → L2 accessibility fallback through the 6-level router.
4. «ابحث في مشروع Kotlin عن كل الدوال اللي تستخدم okhttp واعرض outline للكلاس» — WP-2 coding suite.
5. «شغّل VPN مع NextDNS، احجب doubleclick.net و googleadservices.com، وسمح لتطبيق البنك يمر مباشرة» — WP-10 VPN tools.
6. "Summarize https://example.com/docs into markdown and save it as docs/summary.md in my project workspace."
7. "What tools do you have?" — the agent lists its own capability catalog (skills + tool modules) with gating state.
8. "Compress screenshot.png to under 100 KB and convert it to WebP." — WP-9 image engine (binary-search quality).

## Developer Guide

### Build From Source

Requires **JDK 21** and Android SDK (`compileSdk = 37`, `minSdk = 30`):

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

Generated APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Memory-constrained machines:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain \
  -Dorg.gradle.jvmargs="-Xmx1792m -XX:MaxMetaspaceSize=512m" \
  -Dkotlin.daemon.jvm.options="-Xmx1408m" --max-workers=1
```

### Project Layout

```text
app/src/main/java/com/lamsa/agent/
├── app/          AppGraph singleton, AgentRunner, SettingsStore
├── core/         ToolModule/ToolResult contracts, ToolExecutor, ConfirmPolicyGate, AgentPrompt, MemoryModule
├── policy/       PermissionMode, CapabilityAccessGate (deny-by-default), risk rules
├── memory/       Memory store, MemoryDistiller (Jaccard dedup), MemoryRanker
├── skills/       SkillLoader + 100 bundled skill packs
├── mcp/          StdioMcpBridge (JSON-RPC over stdio → loopback HTTP)
├── models/       ModelProfile registry (tolerant JSON, per-profile secret slots)
├── workspace/    ProjectRegistry + ChatWorkspaceBindingStore (SAF-persisted)
├── coding/       Sandbox terminal, git engine, OnDeviceRuntime (installed_tools/media_index)
├── tools/        All tool modules (coding, files, media, VPN, app inspector, converters…)
├── vpn/          VpnConfigStore, DnsProxyEngine (wire-format), LamsaVpnService
├── control/      6-level router, Shizuku backend, WebAutomationBridge
└── ui/           Compose screens (chat, settings, connectors, workspace, coding)
```

### Adding a Tool Module

1. Implement `ToolModule` (`specs`, `offered`, `run(name, args, context): ToolResult`).
2. Gate it: accept a `CapabilityAccessGate` and check `gate.check(ToolCapability…)` / `ExtendedCapability…` in `offered` **and** in `run` — deny-by-default is enforced by convention and by review.
3. Keep the core logic free of Android imports where possible so it stays JVM-unit-testable (see `vpn/VpnConfigStore.kt` for the pattern).
4. Register it in `AndroidSovereignToolBridges.buildAllSovereignModules` with `context.applicationContext` and the shared gate.
5. Add a pure-JVM JUnit4 test under `app/src/test/java/com/lamsa/agent/…`.

### Testing & Quality Gates

- **Gate command:** `./gradlew testDebugUnitTest lintDebug assembleDebug` must pass with 0 failures before every merge to `main`.
- **Test style:** JUnit4 + `kotlinx-coroutines-test.runTest`, pure-JVM tests only (no Robolectric). SharedPreferences-backed stores are tested through in-memory fakes (see `workspace/ChatWorkspaceBindingTest.kt`).
- **Current state:** ~265 unit tests, APK ≈ 90.6 MB (within the 60–99 MB target envelope).

## No-Root VPN & Ad-Block

WP-10 ships a **DNS-only filtering VPN** — the same idea as personalDNSfilter/rethink, implemented natively:

- **TUN scope:** routes only its own DNS address (`10.111.222.3`), never general traffic. Every app's DNS queries land in `LamsaVpnService`.
- **DoH resolution:** forwards non-blocked queries over DNS-over-HTTPS (AdGuard, Cloudflare, NextDNS, Google, or any custom `https://` endpoint) via OkHttp.
- **Ad/tracker sinkhole:** ~45 built-in ad/tracking domains + a user blocklist, matched by suffix walk (`sub.ads.doubleclick.net` → blocked). Blocked queries get a synthetic A-record response pointing at `0.0.0.0`.
- **Per-app bypass:** `addDisallowedApplication` lets chosen packages (banking apps, VPN-incompatible apps) route outside the tunnel.
- **Agent tools (gated by `ExtendedCapability.AUTO_SYNC`):** `vpn_set_dns`, `vpn_adblock_toggle`, `vpn_app_bypass`, `vpn_status`, `vpn_toggle`.
- **Consent:** first enable shows Android's standard VPN consent dialog; revoking it automatically flips the stored config off.

Wire-format parsing (`DnsProxyEngine`) and configuration (`VpnConfigStore`) are pure JVM and fully unit-tested.

## 6-Level Control Router

```mermaid
flowchart LR
    L1["L1 · Direct Intents<br/>& Deep Links"] --> L2["L2 · Accessibility<br/>ACTION_CLICK + Ancestor Climb"]
    L2 --> L3["L3 · Gestures<br/>Bounds Dispatch"]
    L3 --> L4["L4 · Hybrid Vision<br/>Set-of-Mark + AutoZoom 2x + OCR"]
    L4 --> L5["L5 · Shizuku SDK<br/>Official API v13.1 Binder + auto-recovery"]
    L5 --> L6["L6 · Web Bridge<br/>DOM numbering & page automation"]
```

- **L1/L2 (WP-10 hardened):** `AppInspectorTool` reports launch activities, exported activities and package search so the agent plans intents with real package names instead of guesses.
- **L5:** `ShizukuBackend.recover()` diagnoses a dead Shizuku session (disabled / unbound / permission needed) and runs one recovery round automatically.
- **L6:** `WebAutomationBridge` numbers every visible interactable in a WebView (`data-lamsa-idx`, browser-use style), then clicks/types/reads through deterministic scripts with proper event dispatch for reactive frameworks.

## Security & Trust Model

- **Deny-by-default capabilities:** every tool module checks `CapabilityAccessGate` before offering or running anything. Turning a capability off removes it from the agent's toolset entirely — not just from execution.
- **Three-tier permission mode (WP-3):** *Ask* (confirm every sensitive action), *Sandbox* (run only inside sandboxed paths/terminals), *Autonomy* (whitelisted tools run unattended, risky ones still confirmed).
- **Risk confirmations:** destructive or high-blast-radius operations route through `ConfirmPolicyGate` regardless of mode.
- **Shizuku allowlist:** commands must match an exact/prefix allowlist (`input`, `dumpsys`, `pm list`, `settings get`, …); shell metacharacters (`;`, `&&`, `|`, `` ` ``, `$(`) are rejected outright.
- **VPN minimization:** the VPN is DNS-only and opt-in; disabling ad-block or revoking VPN consent leaves no residual routing.
- **Archive safety:** zip/tar extraction resolves every entry against the destination root and rejects path traversal (`zip-slip`).
- **Per-provider key isolation (WP-6 extends this):** API keys and model-profile secrets live in separate encrypted slots; one profile can never read another's key.

## Get Started

### Download Pre-Built APK

1. Download **[`lamsa-debug-apk.zip`](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)** (or open the **Actions** tab, select the latest green **CI** run on `main`, and download **`lamsa-debug-apk`**).
2. Extract `app-debug.apk` and install on Android 11+ (API 30 or higher).

### Build From Source

See [Developer Guide → Build From Source](#build-from-source).

## License

Lamsa is released under the **MIT License** — see [`LICENSE`](LICENSE) for the full two-sentence terms. The software is provided "as is", without warranty of any kind.
