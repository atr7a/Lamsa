<div align="center">

<img src="docs/assets/lamsa-logo.svg" alt="لمسة — Lamsa" width="640" />

<br/><br/>

[![Download APK](https://img.shields.io/badge/تحميل_التطبيق-APK-8B5CF6?style=for-the-badge&logo=android&logoColor=white)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![CI Status](https://img.shields.io/badge/GitHub_Actions-CI-6366F1?style=for-the-badge&logo=githubactions&logoColor=white)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-C084FC?style=for-the-badge&logo=kotlin&logoColor=white)](#البناء-والتثبيت)
[![License: MIT](https://img.shields.io/badge/License-MIT-312852?style=for-the-badge)](LICENSE)

[العربية](README.md) · [English](README.en.md) · [نموذج الأمان](docs/SECURITY_MODEL_AR.md) · [خارطة الطريق](docs/ROADMAP_AR.md) · [حالة الترحيل](MIGRATION_STATE.md)

</div>

---

## ✨ ما هو تطبيق لمسة (Lamsa)؟

**لمسة (`com.lamsa.mobile`)** هو وكيل ذكاء اصطناعي أصيل لنظام Android مكتوب بالكامل بلغة **Kotlin + Jetpack Compose**، يعمل مباشرةً على هاتفك بدون حاسوب وبدون الاعتماد على تطبيقات خارجية. يجمع بين الدردشة متعددة النماذج، **التنفيذ الداخلي المباشر في خطوة واحدة قبل النقر على الشاشة**، و**10 أدوات مدمجة أصلية**، ومحرك إدراك بصري دقيق للألعاب والواجهات، بواجهة **Neon-Violet Dark Glass** مع زر ولوحة **التفكير الحي (Thinking Mode)**.

<div align="center">
  <img src="docs/assets/lamsa-palette.svg" alt="Lamsa Neon-Violet Dark Glass Palette" width="720" />
</div>

---

## ⚡ محرك القرار المباشر قبل النقر (`ExecutionDecisionRouter`)

1. **الأولوية 1 — التنفيذ الداخلي المباشر (خطوة واحدة بدون نقر):** استخدام الأدوات المدمجة وAndroid APIs مباشرةً لإدارة الراوتر `192.168.1.1`، مسح Wi-Fi، إدارة الملفات وZIP، قراءة/الرد على الإشعارات، الحافظة، الصوت/السطوع/الكشاف، والطقس الحي.
2. **الأولوية 2 — المسار الهجين:** قفز مباشر عبر `DirectIntentTool` ثم نقرة تأكيد واحدة فقط عند الحاجة.
3. **الأولوية 3 — الإدراك البصري (الملاذ الأخير):** `AccessibilityService`، وعند التعامل مع الألعاب أو Canvas أو WebView يتحوّل تلقائياً إلى `MlKitOcrEngine` + شبكة `0..1000` (`PixelGridOverlay`) + تكبير `2x` (`RegionZoomCropper`) + `GameInputEngine` + طبقة `Shizuku` الاختيارية.

---

## 🛠️ الأدوات العشر المدمجة بالكامل (Zero External Apps)

| # | الأيقونة | الأداة (`com.lamsa.agent.tools`) | الوظيفة المدمجة |
|---|---|---|---|
| 1 | 🌐 | `LanHttpTool.kt` | طلبات `GET`/`POST` للشبكة المحلية والراوتر (`192.168.1.1`) مع Basic/Cookie Auth وتحليل جداول/نماذج HTML بـ Jsoup وفحص Ping |
| 2 | 📶 | `WifiScannerTool.kt` | قراءة `SSID` و`Gateway IP` وقوة الإشارة (`dBm`) وتحليل ازدحام قنوات Wi-Fi (`1/6/11`) |
| 3 | 📁 | `FileWorkbenchExtensions.kt` | فك ضغط `ZIP` محمي من Zip-Slip، بحث `Regex`، وكشف الملفات المكررة بـ `SHA-256` |
| 4 | 🔔 | `NotificationBrainTool.kt` | تلخيص الإشعارات، استخراج رموز OTP تلقائياً (عربي/إنجليزي)، والرد المباشر عبر `RemoteInput` |
| 5 | 📋 | `ClipboardMemoryTool.kt` | قراءة وكتابة الحافظة مع سجل محلي اختياري وحجب تلقائي للأسرار وكلمات المرور |
| 6 | ⚡ | `DirectIntentTool.kt` | فتح التطبيقات، شاشات الإعدادات، الاتصال، SMS، الروابط، والمشاركة في خطوة واحدة |
| 7 | ⚙️ | `RoutineEngineTool.kt` | قواعد أتمتة بالعربية والإنجليزية + 4 أوضاع فورية (`نوم`، `تركيز`، `ألعاب`، `توفير طاقة`) |
| 8 | 📱 | `DeviceAndContextTool.kt` | التحكم بالصوت والسطوع والكشاف وعدم الإزعاج + الطقس الحي المجاني (`OpenMeteoWeatherProvider`) وسياق `<live_context>` |
| 9 | 👁️ | `FloatingVisionTool.kt` | قراءة وترجمة وشرح الشاشة عبر OCR وإحداثيات `0..1000` وتكبير `2x` |
| 10 | 🛡️ | `ShizukuPowerTool.kt` | طبقة `Shizuku` اختيارية مدمجة (بدون Root ولا Termux) مع تبديل تلقائي مع Accessibility |

---

## 🧠 المحرك المعرفي، النماذج، والشفافية

- **واجهة التفكير الحي (`ThinkingModePanel`):** زر تفكير مضيء ولوحة قابلة للطي تعرض خطوات تفكير النموذج والوكيل بالزمن الفعلي.
- **منصة النماذج (`ProviderCatalog` + `RoleBasedModelRouter`):** 13 قالباً جاهزاً (**OpenAI**, **Claude**, **Gemini**, **DeepSeek**, **Grok**, **OpenRouter**, **Groq**, **DashScope GUI-Owl-1.5**, **Zhipu AutoGLM-Phone-9B**, **HuggingFace**, **Ollama LAN**, **LM Studio LAN**, **On-Device GGUF**) مع توجيه حسب الدور وتبديل تلقائي عند الفشل (**Auto-Failover**).
- **المحرك متعدد الأدوار:** `TaskLedger` (حفظ الأرقام الخام بدون فقدان) + `PlannerAgent` + `VerifierCritic`.
- **الذاكرة والشفافية:** `CrossChatEpisodicStore` (استرجاع تلقائي + تصدير JSON + حذف جماعي + تصدير Audit JSONL)، `FloatingAgentHud` (إيقاف مؤقت/استئناف)، و`TrajectoryViewerScreen`.
- **اللغات:** الإنجليزية افتراضياً، والعربية (`RTL`) كلغة ثانوية اختيارية.

---

## 📦 البناء والتثبيت

المتطلبات: `JDK 17` وAndroid SDK (`compileSdk 37`، `minSdk 30`).

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

يُنتج ملف التثبيت في: `app/build/outputs/apk/debug/app-debug.apk` (ومتوفر أيضاً للتحميل المباشر من **GitHub Actions → Artifacts → `app-lamsa-apk`**).

---

## 📄 الرخصة

مرخّص بموجب رخصة **MIT**. جميع الإشعارات القانونية للمكونات مفتوحة المصدر محفوظة في [`NOTICE.md`](NOTICE.md) و[`LICENSE`](LICENSE).
