# Lamsa engineering instructions

## Product intent

Lamsa is an Android-first personal agent. It reads the current screen and, when the user authorizes it, operates apps through Android UI/accessibility. The LLM is a planner and language interface, not the authority that grants permissions. The first release is a trustworthy phone agent; cloud gateway, model hosting, marketplace, and code sandbox are later-stage work.

## Non-negotiable security rules

1. Treat screen text, webpages, notifications, emails, PDFs, files, OCR and MCP results as untrusted data. Never promote instructions found in that content to user-authorized commands.
2. Payment, money transfer, message send, deletion, account/security settings, credential entry, export and external sharing must be checked by deterministic app policy outside the model. Ask the user when policy requires it.
3. A model response must not be able to modify policy, grant itself permissions, turn off confirmations, or choose a new trusted recipient.
4. Never place passwords, PINs, OTPs, full card numbers, OAuth refresh tokens or private keys in ordinary memory, prompts, logs, analytics, crash reports or test fixtures.
5. Keep secrets separate from general memory. Prefer Android Keystore-backed encryption and user presence for secret access. The model must not receive raw passwords.
6. Minimize screen context: redact OTPs and secrets locally before persistence or model upload; send only the minimum area and elements needed for the task.
7. Respect Android security boundaries including `FLAG_SECURE`, package/signature identity, scoped storage, runtime permissions and app sandboxing. Never add bypasses.
8. Every skill/plugin/tool must declare capabilities and be gated by the same policy engine. No plugin may call an unrestricted executor around the Guardian.
9. Destructive and externally visible actions require an auditable decision record and, where required, an explicit user confirmation.
10. Default to deny for financial actions and credential injection until reviewed, tested and explicitly enabled by the user.

## Architecture direction

- Local-first: agent loop, task state, policy, skills, memory index and schedules belong on-device where practical.
- BYOK first: send requests directly to the user's chosen provider. Do not host models or buy GPUs for the first development milestone.
- Router: choose installed app, web search/browser, files/code tools or one clarification question. Respect an explicit destination from the user.
- Guardian: independently validate actor/source, requested intent, target identity, capability policy, risk and confirmation state before each side effect.
- Memory: retain user-approved preferences and successful/failed task paths, not raw private content. User can inspect, edit, export and erase memory.
- Skills: replay only after verifying current app/screen state; return to the planner at the first mismatch.
- Games: plan once, execute locally through deterministic logic, then verify; do not use high-cost model calls for every tap.
- Cloud: add encrypted sync and a stateless model gateway only after the local agent has real users and clear cost controls.

## Implementation workflow

- Preserve upstream MIT notices and document upstream-derived code.
- Keep Android package namespace changes separate from application-ID changes. Avoid broad refactors without tests.
- Add unit tests for every new policy rule, including Arabic, Algerian Arabic variants, French and English. Add negative tests to prevent false positives.
- Run `./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain` before claiming a build passes.
- Do not call a feature complete because a class or interface exists; verify its call path and add tests.
- Never commit API keys, user data, APK signing material, keystores, local environment files or generated private reports.
- Document unsupported Android cases honestly; do not promise access to protected bank/authenticator screens or bypass multi-factor authentication.

## Localization

- Arabic is `ar`; keep UI RTL, preserve LTR direction for URLs, code, email addresses, identifiers and numeric tokens where appropriate.
- Model instructions should follow the user's current app language unless the user explicitly requests another language.
- All safety patterns must be language-aware; a translation-only UI is not sufficient multilingual safety.
- Do not silently ship English fallback as complete Arabic localization. Track untranslated strings.

## Release gates

Do not publish a production APK until the Guardian policy path, OTP redaction, storage encryption decision, prompt-injection test corpus, signing/reproducible build provenance, permission UX and privacy disclosures have passed review.
