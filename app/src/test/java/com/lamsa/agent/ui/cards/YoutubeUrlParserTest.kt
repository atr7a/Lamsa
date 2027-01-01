package com.lamsa.agent.ui.cards

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YoutubeUrlParserTest {
    @Test
    fun watchAndShortUrlsUseOfficialNoCookieEmbed() {
        assertEquals(
            "https://www.youtube-nocookie.com/embed/abcdefghijk?playsinline=1",
            YoutubeUrlParser.embedUrl("https://www.youtube.com/watch?v=abcdefghijk"),
        )
        assertEquals(
            "https://www.youtube-nocookie.com/embed/abcdefghijk?playsinline=1",
            YoutubeUrlParser.embedUrl("https://youtu.be/abcdefghijk?t=10"),
        )
    }

    @Test
    fun pageAndInvalidUrlsAreNotPlayableEmbeds() {
        assertNull(YoutubeUrlParser.embedUrl("https://www.tiktok.com/@user/video/123"))
        assertNull(YoutubeUrlParser.embedUrl("http://www.youtube.com/watch?v=abcdefghijk"))
        assertNull(YoutubeUrlParser.embedUrl("https://www.youtube.com/watch?v=short"))
        assertNull(YoutubeUrlParser.embedUrl("https://youtube.com.evil.example/watch?v=abcdefghijk"))
    }
}
