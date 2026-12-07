<div align="center">

# 📱 Lamsa · لمسة

**Independent, Local-First Android Personal AI Agent — Runs Directly on Your Phone Without a PC or ADB**

**وكيل ذكاء اصطناعي مستقل للهواتف بنظام أندرويد — يعمل مباشرة على هاتفك دون حاسوب أو ADB**

[![Platform](https://img.shields.io/badge/Android-API%2030%2B%20(compileSdk%2037)-3DDC84?logo=android&logoColor=white)](#installation--apk-download)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](#architecture--key-capabilities)
[![Security](https://img.shields.io/badge/Policy-Zero--Placebo%20%2B%20Deny--by--Default-0F172A)](#zero-placebo-security-model)
[![License](https://img.shields.io/badge/License-MIT-2563EB)](LICENSE)

*Default language: **English** · Secondary language: **Arabic (العربية — RTL)***

</div>

---

## ✨ What is Lamsa?

**Lamsa (لمسة)** is a sovereign, on-device Android personal AI agent built in Kotlin and Jetpack Compose (`com.lamsa.mobile`). It brings full multi-API reasoning, 6-level Android automation, a 610-server MCP ecosystem, encrypted Google Drive sync, GitHub-backed slash skills, and local workspace tooling directly to your phone—**no desktop bridge, no ADB cable, and no heavy `.gguf` weights bundled inside the APK**.

---

## 🚀 Architecture & Key Capabilities

| Pillar | What Lamsa Delivers |
| :--- | :--- |
| 🛡️ **Zero-Placebo + Deny-by-Default** | Every tool toggle in `SettingsStore` directly governs both model visibility (`ToolSpec` filtering) and runtime execution inside `ToolExecutor`, `SovereignLoop`, and `SovereignToolKitExecutor`. Disabled tools are hidden from the model and deterministically rejected with `BLOCKED_DISABLED`. |
| 🎯 **6-Level Smart Control Router** | Escalates automatically with post-action verification: **L1** Direct Intents / Deep Links → **L2** `AccessibilityNodeInfo` + `ACTION_CLICK` (clickable-ancestor climb & stale-node drop) → **L3** `GestureDescription` → **L4** Hybrid Vision (`Set-of-Mark 0..1000` + `AutoZoom 2x` + OCR) → **L5** Optional Shizuku (`SHIZUKU_POWER`-gated) → **L6** Web Automation Bridge. |
| 🧠 **Live Thinking & Multi-API Streaming** | Real `SSE` & `NDJSON` streaming with `ThinkingStreamParser` (`reasoning_content`, `thinking`, `<think>...</think>`), collapsible **`LiveThinkingTraceCard`** (live timer, streaming thought trace, real-time tool/MCP badges), and an instant **Stop** button that cancels the active OkHttp socket. |
| 🌐 **Cloud + LAN Models & Auto-Fallback** | Supports **OpenRouter**, **NVIDIA NIM**, **Groq**, **DeepSeek**, **Together**, **Mistral**, **Anthropic**, **Gemini**, and **LAN Ollama / LM Studio** (`/api/tags`, `num_ctx`, `keep_alive`). Includes live **Fetch Models**, **Test + Tools**, real `reasoning_effort`, `temperature`, `max_tokens`, and automatic `RuntimeModelFallback` on HTTP `429` / `5xx`. |
| 🔌 **610-Server MCP Catalog + Google Drive** | Curated catalog prioritizing zero-auth auto-enabled servers (`autoEnabled = true`, e.g., Open-Meteo Weather, Web Fetch, Context7, DeepWiki, Universal Documents), plus **Google Drive MCP** (`Lamsa Backups` folder management, file browsing, upload, and direct read). |
| 🔐 **AES-256-GCM Encrypted Backup & Sync** | Portable API Key Vault and workspace/settings sync encrypted via `AES-256-GCM` + `PBKDF2WithHmacSHA256` using your PIN/Passphrase to Google Drive (`Lamsa Backups`), GitHub Private Gist, or SAF streams. |
| 📄 **Universal Document Formats** | On-device read, create, and convert support for **PDF**, **DOCX**, **XLSX**, **CSV**, **JSON**, **Markdown**, **HTML**, **TXT**, and **ZIP** (with Zip-Slip protection). |
| 📎 **20/20/20 Multimodal & Path Escalation** | Attach up to **20 documents**, **20 images**, and **20 audio/video files** per message (adapted to active model capabilities), download media/files safely (`MediaDownloadTool`), and resolve restricted Android paths via `DIRECT_POSIX` → `SAF_DOCUMENT_TREE` → `MEDIA_STORE` → `SHIZUKU_BRIDGE`. |
| ⚡ **Interactive `/` Skills & GitHub Vault** | 100 curated GitHub skill repositories (starting with `anthropics/skills`), stored cleanly inside `.lamsa_internal/skills_vault`. Typing `/` turns skills into structured colored **Command Chips / Pills** with an `×` dismiss button. |
| 🛠️ **10 First-Party Sovereign Tools** | `LanHttpTool`, `WifiScannerTool`, `FileWorkbenchExtensions`, `NotificationBrainTool`, `ClipboardMemoryTool`, `DirectIntentTool`, `DeviceAndContextTool`, `RoutineEngineTool`, `OpenMeteoWeatherTool` (explicit lat/lon, no API key), and `ShizukuPowerTool`—all strictly deny-by-default. |

---

## 🔒 Zero-Placebo Security Model

1. **Untrusted Data Boundary:** Screen text, webpages, notifications, files, OCR output, and MCP responses are treated strictly as untrusted data—never elevated to user-authorized commands.
2. **Deterministic Policy Outside the LLM:** Model outputs cannot modify `SettingsStore`, grant capabilities, or disable confirmations.
3. **Secret Hygiene:** Passwords, PINs, OTPs, full card numbers, and private keys are never persisted in ordinary memory or sent in logs; portable backups require user PIN encryption (`AES-256-GCM`).
4. **No Bundled Model Bloat:** Lamsa stays lightweight by streaming from your chosen cloud API or LAN Ollama/LM Studio server—zero `.gguf` weights inside the APK.

---

## 📦 Installation & APK Download

### Option 1: Download Pre-Built APK from GitHub Actions
1. Open the **Actions** tab in `atro779/Lamsa`.
2. Select the latest successful **CI** workflow run on **`main`** (or download directly via [nightly.link `lamsa-debug-apk.zip`](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)).
3. Scroll down to the **Artifacts** section and download **`lamsa-debug-apk`** (`app-debug.apk`).
4. Transfer the APK to your Android phone (Android 11 / API 30+), enable installation from your browser/files app, and install **Lamsa**.

### Option 2: Build Locally with Gradle
Requires **JDK 21** and Android SDK (`compileSdk = 37`, `minSdk = 30`):

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

The built debug APK is generated at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

<div dir="rtl">

## 🌟 ما هو مشروع «لمسة» (Lamsa)؟

**لمسة (Lamsa)** هو وكيل ذكاء اصطناعي شخصي مستقل يعمل مباشرةً على هواتف **أندرويد** بلغة Kotlin وJetpack Compose (`com.lamsa.mobile`) **دون الحاجة إلى حاسوب أو كابل ADB**، وبحجم خفيف دون تضمين أوزان `.gguf` ثقيلة داخل الـ APK.

### 🧭 أبرز القدرات والمزايا
- **🛡️ صفر أزرار زينة (Zero-Placebo + Deny-by-Default):** كل مفتاح صلاحية في الإعدادات (`SettingsStore`) يتحكم فعلياً في ظهور الأداة للنموذج وفي السماح بتنفيذها داخل `ToolExecutor` و`SovereignLoop` و`SovereignToolKitExecutor`؛ والأداة المطفأة تُحجب وتُرفض صراحةً برمز `BLOCKED_DISABLED`.
- **🎯 موجّه التحكم والنقر الذكي (6 مستويات):** تصعيد تلقائي مع التحقق بعد كل خطوة: **1)** Intents والروابط العميقة ← **2)** `AccessibilityNodeInfo` مع الصعود للأب القابل للنقر وإسقاط العقد القديمة ← **3)** الإيماءات `GestureDescription` ← **4)** الرؤية الهجينة (`Set-of-Mark 0..1000` + `AutoZoom 2x` + OCR) ← **5)** Shizuku الاختياري المقيّد بالصلاحية ← **6)** أتمتة الويب.
- **🧠 البث الحي وبطاقة التفكير الفورية (`LiveThinkingTraceCard`):** فصل نص التفكير (`reasoning_content` / `thinking` / `<think>`) عبر بث `SSE` و`NDJSON` حقيقي، مع مؤقت زمني مباشر وشارات فورية للأدوات وخوادم MCP وزر إيقاف يقطع الاتصال فوراً.
- **🌐 تعدد مزودي API وخوادم LAN:** دعم **OpenRouter** و**NVIDIA NIM** و**Groq** و**DeepSeek** و**Together** و**Mistral** و**Anthropic** و**Gemini** وخوادم **Ollama / LM Studio** على الشبكة المحلية (`num_ctx`، `keep_alive`) مع جلب النماذج واختبار الاتصال وخيارات `reasoning_effort` و`temperature` و`max_tokens` و`RuntimeModelFallback` التلقائي عند `429 / 5xx`.
- **🔌 منظومة MCP (610 خادم/أداة) + Google Drive + التشفير:** أولوية للخوادم التي لا تتطلب تسجيل دخول، وربط مباشر مع **Google Drive** ومجلد `Lamsa Backups` مع نسخ ومزامنة مشفّرة بـ `AES-256-GCM` + `PBKDF2` عبر `PIN / Passphrase`.
- **📄 المستندات والمرفقات المتعددة والمسارات المقيّدة:** إنشاء وقراءة صيغ `PDF` و`DOCX` و`XLSX` و`CSV` و`JSON` و`Markdown` و`HTML` و`TXT` و`ZIP`، وإرفاق حتى **20 مستنداً + 20 صورة + 20 وسيطاً صوتياً/مرئياً**، مع تصعيد الوصول للمسارات المقيّدة (`DIRECT_POSIX` ← `SAF_DOCUMENT_TREE` ← `MEDIA_STORE` ← `SHIZUKU_BRIDGE`).
- **⚡ مهارات `/` الملوّنة وسجل GitHub:** فهرس 100 مصدر مهارات (بدءاً من `anthropics/skills`) تُحفظ في `.lamsa_internal/skills_vault` وتتحول عند كتابة `/` في المحادثة إلى شارات أوامر ملوّنة (`Command Chip`) مع زر `×`.

### 📥 تحميل حزمة `app-debug.apk`
1. افتح تبويب **Actions** في المستودع واختر آخر بناء ناجح لـ **CI** على فرع **`main`**.
2. نزّل الحزمة **`lamsa-debug-apk`** (`app-debug.apk`) من قسم **Artifacts** (أو عبر الرابط المباشر [lamsa-debug-apk.zip](https://nightly.link/atro779/Lamsa/workflows/ci/main/lamsa-debug-apk.zip)) وثبّتها على هاتفك (Android 11 فأحدث).
3. أو ابنِ الحزمة محلياً عبر الأمر: `./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain`.

</div>

---

## 📄 License

Lamsa is released under the **MIT License** — see [`LICENSE`](LICENSE) for the full two-sentence terms. The software is provided "as is", without warranty of any kind.
