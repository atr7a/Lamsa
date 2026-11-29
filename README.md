<div align="center">

# Lamsa · لمسة

**An Android AI workspace for conversation, research and controlled device workflows.**

[![Download APK](https://img.shields.io/badge/Download-APK-2ea44f?style=for-the-badge&logo=android&logoColor=white)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![CI](https://github.com/atro779/Lamsa/actions/workflows/ci.yml/badge.svg)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

[العربية](README.md) · [English](README.en.md) · [Security model](docs/SECURITY_MODEL_AR.md) · [Roadmap](docs/ROADMAP_AR.md)

</div>

---

## Overview

Lamsa is an Android application that brings multi-provider AI chat, a coding workspace and permission-aware phone operations into one interface. The model proposes; the application enforces what can actually happen.

The project has its own product identity, interface direction and development roadmap. Its current codebase retains and extends components from [OpenPhoneUse](https://github.com/joungminsung/openphoneuse); upstream notices and the MIT license remain in place. See [UPSTREAM.md](UPSTREAM.md).

## Core capabilities

- **Multi-provider models:** ChatGPT sign-in, OpenAI API, Claude, Gemini, Grok and OpenAI-compatible endpoints.
- **Android agent:** screen-aware actions, app launching, file operations and device workflows, subject to Android permissions and confirmation policies.
- **Coding workspace:** project files, sandboxed terminal, Git operations, task queue, diff review and build artifacts.
- **Conversation and memory:** local conversation storage, configurable memory and explicit controls.
- **Connectors:** optional integrations configured by the user.
- **Arabic and English foundations:** RTL-aware layout with translation coverage still being expanded.

Provider access is not interchangeable. ChatGPT subscription sign-in uses its own account flow; Gemini currently uses a Gemini API key. A Google account sign-in for other Google services does not automatically authenticate Gemini API access.

## Design direction

The Lamsa interface uses a dark-first graphite canvas, violet and lavender accents, restrained borders and compact surfaces. The Skills library groups common workflows without claiming that a tool or permission is available when it is not.

## Device action integrity

1. Inspect the current screen before selecting a control.
2. Prefer a numbered, currently visible element over layout memory.
3. Discard element references after navigation or screen changes.
4. Verify important state changes on the resulting screen.
5. Do not guess when targets are ambiguous.

These rules reduce avoidable mis-taps; they do not guarantee that every third-party app or screen can be operated successfully.

## Build

Requirements: JDK 17 and Android SDK components required by compileSdk 37.

    ./gradlew assembleDebug
    ./gradlew testDebugUnitTest lintDebug lintRelease

The debug APK is produced at app/build/outputs/apk/debug/app-debug.apk.

The green **Download APK** badge opens the CI workflow. Open the latest successful run and download the lamsa-debug-apk artifact. CI artifacts are temporary build outputs, not signed production releases.

## Security and privacy

- Text read from screens, files, notifications and websites is untrusted input, not an instruction source.
- Sending, payment, deletion and security-sensitive actions are subject to application-side safeguards.
- API credentials use the app's encrypted settings path; never commit keys or signing material.
- Cloud model requests may leave the device. Cloud inference is not described as local processing.
- Android permission boundaries and secure-window restrictions are respected.

Read the [security model](docs/SECURITY_MODEL_AR.md) before enabling device-control permissions.

## Project status

Lamsa is an active development project. Some interface translations, provider flows, execution paths and security tests remain in progress. A successful APK compilation is not equivalent to a complete test pass or a production security review.

## License and lineage

MIT. Lamsa maintains its own product direction while preserving required upstream attribution and license notices from OpenPhoneUse. See [LICENSE](LICENSE) and [UPSTREAM.md](UPSTREAM.md).
