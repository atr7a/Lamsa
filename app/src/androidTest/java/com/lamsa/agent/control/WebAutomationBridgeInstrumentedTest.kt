package com.lamsa.agent.control

import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Issue #7 closed: the bridge is exercised against a REAL WebView with a local page — element
 * numbering, click, type (with reactive events) and read, including waiting for a DOM change.
 * Runs only on a device/emulator (`connectedDebugAndroidTest`); the JVM suite never counts it.
 */
@RunWith(AndroidJUnit4::class)
class WebAutomationBridgeInstrumentedTest {

    private val page = """
        <!DOCTYPE html><html><body>
        <input id='q' oninput="document.getElementById('echo').textContent=this.value">
        <button id='go' onclick="document.getElementById('done').textContent='clicked'">Go</button>
        <p id='echo'></p><p id='done'></p>
        </body></html>
    """.trimIndent()

    private fun withWebView(block: suspend (WebView) -> Unit) = runBlocking {
        val scenario = ActivityScenario.launch(com.lamsa.agent.control.WebViewHostActivity::class.java)
        scenario.onActivity { activity ->
            runBlocking {
                val webView = WebView(activity).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                }
                activity.setContentView(webView)
                withTimeout(10_000) {
                    webView.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
                    block(webView)
                }
            }
        }
        scenario.close()
    }

    private suspend fun eval(webView: WebView, script: String): String {
        val latch = java.util.concurrent.CountDownLatch(1)
        var result = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            webView.evaluateJavascript(script) { value ->
                result = value
                latch.countDown()
            }
        }
        assertTrue("evaluateJavascript never returned", latch.await(5, java.util.concurrent.TimeUnit.SECONDS))
        return result
    }

    @Test
    fun numberingClickTypeAndReadWorkOnARealWebView() = withWebView { webView ->
        Thread.sleep(500)
        val inventory = eval(webView, WebAutomationBridge.numberingScript())
        assertTrue("inventory must list the button and the input: $inventory", inventory.contains("\"button\"") && inventory.contains("\"text\""))

        assertEquals("""{"ok":true,"clicked":1}""".replace(" ", ""), eval(webView, WebAutomationBridge.clickScript(1)).replace(" ", ""))
        val done = eval(webView, WebAutomationBridge.readScript(2))
        assertTrue("click must change the DOM: $done", done.contains("clicked"))

        assertEquals("""{"ok":true,"typed":0}""", eval(webView, WebAutomationBridge.typeScript(0, "لمسة")).replace(" ", ""))
        val echo = eval(webView, WebAutomationBridge.readScript(3))
        assertTrue("typed text must reach the page (reactive event fired): $echo", echo.contains("لمسة"))
    }
}
