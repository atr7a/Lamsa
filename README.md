<div align="center">

<img src="docs/media/lamsa-logo.svg" width="112" alt="Lamsa logo">

# لمسة · Lamsa

**مساعد ذكي لأندرويد: محادثة متعددة النماذج، تحكم بالهاتف بإذنك، مهارات ومساحة برمجة.**

[![CI](https://github.com/atro779/Lamsa/actions/workflows/ci.yml/badge.svg)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

[العربية](README.md) · [English](README.en.md) · [نموذج الأمان](docs/SECURITY_MODEL_AR.md) · [خارطة الطريق](docs/ROADMAP_AR.md)

</div>

## الميزات

| الميزة | الوصف |
|---|---|
| نماذج متعددة | حساب ChatGPT، ومفاتيح OpenAI وClaude وGemini وGrok، وخوادم متوافقة مع OpenAI |
| وكيل الهاتف | يقرأ الشاشة ويتصرف عبر خدمة إمكانية الوصول، مع تأكيد الأفعال الحساسة |
| المهارات | مهارات جاهزة، وزر **+ إضافة مهارة** من رابط GitHub أو نص `SKILL.md` |
| مساحة البرمجة | ملفات، طرفية تسأل قبل التنفيذ، Git، مراجعة التعديلات، سجل تدقيق |
| الموصلات | خوادم MCP يضيفها المستخدم |
| العربية | واجهة RTL (الترجمة غير مكتملة)، وكلمات مخاطر بالعربية والدارجة والفرنسية |

## البناء

المتطلبات: JDK 17 وAndroid SDK (compileSdk 37).

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug lintRelease
```

الملف الناتج: `app/build/outputs/apk/debug/app-debug.apk`

## إضافة مهارة

1. افتح القائمة ثم **المهارات**.
2. اضغط **+ إضافة مهارة**.
3. ألصق رابط `SKILL.md` من GitHub أو اكتب النص:

```markdown
---
name: daily-report
description: يكتب التقرير اليومي
category: productivity
---
اسألني عن مهام اليوم ثم لخّصها في خمس نقاط.
```

اقرأ المهارة قبل حفظها. المهارة تعليمات نصية فقط ولا تُشغَّل منها أي سكربتات.

## الأمان

- نص الشاشة والملفات والمواقع بيانات غير موثوقة.
- الطرفية تسأل قبل كل أمر افتراضياً. وهي ليست عزلاً على مستوى النظام.
- مفاتيح API مشفرة عبر Android Keystore. قاعدة المحادثات غير مشفرة بعد.
- طلبات النماذج السحابية تغادر الجهاز.

## حالة المشروع

قيد التطوير، وليس إصداراً إنتاجياً.

## الترخيص

MIT. المشروع مشتق من [OpenPhoneUse](https://github.com/joungminsung/openphoneuse)؛ راجع [LICENSE](LICENSE) و[UPSTREAM.md](UPSTREAM.md).
