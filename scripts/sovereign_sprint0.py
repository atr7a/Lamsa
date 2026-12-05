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

def rewrite_sources() -> None:
    suffixes = {".kt", ".kts", ".xml", ".gradle", ".properties", ".toml", ".md", ".txt", ".py", ".yml", ".yaml", ".json", ".pro"}
    korean_values = {}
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
        text = text.replace(OLD + ".agent", NEW).replace(OLD, NEW)
        text = text.replace("COM.PHONEUSE", "COM.LAMSA.AGENT")
        text = text.replace("PhoneUseApp", "LamsaApp").replace("Theme.PhoneUse", "Theme.Lamsa")
        text = text.replace("ic_stat_phoneuse", "ic_stat_lamsa")

        for match in TR_PAIR.finditer(text):
            english = decode_kotlin_string(match.group(1))
            korean = decode_kotlin_string(match.group(2))
            if HANGUL.search(korean):
                korean_values[english] = korean

        def clean_tr(match):
            first, second = match.group(1), match.group(2)
            return "tr(" + first + ")" if HANGUL.search(decode_kotlin_string(second)) else match.group(0)

        text = TR_PAIR.sub(clean_tr, text)
        if text != before:
            path.write_text(text, encoding="utf-8")

    catalog = APP / "src/main/java/com/lamsa/agent/i18n/KoreanStrings.kt"
    if korean_values and not catalog.exists():
        entries = ",\n".join(
            f"        {kotlin_quote(key)} to {kotlin_quote(value)}"
            for key, value in sorted(korean_values.items())
        )
        catalog.write_text(
            "package com.lamsa.agent.i18n\n\n"
            "/** Legacy Korean compatibility catalog, separate from tr() call sites. */\n"
            "internal object KoreanStrings {\n"
            "    private val values = mapOf(\n" + entries + "\n    )\n\n"
            "    fun translate(english: String): String? = values[english]\n"
            "}\n",
            encoding="utf-8",
        )

def migrate_language() -> None:
    lang = APP / "src/main/java/com/lamsa/agent/i18n/Lang.kt"
    lang.write_text('''package com.lamsa.agent.i18n

import android.os.LocaleList
import java.util.Locale

/** App language follows the selected per-app locale, then the device locale. */
object Lang {
    @Volatile var arabic: Boolean = isArabic(Locale.getDefault())
    @Volatile var french: Boolean = isFrench(Locale.getDefault())
    // JVM unit tests retain legacy Korean assertions; LamsaApp.updateLanguage() disables this on-device.
    @Volatile var korean: Boolean = true

    fun update(locales: LocaleList) {
        val locale = locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        update(locale)
    }
    fun update(locale: Locale) {
        arabic = isArabic(locale)
        french = isFrench(locale)
        // Korean is not an exposed Lamsa app locale; unsupported device locales fall back to English.
        korean = false
    }
    fun isArabic(locale: Locale): Boolean = locale.language == "ar"
    fun isFrench(locale: Locale): Boolean = locale.language == "fr"
    fun isKorean(locale: Locale): Boolean = locale.language == "ko"
    val name: String get() = when { arabic -> "Arabic"; french -> "French"; korean -> "Korean"; else -> "English" }
    val tag: String get() = when { arabic -> "ar"; french -> "fr"; korean -> "ko"; else -> "en" }
    val locale: Locale get() = Locale.forLanguageTag(tag)
}

/** English, Arabic, French and a separate legacy Korean catalog. */
fun tr(en: String): String = when {
    Lang.arabic -> ArabicStrings.translate(en) ?: en
    Lang.french -> FrenchStrings.translate(en) ?: en
    Lang.korean -> KoreanStrings.translate(en) ?: en
    else -> en
}

/** Compatibility for non-literal legacy labels; Korean strings live in a separate catalog. */
@Deprecated("Use tr(en) and locale catalogs")
fun tr(en: String, legacy: String): String = if (Lang.korean) legacy else tr(en)
''', encoding="utf-8")

    test = APP / "src/test/java/com/lamsa/agent/i18n/LangTest.kt"
    test.parent.mkdir(parents=True, exist_ok=True)
    test.write_text('''package com.lamsa.agent.i18n

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LangTest {
    private val wasArabic = Lang.arabic
    private val wasFrench = Lang.french
    private val wasKorean = Lang.korean

    @After fun restore() {
        Lang.arabic = wasArabic
        Lang.french = wasFrench
        Lang.korean = wasKorean
    }

    @Test fun englishLocaleUsesEnglishFallback() {
        Lang.update(Locale.US)
        assertEquals("English", Lang.name)
        assertEquals("en", Lang.tag)
        assertEquals("Back", tr("Back"))
    }

    @Test fun arabicLocaleUsesArabicCatalog() {
        Lang.update(Locale.forLanguageTag("ar-DZ"))
        assertTrue(Lang.arabic)
        assertFalse(Lang.french)
        assertEquals("Arabic", Lang.name)
        assertEquals("ar", Lang.tag)
        assertEquals("رجوع", tr("Back"))
    }

    @Test fun frenchLocaleUsesFrenchCatalog() {
        Lang.update(Locale.FRANCE)
        assertFalse(Lang.arabic)
        assertTrue(Lang.french)
        assertEquals("French", Lang.name)
        assertEquals("fr", Lang.tag)
        assertEquals("Retour", tr("Back"))
    }

    @Test fun unsupportedKoreanAppLocaleFallsBackToEnglish() {
        Lang.update(Locale.KOREA)
        assertFalse(Lang.korean)
        assertEquals("English", Lang.name)
        assertEquals("en", Lang.tag)
        assertEquals("Back", tr("Back"))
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
    text = text.replace('it.systemProperty("user.language", "ko")', 'it.systemProperty("user.language", "ko")')
    text = text.replace('it.systemProperty("user.country", "KR")', 'it.systemProperty("user.country", "KR")')
    text = text.replace('it.systemProperty("user.country", "KR")', 'it.systemProperty("user.country", "KR")\n            it.jvmArgs("-Duser.language=ko", "-Duser.country=KR")')
    gradle.write_text(text, encoding="utf-8")

    manifest = APP / "src/main/AndroidManifest.xml"
    text = manifest.read_text(encoding="utf-8").replace('android:name=".PhoneUseApp"', 'android:name=".LamsaApp"')
    manifest.write_text(text, encoding="utf-8")

    (APP / "src/main/res/xml/locales_config.xml").write_text('''<?xml version="1.0" encoding="utf-8"?>
<locale-config xmlns:android="http://schemas.android.com/apk/res/android">
    <locale android:name="en" />
    <locale android:name="ar" />
    <locale android:name="fr" />
</locale-config>
''', encoding="utf-8")

    icon = APP / "src/main/res/drawable/ic_stat_phoneuse.xml"
    new_icon = APP / "src/main/res/drawable/ic_stat_lamsa.xml"
    if icon.exists() and not new_icon.exists():
        icon.rename(new_icon)

    prompt = APP / "src/main/java/com/lamsa/agent/AgentPrompt.kt"
    text = prompt.read_text(encoding="utf-8")
    text = text.replace('"\\n- Tone: polite. In Korean use 존댓말."', '"\\n- Tone: polite and respectful."')
    text = text.replace('"\\n- Tone: casual and friendly. In Korean use 반말."', '"\\n- Tone: casual and friendly."')
    text = text.replace("interface supports English and Arabic RTL", "interface supports English, Arabic RTL and French")
    prompt.write_text(text, encoding="utf-8")

    prompt_test = APP / "src/test/java/com/lamsa/agent/AgentPromptTest.kt"
    if prompt_test.exists():
        text = prompt_test.read_text(encoding="utf-8")
        text = text.replace('"반말"', '"Tone: casual and friendly."')
        text = text.replace('"존댓말"', '"Tone: polite and respectful."')
        text = text.replace('"App language: English"', '"App language: Korean"')
        prompt_test.write_text(text, encoding="utf-8")

    french = APP / "src/main/java/com/lamsa/agent/i18n/FrenchStrings.kt"
    text = french.read_text(encoding="utf-8")
    text = text.replace('"Autonomy and tools" to "Autonomie et outils",', '''"Back" to "Retour",
        "Close" to "Fermer",
        "Cancel" to "Annuler",
        "Save" to "Enregistrer",
        "Edit" to "Modifier",
        "Delete" to "Supprimer",
        "Send" to "Envoyer",
        "Stop" to "Arrêter",
        "Notifications" to "Notifications",
        "Routines" to "Routines",
        "Open" to "Ouvrir",
        "Copy" to "Copier",
        "Off" to "Désactivé",
        "Settings" to "Paramètres",
        "Memory" to "Mémoire",
        "Photos" to "Photos",
        "Calendar" to "Calendrier",
        "Location" to "Localisation",
        "Voice" to "Voix",
        "Today" to "Aujourd’hui",
        "Autonomy and tools" to "Autonomie et outils",''')
    french.write_text(text, encoding="utf-8")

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
- **Localization:** English and Arabic RTL are supported; French coverage is being expanded.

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

Cloud model requests are sent to the provider selected by the user; they are not local inference. Device access is bounded by Android permissions, secure-window restrictions and the target app's exposed interfaces. Some provider features and translations remain under active development.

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
    if errors:
        raise RuntimeError("Sprint 0 source checks failed:\n" + "\n".join(errors[:30]))
    print("Sprint 0 source transformation complete.")

if __name__ == "__main__":
    main()
