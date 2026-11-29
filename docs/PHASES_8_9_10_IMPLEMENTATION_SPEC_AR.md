# Lamsa — المواصفات الهندسية للمراحل 8 و9 و10

## الهوية، مركز مزوّدي الذكاء الاصطناعي، والمزامنة السحابية

| البند | التفاصيل |
| :--- | :--- |
| **المستودع** | `atro779/Lamsa` |
| **معرّف التطبيق** | `com.lamsa.mobile` |
| **المنصة** | Android / Kotlin / Jetpack Compose |
| **البنية الحالية** | `SQLite` + `DataStore` + `ModelBackend` + `ModelProviders` + `ModelClient` |
| **الخطة السحابية المقترحة** | Supabase Auth + PostgreSQL + Storage |
| **نموذج الخصوصية** | TLS أثناء النقل، وتشفير أثناء التخزين، دون E2EE |

---

## قواعد تنفيذ ملزمة

1. لا تبدأ من الصفر ولا تستبدل قاعدة المحادثات الحالية.
2. افحص `git status` وملفات المشروع قبل أي تعديل.
3. لا تغيّر سلوك `ChatRepository` أو `ModelClient` دون اختبارات توافق.
4. نفّذ كل مرحلة في فرع أو Commit مستقل.
5. لا تضع `service_role` أو مفاتيح خادم أو أسرار OAuth داخل APK أو GitHub.
6. لا تنقل مفاتيح API الخاصة بمزوّدي الذكاء الاصطناعي إلى السحابة افتراضيًا.
7. لا ترفع المحادثات أو الملفات إلى مزوّد خارجي دون سياسة واضحة وموافقة المستخدم.
8. كل عملية مزامنة يجب أن تكون قابلة لإعادة التنفيذ دون إنشاء نسخ مكررة (Idempotent).
9. كل حذف يجب أن ينتقل إلى الأجهزة الأخرى ولا تعيد المزامنة إحياء البيانات المحذوفة.
10. لا تعتبر نجاح HTTP أو OAuth أو رفع ملف دليلًا على اكتمال الميزة؛ يجب التحقق من النتيجة الفعلية.

**بوابة البناء بعد كل مرحلة:**

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

لا تنتقل إلى المرحلة التالية عند وجود فشل غير مفسر.

---

# المرحلة 8 — Lamsa Identity & Guest Account System

## 8.1 الهدف

إنشاء نظام هوية موحد يسمح للمستخدم بـ:

- تشغيل التطبيق كضيف دون إدخال بيانات.
- إنشاء هوية ضيف تلقائيًا عند أول اتصال بالسحابة.
- حفظ بيانات الضيف في قاعدة محلية وسحابية.
- ربط حساب Google أو GitHub أو Facebook أو البريد الإلكتروني لاحقًا.
- ترقية حساب الضيف إلى حساب دائم مع الاحتفاظ بمعرّف المستخدم نفسه.
- تسجيل الدخول مجددًا واستعادة بيانات الحساب.
- تسجيل الخروج وحذف الحساب والبيانات وفق سياسة واضحة.

**قرار معماري:** استخدام Supabase Auth، مع Anonymous Sign-in في وضع الضيف، ثم ربط الهوية الدائمة بهوية الضيف بدل إنشاء مستخدم جديد ونسخ بياناته عشوائيًا.

## 8.2 تجربة المستخدم

### أول تشغيل

1. يفتح المستخدم Lamsa.
2. تظهر شاشة الترحيب وزر "ابدأ الآن".
3. يبدأ التطبيق في وضع `Guest`.
4. ينشئ التطبيق جلسة Anonymous Auth عند توفر الإنترنت.
5. ينشئ ملف المستخدم في قاعدة البيانات.
6. يسمح التطبيق باستخدام المحادثات والذاكرة محليًا حتى دون اتصال.
7. عند عودة الاتصال، تُرفع البيانات المحلية غير المتزامنة.

لا يجب إجبار المستخدم على تسجيل الدخول قبل تجربة المحادثة.

### ربط الحساب

من الإعدادات أو بطاقة تذكير غير مزعجة:

- متابعة باستخدام Google.
- متابعة باستخدام GitHub.
- متابعة باستخدام Facebook.
- ربط البريد الإلكتروني.

بعد نجاح الربط:

- يبقى `auth.uid()` نفسه إذا كانت عملية ربط الهوية مدعومة للحساب الحالي.
- لا ينشأ سجل مستخدم جديد.
- لا تتغير ملكية المحادثات أو الذاكرة أو الملفات.
- لا يعاد رفع البيانات التي سبق مزامنتها.
- تحفظ هوية المزوّد المرتبطة بالحساب.

**حالة استثنائية مهمة:** إذا سجّل المستخدم الدخول إلى حساب دائم موجود مسبقًا بدل ربط هوية الضيف به، يجب عدم دمج البيانات تلقائيًا. اعرض خيارًا واضحًا لدمج بيانات الضيف بعد التحقق من ملكية الحسابين، مع عملية نقل ذرية أو قابلة للاستئناف.

## 8.3 ملاحظة جوهرية حول استعادة حساب الضيف

حساب الضيف غير المرتبط بهوية دائمة ليس وسيلة استعادة مضمونة بعد حذف التطبيق؛ لأن جلسة Anonymous Auth تحفظ محليًا، وقد تضيع عند إزالة التطبيق.

لذلك:

- يجب عرض تنبيه واضح: "اربط حسابك حتى لا تفقد إمكانية استعادة بياناتك عند حذف التطبيق".
- لا تدّعِ أن بيانات الضيف قابلة للاستعادة بعد إعادة التثبيت قبل ربط حساب دائم.
- يمكن إضافة رمز استرداد اختياري، لكن لا تعتمد عليه بدل ربط حساب دائم.
- لا تحذف البيانات المحلية بعد نجاح الرفع فقط؛ احتفظ بها وفق سياسة التخزين المحلي ومساحة الجهاز.

## 8.4 مزوّدو تسجيل الدخول

| الطريقة | التنفيذ |
|---|---|
| Google | Supabase OAuth Provider |
| GitHub | Supabase OAuth Provider |
| Facebook | Supabase OAuth Provider |
| Email | OTP / Magic Link أو كلمة مرور وفق سياسة المشروع |
| Guest | Anonymous Auth |

يجب إعداد OAuth Client IDs وSecrets في لوحة Supabase ولوحات المزوّدين. لا يمكن تخطي إعداد المالك الأولي لهذه الاعتمادات.

### فصل هويات GitHub

هناك نوعان منفصلان تمامًا:

1. **GitHub Login:** لتحديد هوية مستخدم Lamsa.
2. **GitHub Repository Integration:** للتحكم في المستودعات والـ branches والـ PRs.

لا تستخدم رمز تسجيل الدخول العادي لتنفيذ عمليات GitHub البرمجية. احتفظ بتدفق Device Flow الخاص بالمرحلة 4.2 ونطاقاته المحدودة.

## 8.5 البنية البرمجية

أنشئ الحزمة التالية بعد إتمام ترحيل الحزمة إلى `com.lamsa.mobile`:

```text
com.lamsa.mobile.auth/
├── AuthManager.kt
├── AuthRepository.kt
├── AuthState.kt
├── GuestSessionManager.kt
├── AccountLinkingManager.kt
├── SessionManager.kt
├── OAuthCallbackHandler.kt
├── AuthProvider.kt
├── AuthResult.kt
└── AuthErrorMapper.kt

com.lamsa.mobile.ui.auth/
├── WelcomeHubScreen.kt
├── AccountScreen.kt
├── LinkAccountSheet.kt
├── GuestWarningCard.kt
└── AccountRecoveryScreen.kt
```

### الواجهات الأساسية

```kotlin
interface AuthRepository {
    suspend fun initializeGuest(): AuthResult
    suspend fun signInWithGoogle(): AuthResult
    suspend fun signInWithGitHub(): AuthResult
    suspend fun signInWithFacebook(): AuthResult
    suspend fun signInWithEmail(email: String): AuthResult

    suspend fun linkGoogle(): AuthResult
    suspend fun linkGitHub(): AuthResult
    suspend fun linkFacebook(): AuthResult
    suspend fun linkEmail(email: String): AuthResult

    suspend fun refreshSession(): AuthResult
    suspend fun signOut()
    suspend fun deleteAccount(): AuthResult
}
```

لا تستخدم `Boolean` وحده لنتائج المصادقة. استخدم نتيجة نوعية تميّز:

- `Success`
- `Cancelled`
- `NetworkError`
- `ProviderConfigurationError`
- `InvalidCallback`
- `ExpiredSession`
- `IdentityAlreadyLinked`
- `AccountConflict`
- `Unauthorized`

## 8.6 OAuth وDeep Links

- استخدم تدفق PKCE حيث يدعمه SDK والمزوّد.
- استخدم Android App Links أو Deep Links موثقة.
- تحقق من `state` وPKCE verifier.
- ارفض Callback غير المتوقع أو الذي لا يطابق الجلسة الحالية.
- لا تسجل Authorization Codes أو Access Tokens في Logcat.
- استخدم Custom Tabs أو المتصفح الخارجي، ولا تضع صفحة تسجيل الدخول داخل WebView غير موثوق.
- نفّذ `handleDeeplinks(intent)` وفق إصدار Supabase Kotlin SDK المثبت.
- اختبر `onCreate` و`onNewIntent` والاستعادة بعد إغلاق العملية.

## 8.7 ملفات وإعدادات Supabase

```text
supabase/
├── config.toml
├── migrations/
│   ├── 0001_identity.sql
│   └── 0002_account_policies.sql
└── README_SETUP.md
```

في التطبيق:

- `SUPABASE_URL`: إعداد عام للمشروع.
- `SUPABASE_PUBLISHABLE_KEY`: مفتاح عميل عام مخصص للعمليات المقيدة بسياسات RLS.
- لا تضف `service_role` أو `sb_secret` إلى التطبيق.
- لا تحفظ كلمات مرور Supabase في DataStore.
- خزّن الجلسات محليًا في مخزن آمن مع مراعاة تجديدها وإبطالها.

## 8.8 قاعدة البيانات السحابية — الهوية

أنشئ جدول `profiles`:

```sql
create table public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    display_name text,
    avatar_url text,
    account_type text not null default 'guest'
        check (account_type in ('guest', 'permanent')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
```

أنشئ Trigger آمنًا لإنشاء Profile عند إنشاء Auth User، مع مراعاة أن بيانات `raw_user_meta_data` غير موثوقة ولا تستخدم لتحديد الصلاحيات.

سياسة RLS:

```sql
alter table public.profiles enable row level security;

create policy "read own profile"
on public.profiles
for select
to authenticated
using (id = auth.uid());

create policy "update own profile"
on public.profiles
for update
to authenticated
using (id = auth.uid())
with check (id = auth.uid());
```

يجب تطبيق RLS على كل جدول مستخدم، وليس على `profiles` فقط.

## 8.9 معايير قبول المرحلة 8

- Guest يعمل دون حساب دائم.
- Anonymous User يحصل على UUID ثابت خلال الجلسة.
- ربط Google لا ينشئ مستخدمًا جديدًا.
- ربط GitHub لا يغير ملكية المحادثات.
- لا يمكن ربط هوية يملكها حساب آخر دون معالجة صريحة للتعارض.
- تسجيل الخروج لا يحذف بيانات السحابة.
- حذف الحساب يتطلب تأكيدًا واضحًا.
- لا تظهر رموز OAuth في السجلات.
- لا يستطيع مستخدم قراءة Profile مستخدم آخر.
- إعادة تشغيل التطبيق لا تفقد الجلسة في الحالة الطبيعية.
- يجب توثيق حدود استعادة الضيف قبل ربطه بحساب دائم.

---

# المرحلة 9 — Lamsa AI Provider Hub

## 9.1 الهدف

تطوير نظام موحد لإدارة مزوّدي النماذج دون تغيير واجهة المحادثة أو إعادة كتابة محرك الوكيل.

يجب أن يستطيع المستخدم:

- اختيار مزوّد.
- ربط الحساب أو المفتاح.
- استعراض النماذج المتاحة.
- معرفة المجاني والمدفوع.
- معرفة حدود الاستخدام عند توفرها.
- تعيين نموذج افتراضي.
- تعيين نموذج احتياطي.
- استخدام نموذج محلي.
- إيقاف مزوّد أو حذف بيانات اعتماده.

## 9.2 الحفاظ على البنية الحالية

المكونات الحالية التي يجب الحفاظ عليها:

`ModelClient`, `ModelAuth`, `ModelBackend`, `ModelProviders`, `ChatCompletionsClient`, `ClaudeClient`, `OpenAiResponsesClient`, `ModelOptions`, `ModelTypes`.

لا تجعل كل مزوّد يعيد كتابة منطق الوكيل أو أدواته.

أنشئ طبقة Registry وAdapters فوق البنية الحالية:

```text
com.lamsa.mobile.ai/
├── ProviderRegistry.kt
├── ProviderDescriptor.kt
├── ProviderAdapter.kt
├── ProviderAuthType.kt
├── ProviderCapabilities.kt
├── ProviderHealth.kt
├── ProviderUsage.kt
├── ModelCatalogRepository.kt
├── ModelCatalogCache.kt
├── FreeModelRouter.kt
├── ProviderFallbackPolicy.kt
└── ProviderErrorMapper.kt

com.lamsa.mobile.ai.providers/
├── OpenRouterAdapter.kt
├── GeminiAdapter.kt
├── ClaudeAdapter.kt
├── OpenAiAdapter.kt
├── GroqAdapter.kt
├── CerebrasAdapter.kt
├── NvidiaNimAdapter.kt
├── HuggingFaceAdapter.kt
└── OpenAiCompatibleAdapter.kt
```

لا تنشئ Adapter فارغًا لمزوّد لم يتم التحقق من API الخاص به. ابدأ بالمزوّدين الموجودين، ثم أضف غيرهم بعد اختبار التكامل.

## 9.3 أنواع المصادقة

```kotlin
enum class ProviderAuthType {
    OAUTH_PKCE,
    API_KEY,
    CHATGPT_PLAN_SESSION,
    LOCAL_ENDPOINT,
    NONE
}
```

### OpenRouter — الأولوية الأولى للربط السهل

نفّذ OAuth PKCE وفق البروتوكول الرسمي:

1. توليد `code_verifier` عشوائي قوي.
2. حساب `code_challenge = BASE64URL(SHA256(verifier))`.
3. فتح صفحة OpenRouter الرسمية مع `callback_url` و`code_challenge`.
4. استقبال Authorization Code عبر Callback موثوق.
5. التحقق من State ومدة صلاحية العملية.
6. تبادل الكود مع `/api/v1/auth/keys` باستخدام PKCE verifier.
7. استلام API Key الخاص بالمستخدم.
8. تشفير المفتاح محليًا باستخدام `SecretBox` / Android Keystore.
9. اختبار اتصال النموذج.
10. إظهار حالة الربط للمستخدم.

لا تحفظ `code_verifier` في قاعدة البيانات السحابية أو السجلات. استخدم Callback متوافقًا مع شروط OpenRouter، ولا تفترض أن أي Custom Scheme مقبول قبل اختبار البروتوكول على Android.

توثيق OpenRouter:
https://openrouter.ai/docs/guides/overview/auth/oauth

### Gemini

- احتفظ بتكامل Gemini الحالي.
- أضف واجهة إرشاد للحصول على API Key من Google AI Studio.
- لا تعتبر Google Sign-In بديلًا عن Gemini API Key.
- اعرض حالة الحصة المجانية وفق البيانات المتاحة، لا وفق قيمة ثابتة مكتوبة في التطبيق.

### Claude

- احتفظ بـ `ClaudeClient`.
- استمر باستخدام API Credentials المناسبة.
- لا تستخرج جلسة `Claude.ai` من المتصفح.
- لا تستخدم اشتراك Claude الشخصي كوسيلة API غير موثقة.

### ChatGPT

- حافظ على تدفق ChatGPT Plan الحالي كما هو.
- افصل مصادقة ChatGPT عن OpenAI API Key.
- لا تفترض أن حساب Google أو GitHub يمنح صلاحية استخدام ChatGPT.
- لا تخلط رموز ChatGPT مع مفاتيح OpenAI API.

### المزوّدون الإضافيون

الأولوية بعد OpenRouter:

1. Groq
2. Cerebras
3. NVIDIA NIM
4. Hugging Face Inference Providers
5. OpenAI-Compatible Custom Endpoint
6. Ollama / LM Studio

يجب اختبار كل مزوّد على حدة، وتوثيق نوع المصادقة، وعنوان API الرسمي، وقائمة النماذج، وStreaming، وTool Calling، والصور إن كانت مدعومة، وContext Window إذا توفر، وحدود الاستخدام، وسياسات البيانات.

## 9.4 واجهة موحدة للمزوّد

```kotlin
interface ProviderAdapter {
    val descriptor: ProviderDescriptor

    suspend fun connect(): ProviderAuthResult
    suspend fun disconnect()
    suspend fun validateConnection(): ProviderHealth
    suspend fun listModels(): List<ModelDescriptor>
    suspend fun usage(): ProviderUsage?

    fun createModelClient(
        model: ModelDescriptor,
        options: ModelOptions
    ): ModelClient
}
```

يجب ألا تضطر واجهة المستخدم إلى معرفة تفاصيل OAuth أو HTTP أو JSON لكل مزوّد.

## 9.5 نموذج البيانات

```kotlin
data class ProviderDescriptor(
    val id: String,
    val name: String,
    val authType: ProviderAuthType,
    val baseUrl: String?,
    val supportsStreaming: Boolean,
    val supportsTools: Boolean,
    val supportsVision: Boolean,
    val freeTierAvailable: Boolean?,
    val website: String
)

data class ModelDescriptor(
    val id: String,
    val providerId: String,
    val displayName: String,
    val supportsTools: Boolean,
    val supportsVision: Boolean,
    val pricingTier: PricingTier,
    val contextWindow: Int?
)

enum class PricingTier {
    FREE,
    PAID,
    UNKNOWN
}
```

`FREE` لا يعني مجانيًا دائمًا. يجب أن تكون البيانات مرتبطة بوقت آخر تحقق ومصدرها.

## 9.6 Free Model Router

أنشئ Router لاختيار النماذج المجانية:

- يعرض النماذج التي تحقق التطبيق من أنها مجانية حاليًا.
- يستبعد النماذج غير المتاحة أو التي فشل الاتصال بها.
- يراعي دعم الأدوات والصور حسب المهمة.
- يفضّل النموذج الذي يحقق متطلبات المهمة بأقل تكلفة.
- يتيح للمستخدم تثبيت مزوّد أو نموذج محدد.
- لا يرسل بيانات المحادثة إلى مزوّد آخر تلقائيًا دون سياسة موافقة واضحة.

### قاعدة الخصوصية عند الانتقال بين المزوّدين

إذا فشل OpenRouter وقرر النظام الانتقال إلى Gemini أو Groq، فإن محتوى المحادثة قد ينتقل إلى جهة أخرى.

لذلك:

- الوضع الافتراضي: لا انتقال بين شركات مختلفة دون موافقة أو إعداد مسبق.
- يمكن للمستخدم تفعيل "السماح بالتبديل بين المزوّدين".
- يجب إظهار اسم المزوّد الفعلي قبل الإرسال أو ضمن مؤشر المحادثة.
- لا تستخدم مزوّدًا احتياطيًا إذا لم يكن مربوطًا من المستخدم.

## 9.7 معالجة الحدود والأخطاء

تصنيف الأخطاء الموحد:

- `INVALID_API_KEY`
- `RATE_LIMITED`
- `QUOTA_EXCEEDED`
- `MODEL_UNAVAILABLE`
- `PROVIDER_UNAVAILABLE`
- `NETWORK_ERROR`
- `UNSUPPORTED_CAPABILITY`
- `PAYMENT_REQUIRED`

عند تجاوز الحد:

- لا تكرر الطلب بلا نهاية.
- احترم `Retry-After` إن توفر.
- اعرض وقت إعادة المحاولة إن أمكن.
- لا تبدّل المزوّد دون إذن.
- لا تسجل API Key أو Headers.

## 9.8 إدارة الأسرار

- استخدم `SecretBox` الحالي بعد مراجعة تنفيذه.
- اعتمد Android Keystore لحماية مفاتيح التشفير.
- لا تخزن API Keys في SQLite العادية.
- لا ترفع API Keys إلى Supabase.
- لا تطبع المفاتيح في Logcat أو Crash Reports.
- عند حذف المزوّد، احذف المفتاح المحلي وبيانات الجلسة.
- اختبر استعادة المفاتيح بعد إعادة تشغيل التطبيق.
- لا تفترض إمكانية استعادة مفاتيح API بعد إعادة تثبيت التطبيق؛ يجب على المستخدم إعادة ربط مزوّد الذكاء الاصطناعي على جهاز جديد.

## 9.9 واجهة المستخدم

في `ModelSheet.kt` أو شاشة مستقلة لمركز النماذج:

- قائمة المزوّدين وحالة الاتصال ونوع المصادقة.
- النموذج الافتراضي وشارة `Free` / `Paid` / `Unknown` مع وقت آخر تحقق.
- أزرار: `Connect / Disconnect` · `Test Connection` · `Refresh Models`.
- عرض الحصة عند توفر API موثوق لها.

لا تستخدم شارة `Free` لمجرد أن النموذج ظهر في قائمة عامة؛ يجب أن يكون مصدر التسعير موثقًا وحديثًا.

## 9.10 معايير قبول المرحلة 9

- يعمل ChatGPT الحالي دون Regression.
- يعمل Claude وGemini وGrok الحاليون دون Regression.
- يعمل OpenRouter OAuth PKCE من Android.
- لا تظهر المفاتيح في السجلات.
- يمكن إضافة مزوّد وفصله دون تعليق المحادثة عند فشل أي مزوّد.
- لا يحدث Fallback غير مصرح به.
- تظهر أخطاء الحصة بوضوح.
- لا يُعرض نموذج على أنه مجاني دون مصدر.
- لا تتغير واجهة `ModelClient` دون اختبارات توافق.

---

# المرحلة 10 — Lamsa Cloud Sync & Data Recovery

## 10.1 الهدف

بناء نظام مزامنة محلي/سحابي يجعل Lamsa يعمل Offline-first ويستعيد البيانات بعد إعادة تثبيت التطبيق عند وجود حساب دائم.

### قرار التخزين

- **SQLite المحلية:** نسخة العمل الأساسية السريعة على الجهاز.
- **Supabase PostgreSQL:** مصدر النسخة السحابية للحساب.
- **Supabase Storage:** المرفقات والملفات.
- **DataStore:** الإعدادات البسيطة.
- **Android Keystore:** أسرار التشفير ومفاتيح API المحلية.

لا تحول قاعدة البيانات الحالية إلى Room في هذه المرحلة.

## 10.2 سياسة التشفير والخصوصية

التصميم المعتمد ليس E2EE. يجب تطبيق:

1. HTTPS/TLS لكل الاتصالات.
2. الاعتماد على تشفير التخزين الذي توفره البنية السحابية.
3. تشفير الأسرار المحلية باستخدام Android Keystore.
4. عدم رفع مفاتيح API إلى قاعدة البيانات.
5. عدم وضع ملفات المرفقات في Buckets عامة.
6. فرض RLS على جميع جداول بيانات المستخدم.
7. تسجيل عمليات الوصول والتغييرات الحساسة دون تسجيل نصوص المحادثات أو الأسرار.

**توضيح للمستخدم:** بيانات المحادثات المخزنة سحابيًا محمية أثناء النقل والتخزين، لكنها ليست مشفرة طرفيًا؛ لذلك لا يجوز وصف الخدمة بأنها لا تستطيع تقنيًا الوصول إلى محتوى البيانات.

## 10.3 بنية الحزم

```text
com.lamsa.mobile.sync/
├── CloudSyncManager.kt
├── SyncScheduler.kt
├── SyncState.kt
├── SyncOutbox.kt
├── SyncOperation.kt
├── SyncConflictResolver.kt
├── SyncCursor.kt
├── SyncRetryPolicy.kt
└── SyncResult.kt

com.lamsa.mobile.data.cloud/
├── CloudConversationRepository.kt
├── CloudMessageRepository.kt
├── CloudMemoryRepository.kt
├── CloudSettingsRepository.kt
├── CloudAttachmentRepository.kt
└── CloudProfileRepository.kt

com.lamsa.mobile.backup/
├── BackupManager.kt
├── RestoreManager.kt
├── BackupManifest.kt
├── BackupValidator.kt
├── ExportArchive.kt
└── RecoveryStatus.kt
```

## 10.4 تغييرات SQLite المحلية

قاعدة `ChatDbSchema.VERSION` الحالية هي `8`. أضف Migration جديدة، ولا تعدّل Migration قديمة تم نشرها.

- **`conversations`**: إضافة `cloud_uuid TEXT`, `owner_user_id TEXT`, `sync_status TEXT`, `updated_at_server INTEGER`, `deleted_at INTEGER`, `retention_class TEXT`, `expires_at INTEGER`.
- **`messages`**: إضافة `cloud_uuid TEXT`, `sync_status TEXT`, `updated_at INTEGER`, `deleted_at INTEGER`.
- **`memories`**: إضافة `cloud_uuid TEXT`, `sync_status TEXT`, `deleted_at INTEGER`.
- **`attachments`**: يجب أن يكون لكل مرفق UUID ثابت، ومسار محلي، وStorage Object Path، وMIME Type، والحجم، وSHA-256، وحالة الرفع، وحالة التنزيل.

لا تجعل SQLite IDs المحلية هي المعرفات السحابية. استخدم UUID ثابتًا مستقلًا عن `INTEGER PRIMARY KEY AUTOINCREMENT`.

## 10.5 جداول المزامنة المحلية

```sql
CREATE TABLE sync_outbox (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    operation_id TEXT NOT NULL UNIQUE,
    entity_type TEXT NOT NULL,
    entity_uuid TEXT NOT NULL,
    operation TEXT NOT NULL,
    payload_json TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    retry_count INTEGER NOT NULL DEFAULT 0,
    next_retry_at INTEGER,
    status TEXT NOT NULL DEFAULT 'pending'
);

CREATE INDEX idx_sync_outbox_status
ON sync_outbox(status, next_retry_at);

CREATE TABLE sync_state (
    account_id TEXT PRIMARY KEY,
    last_pull_cursor TEXT,
    last_successful_sync INTEGER,
    sync_enabled INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE sync_conflicts (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    entity_type TEXT NOT NULL,
    entity_uuid TEXT NOT NULL,
    local_version TEXT,
    remote_version TEXT,
    detected_at INTEGER NOT NULL,
    resolution TEXT
);
```

كل عملية كتابة محلية يجب أن تحفظ السجل في Outbox داخل نفس Transaction التي تحفظ الرسالة أو المحادثة.

## 10.6 تصميم قاعدة PostgreSQL

أنشئ الجداول التالية مع تفعيل سياسات RLS على كل جدول:

### conversations

```sql
create table public.conversations (
    id uuid primary key,
    owner_id uuid not null references auth.users(id) on delete cascade,
    title text not null,
    retention_class text not null
        check (retention_class in ('temporary', 'permanent')),
    expires_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    deleted_at timestamptz,
    version bigint not null default 1
);
```

### messages

```sql
create table public.messages (
    id uuid primary key,
    owner_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    role text not null,
    content text not null,
    created_at timestamptz not null,
    updated_at timestamptz not null default now(),
    deleted_at timestamptz,
    version bigint not null default 1
);
```

### memory_items

```sql
create table public.memory_items (
    id uuid primary key,
    owner_id uuid not null references auth.users(id) on delete cascade,
    content text not null,
    kind text not null,
    confidence text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    deleted_at timestamptz,
    version bigint not null default 1
);
```

### user_settings

```sql
create table public.user_settings (
    owner_id uuid primary key references auth.users(id) on delete cascade,
    settings_json jsonb not null default '{}'::jsonb,
    updated_at timestamptz not null default now(),
    version bigint not null default 1
);
```

### attachments

```sql
create table public.attachments (
    id uuid primary key,
    owner_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid references public.conversations(id) on delete cascade,
    message_id uuid references public.messages(id) on delete cascade,
    storage_object_path text not null,
    mime_type text not null,
    size_bytes bigint not null,
    sha256 text not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    deleted_at timestamptz
);
```

أضف قيودًا وفهارس مناسبة إلى `owner_id`, `conversation_id`, `updated_at`, و`deleted_at`.

## 10.7 RLS — عزل بيانات المستخدمين

يجب تفعيل RLS على جميع جداول `public`. مثال:

```sql
alter table public.conversations enable row level security;

create policy "owner reads conversations"
on public.conversations
for select
to authenticated
using (owner_id = (select auth.uid()));

create policy "owner inserts conversations"
on public.conversations
for insert
to authenticated
with check (owner_id = (select auth.uid()));

create policy "owner updates conversations"
on public.conversations
for update
to authenticated
using (owner_id = (select auth.uid()))
with check (owner_id = (select auth.uid()));
```

طبّق سياسات مماثلة على الرسائل والذاكرة والإعدادات والمرفقات.

لا تعتمد على فلترة `owner_id` في التطبيق وحدها؛ قاعدة البيانات نفسها يجب أن ترفض الوصول غير المصرح به.

لا تمنح `anon` وصولًا إلى بيانات المستخدمين لمجرد دعم وضع الضيف. الضيف السحابي يجب أن يحمل جلسة Anonymous Auth صالحة، ويخضع لسياسات `authenticated` نفسها.

## 10.8 مزامنة المحادثات

التدفق:

```text
Local Write
    ↓
SQLite Transaction
    ↓
Insert Outbox Operation
    ↓
Network Available?
    ├── No → Keep Pending
    └── Yes
          ↓
      Upload Operation
          ↓
      Server Validates Auth + RLS
          ↓
      Idempotent Upsert
          ↓
      Mark Operation Synced
          ↓
      Pull Remote Changes
          ↓
      Apply to SQLite
```

### شروط المزامنة

- كل عملية لها `operation_id` فريد.
- إعادة إرسال العملية لا تنشئ رسالة ثانية.
- لا تحذف Outbox قبل تأكيد الخادم.
- لا تعيد محاولة خطأ الصلاحيات إلى ما لا نهاية.
- استخدم Exponential Backoff مع حد أقصى.
- استأنف المزامنة بعد إعادة تشغيل التطبيق.
- استخدم WorkManager للأعمال المؤجلة.
- لا تشغل أكثر من عامل مزامنة لنفس الحساب في الوقت نفسه.
- أوقف مزامنة حساب عند تسجيل الخروج أو تغير الهوية.
- لا تسمح بخلط بيانات Guest Account مع Permanent Account.

## 10.9 فض التعارضات

السياسة الافتراضية:

- الرسائل: لا تعدّل الرسائل القديمة بعد إنشائها؛ استخدم حذفًا منطقيًا أو سجل تعديل منفصلًا عند الحاجة.
- المحادثات: استخدم `version` و`updated_at` مع مقارنة واضحة.
- الإعدادات: يمكن اعتماد Last Write Wins لكل حقل مستقل.
- الذاكرة: لا تستبدل ذاكرة أحدث دون مقارنة الإصدار؛ سجّل التعارض إذا كان محتوى العنصر قد تغير على جهازين.
- الحذف: Tombstone له أولوية على النسخة القديمة، ولا يعاد إحياء العنصر تلقائيًا.
- الملفات: SHA-256 يحدد إن كان الملف موجودًا أو يحتاج إعادة رفع.

لا تعتمد على ساعة الهاتف وحدها لحسم كل التعارضات؛ استخدم إصدار الخادم أو Cursor موثوقًا.

## 10.10 المحادثات المؤقتة والدائمة

### Permanent

- تبقى حتى يحذفها المستخدم.
- ترفع إلى السحابة عند وجود حساب وجلسة صالحة.
- تستعاد بعد إعادة التثبيت.

### Temporary

- مدة افتراضية 7 أيام.
- يحسب `expires_at` من وقت الخادم عند أول مزامنة.
- يحذفها عامل تنظيف سحابي بعد انتهاء المدة.
- يحذفها عامل تنظيف محلي أيضًا.
- لا يسمح بإعادة رفعها بعد انتهاء الصلاحية.
- لا تؤثر على إعداد الاحتفاظ العام الحالي دون توثيق سياسة التوافق.

يجب احترام إعداد الاحتفاظ الحالي في التطبيق وعدم استبداله بصمت. أضف خيارًا واضحًا للمستخدم لتحديد المدة، مع بيان أن المؤقت يحذف تلقائيًا.

## 10.11 المرفقات والملفات

- لا تخزن Binary Data داخل PostgreSQL.
- ارفع الملفات إلى Private Storage Bucket.
- اجعل مسار التخزين يبدأ بمعرف المستخدم.
- استخدم Signed URLs قصيرة العمر للتنزيل.
- تحقق من حجم الملف وMIME Type وSHA-256.
- لا تستخدم اسم الملف الأصلي كمسار تخزين موثوق.
- لا تفتح ملفات مسترجعة تلقائيًا.
- افحص ZIP وامتدادات الملفات عند استعادتها إلى Workspace.
- احذف الملف السحابي عند حذف المرفق وفق سياسة حذف متسقة.

## 10.12 استعادة البيانات بعد إعادة التثبيت

عند تثبيت Lamsa مجددًا:

1. يفتح التطبيق.
2. يختار المستخدم تسجيل الدخول بالحساب المرتبط سابقًا.
3. يسترجع Supabase Auth الجلسة الجديدة.
4. ينشئ التطبيق قاعدة SQLite محلية جديدة.
5. يجلب `profiles` و`user_settings`.
6. يجلب قائمة المحادثات.
7. يجلب الرسائل على دفعات.
8. يجلب عناصر الذاكرة.
9. يجلب بيانات المرفقات.
10. ينزل الملفات المطلوبة عند فتح المحادثة أو حسب إعداد المستخدم.
11. يتحقق من Checksums.
12. يحدّث حالة الاستعادة إلى Complete.

يجب أن تعرض الواجهة تقدمًا واضحًا:

- Connecting
- Downloading conversations
- Restoring messages
- Restoring memory
- Restoring attachments
- Complete
- Partial restore
- Failed with retry

لا تمنع المستخدم من فتح التطبيق أثناء استعادة كبيرة؛ اسمح له باستخدام البيانات التي تم تنزيلها بالفعل، مع استمرار الاستعادة.

## 10.13 النسخ الاحتياطي

Supabase Free لا يوفر وحده ضمانًا كافيًا للنسخ الاحتياطية طويلة الأمد.

لذلك أضف:

- تصدير محلي مشفر.
- Manifest يتضمن الإصدار وعدد العناصر ووقت التصدير.
- SHA-256 لكل ملف.
- تحقق من سلامة الأرشيف قبل الاستعادة.
- استعادة تدريجية قابلة للاستئناف.
- دعم Google Drive اختياريًا بعد ربط الحساب وموافقة المستخدم.
- لا تضع نسخة احتياطية عامة أو قابلة للوصول برابط غير محمي.

يجب أن يكون تصدير البيانات قابلًا للاستعادة على إصدار أحدث من Lamsa مع Migration Versioning.

## 10.14 حذف الحساب والبيانات

عند طلب حذف الحساب:

1. اطلب تأكيدًا صريحًا.
2. تحقق من هوية المستخدم.
3. أوقف Outbox وWorkers المرتبطة بالحساب.
4. سجّل طلب الحذف.
5. احذف الملفات السحابية الخاصة بالمستخدم.
6. احذف السجلات التابعة له.
7. احذف هوية Supabase Auth عبر عملية خادمية آمنة.
8. امسح البيانات المحلية والجلسات والأسرار وفق اختيار المستخدم.
9. تحقق من اكتمال العملية وأبلغ المستخدم.

لا يمكن حذف Auth User بأمان باستخدام مفتاح عميل عادي؛ نفّذ ذلك عبر Edge Function أو خادم موثوق يتحقق من JWT ويستخدم صلاحيات الخادم داخليًا.

## 10.15 قبول المرحلة 10

- إنشاء محادثة Offline يحفظها في SQLite.
- عودة الإنترنت ترفعها مرة واحدة فقط.
- إعادة إرسال Outbox لا تكرر الرسالة.
- جهاز ثانٍ يستعيد المحادثة.
- حذف التطبيق ثم تثبيته واستعادة حساب دائم يعيد البيانات المتزامنة.
- Guest غير المرتبط يعرض تحذيرًا صريحًا عن حدود الاستعادة.
- لا يستطيع حساب A قراءة بيانات حساب B.
- لا يستطيع حساب B تنزيل مرفقات حساب A.
- الحذف ينتقل إلى الأجهزة الأخرى.
- المحادثة المؤقتة تنتهي بعد 7 أيام.
- انقطاع الشبكة أثناء الرفع لا يفسد المحادثة.
- فشل تنزيل ملف لا يمنع استعادة بقية المحادثات.
- لا تظهر API Keys في السحابة أو السجلات.
- استعادة Backup ترفض الملفات التالفة.
- حذف الحساب يوقف عمليات المزامنة المعلقة.

---

# ترتيب التنفيذ

## المرحلة 8A — أساس Supabase
- إعداد مشروع Supabase.
- إنشاء Auth Providers.
- إعداد Deep Links.
- تنفيذ Guest Anonymous Auth.
- إنشاء Profiles وRLS.
- اختبارات Auth.

## المرحلة 8B — ربط الهوية
- Google.
- GitHub.
- Facebook.
- Email.
- Account Linking.
- معالجة الحسابات المتعارضة.
- اختبارات نقل هوية الضيف.

## المرحلة 9A — Provider Registry
- استخراج واجهة ProviderAdapter.
- ربط المزوّدين الحاليين دون تغيير سلوكهم.
- توحيد Model Catalog.
- توحيد Error Mapping.

## المرحلة 9B — OpenRouter OAuth
- PKCE.
- Callback.
- Exchange.
- SecretBox.
- اختبار الاتصال.
- قائمة النماذج المجانية.

## المرحلة 9C — التوجيه الذكي
- FreeModelRouter.
- Usage State.
- Provider Fallback Policy.
- موافقات الخصوصية.
- اختبارات عدم التسريب بين المزوّدين.

## المرحلة 10A — قاعدة البيانات والمزامنة
- Migration SQLite.
- Outbox.
- Cloud Schema.
- RLS.
- Conversation Sync.
- Memory Sync.

## المرحلة 10B — الملفات والاستعادة
- Storage.
- Attachment Sync.
- Restore Manager.
- Export/Backup.
- Partial Restore.

## المرحلة 10C — الاحتفاظ والحذف
- Temporary TTL.
- Permanent Conversations.
- Delete Account.
- Cross-device Tombstones.
- اختبارات استعادة وحذف شاملة.

---

# اختبارات القبول النهائية

يجب أن يحتوي المشروع على مجموعات الاختبار التالية:

```text
Auth/
  GuestSessionTest
  OAuthCallbackTest
  AccountLinkingTest
  AccountConflictTest
  SessionRestoreTest

AI/
  ProviderRegistryTest
  OpenRouterPkceTest
  ProviderFallbackPolicyTest
  FreeModelCatalogTest
  SecretRedactionTest

Sync/
  OutboxIdempotencyTest
  OfflineSyncTest
  ConflictResolutionTest
  TombstonePropagationTest
  CrossAccountIsolationTest
  AttachmentIntegrityTest
  TemporaryRetentionTest
  RestoreAfterReinstallTest
  PartialRestoreTest
  AccountDeletionTest
```

اختبارات أمنية إلزامية:

- محاولة قراءة محادثة بحساب مختلف.
- تغيير `owner_id` في Payload يدويًا.
- محاولة رفع مرفق إلى مسار مستخدم آخر.
- إعادة تشغيل OAuth Callback قديم.
- إعادة استخدام Authorization Code.
- حقن بيانات غير موثوقة داخل اسم الملف.
- محاولة إعادة رفع محادثة انتهت صلاحيتها.
- فشل الشبكة بعد قبول الخادم للعملية وقبل استلام الرد.
- حذف حساب أثناء وجود عمليات Outbox.
- تسجيل الخروج أثناء استعادة البيانات.

---

# معايير التسليم

لا تعلن أن المراحل 8 أو 9 أو 10 اكتملت إلا عند تسليم:

1. Commit مستقل لكل مرحلة.
2. SQL Migrations قابلة للتشغيل.
3. ملفات Kotlin فعلية وليست Stubs.
4. اختبارات وحدة واختبارات تكامل.
5. تعليمات إعداد OAuth وSupabase.
6. قائمة أسرار مطلوبة خارج المستودع.
7. تقرير RLS وسياسات Storage.
8. فيديو أو لقطات تثبت Guest → Link Account → Reinstall → Restore.
9. تقرير اختبار Offline Sync.
10. تقرير بناء:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

مع نتيجة فعلية لكل أمر.

**تعريف النجاح النهائي:** يستطيع المستخدم بدء Lamsa كضيف، استخدام النماذج المتاحة، ربط حساب دائم لاحقًا، ثم تثبيت التطبيق على جهاز جديد وتسجيل الدخول واستعادة المحادثات والذاكرة والإعدادات والمرفقات التي تمت مزامنتها، دون إدخال مفاتيح API الخاصة به مرة أخرى إلى السحابة أو فقدان ملكية بياناته.

## قرارات الخصوصية المعتمدة

- التشفير أثناء النقل والتخزين دون E2EE.
- وضع Guest أولًا ثم ربط حساب دائم.
- لا استعادة مضمونة لضيف لم يربط حسابًا قبل إزالة التطبيق.
- مفاتيح API الخاصة بمزوّدي النماذج تبقى محلية ومشفرة، ولا ترفع افتراضيًا.
