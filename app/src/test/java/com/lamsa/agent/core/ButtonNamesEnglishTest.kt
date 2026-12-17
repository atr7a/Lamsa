package com.lamsa.agent.core

import com.lamsa.agent.cards.CardJson
import com.lamsa.agent.cards.PermissionCard
import com.lamsa.agent.cards.RoutineCard
import com.lamsa.agent.connectors.GoogleTools
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.phone.ConfirmGate
import com.lamsa.agent.phone.ConfirmKind
import com.lamsa.agent.phone.RunTrigger
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ButtonNamesEnglishTest {
    private val HANGUL = Regex("[\\uAC00-\\uD7AF]")
    private var savedArabic = false

    @Before fun english() { savedArabic = Lang.arabic; Lang.arabic = false }
    @After fun restore() { Lang.arabic = savedArabic }

    @Test fun descriptionsNameNoKoreanButton() {
        val specs = PhoneToolSpecs.all + RoutineModule.SPECS
        for (n in listOf("calendar_add", "photos_album", "make_routine")) {
            val d = specs.first { it.name == n }.description
            assertFalse(n + ": " + d, HANGUL.containsMatchIn(d))
        }
    }

    @Test fun confirmRefusalNamesTheEnglishButton() {
        val r = ConfirmGate.refusal(ConfirmKind.EVENT, RunTrigger.Other, tainted = false)!!
        assertTrue(r, r.contains("[Save as is]"))
        assertFalse(r, HANGUL.containsMatchIn(r))
        val a = ConfirmGate.refusal(ConfirmKind.ALBUM, RunTrigger.Other, tainted = false)!!
        assertTrue(a, a.contains("[Make album]"))
    }

    @Test fun historySummariesNameTheEnglishButtons() {
        val p = CardJson.summary(PermissionCard("Location", listOf("x")))
        assertTrue(p, p.contains("[Allow permission]"))
        assertFalse(p, HANGUL.containsMatchIn(p))
        val r = CardJson.summary(RoutineCard(kotlinx.serialization.json.Json.parseToJsonElement("""{"title":"Brief","trigger":{"type":"time","hour":7,"minute":30},"action":{"type":"ask","prompt":"brief me"}}""") as kotlinx.serialization.json.JsonObject))
        assertTrue(r, r.contains("[Save routine]"))
        assertFalse(r, HANGUL.containsMatchIn(r))
    }

    @Test fun googleToolsUseTheEnglishConnectorTag() {
        val d = GoogleTools(com.lamsa.agent.connectors.GoogleApi(okhttp3.OkHttpClient(), token = { "t" })).specs
        assertTrue(d.isNotEmpty() && d.all { it.description.startsWith("[Google connector] ") })
    }
}
