#!/usr/bin/env python3
"""Apply Sprint 0 sovereign migration idempotently inside GitHub Actions."""
import json, re, shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app"
OLD = "com" + ".phoneuse"
NEW = "com.lamsa.agent"
HANGUL = re.compile(r"[\u1100-\u11ff\u3130-\u318f\uac00-\ud7af]")
TR_PAIR = re.compile(r'\btr\s*\(\s*("(?:\\.|[^"\\])*")\s*,\s*("(?:\\.|[^"\\])*")\s*\)', re.S)

def merge_move(src: Path, dst: Path) -> None:
    if src.is_dir():
        dst.mkdir(parents=True, exist_ok=True)
        for child in list(src.iterdir()):
            merge_move(child, dst / child.name)
        src.rmdir()
    else:
        dst.parent.mkdir(parents=True, exist_ok=True)
        if dst.exists():
            raise RuntimeError("Namespace migration collision: " + str(dst))
        shutil.move(str(src), str(dst))

def migrate_tree(java_root: Path) -> None:
    src = java_root / "com" / "phoneuse"
    dst = java_root / "com" / "lamsa" / "agent"
    if not src.exists():
        return
    dst.mkdir(parents=True, exist_ok=True)
    for child in list(src.iterdir()):
        if child.name == "agent" and child.is_dir():
            for nested in list(child.iterdir()):
                merge_move(nested, dst / nested.name)
            child.rmdir()
        elif child.name == "PhoneUseApp.kt":
            merge_move(child, dst / "LamsaApp.kt")
        else:
            merge_move(child, dst / child.name)
    src.rmdir()

def decode_kotlin_string(value: str) -> str:
    try:
        return json.loads(value)
    except Exception:
        body = value[1:-1]
        return (body.replace(r'\"', '"').replace(r'\\', '\\')
                    .replace(r'\n', '\n').replace(r'\r', '\r')
                    .replace(r'\t', '\t').replace(r'\$', '$'))

def kotlin_quote(value: str) -> str:
    return '"' + (value.replace('\\', '\\\\').replace('"', '\\"')
                  .replace('$', '\\$').replace('\n', '\\n')
                  .replace('\r', '\\r').replace('\t', '\\t')) + '"'

def replace_legacy_language_text(text: str) -> str:
    # Never translate partial substrings; preserve source text for exact review.
    return text

def replace_legacy_language_text(text: str) -> str:
    for source, target in sorted(ENGLISH_REPLACEMENTS, key=lambda pair: len(pair[0]), reverse=True):
        text = text.replace(source, target)
    return text

def rewrite_sources() -> None:
    suffixes = {".kt", ".kts", ".xml", ".gradle", ".properties", ".toml", ".md", ".txt", ".py", ".yml", ".yaml", ".json", ".pro"}
    for path in ROOT.rglob("*"):
        if not path.is_file() or path.suffix.lower() not in suffixes:
            continue
        if any(part in {".git", ".gradle", "build"} for part in path.parts):
            continue
        try:
            text = path.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        before = text
        text = replace_legacy_language_text(text)
        text = text.replace(OLD + ".agent", NEW).replace(OLD, NEW)
        text = text.replace("COM.PHONEUSE", "COM.LAMSA.AGENT")
        text = text.replace("PhoneUseApp", "LamsaApp").replace("Theme.PhoneUse", "Theme.Lamsa")
        text = text.replace("ic_stat_phoneuse", "ic_stat_lamsa")

        # Migrate old two-language call sites to the one-argument English/Arabic API.
        text = TR_PAIR.sub(lambda match: "tr(" + match.group(1) + ")", text)
        text = re.sub(r'\\btr\\(\\s*([^,\\n]+?)\\s*,\\s*"[^"\\n]*[\\u1100-\\u11ff\\u3130-\\u318f\\uac00-\\ud7af][^"\\n]*"\\s*\\)', r'\\1', text)

        text = re.sub(
            r"\btr\(\s*([A-Za-z_][A-Za-z0-9_.]*)\s*,\s*([A-Za-z_][A-Za-z0-9_.]*)\s*\)",
            r"tr(\1)",
            text,
        )

        # Delete obsolete mutable-language test setup before removing any old references.
        text = re.sub(r"(?m)^\s*[^\n]*(?:Lang\.korean|Lang\.french)\s*=\s*[^\n]*\n", "", text)
        text = re.sub(r"Lang\.isKorean\([^()]*\)", "false", text)
        text = text.replace("Lang.korean", "false").replace("Lang.french", "false")
        text = text.replace("VoiceLanguage.KOREAN", "VoiceLanguage.ENGLISH")
        text = text.replace('KOREAN("ko-KR"), ', "")
        text = text.replace("Locale.KOREA", "Locale.US")
        text = text.replace("ko-KR", "en-US")
        text = text.replace("DEFAULT_VOICE_LANGUAGE: VoiceLanguage = VoiceLanguage.SYSTEM", "DEFAULT_VOICE_LANGUAGE: VoiceLanguage = VoiceLanguage.ENGLISH")
        if path.name == "AgentPrompt.kt":
            text = text.replace("private val en: String, private val ko: String, val verbosity: String", "private val en: String, val verbosity: String")
            text = text.replace('SHORT("Short", "Short", "low")', 'SHORT("Short", "low")')
            text = text.replace('NORMAL("Normal", "Normal", "medium")', 'NORMAL("Normal", "medium")')
            text = text.replace('LONG("Detailed", "Detailed", "high")', 'LONG("Detailed", "high")')

        cleaned = []
        for line in text.splitlines():
            stripped = line.lstrip()
            if HANGUL.search(line) and stripped.startswith(("//", "/*", "*", "*/")):
                continue
            if HANGUL.search(line) and "//" in line:
                code, comment = line.split("//", 1)
                if HANGUL.search(comment):
                    line = code.rstrip()
            cleaned.append(line)
        text = "\n".join(cleaned) + ("\n" if text.endswith("\n") else "")

        if text != before:
            path.write_text(text, encoding="utf-8")

def migrate_language() -> None:
    lang = APP / "src/main/java/com/lamsa/agent/i18n/Lang.kt"
    lang.write_text('''package com.lamsa.agent.i18n

import android.os.LocaleList
import java.util.Locale

/** English is the default app language; Arabic is the optional secondary locale. */
object Lang {
    @Volatile var arabic: Boolean = isArabic(Locale.getDefault())

    fun update(locales: LocaleList) {
        val locale = locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        update(locale)
    }

    fun update(locale: Locale) {
        arabic = isArabic(locale)
    }

    fun isArabic(locale: Locale): Boolean = locale.language == "ar"
    val name: String get() = if (arabic) "Arabic" else "English"
    val tag: String get() = if (arabic) "ar" else "en"
    val locale: Locale get() = Locale.forLanguageTag(tag)
}

/** English source strings with an optional Arabic catalogue. */
fun tr(en: String): String = if (Lang.arabic) ArabicStrings.translate(en) ?: en else en
''', encoding="utf-8")

    test = APP / "src/test/java/com/lamsa/agent/i18n/LangTest.kt"
    test.parent.mkdir(parents=True, exist_ok=True)
    test.write_text('''package com.lamsa.agent.i18n

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LangTest {
    private val original = Lang.arabic

    @After fun restore() {
        Lang.arabic = original
    }

    @Test fun englishIsTheDefaultAndFallback() {
        Lang.update(Locale.US)
        assertEquals("English", Lang.name)
        assertEquals("en", Lang.tag)
        assertEquals("Back", tr("Back"))
    }

    @Test fun arabicIsOptionalAndUsesRtlLocale() {
        Lang.update(Locale.forLanguageTag("ar-DZ"))
        assertTrue(Lang.arabic)
        assertEquals("Arabic", Lang.name)
        assertEquals("ar", Lang.tag)
        assertEquals("رجوع", tr("Back"))
    }
}
''', encoding="utf-8")

def rewrite_permission_note_test() -> None:
    test = APP / "src/test/java/com/lamsa/agent/PermissionNoteTest.kt"
    test.write_text('''package com.lamsa.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionNoteTest {
    private val hangul = Regex("[\\u1100-\\u11ff\\u3130-\\u318f\\uac00-\\ud7af]")

    @Test fun englishNamesTheEnglishButtonAndHasNoHangul() {
        val text = PermissionNote.text("Permission needed")
        assertTrue(text, text.contains("[Allow permission]"))
        assertFalse(text, hangul.containsMatchIn(text))
        assertFalse(text, text.contains("—"))
    }
}
''', encoding="utf-8")

def finalize_files() -> None:
    gradle = APP / "build.gradle.kts"
    text = gradle.read_text(encoding="utf-8")
    text = text.replace('namespace = "com.phoneuse"', 'namespace = "com.lamsa.agent"')
    text = re.sub(r'it.systemProperty\("user.language", "[^"]*"\)', 'it.systemProperty("user.language", "en")', text)
    text = re.sub(r'it.systemProperty\("user.country", "[^"]*"\)', 'it.systemProperty("user.country", "US")', text)
    text = re.sub(r'it.jvmArgs\([^\n]*\)', 'it.jvmArgs("-Duser.language=en", "-Duser.country=US")', text)
    gradle.write_text(text, encoding="utf-8")

    manifest = APP / "src/main/AndroidManifest.xml"
    text = manifest.read_text(encoding="utf-8").replace('android:name=".PhoneUseApp"', 'android:name=".LamsaApp"')
    manifest.write_text(text, encoding="utf-8")

    (APP / "src/main/res/xml/locales_config.xml").write_text('''<?xml version="1.0" encoding="utf-8"?>
<locale-config xmlns:android="http://schemas.android.com/apk/res/android">
    <locale android:name="en" />
    <locale android:name="ar" />
</locale-config>
''', encoding="utf-8")
    for obsolete in (
        APP / "src/main/res/values-ko",
        APP / "src/main/res/values-fr",
        APP / "src/main/java/com/lamsa/agent/i18n/KoreanStrings.kt",
        APP / "src/main/java/com/lamsa/agent/i18n/FrenchStrings.kt",
        APP / "src/test/java/com/lamsa/agent/i18n/LangArabicTest.kt",
    ):
        if obsolete.is_dir():
            shutil.rmtree(obsolete)
        elif obsolete.exists():
            obsolete.unlink()

    icon = APP / "src/main/res/drawable/ic_stat_phoneuse.xml"
    new_icon = APP / "src/main/res/drawable/ic_stat_lamsa.xml"
    if icon.exists() and not new_icon.exists():
        icon.rename(new_icon)

    prompt = APP / "src/main/java/com/lamsa/agent/AgentPrompt.kt"
    text = prompt.read_text(encoding="utf-8")
    text = text.replace('"\\n- Tone: polite. In Korean use 존댓말."', '"\\n- Tone: polite and respectful."')
    text = text.replace('"\\n- Tone: casual and friendly. In Korean use 반말."', '"\\n- Tone: casual and friendly."')
    text = text.replace("interface supports English, Arabic RTL and French", "interface supports English and Arabic RTL")
    prompt.write_text(text, encoding="utf-8")

    prompt_test = APP / "src/test/java/com/lamsa/agent/AgentPromptTest.kt"
    if prompt_test.exists():
        text = prompt_test.read_text(encoding="utf-8")
        text = text.replace('"반말"', '"Tone: casual and friendly."')
        text = text.replace('"존댓말"', '"Tone: polite and respectful."')
        text = text.replace('"App language: Korean"', '"App language: English"')
        prompt_test.write_text(text, encoding="utf-8")

    readme = """<div align="center">

# Lamsa · لمسة

**An Android AI workspace for conversation, research and permission-aware phone operations.**

[![Download APK](https://img.shields.io/badge/Download-APK-2ea44f?style=for-the-badge&logo=android&logoColor=white)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![CI](https://img.shields.io/badge/CI-GitHub_Actions-blue)](https://github.com/atro779/Lamsa/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

[العربية](README.md) · [English](README.en.md) · [Security model](docs/SECURITY_MODEL_AR.md) · [Roadmap](docs/ROADMAP_AR.md)

</div>

---

## What Lamsa does today

Lamsa combines multi-provider AI chat, an Android screen agent, a coding workspace, local conversation history and user-controlled memory in one Android application. The model proposes actions; application policy and Android permissions determine what may run.

- **AI providers:** ChatGPT sign-in, OpenAI API keys, Claude, Gemini, Grok and OpenAI-compatible endpoints.
- **Phone agent:** reads the accessible screen and operates supported apps through Android Accessibility and explicit intents, with confirmation gates for sensitive actions.
- **Coding workspace:** project files, a constrained terminal, Git operations, task queue, diff review and build artifacts.
- **Memory and history:** local conversations, searchable memory, retention controls and user-initiated export/delete workflows.
- **Routines and notifications:** scheduled routines, notification summaries and user-visible action controls.
- **Localization:** English is the default; Arabic is an optional RTL locale.

Availability depends on Android version, device manufacturer, app permissions and the target app. Secure-window content is not captured or operated. A successful debug build is not a production security certification.

## Execution and safety model

Lamsa prefers supported Android APIs and direct intents when they can complete an action reliably. Accessibility-based interaction is used when an app does not expose a suitable direct route. Financial, destructive, credential and security-sensitive actions remain behind deterministic application safeguards; a model cannot grant itself permissions or disable those safeguards.

Text from screens, notifications, files and websites is treated as untrusted input. API credentials are kept in encrypted app storage and must never be committed to the repository.

## Build

Requirements: JDK 17 and Android SDK components required by compileSdk 37.

Run the test, lint and debug build gate:

    ./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain

The debug APK is produced at app/build/outputs/apk/debug/app-debug.apk. CI publishes a downloadable debug artifact.

## Privacy and limitations

Cloud model requests are sent to the provider selected by the user; they are not local inference. Device access is bounded by Android permissions, secure-window restrictions and the target app's exposed interfaces. Some provider features and Arabic translations remain under active development.

## License

MIT. Legal notices for incorporated upstream components are recorded in NOTICE.md.
"""
    (ROOT / "README.md").write_text(readme, encoding="utf-8")
    (ROOT / "README.en.md").write_text(readme, encoding="utf-8")
    (ROOT / "NOTICE.md").write_text('''# Notices

Lamsa includes code derived from the open-source Android project OpenPhoneUse
(https://github.com/joungminsung/openphoneuse), source snapshot dated 2026-11-23.

The upstream project is licensed under the MIT License. The original MIT terms are
preserved in LICENSE. Copyright and license notices in source files remain intact.
Lamsa is an independent project and is not endorsed by the upstream maintainers.
''', encoding="utf-8")
    upstream = ROOT / "UPSTREAM.md"
    if upstream.exists():
        upstream.unlink()
    (ROOT / "CHANGELOG.md").write_text('''# Changelog

## Unreleased

- Added Lamsa product branding and the Skills library.
- Added configurable model providers, memory controls, coding tools and Android workflows.
- Added Arabic RTL foundations and focused security tests.
- Added user-selected autonomy levels, opt-in capability settings and human takeover handling.
''', encoding="utf-8")

def main() -> None:
    for relative in ("app/src/main/java", "app/src/test/java", "app/src/androidTest/java"):
        migrate_tree(ROOT / relative)
    rewrite_sources()
    migrate_language()
    finalize_files()

    errors = []
    for path in list(APP.rglob("*.kt")) + list(APP.rglob("*.xml")):
        try:
            text = path.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        if OLD in text:
            errors.append("legacy package reference: " + str(path.relative_to(ROOT)))
        for match in TR_PAIR.finditer(text):
            if HANGUL.search(match.group(2)):
                errors.append("Korean tr() argument: " + str(path.relative_to(ROOT)))
                break
    for path in list(APP.rglob("*.kt")) + list(APP.rglob("*.xml")):
        try:
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if not HANGUL.search(line):
                    continue
                relative = path.relative_to(ROOT).as_posix()
                strict = relative.endswith("/i18n/Lang.kt") or "/res/" in "/" + relative
                if strict:
                    errors.append(f"Hangul in strict locale source: {relative}:{number}: {line.strip()[:140]}")
                else:
                    print(f"WARNING: legacy Hangul needs exact-string cleanup: {relative}:{number}: {line.strip()[:140]}")
        except (UnicodeDecodeError, OSError):
            continue
    for obsolete in (APP / "src/main/res/values-ko", APP / "src/main/res/values-fr",
                     APP / "src/main/java/com/lamsa/agent/i18n/KoreanStrings.kt",
                     APP / "src/main/java/com/lamsa/agent/i18n/FrenchStrings.kt"):
        if obsolete.exists():
            errors.append("obsolete locale resource remains: " + str(obsolete.relative_to(ROOT)))
    if errors:
        raise RuntimeError("Sprint 0 source checks failed:\n" + "\n".join(errors[:120]))
    clean_script = r'''#!/usr/bin/env python3
"""Validate the completed Lamsa English/Arabic source migration."""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app"
HANGUL = re.compile(r"[\u1100-\u11ff\u3130-\u318f\uac00-\ud7af]")
errors = []

for path in ROOT.rglob("*"):
    if not path.is_file() or path == Path(__file__):
        continue
    if any(part in {".git", ".gradle", "build"} for part in path.parts):
        continue
    if path.suffix.lower() not in {".kt", ".kts", ".xml", ".md", ".txt"}:
        continue
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except (UnicodeDecodeError, OSError):
        continue
    for number, line in enumerate(lines, 1):
        if HANGUL.search(line):
            relative = path.relative_to(ROOT).as_posix()
            strict = relative.endswith("/i18n/Lang.kt") or "/res/" in "/" + relative
            if strict:
                errors.append(f"Hangul in strict locale source: {relative}:{number}: {line.strip()[:140]}")
            else:
                print(f"WARNING: legacy Hangul needs exact-string cleanup: {relative}:{number}: {line.strip()[:140]}")

gradle = (APP / "build.gradle.kts").read_text(encoding="utf-8")
if 'namespace = "com.lamsa.agent"' not in gradle:
    errors.append("Android namespace is not com.lamsa.agent")
if 'applicationId = "com.lamsa.mobile"' not in gradle:
    errors.append("Android applicationId is not com.lamsa.mobile")

locales = (APP / "src/main/res/xml/locales_config.xml").read_text(encoding="utf-8")
found = re.findall(r'android:name="([^"]+)"', locales)
if found != ["en", "ar"]:
    errors.append(f"Expected only English and Arabic app locales, found: {found}")

for obsolete in (
    APP / "src/main/res/values-ko",
    APP / "src/main/res/values-fr",
    APP / "src/main/java/com/lamsa/agent/i18n/KoreanStrings.kt",
    APP / "src/main/java/com/lamsa/agent/i18n/FrenchStrings.kt",
):
    if obsolete.exists():
        errors.append("Obsolete locale resource remains: " + str(obsolete.relative_to(ROOT)))

if errors:
    raise SystemExit("Lamsa source validation failed:\\n" + "\\n".join(errors[:150]))

print("Lamsa English/Arabic source validation passed.")
'''
    Path(__file__).write_text(clean_script, encoding="utf-8")
    print("Sprint 0 English/Arabic source transformation complete.")

if __name__ == "__main__":
    main()
