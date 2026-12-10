package com.lamsa.agent.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URI

class AboutLinksTest {

    @Test
    fun `the official website constant is the https site`() {
        val uri = URI(AboutLinks.OFFICIAL_WEBSITE)
        assertEquals("https", uri.scheme)
        assertEquals("lamsa-agent.cv", uri.host)
        assertEquals("/", uri.path)
    }

    @Test
    fun `https urls are allowed out`() {
        assertEquals("https://lamsa-agent.cv/", AboutLinks.externalUrl("https://lamsa-agent.cv/"))
    }

    @Test
    fun `http, file and javascript schemes never leave the app`() {
        assertNull(AboutLinks.externalUrl("http://lamsa-agent.cv/"))
        assertNull(AboutLinks.externalUrl("file:///sdcard/x.html"))
        assertNull(AboutLinks.externalUrl("javascript:alert(1)"))
        assertNull(AboutLinks.externalUrl(""))
    }
}
