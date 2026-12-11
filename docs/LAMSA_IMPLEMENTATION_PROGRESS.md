# Lamsa — سجل تنفيذ توجيه المتابعة (Master Continuation Implementation Directive)

> المصدر: `Lamsa_Master_Continuation_Implementation_Directive.txt` (903 سطر) + وثائق التدقيق الثلاث.
> القاعدة: لا تُكتب كلمة "منجز" إلا بدليل (اختبار/بناء/أمر)، وكل ما لم يُثبت يبقى بشاراته الصادقة.

---

## المرحلة الأولى — بيانات وحسابات

### 1) استعادة المحادثات من Drive (كانت K-9 / FIX-1: `conversationsJson` لا تُستورد أبداً)

**الحالة: IMPLEMENTED_AND_TESTED على JVM — جهاز حقيقي: DEVICE_TEST_REQUIRED**

ما نُفّذ (commit: انظر قسم Git):
- النسخ الاحتياطي صار يشمل **المحادثات برسائلها كاملة** (المعرّفات، الدور، النص، خطوات التشغيل، الطوابع الزمنية، سجلات المرفقات) بدل فهرس العناوين فقط.
- مخطط داخل الحزمة (`conversationsJson`) ارتقى إلى `schema: 2` مع **بقاء `formatVersion = 1` دون تغيير** (لم يُمَس المغلّف ولا التشفير ولا صيغة الحزمة):
  - نسخ قديمة (مخطط 1، فهرس فقط) تُستعاد كمحادثات بعناوينها **وتُذكر الصدق** في الرسالة ("تنسيق نسخة أقدم: العناوين فقط، لم تكن نصوص الرسائل محفوظة").
  - مخطط أحدث → تُرفض الاستعادة برسالة السبب الدقيقة، ولا يُطبَّق نصف شيء.
- `ChatRepository.importRestored(...)` — عقد جديد في المستودع:
  - تنفيذ SQLite **ذرّي داخل معاملة واحدة**: حفظ معرّفات المحادثات والرسائل الأصلية وترتيبها وطوابعها، تخطّي أي معرّف موجود محلياً (الاستعادة لا تحذف أو تستبدل أبداً بياناتك الحالية)، وتحديث `version` بعد النجاح فقط؛ أي فشل → تراجع كامل ولا شيء جزئي.
  - مؤشرات المرفقات: تُستعاد فقط إن كان ملفها موجوداً فعلاً على الهاتف (ملفات الوسائط ليست في النسخة)، والمحذوف يُعدّ ويُذكر؛ مرفقات النص تبقى كاملة.
- `DriveSyncCenter.restoreFromAppData / restoreLatest`: استدعاء الاستعادة الحقيقية + **تحقق قبل رسالة النجاح** — تُعاد قراءة أعداد المحادثات والرسائل من قاعدة البيانات نفسها وتُطبع في الرسالة.
- رسالة الاستعادة مكوّنة بدقة: مهارات (مكتوبة فعلياً) + محادثات/رسائل (مُتحقَّق منها) + مفاتيح المزوّدين (أُعيد تطبيقها إن وُجدت).

الملفات: `chat/ChatRepository.kt` (+`RestoredMessage`/`RestoredConversation`/`ImportReport` + تنفيذ افتراضي)، `chat/SqliteChatRepository.kt` (استعادة ذرّية)، `sync/ConversationBackup.kt` (جديد: ترميز/فكّ + توافق إصدارات)، `sync/DriveSyncCenter.kt`، `docs/GOOGLE_SETUP.md`.

الاختبارات (JVM، فعلية بأسمائها):
- `ConversationBackupTest` — 5/5 ناجحة: ترميز/فكّ كامل بكل الحقول؛ فكّ نسخة قديمة (فهرس فقط)؛ رفض مخطط أحدث/فاسد/بلا إصدار؛ ملخّص الاستعادة الصادق؛ تدوير JSON للمرفقات.
- `ChatImportTest` — 3/3 ناجحة: الاستعادة تعيد المحادثات والرسائل بترتيبها؛ تخطّي المحادثة الموجودة محلياً دون أي مساس بها؛ الإبلاغ الصادق عن فشل/فراغ.
- `GoogleAuthNativeTest` — 7/7 ناجحة (شاملة اختبارَي disconnect الجديدين أدناه).

ما يحتاج جهازاً (بروتوكول الاختبار العشري من التوجيه): دورة كاملة متعددة المحادثات → نسخ → مسح → تثبيت → نفس الحساب → استعادة → مقارنة الأعداد والمعرّفات → فتح محادثات قديمة (الجهاز فقط).

### 2) إصلاح "فصل Google" (كانت K-8 / FIX-2: علم `native` لا يُمسح → يبقى "متصل" زوراً)

**الحالة: IMPLEMENTED_AND_TESTED على JVM — دورة الجهاز: DEVICE_TEST_REQUIRED**

- السبب الجذري: `GoogleAuth.disconnect()` كان يمسح `tokens` و`email` فقط، بينما `GoogleConfig.connected = native || tokens != null` — فبعد الفصل يبقى `native = true` والواجهة تعرض "Connected · email" وكأن شيئاً لم يكن.
- الإصلاح: `disconnect()` يمسح `native = false` مع البقية ( GoogleAuth.kt). الواجهة تقرأ `connected` مباشرة، فبعد الفصل يظهر زر "Connect" فعلاً.
- دورة الحياة الكاملة: Connect→Auth→Connected→إعادة تفويض صامتة→انتهاء→Disconnect→Revoke→Reconnect — حالة الفصل وإعادة الاتصال مغطاتان باختبارين جديدين؛ مسار المكتب (desktop) لم يُمَس.
- الاختبارات: `GoogleAuthNativeTest."disconnect clears the native flag…"` و`"…a native disconnect followed by a reconnect works…"` — 2/2 ناجحة.

### 3) توقيع إصدار Release (كانت K-10: APK غير موقّع)

**الحالة: READY_IN_REPO — التنفيذ النهائي بيد المالك (البنية جاهزة بالكامل؛ لا أدّعي توقيعاً لم يحدث)**

- الموجود فعلاً على main: `app/build.gradle.kts` يقرأ `~/.lamsa/keystore.properties` أو متغيرات البيئة `RELEASE_STORE_FILE / RELEASE_STORE_PASSWORD / RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD`؛ و`release.yml` (يدوي workflow_dispatch): يفشل صريحاً إن غاب `RELEASE_KEYSTORE_BASE64` (لا مفاتيح مؤقتة، لا fallback)، فكّ base64 ثنائي الآمن، لا طباعة لأي سر، ثم `apksigner verify --print-certs` ويقارن SHA-256 مع متغير المستودع `LAMSA_RELEASE_CERT_SHA256` المستقل قبل إنشاء أي Draft release.
- أسماء الأسرار المطلوبة (خطوة يدوية للمالك، لم أستطع التحقق من وجودها — قراءة الأسرار تحتاج صلاحية admin وليست متاحة لـ CI token الخاص بي):
  `RELEASE_KEYSTORE_BASE64`، `RELEASE_STORE_PASSWORD`، `RELEASE_KEY_ALIAS` (`lamsa`)، `RELEASE_KEY_PASSWORD` + متغير المستودع `LAMSA_RELEASE_CERT_SHA256`.
- خطوات المالك موثقة حرفياً في `docs/GOOGLE_SETUP.md § Release signing` (Cloud Shell → GitHub، لا سر يظهر في محادثة أو سجل).
- مقارنة SHA-1 مع شهادة OAuth المسجلة (`3A:80:55:…`): **NOT TESTED** — يتطلب أول APK موقّع؛ الأمر: `apksigner verify --print-certs Lamsa.apk` ثم مطابقة SHA-1. لن يُقال "موقّع" قبل ذلك.
- CI العادي (`ci.yml`) يبني `app-release-unsigned.apk` ويحمّله باسمه الصادق — هذا مقصود: التوقيع فقط في `release.yml` بالأسرار.

### 4) حماية المفاتيح

**الحالة: PASS (من مراجعة الجلسة السابقة، بلا تغييرات)** — المفاتيح في Keystore AES-GCM عبر `SettingsStore.readSecret/writeSecret`؛ الأسرار لا تُسجَّل؛ مسح Git history السابق لم يجد أسراراً حقيقية. لم يُدوَّر أي مفتاح ولم يُغيَّر تنسيق النسخ الاحتياطي (المغلّف وتشفيره كما هما؛ ارتقاء `conversationsJson` داخلي بتوافق خلفي موثق أعلاه).

---

## بوابة البناء (الحارس)

- محلي (قبل الدفع): `testDebugUnitTest lintDebug assembleDebug` — **BUILD SUCCESSFUL**؛ **468 اختباراً، 0 إخفاقات، 0 أخطاء** (كان 458؛ +10 اختبارات جديدة لهذه المرحلة)؛ APK debug = 97,151,364 بايت (الحد 115 MB ✓).
- CI: يُرفع الرابط بعد الدفع، والنتيجة تُسجل هنا بعد اكتماله.

## ما ناقص / السبب / الاعتماديات

| البند | الحالة | السبب |
|---|---|---|
| استعادة كاملة على جهاز | DEVICE_TEST_REQUIRED | لا يوجد جهاز في هذه البيئة |
| دورة فصل/إعادة اتصال Google على جهاز | DEVICE_TEST_REQUIRED | تتطلب Play services وحساباً حقيقياً |
| أول APK موقّع + مطابقة SHA-1 | BLOCKED (مالك) | الأسرار تُضاف يدوياً إلى GitHub Actions Secrets، والشهادة تُقارن بعد أول توقيع |
| اختبارات instrumentation في CI | مؤجل | بند مستقل في backlog (FIX-7)؛ لا يمنع هذه المرحلة |

## المرحلة الثانية — المهارات/المزودون/الكتالوج/MCP/الأدوات

نتيجة الفحص الفعلي على main: معظم بنود هذه المرحلة **منفذة أصلاً ومُختبرة** من الحزم السابقة؛ نُفّذ ما كان ناقصاً فقط.

### ما وُجد منفذاً (بالأدلة)
| البند من التوجيه | الحالة | الدليل في الكود |
|---|---|---|
| تثبيت المهارات من رابط GitHub | منفذ ومختبر | `GitHubSkillSourceRegistry.installFromUserUrl/parseGitHubSkillUrl` + `GitHubSkillUrlParseTest` |
| استيراد من ملف الجهاز | منفذ | `importSkillFromFile` |
| سجل + تفعيل/تعطيل/حذف/تحديث/فحص قبل التثبيت/مهارة مخصصة | منفذ | `installSkill/inspectSkill/updateSkill/deleteSkill/createCustomSkill` + `SkillVault.manifest/setEnabled/remove` + `unsafeReason` (رفض المهارات غير الآمنة) |
| المزودون المتعددون دون استبدال | منفذ ومختبر | `ModelProfile/ModelProfiles` — ملف لكل مزود+موديل، المفتاح في خانة مشفرة مستقلة، `upsert` يحفظ الجميع؛ `ProviderCatalog` بـ13 مزوداً (سحابي/LAN/GGUF) |
| كتالوج نماذج بقيم مُتحققة فقط | منفذ | `BestModelResolver/BestModelCatalog` — يجلب قائمة /models من API الحقيقي؛ لا يُعرض نموذج إلا من رد فعلي (`rememberListedModels` يُغذّى من الاستجابة فقط)؛ فشل الجلب يُعرض كرسالة سبب لا كقائمة مختلقة |
| MCP: Streamable HTTP/SSE/قائمة أدوات/استدعاء | منفذ ومختبر | `McpClient` (init→tools/list→tools/call، SSE) + `McpDriveDocsCryptoSyncTest.streamableHttpClientSupportsStatelessPostOnlyServers` |
| MCP: اختبار قبل "Connected" | منفذ | `Connectors.verifyServer` + `verificationLabel` في `ConnectorsScreen` (زر Check again) |
| MCP: استيراد mcp.json | منفذ | `Connectors.importMcpConfig` + زر Import mcp.json |
| MCP: OAuth + تصنيف (hosted/recipe/native) | منفذ | `McpOAuth` + `MassiveMcpCatalog` (اختبار `curatedMcpCatalogContainsNativeToolsRemoteEndpointsAndRealOpenSourceRecipes`) |
| MCP: stdio محلي | منفذ بشرط | `StdioMcpBridge` — لا يعمل إلا إذا سمحت البيئة؛ البعيد هو الافتراضي |
| Terminal/Browser/Files مربوطة بعمليات حقيقية | منفذ (مراحل سابقة) | `AndroidSovereignToolBridges.buildAllSovereignModules` → أدوات حقيقية مسجلة في الوكيل |

### ما نُفّذ في هذا الالتزام (كان ناقصاً فعلاً)
- **FIX-5**: العدد الثابت "100" في الإعدادات استُبدل بعدد الكتالوج الحقيقي (`GitHubSkillSourceRegistry.search("").size`) + عدد المثبتة الفعلي، ببناء قطعي يعمل عربياً وإنجليزياً (`tr` بمطابقة تامة).
- **FIX-4**: حذف الصف القديم الكاذب "Google account connectors — Requires account consent" من "غير متاح على جهازك" (الميزة منفذة منذ `b2cb579`)؛ بقي Shizuku وحده وهو صادق.
- مفتاح عربي جديد: "built-in & GitHub skills" → "مهارة مدمجة ومن GitHub".

### ما ناقص في هذه المرحلة (بصدق)
- **واجهة كتالوج موحّدة** تجلب قوائم النماذج من كل المزودين في شاشة واحدة مع بحث/تصفية: PARTIAL — الأساس موجود (جلب حقيقي لكل مزود + حفظ المُتحقق فقط)، لكن لا توجد شاشة موحّدة متعددة المزودين؛ تُنفذ مع المرحلة 3/4 من إعادة تنظيم الإعدادات.
- تحديثات المهارات التلقائية (فحص إصدار دوري): التحديث اليدوي موجود (`updateSkill`)، الفحص الدوري غير موجود — يتطلب قراراً بشأن الخدمة الخلفية.
- عرض "آخر تنفيذ" لكل مهارة: التتبع موجود في TaskLedger، وربطه ببطاقة المهارة UI_ONLY حتى الآن.

## المرحلة الثالثة — المحادثة كمساحة عمل تفاعلية (جزء 1 منفّذ؛ العوالم المتخصصة تتبع)

### نُفّذ في هذا الالتزام (بأدلة واختبارات)
- **الروابط العارية قابلة للنقر في رسالتَي المستخدم والمساعد**:
  - محلل `Markdown` الجديد يكتشف أي `http(s)://…` حرة في النص (خارج روابط `[نص](رابط)` القائمة)، مع قصّ علامات الترقيم الختامية دون كسر روابط ويكيبيديا ذات الأقواس المتوازنة.
  - **http وhttps فقط**: `javascript:` و`file:` و`intent:` لا تتحول إلى روابط أبداً (اختبار يثبته).
  - فقاعة رسالة المستخدم صارت تعرض عبر نفس محلل Markdown — الروابط العارية فيها قابلة للنقر، والضغط الطويل للنسخ كما هو.
  - النقر يمر عبر `ChatLinks.openUrl`: متصفح المستخدم الافتراضي بـ ACTION_VIEW، بلا WebView، بلا متصفح مفروض.
- **المسارات المحلية مراجع تفاعلية** (`MdSpan.path`):
  - تُكتشف `/storage/emulated/0/…` و`/sdcard/…` ومسارات بيانات التطبيق الخاصة `/data/user/0/…`، والمعروضة داخل backticks تبقى monospace وتصبح قابلة للفتح.
  - **حماية كاملة**: أي مسار يضم `/Android/data/` لا يُحوَّل رابطاً (لا ادعاء وصول)، و`..` مرفوض، والدليل يجب أن يكون ملفاً (امتداد في آخر مقطع) لا مجلداً.
  - `ChatLinks.resolve` لا يقبل إلا المسارات داخل جذور التطبيق الحقيقية (filesDir + getExternalFilesDir) عبر canonical path؛ النقر يفتح عبر **FileProvider** (`{applicationId}.attachments` الحالي) مع FLAG_GRANT_READ_URI_PERMISSION فقط.
  - النتائج الصادقة: OPENED / **NOT_FOUND** ("لم يعد على هذا الهاتف") / **DENIED** ("أندرويد لا يسمح للمسة بقراءة هذا الموقع؛ افتحه من متصفح ملفاتك") / NO_VIEWER — تُعرض Toast حرفياً.
  - ملفات الوكيل المولّدة في `files/artifacts` و`files/workspaces` (جذور FileProvider القائمة أصلاً) صارت تُفتح من المحادثة مباشرة، وتُعاد فتحها من التاريخ لأن التحليل يعمل على نص الرسالة المحفوظ.
- الاختبارات: `ChatLinksTest` — **11/11 ناجحة** (روابط عارية بترقيمها، أقواس متوازنة، منع javascript/file/intent، مسارات، منع Android/data والـtraversal، backticks، resolve الآمن، رسائل النتائج).

### PARTIALLY_IMPLEMENTED في هذه المرحلة (يتبع في التزام لاحق)
- **عوالم Live Thinking المتخصصة** (Timeline بـ Run/Step ID، عرض طرفية بأوامر حقيقية + exit code، عرض متصفح، عرض MCP، عرض مهارات، عرض إجراءات أندرويد): الأساس الحقيقي موجود (`LiveThinkingTraceCard` + شارات أحداث فعلية بمدد حقيقية + TaskLedger + بطاقات ResultsCard بالمصادر)، لكن الشاشات المتخصصة المنفصلة لكل نطاق لم تُبنَ بعد.
- **بطاقات مرجع الملف المولّد** (اسم/نوع/حجم/معاينة/مشاركة): الجزء التفاعلي الأساسي (فتح من المسار + نسخ بالضغط الطويل) منفّذ أعلاه؛ بطاقة البيانات الوصفية الكاملة تتبع.

## المرحلة الرابعة — إعادة تنظيم الإعدادات (الجزء الأول المنفّذ)

### نُفّذ
- **حذف مداخل "نقاط الدخول السريعة" المطلوبة** من صفحة الهاتف في الإعدادات (commit هذا الالتزام):
  1. الزر العائم ("Floating button") — أُزيل مفتاحه من الإعدادات.
  2. بلاطة الإعدادات السريعة ("Quick Settings tile") — أُزيل صفها.
  3. زر إمكانية الوصول ("Accessibility button") — أُزيل صفه.
  4. قائمة تحديد النص ("Text selection menu") — أُزيل صفها (كان صف استرشادي بدون فعل أصلًا: `onClick = {}`).
- **المحركات باقية سليمة ولم تُمس**: `QuickButtonService` و`LamsaTileService` ومكوّن معالجة تحديد النص ما زالت مسجلة في `AndroidManifest.xml` وتعمل من واجهة النظام (البلاطة/زر الوصول/زر التراكب) — حُذفت الصفوف فقط كما طلب التوجيه.
- ما لم يُحذف لأنه ليس في قائمة التوجيه: "Digital assistant" (طلب دور المساعد) ومفتاح الكاميرا الحقيقي ("See now") والقدرات الموسّعة.
- **"Tap Now"**: غير موجود في كود هذا البناء إطلاقًا (بحث شامل) — ربما كان جزءًا من شاشة إعداد سابقة؛ لا شيء لحذفه، وهذا موثق بدل الادعاء.
- الاستيرادات غير المستخدمة أزيلت (ComponentName، LamsaTileService، QuickButtonService من SettingsScreen).

### ما ناقص من المرحلة الرابعة (يتبع)
- فصل الإعدادات الأساسية/المتقدمة/المطوّر ودمج المكرر — يحتاج تمريرة تصميم على الصفحات الست الحالية (حالياً: MEMORY/PHONE/APPEARANCE/NOTIFY/CONNECTORS/…) دون كسر أي محرك.
- إعادة تنظيم "Power capabilities" في مجموعات مفهومة.

## المراحل التالية (التسلسل من التوجيه)

5: مساحات المشاريع والذاكرة واختبارات التكامل.

### المرحلة 4 — الجزء 2: القدرات الموسّعة في مجموعات + فصل متقدم (2026-12-11، التزام 4509440 وبعده)

**المطلوب من التوجيه**: إعادة تنظيم "Power capabilities" في مجموعات مفهومة، دمج المكررات، فصل الأساسي/المتقدم/المطور.

**ما نُفّذ:**
- نقل قسم "Power capabilities" كاملاً من صفحة "التحكم بالهاتف" إلى صفحة "Advanced" — هذه إعدادات متقدمة وليست أساسية؛ صفحة الهاتف تبقى لضوابط الاستخدام اليومي فقط.
- تجميع القدرات الست في ثلاث مجموعات مفهومة عبر `WorkingCapabilitiesModel.GROUPS` (بيانات نقية قابلة للاختبار JVM):
  - "Cloud & sync": Google Drive MCP + Encrypted Auto-Sync.
  - "Content & documents": Universal Documents + Media & URL Downloader.
  - "Network": Live Weather (Open-Meteo) + DNS VPN.
- المنطق السابق محفوظ بالكامل: مسبار التوفر (خدمات Google Play لقدرة Drive)، الإخفاء الصادق مع الأسباب في `hiddenCapabilities()`، ولا تغيير في مفاتيح التفضيلات ولا في `CapabilityAccessGate`.
- إصلاح خطأ بصري: `first = true` مكرر في مجموعتَي "Autonomy and tools" (كان على ValueRow الأول وSwitchRow الثاني معاً).
- تحديث كلمات بحث Settings Hub لصفحة Advanced لتشمل "power capabilities".
- ملفات متغيرة: `WorkingCapabilitiesModel.kt` (+CapabilityGroup +GROUPS +groupedToggles)، `SettingsScreen.kt` (نقل + تجميع + إصلاح first)، اختبار جديد `WorkingCapabilitiesGroupingTest.kt` (8 اختبارات: تغطية كل قدرة مرة واحدة بالضبط، عضوية كل مجموعة، إخفاء قدرة يُستبعد ويُبلَّغ، مجموعة كل أعضائها مخفيون لا تظهر، مرور حالة userEnabled).

**ما لم يُنفّذ بعد من المرحلة 4 (بصدق):**
- دمج الإعدادات المكررة: لم يُعثر في التدقيق على مكررات فعلية في الكود الحالي بعد إزالة الصف الراكد (FIX-4 في الجزء 1 من المرحلة 2). إن ظهر مكرر أثناء التمرير التصميمي سيُدمج ويوثَّق.
- فصل "المطور" كصفحة/قسم مستقل: الحالي يجمع المتقدم والمطور في صفحة Advanced واحدة (استقلالية الأدوات + القدرات + Shizuku). لم تُنشأ صفحة سابعة لتجنب تضخم التنقل دون طلب وظيفي واضح؛ سُجل كقرار تصميم.

### المرحلة 3 — الجزء 2: بطاقة بيانات الملفات المولَّدة من الوكيل (2026-12-11)

**المطلوب**: الملفات التي يولّدها الوكيل تصبح مراجع تفاعلية ببطاقة بيانات: الاسم/النوع/الحجم/معاينة/مشاركة/نسخ-المسار (فوق الفتح والنسخ الحاليين).

**ما نُفّذ:**
- `Markdown.extractPaths(text)`: يستخرج كل المسارات المحلية من إجابة المساعد (فقرات، عناوين، قوائم، اقتباسات، خلايا جداول — لا من كتل الأكواد) بترتيب الظهور ودون تكرار.
- صف شرائح ملفات تحت إجابة المساعد (`FileChipRow`): شريحة لكل مسار (حتى 4)، النقر يفتح البطاقة.
- بطاقة البيانات `FileMetaSheet`: الاسم الحقيقي + MIME + حجم مقروء (humanSize B/KB/MB) + معاينة لأول 12 سطراً للملفات النصية فقط (لا معاينة وهمية للثنائية) + أزرار: فتح (نفس مسار openPath)، مشاركة (ACTION_SEND عبر FileProvider بقراءة فقط)، نسخ المسار، إغلاق.
- `ChatLinks.fileMeta()`: بيانات حقيقية من الملف نفسه؛ null للمسار المفقود أو خارج الجذور أو غير المقروء — ردّ صادق (رسالة NOT_FOUND أو DENIED حسب الحالة) بلا بطاقة وهمية.
- `ChatLinks.sharePath()`: مشاركة بقراءة فقط عبر `{applicationId}.attachments`، فشل صادق مثل openPath.
- ملفات متغيرة: `Markdown.kt` (+extractPaths)، `ChatLinks.kt` (+FileMeta +fileMeta ×2 +humanSize +sharePath)، `FileMetaCard.kt` (جديد)، `MessageList.kt` (ربط الشرائح والبطاقة برسالة المساعد)، `ArabicStrings.kt` (+مشاركة/نسخ المسار/تم نسخ المسار).
- اختبارات: +5 في `ChatLinksTest` (استخراج المسارات بالترتيب والتكرار والاستبعاد المتعمد لـ /Android/data/، القوائم والاقتباسات وليس الأكواد، بيانات حقيقية لملف نصي، بلا معاينة للثنائية وnull للمفقود/خارج الجذور، تنسيق الحجم) — 16/16 في الملف.

**الحالة**: IMPLEMENTED_AND_TESTED (JVM). بند الجهاز: فتح/مشاركة فعلية من الهاتف = DEVICE_TEST_REQUIRED.

### المرحلة 3 — الجزء 3: لوحات التفكير الحي التخصصية (2026-12-11)

**المطلوب**: لوحات Timeline/Terminal/Browser/MCP/Skills/Android Actions فوق أثر التفكير الحي — الأخضر فقط من نجاح حقيقي.

**ما نُفّذ:**
- `LiveDomains.kt` (نقي، قابل للاختبار JVM): تصنيف استدعاءات الأدوات الحقيقية (82 أداة مسجلة) إلى لوحات: Terminal (terminal_run، shizuku_exec، git_*، artifact_build_zip، task_queue_update، workspace_*)، Browser & search (web_search، code_web_fetch_markdown)، Files (file_info، list_dir، search_files، mkdir، copy/move/rename/trash)، MCP (أي مصدر يبدأ بـ "MCP")، Skills (أسماء تحوي skill)، Android actions (البقية). استدعاءات إدارة التشغيل (finish/ask_user/hand_to_user/report/show_card/batch/wait) لا تنتمي لأي لوحة.
- `LiveDomainsPanel.kt`: تبويبات اللوحات داخل بطاقة التفكير الحي — Timeline دائماً (سجل الخطوات + وقت بدء التشغيل الحقيقي HH:mm:ss معزول LTR)، ولوحة تظهر فقط إذا كان لها نشاط حقيقي (لا لوحات فارغة مزيفة). كل حدث: نقطة لون صادقة (أزرق=يعمل، أخضر=نجح، برتقالي=محجوب، أحمر=فشل) + اسم الأداة + أول سطر من الناتج الحقيقي + المدة.
- `finalEvents()`: يدمج حدثي RUNNING والنهائي لكل استدعاء (آخرها يفوز) ويرتّبها زمنياً — لا ازدواج.
- الربط في `LiveThinkingTraceCard` أسفل شرائح الأدوات — نفس تدفق الأحداث الحقيقي (LiveToolBadgeEvent)، لا مصدر بيانات ثانٍ.
- ما لم يُنفّذ (بصدق): عرض stdout/stderr/cwd الكامل للأوامر الطويلة و"إلغاء أمر جارٍ" من اللوحة يتطلب تمرير تدفق الناتج عبر AgentLoop إلى الحالة الحية — سُجل كعمل مرحلة 5 مع تكامل Project Workspaces. عرض Skills الحقيقي ينتظر وجود أداة مهارة مسجلة (اللوحة تظهر فقط عند وجود نشاط).
- اختبارات: `LiveDomainsTest` (9): تصنيف كل عائلة، أولوية MCP، استثناء إدارة التشغيل، دمج أحداث الاستدعاء الواحد، اللوحات الظاهرة، Timeline وحدها عند لا نشاط، حفظ حالة BLOCKED/FAILED.

### المرحلة 5 — الحزمة 1: نواة مساحات العمل والذاكرة المُسنَدة للمشروع (2026-12-11)

**المطلوب**: Project Workspaces — مساحة عمل لكل مشروع بوصف وتعليمات دائمة وملفات وذاكرة خاصة، دون خلط ذاكرات المشاريع مع ذاكرة المستخدم العامة، واختبارات تكامل.

**ما نُفِّذ (الحزمة 1):**
- ترقية مخطط قاعدة البيانات إلى v10 (`ChatDbSchema.kt`): عمود `memories.workspace_id INTEGER` (NULL = ذاكرة عامة، non-null = ذاكرة مشروع) + فهرس `idx_memories_workspace`، مضاف في `create` و`steps[10]` معاً — الترقية من v9 تحفظ كل الصفوف القائمة بـ NULL.
- `Memory` / `NewMemory` / `restore()` (`Memory.kt`): حقل `workspaceId: String? = null` جديد في نهاية القوائم مع قيمة افتراضية — كل مواقع الاستدعاء السبعة متوافقة بلا تغيير.
- `SqliteMemoryStore.kt`: قراءة/كتابة `workspace_id`، و**إزالة التكرار أصبحت حسب النطاق**: نفس النص مسموح مرة كذاكرة عامة ومرة كذاكرة كل مشروع (`WHERE lower(text) = lower(?) AND workspace_id IS ?`).
- `WorkspaceRegistry.kt` (جديد، حزمة `com.lamsa.agent.workspace`): سجل مساحات العمل على القرص تحت `filesDir/workspaces` — مجلد لكل مساحة يضم `project.json` (كتابة ذرّية temp+rename) ومجلد `files/` المعزول. إنشاء/سرد (الأحدث تحديثاً، تُتخطى الملفات التالفة بصمت صادق)/قراءة/تعديل (رفض الاسم الفارغ)/حذف (متكرر، مع تحقق أن المجلد المُحلول ابن مباشر للجذر — لا خروج بالتجاوز `../`)/`filesDir`/`count`. الدوال كلها java.io خالص فقابلة للاختبار JVM.
- `WorkspaceRegistry.scopedMemories()` (companion، نقي): بلا مساحة نشطة → الذاكرات العامة فقط؛ بمساحة نشطة → العامة + ذاكرات تلك المساحة حصراً — لا تسريب بين المشاريع.
- ربط `AppGraph`: `workspaces = WorkspaceRegistry(File(app.filesDir, "workspaces"))` بجانب `memories`.
- ملاحظة توافق: حزمة `workspace` تضم ملفات سابقة من عمل الشريط الجانبي (`ProjectRegistry`/`ChatWorkspaceBindingStore`/`PosixWorkspaceManager`/`SafGitSync`) — مجال مختلف (ربط مجلدات SAF للمحادثات) ولا تعارض تسمية مع `WorkspaceRegistry`.

**الاختبارات (14 جديد، كلها تمر):**
- `WorkspaceRegistryTest` (10): إنشاء يكتب metadata حقيقية + مجلد files، رفض الاسم الفارغ، السرد مرتب بالأحدث، التعديل يثبّت id ويرفع updatedAt، رفض تعديل باسم فارغ دون مسخ الاسم القديم، الحذف يزيل المجلد كله ولا يتجاوز الجذر، رفض معرفات التجاوز، تخطي JSON التالف، المجهول → null، `scopedMemories` في الحالات الثلاث (عام/مساحة a/مساحة b).
- `ChatDbSchemaV10Test` (4، JDBC sqlite حقيقي): تثبيت جديد عند v10 فيه العمود، ترقية v9→v10 تحفظ الصفوف القديمة بـ NULL، ذاكرة مشروع بنطاقها وإزالة التكرار لكل نطاق، اكتمال خريطة الترقيات 1→VERSION ورفض ما بعد VERSION.

**الحالة الصادقة:**
- المخطط v10 + السجل + النطاق + الربط في AppGraph: **IMPLEMENTED_AND_TESTED** (JVM).
- لم يُنفَّذ بعد (الحزمة 2، مسجَّل بصدق): واجهة إنشاء/اختيار مساحة العمل، حالة المساحة النشطة، حقن تعليمات المشروع في سياق الوكيل، كتابة MemoryModule بـ workspaceId، تضييق نتائج `MemoryStore.search` في مسار الاسترجاع عبر `scopedMemories`، وربط المحادثات بمساحة عمل. حتى تُنفَّذ هذه: **IMPLEMENTED_NOT_INTEGRATED** على مستوى الاستخدام النهائي.
- اختبارات التكامل الكاملة (مساحة + ذاكرة + محادثة): الحزمة 3.

### المرحلة 5 — الحزمة 2: ربط الواجهة والوكيل + الحزمة 3: اختبارات التكامل (2026-12-11)

**ما نُفِّذ (الحزمة 2 — الربط الفعلي):**
- `SettingsStore`: `activeWorkspaceId: Flow<String?>` + `setActiveWorkspaceId()` (مفتاح `active_workspace`؛ null = لا مساحة نشطة).
- واجهة مساحات العمل في Settings → Advanced: قسم "Project workspaces" — صف "New workspace" (+)، سرد المساحات مع قيمة صادقة (نشطة/متوقفة)، حوار إنشاء (الاسم إلزامي — رسالة خطأ صادقة)، حوار تعديل (الاسم/الوصف/التعليمات الدائمة + Use للتنشيط + Delete بحذف التنشيط تلقائياً إن كانت نشطة). كل العمليات على السجل الحقيقي على القرص.
- `AgentRunner`: يقرأ المساحة النشطة في بداية كل تشغيل؛ فشل القراءة يتراجع إلى الذاكرة العامة (لا مساحة خاطئة أبداً):
  - مرشّحات `memories.candidates` تمر عبر `scopedMemories` (عام + مساحة نشطة حصراً).
  - تعليمات المساحة الدائمة تُضاف إلى instructions عبر `WorkspaceRegistry.promptBlock` (يتغير فقط عند تبديل/تعديل المساحة — ملاحظة prompt-cache محفوظة في التعليق).
  - `policy.access(..., workspaceId = ...)` يمرر النطاق للوحدات.
- `RunMemoryPolicy.access`: بارامتر `workspaceId` يمرر إلى `MemoryAccess`.
- `MemoryAccess`/`MemoryModule`: `remember` يكتب ذاكرات بنطاق المساحة النشطة (حقل workspaceId في NewMemory)، `recall` يرشّح عبر `scopedMemories`، وتعارض التحديث (WP-4) لا يلمس أبداً ذاكرة مشروع آخر (فلتر نفس النطاق).
- `WorkspaceRegistry.promptBlock` (نقي): "Active project workspace: <name>. About: <desc>. Standing instructions..." — null حين لا يوجد ما يُضاف (لا كتلة فارغة مزيفة).
- مفاتيح i18n: +13 مفتاحاً في ArabicStrings (مساحات العمل/نشطة/متوقفة/إنشاء/حذف/حفظ/استخدام...).

**ما نُفِّذ (الحزمة 3 — اختبارات التكامل):**
- `WorkspaceMemoryIntegrationTest` (4): promptBlock يحمل الاسم/الوصف/التعليمات ويكون null للاسم الفارغ ويحذف الأقسام الفارغة؛ السلسلة الكاملة: سجل حقيقي على قرص + صفوف ذاكرة في SQLite حقيقي (JDBC عبر ChatDbSchema.create) + scopedMemories — بلا مساحة نشطة = العام فقط، Alpha نشطة = عام+Alpha (لا Beta أبداً)، Beta نشطة = عام+Beta؛ دورة الحياة: files معزولة تحت مجلد المساحة، تعديل التعليمات يصل للـ promptBlock، الحذف يزيل الملفات وينطّق النطاق إلى العام فقط (صفوف المساحة المحذوفة لا تخدمها أي مساحة أخرى).

**قرار صادق موثَّق:** ربط المحادثات (conversations.workspace_id) لم يُنفَّذ في هذه الجولة — النطاق الحالي يغطي الذاكرة (كتابة/استرجاع/حفظ/تعارض) وتعليمات المشروع، وهي جوهر فصل المشاريع. ربط المحادثة نفسها بمساحة = عمل لاحق مسجَّل، لا يُدَّعى أنه موجود.

**الاختبارات**: +4 (المجموع 519). **الحالة**: المرحلة 5 كاملة الوظائف الأساسية — IMPLEMENTED_AND_TESTED (JVM)؛ تجربة الواجهة والتشغيل الحي على الجهاز = DEVICE_TEST_REQUIRED.
