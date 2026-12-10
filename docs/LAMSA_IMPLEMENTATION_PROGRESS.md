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

## المراحل التالية (التسلسل من التوجيه)

2: مهارات/مزودون/كتالوج نماذج/MCP/Terminal-Browser-Files · 3: عوالم Live Thinking + المحادثة كمساحة عمل تفاعلية (روابط/مسارات/ملفات مولّدة) · 4: إعادة تنظيم الإعدادات · 5: مساحات المشاريع والذاكرة.
