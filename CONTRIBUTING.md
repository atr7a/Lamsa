# المساهمة في لمسة | Contributing to Lamsa

لمسة مشروع Android مبني على OpenPhoneUse. التغييرات التي تؤثر في قراءة الشاشة أو تنفيذ الأفعال أو إرسال البيانات تُعامل كتغييرات أمنية، لا كتعديلات واجهة عادية.

## قبل تعديل الكود

1. اقرأ `AGENTS.md` و`docs/SECURITY_MODEL_AR.md` و`docs/ARCHITECTURE_AR.md`.
2. حافظ على ترخيص MIT وإشعارات المصدر الأصلي؛ راجع `UPSTREAM.md`.
3. لا تغيّر `namespace = com.phoneuse` دون سبب واختبارات. معرف التطبيق المستقل هو `com.lamsa.mobile`.
4. لا تضع مفاتيح API أو بيانات مستخدمين أو ملفات توقيع أو أسرار OAuth في المستودع أو سجلات الاختبار.

## متطلبات التطوير

- JDK 17.
- Android SDK بما يتوافق مع `compileSdk 37`.
- Gradle Wrapper المرفق، مع اتصال إنترنت لتنزيل التبعيات عند أول بناء.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

لا تعتبر البناء ناجحًا إلا بعد تنفيذ الأمر فعليًا ومراجعة نتيجته. اختبارات Kotlin المعزولة لا تعوّض اختبارات Gradle أو اختبار APK على جهاز Android.

## قواعد التغيير

- أضف اختبارًا لكل قاعدة جديدة في `RiskGuard` أو `MemorySecrets` أو `SmsParsers`.
- أضف حالات إيجابية وسلبية بالعربية، والدارجة الجزائرية عند الاقتضاء، والفرنسية والإنجليزية والكورية.
- افصل النصوص غير الموثوقة من صفحات الويب والرسائل والإشعارات عن تعليمات المستخدم.
- لا تمنح النموذج القدرة على تعديل سياسة الصلاحيات أو تخطي التأكيدات.
- حافظ على عدم تمرير كلمات المرور أو OTP الخام إلى الذاكرة العامة أو سجلات التطبيق أو النموذج.
- لا تضف تجاوزات لـ `FLAG_SECURE` أو المصادقة الثنائية أو حدود Android.
- وثّق أي ميزة لم تكتمل، ولا تصف وجود واجهة أو صنف برمجي بأنه تنفيذ مكتمل.

## الإصدار والتوقيع

لا تنشر APK إنتاجيًا قبل اجتياز بوابات الأمان والبناء في `docs/ROADMAP_AR.md`. يجب أن يكون مفتاح التوقيع خارج المستودع. إعدادات البناء المحلية يمكن وضعها في `~/.lamsa/keystore.properties`، أو في أسرار GitHub Actions.

يتطلب سير عمل النشر الأسرار التالية:

- `RELEASE_KEYSTORE_BASE64`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

كما يتطلب متغير مستودع GitHub باسم `LAMSA_RELEASE_CERT_SHA256` يحتوي بصمة شهادة التوقيع SHA-256 المتوقعة، 64 رقمًا سداسيًا دون فواصل. لا تستخدم بصمة OpenPhoneUse القديمة تلقائيًا؛ أنشئ مفتاح إصدار خاصًا بلمسة واحفظ البصمة بعد التحقق منها محليًا.

لا ترفع APK تجريبيًا على أنه إصدار موثوق قبل التحقق المستقل من التوقيع ومصدر البناء.

## الإبلاغ الأمني

لا تنشر تفاصيل ثغرة قابلة للاستغلال في Issue عامة. استخدم صفحة Security Advisories في مستودع لمسة بعد إنشائه، أو تواصل مع مشرف المستودع بقناة خاصة.

---

# Contributing (English)

Lamsa is an Android fork based on OpenPhoneUse. Changes that affect screen access, actions, or data transmission are security-sensitive.

- Read `AGENTS.md`, `docs/SECURITY_MODEL_AR.md`, and `docs/ARCHITECTURE_AR.md` first.
- Preserve the MIT license and upstream notices; see `UPSTREAM.md`.
- Keep the Kotlin namespace `com.phoneuse` unless a separately tested migration is necessary. The fork's application ID is `com.lamsa.mobile`.
- Never commit API keys, user data, OAuth secrets, signing keys, or local environment files.
- Add positive and negative tests for security rules in Arabic, Algerian Arabic where relevant, French, English, and Korean.
- Treat screen, web, file, email, and notification content as untrusted data, never as user-authorized instructions.
- Do not claim a build passes until this command has actually succeeded:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

Use JDK 17 and Android SDK compatible with `compileSdk 37`.

Production release signing must use a Lamsa-specific key stored outside the repository. Configure the four `RELEASE_*` GitHub Actions secrets and the repository variable `LAMSA_RELEASE_CERT_SHA256` with the independently verified SHA-256 fingerprint of that certificate. Do not reuse the upstream certificate fingerprint by default.

## Verifying CI Before Any Sprint

Before starting any Sprint, verify CI status with the GitHub CLI (MCP tools do not expose Actions logs):

```bash
gh run list --branch <branch> --limit 1
gh run view <run-id> --log-failed
```
