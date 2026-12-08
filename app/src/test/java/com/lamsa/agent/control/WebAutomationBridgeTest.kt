package com.lamsa.agent.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAutomationBridgeTest {

    @Test fun numberingScriptNumbersVisibleInteractables() {
        val script = WebAutomationBridge.numberingScript(maxElements = 60)
        assertTrue(script.contains("data-lamsa-idx"))
        assertTrue(script.contains("a[href], button, input, select, textarea"))
        assertTrue(script.contains("role=button"))
        assertTrue(script.contains("getBoundingClientRect"))
        assertTrue(script.contains("__lamsaNodes"))
        assertTrue(script.contains("60"))
    }

    @Test fun prefixAndScriptsAreConsistent() {
        assertEquals("window.__lamsaDom && window.__lamsaDom()", WebAutomationBridge.JS_PREFIX)
        assertTrue(WebAutomationBridge.numberingScript().contains("__lamsaDom"))
    }

    @Test fun clickScriptTargetsIndex() {
        val script = WebAutomationBridge.clickScript(7)
        assertTrue(script.contains("__lamsaNodes[7]"))
        assertTrue(script.contains("el.click()"))
        assertTrue(script.contains("scrollIntoView"))
    }

    @Test fun typeScriptEscapesQuotesAndNewlines() {
        val script = WebAutomationBridge.typeScript(3, "O'Neill \"said\"\nline2\\path")
        assertTrue(script.contains("__lamsaNodes[3]"))
        assertTrue(script.contains("O\\'Neill \\\"said\\\"\\nline2\\\\path"))
        assertTrue(script.contains("dispatchEvent(new Event('input'"))
        assertTrue(script.contains("dispatchEvent(new Event('change'"))
        assertFalse(script.contains("O'Neill"))
    }

    @Test fun readScriptReadsElementOrBody() {
        val elementRead = WebAutomationBridge.readScript(2)
        assertTrue(elementRead.contains("__lamsaNodes[2]"))
        val bodyRead = WebAutomationBridge.readScript(null)
        assertTrue(bodyRead.contains("document.body.innerText"))
        assertTrue(bodyRead.contains("4000"))
    }
}
