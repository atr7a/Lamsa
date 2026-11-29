---
name: lamsa-android-kotlin-ui
description: Build and maintain Lamsa's Android application using Kotlin, Jetpack Compose, Material 3, and its current architecture. Use for Android UI, Kotlin code, navigation, state, accessibility, performance, and tests.
---

# Lamsa Android Kotlin & UI Engineering

## Mandatory workflow
1. Inspect Gradle, app modules, current screen, navigation, state holders, and tests before editing.
2. Preserve the existing architecture and use current tokens/components; do not introduce a second UI framework.
3. Make narrow vertical changes. Keep UI, domain logic, and persistence separated using established patterns.
4. Use coroutines and Flow for asynchronous work; never block the main thread.
5. Support Arabic RTL and English LTR, font scaling, TalkBack labels, and touch targets.
6. Implement loading, empty, error, offline, permission-denied, and success states where relevant.
7. Add tests for changed behavior and run narrow tests before the full Gradle suite.
8. Report actual commands and results. Never claim a build passed unless the command ran and exit status was checked.

## Lamsa constraints
- Preserve AccessibilityService, phone-control, MCP, coding workspace, audit and risk controls.
- Do not broaden Android permissions without a feature requirement.
- Never put provider keys, tokens, passwords, or signing material in source control.
- Do not log prompts, chat bodies, tokens, or sensitive user data.
- Follow the product palette and design reference in docs/media.
- Prefer shared composables and design tokens over copied ad-hoc layouts.
