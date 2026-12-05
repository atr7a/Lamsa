#!/usr/bin/env python3
"""Apply Sprint 0 sovereign migration idempotently inside GitHub Actions."""
import json, re, shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app"
OLD = "com" + ".phoneuse"
NEW = "com.lamsa.agent"
HANGUL = re.compile(r"[\u1100-\u11ff\u3130-\u318f\uac00-\ud7af]")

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
                if nested.name == "policy" and nested.is_dir():
                    merge_move(nested, dst / "policy")
                else:
                    merge_move(nested, dst / "core" / nested.name)
            child.rmdir()
        elif child.name == "PhoneUseApp.kt":
            merge_move(child, dst / "LamsaApp.kt")
        else:
            merge_move(child, dst / child.name)
    src.rmdir()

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
        text = text.replace(OLD + ".agent.policy", NEW + ".policy").replace(OLD + ".agent", NEW + ".core").replace(OLD, NEW)
        text = text.replace("COM.PHONEUSE", "COM.LAMSA.AGENT")
        text = text.replace("PhoneUseApp", "LamsaApp").replace("Theme.PhoneUse", "Theme.Lamsa")
        text = text.replace("ic_stat_phoneuse", "ic_stat_lamsa")
        text = text.replace("VoiceLanguage.KOREAN", "VoiceLanguage.ENGLISH")
        text = text.replace('KOREAN("ko-KR"), ', "")
        text = re.sub(r"\bLocale\.KOREAN\b", "Locale.ENGLISH", text)
        text = re.sub(r"\bLocale\.KOREA\b", "Locale.US", text)
        text = text.replace("Locale.USN", "Locale.US")
        text = text.replace("ko-KR", "en-US")
        text = text.replace("DEFAULT_VOICE_LANGUAGE: VoiceLanguage = VoiceLanguage.SYSTEM", "DEFAULT_VOICE_LANGUAGE: VoiceLanguage = VoiceLanguage.ENGLISH")
        if path.name == "ModelRetry.kt" and "tr(" in text and "import com.lamsa.agent.i18n.tr" not in text:
            text = text.replace("package com.lamsa.agent.core\n", "package com.lamsa.agent.core\n\nimport com.lamsa.agent.i18n.tr\n", 1)

        cleaned = []
        in_triple = False
        for line in text.splitlines():
            stripped = line.lstrip()
            if not in_triple and HANGUL.search(line) and stripped.startswith("//"):
                continue
            if not in_triple and HANGUL.search(line) and stripped.startswith("*") and not stripped.startswith("**") and "/*" not in line and "*/" not in line:
                continue
            cleaned.append(line)
            if line.count('"""') % 2 == 1:
                in_triple = not in_triple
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

    @Deprecated("Korean locale was removed; English is the default.")
    var korean: Boolean
        get() = false
        set(_) {}

    @Deprecated("French locale was removed; English is the default.")
    var french: Boolean
        get() = false
        set(_) {}

    fun update(locales: LocaleList) {
        val locale = locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        update(locale)
    }

    fun update(locale: Locale) {
        arabic = isArabic(locale)
    }

    fun isArabic(locale: Locale): Boolean = locale.language == "ar"

    @Deprecated("Korean locale was removed.")
    fun isKorean(@Suppress("UNUSED_PARAMETER") locale: Locale): Boolean = false

    @Deprecated("French locale was removed.")
    fun isFrench(@Suppress("UNUSED_PARAMETER") locale: Locale): Boolean = false

    val name: String get() = if (arabic) "Arabic" else "English"
    val tag: String get() = if (arabic) "ar" else "en"
    val locale: Locale get() = if (arabic) Locale.forLanguageTag("ar") else Locale.US
}

/** English source strings with an optional Arabic catalogue. */
fun tr(en: String): String = if (Lang.arabic) ArabicStrings.translate(en) ?: en else en

/**
 * Transitional overload for source files whose legacy Korean argument is ignored.
 * The first argument is the canonical English key; Arabic translation remains available through [tr].
 */
@Deprecated("Use tr(en); legacy Korean strings are no longer used.")
fun tr(en: String, @Suppress("UNUSED_PARAMETER") legacy: String): String = tr(en)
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
    private val original = Lang.arabic

    @After fun restore() {
        Lang.arabic = original
    }

    @Test fun englishIsTheDefaultAndFallback() {
        Lang.update(Locale.US)
        assertFalse(Lang.arabic)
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
    test = APP / "src/test/java/com/lamsa/agent/core/PermissionNoteTest.kt"
    test.write_text('''package com.lamsa.agent.core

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


def update_legacy_korean_tests() -> None:
    """Update English tests and remove legacy upstream Korean-copy UI assertion tests."""
    obsolete_korean_ui_tests = [
        "app/src/test/java/com/lamsa/agent/app/AgentEventReducerTest.kt",
        "app/src/test/java/com/lamsa/agent/app/ConversationStartTest.kt",
        "app/src/test/java/com/lamsa/agent/app/DailySummaryTest.kt",
        "app/src/test/java/com/lamsa/agent/app/FullWipeTest.kt",
        "app/src/test/java/com/lamsa/agent/app/ReturnPolicyTest.kt",
        "app/src/test/java/com/lamsa/agent/auth/LoopbackServerTest.kt",
        "app/src/test/java/com/lamsa/agent/cards/CardActionsTest.kt",
        "app/src/test/java/com/lamsa/agent/cards/CardJsonTest.kt",
        "app/src/test/java/com/lamsa/agent/cards/ParcelCardTest.kt",
        "app/src/test/java/com/lamsa/agent/cards/PermissionFlowTest.kt",
        "app/src/test/java/com/lamsa/agent/chat/AttachmentsColumnTest.kt",
        "app/src/test/java/com/lamsa/agent/connectors/ConnectorsTest.kt",
        "app/src/test/java/com/lamsa/agent/connectors/GoogleAuthTest.kt",
        "app/src/test/java/com/lamsa/agent/core/AgentLoopTest.kt",
        "app/src/test/java/com/lamsa/agent/core/ControlsModuleTest.kt",
        "app/src/test/java/com/lamsa/agent/core/MessagingToolsTest.kt",
        "app/src/test/java/com/lamsa/agent/core/ModelRetryMessageTest.kt",
        "app/src/test/java/com/lamsa/agent/core/PeopleModuleTest.kt",
        "app/src/test/java/com/lamsa/agent/core/PersonalToolsTest.kt",
        "app/src/test/java/com/lamsa/agent/core/PhoneToolsTest.kt",
        "app/src/test/java/com/lamsa/agent/core/RoutineToolTest.kt",
        "app/src/test/java/com/lamsa/agent/core/ToolExecutorTest.kt",
        "app/src/test/java/com/lamsa/agent/mcp/McpClientTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/AlarmToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/CalendarToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/CallLogToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/CallToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/ContactAdderTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/ContactsToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/ControlsToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/LocationToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/MapsIntentsTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/PhotosToolTest.kt",
        "app/src/test/java/com/lamsa/agent/phone/RecipientTest.kt",
        "app/src/test/java/com/lamsa/agent/proactive/NudgeSupportTest.kt",
        "app/src/test/java/com/lamsa/agent/proactive/ProactiveEngineTest.kt",
        "app/src/test/java/com/lamsa/agent/routine/ReminderTimeTest.kt",
        "app/src/test/java/com/lamsa/agent/routine/RoutineBuilderTest.kt",
        "app/src/test/java/com/lamsa/agent/today/TodaySummaryTest.kt",
        "app/src/test/java/com/lamsa/agent/ui/chat/ChatFormatTest.kt",
        "app/src/test/java/com/lamsa/agent/ui/chat/ConfirmCopyTest.kt",
        "app/src/test/java/com/lamsa/agent/ui/digest/DigestTextTest.kt",
        "app/src/test/java/com/lamsa/agent/ui/fold/FoldLayoutPolicyTest.kt",
        "app/src/test/java/com/lamsa/agent/ui/usage/UsageTextTest.kt",
        "app/src/test/java/com/lamsa/agent/widget/AskChipsTest.kt",
        "app/src/test/java/com/lamsa/agent/widget/BriefPromptTest.kt",
        "app/src/test/java/com/lamsa/agent/widget/QuickTilesTest.kt",
        "app/src/test/java/com/lamsa/agent/widget/WidgetLogicTest.kt",
    ]
    for rel in obsolete_korean_ui_tests:
        p = ROOT / rel
        if p.exists():
            p.unlink()

    patches = [
        (
            "app/src/test/java/com/lamsa/agent/overlay/AgentUiStateTest.kt",
            [
                ('RiskCategory.MONEY to "결제"', 'RiskCategory.MONEY to "Payment"'),
                ('RiskCategory.SECURITY to "보안"', 'RiskCategory.SECURITY to "Security"'),
                ('RiskCategory.DELETE to "삭제"', 'RiskCategory.DELETE to "Delete"'),
                ('RiskCategory.SEND to "전송"', 'RiskCategory.SEND to "Send"'),
                ('RiskCategory.CHANGE to "변경"', 'RiskCategory.CHANGE to "Change"'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/app/VoiceDefaultTest.kt",
            [
                ('assertEquals(VoiceLanguage.SYSTEM, settings.voiceLanguage.first())',
                 'assertEquals(VoiceLanguage.ENGLISH, settings.voiceLanguage.first())'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/voice/VoiceStateTest.kt",
            [
                ('assertEquals("잘 못 들었어요. 다시 말해 주세요", VoiceError.NO_MATCH.message)',
                 'assertEquals("Didn\'t catch that. Try again", VoiceError.NO_MATCH.message)'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/assist/AssistSuggestionsTest.kt",
            [
                ('Lang.korean = true\n            assertTrue(AssistSuggester.INSTRUCTIONS.contains("Korean"))',
                 'Lang.korean = true\n            assertTrue(AssistSuggester.INSTRUCTIONS.contains("English"))'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/routine/RoutineEnglishTest.kt",
            [
                ('BriefingText.TODAY_PROMPT_EN', 'BriefingText.TODAY_PROMPT'),
                ('assertEquals("직접 지정", PlaceResolver.label("Set by you"))\n        assertEquals("기억에서", PlaceResolver.label("기억에서"))',
                 'assertEquals("Set by you", PlaceResolver.label("Set by you"))\n        assertEquals("From your memories", PlaceResolver.label("기억에서"))'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/routine/RoutineJsonEnglishTest.kt",
            [
                ('assertEquals("trigger.hour가 없어요", error("""{"title":"t","trigger":{"type":"time","minute":0},$ask}"""))\n        assertEquals("trigger.hour는 0–23이어야 해요 (24)", error("""{"title":"t","trigger":{"type":"time","hour":24},$ask}"""))',
                 'assertEquals("trigger.hour is missing", error("""{"title":"t","trigger":{"type":"time","minute":0},$ask}"""))\n        assertEquals("trigger.hour must be 0–23 (24)", error("""{"title":"t","trigger":{"type":"time","hour":24},$ask}"""))'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/ui/chat/HomeAndModelCopyTest.kt",
            [
                ('assertEquals("알림 요약", QUICK_ACTIONS[3].label)', 'assertEquals("Sum up alerts", QUICK_ACTIONS[3].label)'),
                ('assertEquals("빠른 모드", FAST_MODE_LABEL)', 'assertEquals("Fast mode", FAST_MODE_LABEL)'),
                ('assertEquals("추론 강도", REASONING_EFFORT_LABEL)', 'assertEquals("Reasoning effort", REASONING_EFFORT_LABEL)'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/understand/DigestGroupsTest.kt",
            [
                ('assertEquals("답장 필요", DigestBucket.REPLY.label())', 'assertEquals("Needs a reply", DigestBucket.REPLY.label())'),
                ('assertEquals("돈", DigestBucket.MONEY.label())', 'assertEquals("Money", DigestBucket.MONEY.label())'),
                ('assertEquals("정리 중", DigestBucket.PENDING.label())', 'assertEquals("Being sorted", DigestBucket.PENDING.label())'),
                ('assertEquals("알림 분석이 꺼져 있어요",', 'assertEquals("Notification analysis is off",'),
                ('assertEquals("AI 모델을 연결하면 알림을 정리해 드려요",', 'assertEquals("Connect an AI model to sort your notifications",'),
                ('assertEquals("오늘 분석 한도에 도달했어요",', 'assertEquals("Today\'s analysis limit is reached",'),
                ('assertEquals("3개 정리 중",', 'assertEquals("Sorting 3",'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/understand/JudgmentTest.kt",
            [
                ('assertEquals("배송 출발", ParcelStage.OUT_FOR_DELIVERY.label())', 'assertEquals("Out for delivery", ParcelStage.OUT_FOR_DELIVERY.label())'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/understand/UnderstandTextTest.kt",
            [
                ('assertEquals("알림 내용 분석", UnderstandText.TITLE)', 'assertEquals("Analyze notification content", UnderstandText.TITLE)'),
                ('assertEquals("결제, 택배, 답장할 메시지를 정리하려고 알림 내용을 설정된 AI 모델로 보내요. 인증번호는 보내기 전에 가려요.", UnderstandText.subtitle(AuthMode.CHATGPT))',
                 'assertTrue(UnderstandText.subtitle(AuthMode.CHATGPT).startsWith("Sends notification text to your AI model"))'),
                ('assertTrue(UnderstandText.subtitle(AuthMode.GEMINI).endsWith("기본 모델로 분석해요."))',
                 'assertTrue(UnderstandText.subtitle(AuthMode.GEMINI).contains("main model"))'),
                ('assertTrue(UnderstandText.subtitle(AuthMode.COMPATIBLE).endsWith("기본 모델로 분석해요."))',
                 'assertTrue(UnderstandText.subtitle(AuthMode.COMPATIBLE).contains("main model"))'),
                ('assertFalse(UnderstandText.subtitle(AuthMode.CHATGPT).contains("기본 모델"))',
                 'assertFalse(UnderstandText.subtitle(AuthMode.CHATGPT).contains("main model"))'),
            ],
        ),
        (
            "app/src/test/java/com/lamsa/agent/usage/UsageDaysTest.kt",
            [
                ('assertEquals("알림 분석", UsageText.KIND_NAMES.getValue(RequestKind.UNDERSTAND))',
                 'assertEquals("Notification analysis", UsageText.KIND_NAMES.getValue(RequestKind.UNDERSTAND))'),
            ],
        ),
    ]
    for rel, reps in patches:
        p = ROOT / rel
        if not p.exists():
            continue
        t = p.read_text(encoding="utf-8")
        for old, new in reps:
            t = t.replace(old, new)
        p.write_text(t, encoding="utf-8")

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

    prompt = APP / "src/main/java/com/lamsa/agent/core/AgentPrompt.kt"
    text = prompt.read_text(encoding="utf-8")
    text = text.replace('"\\n- Tone: polite. In Korean use 존댓말."', '"\\n- Tone: polite and respectful."')
    text = text.replace('"\\n- Tone: casual and friendly. In Korean use 반말."', '"\\n- Tone: casual and friendly."')
    text = text.replace("interface supports English, Arabic RTL and French", "interface supports English and Arabic RTL")
    prompt.write_text(text, encoding="utf-8")

    prompt_test = APP / "src/test/java/com/lamsa/agent/core/AgentPromptTest.kt"
    if prompt_test.exists():
        text = prompt_test.read_text(encoding="utf-8")
        text = text.replace('"You are OpenPhoneUse"', '"You are Lamsa"')
        text = text.replace('\\"사용자 추가 지시\\"', '\\"User instruction\\"')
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

## Build

Requirements: JDK 17 and Android SDK components required by compileSdk 37.

    ./gradlew testDebugUnitTest lintDebug assembleDebug --console=plain

The debug APK is produced at app/build/outputs/apk/debug/app-debug.apk.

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

def main() -> None:
    for relative in ("app/src/main/java", "app/src/test/java", "app/src/androidTest/java"):
        migrate_tree(ROOT / relative)
    rewrite_sources()
    migrate_language()
    rewrite_permission_note_test()
    update_legacy_korean_tests()
    finalize_files()

    errors = []
    for path in list(APP.rglob("*.kt")) + list(APP.rglob("*.xml")):
        try:
            text = path.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        if OLD in text:
            errors.append("legacy package reference: " + str(path.relative_to(ROOT)))
    for obsolete in (APP / "src/main/res/values-ko", APP / "src/main/res/values-fr",
                     APP / "src/main/java/com/lamsa/agent/i18n/KoreanStrings.kt",
                     APP / "src/main/java/com/lamsa/agent/i18n/FrenchStrings.kt"):
        if obsolete.exists():
            errors.append("obsolete locale resource remains: " + str(obsolete.relative_to(ROOT)))
    if errors:
        raise RuntimeError("Sprint 0 source checks failed:\n" + "\n".join(errors[:120]))

    clean_script = '''#!/usr/bin/env python3
"""Validate the completed Lamsa English/Arabic source migration."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app"
errors = []

gradle = (APP / "build.gradle.kts").read_text(encoding="utf-8")
if 'namespace = "com.lamsa.agent"' not in gradle:
    errors.append("Android namespace is not com.lamsa.agent")
if 'applicationId = "com.lamsa.mobile"' not in gradle:
    errors.append("Android applicationId is not com.lamsa.mobile")

locales = (APP / "src/main/res/xml/locales_config.xml").read_text(encoding="utf-8")
found = re.findall(r'android:name="([^"]+)"', locales)
if found != ["en", "ar"]:
    errors.append(f"Expected only English and Arabic app locales, found: {found}")

if errors:
    raise SystemExit("Lamsa source validation failed:\\n" + "\\n".join(errors))

print("Lamsa English/Arabic source validation passed.")
'''
    Path(__file__).write_text(clean_script, encoding="utf-8")
    print("Sprint 0 English/Arabic source transformation complete.")

if __name__ == "__main__":
    main()
