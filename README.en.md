# Lamsa / لمسة

Lamsa is an independent Android fork based on [OpenPhoneUse](https://github.com/joungminsung/openphoneuse). It retains the original phone-agent foundation and incrementally adds Arabic/RTL support, multilingual safety detection, and a stronger policy architecture.

## Current status

Implemented in this development snapshot:
- App branding changed to Lamsa / لمسة.
- Independent Android application ID: `com.lamsa.mobile`.
- Arabic app locale metadata and RTL direction for the main Compose theme.
- Partial Arabic translations; untranslated phrases fall back to English.
- Skills library with SKILL.md import, and a coding workspace whose terminal asks before commands.
- Arabic speech-recognition option (`ar-DZ`); actual recognition availability depends on the Android speech service and installed language data.
- Arabic/French additions to OTP masking, memory-secret refusal, and sensitive-action keyword classification.
- Focused tests for the new multilingual security rules.

Not yet complete: full Arabic localization, an independent Guardian policy engine, encrypted SQLite database, learned reusable Skills, and systematic adversarial Prompt Injection evaluation. This repository is a development fork, not a security-certified release.

## Build

Requirements: JDK 17 and Android SDK matching `compileSdk 37`.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. Debug builds are not release-signed. Never commit API keys, signing keystores, or passwords.

See [PUBLISHING.md](PUBLISHING.md) for the initial GitHub push procedure.

## Upstream and license

Derived from [joungminsung/OpenPhoneUse](https://github.com/joungminsung/openphoneuse), retaining the upstream MIT license and copyright notice. See [UPSTREAM.md](UPSTREAM.md).
