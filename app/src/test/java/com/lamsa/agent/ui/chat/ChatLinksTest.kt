package com.lamsa.agent.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The chat workspace's tappable references: bare http(s) URLs in running text become links in both
 * roles, local file references resolve only inside the app's real roots (traversal never does), and
 * nothing that cannot genuinely open is ever rendered as if it would.
 */
class ChatLinksTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // ---- bare URLs ---------------------------------------------------------------

    @Test
    fun `a bare https url in running text becomes a link with the sentence punctuation kept out`() {
        val spans = Markdown.parse("See https://example.com/a?b=1 and reply.").flatMap { block ->
            when (block) { is MdBlock.Paragraph -> block.spans; else -> emptyList() }
        }
        val linked = spans.filter { it.url != null }
        assertEquals(1, linked.size)
        assertEquals("https://example.com/a?b=1", linked[0].url)
        assertEquals("https://example.com/a?b=1", linked[0].text) // trailing space excluded
        assertTrue(spans.any { it.text == " and reply." })
    }

    @Test
    fun `a bare url inside parentheses and after a comma keeps only the url`() {
        for (sample in listOf("(visit https://en.wikipedia.org/wiki/Android),", "https://a.b/c, then")) {
            val spans = Markdown.parse(sample).filterIsInstance<MdBlock.Paragraph>().single().spans
            val linked = spans.filter { it.url != null }
            assertEquals(sample, 1, linked.size)
            assertFalse(linked[0].url!!.endsWith(",") || linked[0].url!!.endsWith(")"))
        }
    }

    @Test
    fun `markdown links still win and are not double-linked`() {
        val spans = Markdown.parse("[a site](https://example.com/x)").filterIsInstance<MdBlock.Paragraph>().single().spans
        assertEquals("https://example.com/x", spans.single { it.url != null }.url)
        assertEquals("a site", spans.single { it.url != null }.text)
    }

    @Test
    fun `non-http schemes are never links`() {
        val spans = Markdown.parse("run javascript:alert(1) or file:///etc/passwd or intent://x").filterIsInstance<MdBlock.Paragraph>().single().spans
        assertTrue(spans.none { it.url != null })
        assertTrue(spans.none { it.path != null })
    }

    @Test
    fun `a bare url works in a user bubble context too`() {
        // The user bubble renders through the same Markdown pipeline; nothing assistant-specific here.
        val spans = Markdown.parse("https://lamsa-agent.cv").filterIsInstance<MdBlock.Paragraph>().single().spans
        assertEquals("https://lamsa-agent.cv", spans.single { it.url != null }.url)
    }

    // ---- local file paths --------------------------------------------------------

    @Test
    fun `an app file path becomes an openable reference`() {
        val spans = Markdown.parse("saved to /data/user/0/com.lamsa.mobile/files/workspaces/demo/report.pdf ok")
            .filterIsInstance<MdBlock.Paragraph>().single().spans
        val linked = spans.filter { it.path != null }
        assertEquals(1, linked.size)
        assertEquals("/data/user/0/com.lamsa.mobile/files/workspaces/demo/report.pdf", linked[0].path)
    }

    @Test
    fun `a public storage path becomes a reference and android-data never does`() {
        val good = Markdown.parse("/storage/emulated/0/Download/photo.jpg done").filterIsInstance<MdBlock.Paragraph>().single().spans
        assertEquals("/storage/emulated/0/Download/photo.jpg", good.single { it.path != null }.path)

        val bad = Markdown.parse("/storage/emulated/0/Android/data/other.app/files/x.txt").filterIsInstance<MdBlock.Paragraph>().single().spans
        assertTrue(bad.none { it.path != null })
    }

    @Test
    fun `a directory without an extension and a path with traversal are not references`() {
        val spans = Markdown.parse("in /storage/emulated/0/Download and /storage/emulated/0/../secret.txt").filterIsInstance<MdBlock.Paragraph>().single().spans
        assertTrue(spans.none { it.path != null })
    }

    @Test
    fun `a path in backticks stays monospace and becomes a reference`() {
        val spans = Markdown.parse("`/data/user/0/com.lamsa.mobile/files/artifacts/out.csv`").filterIsInstance<MdBlock.Paragraph>().single().spans
        val span = spans.single()
        assertTrue(span.code)
        assertEquals("/data/user/0/com.lamsa.mobile/files/artifacts/out.csv", span.path)
    }

    // ---- resolution (pure file logic) ---------------------------------------------

    @Test
    fun `resolve accepts only canonical paths inside the allowed roots`() {
        val root = tmp.newFolder("files")
        File(root, "workspaces/demo").mkdirs()
        val file = File(root, "workspaces/demo/out.txt").apply { writeText("x") }

        assertEquals(file, ChatLinks.resolve(file.absolutePath, listOf(root)))
        assertEquals(file, ChatLinks.resolve("file://" + file.absolutePath, listOf(root)))
        // Traversal never resolves, even when it points at a real file inside the root.
        assertNull(ChatLinks.resolve(root.absolutePath + "/workspaces/../demo/out.txt", listOf(root)))
        assertNull(ChatLinks.resolve(root.absolutePath + "/../../etc/passwd", listOf(root)))
        assertNull(ChatLinks.resolve("/storage/emulated/0/Download/other.pdf", listOf(root)))
    }

    @Test
    fun `result messages are honest and localized keys exist`() {
        assertNull(ChatLinks.messageFor(ChatLinks.OpenResult.OPENED))
        assertFalse(ChatLinks.messageFor(ChatLinks.OpenResult.NOT_FOUND)!!.isBlank())
        assertFalse(ChatLinks.messageFor(ChatLinks.OpenResult.DENIED)!!.isBlank())
        assertFalse(ChatLinks.messageFor(ChatLinks.OpenResult.NO_VIEWER)!!.isBlank())
        assertTrue(ChatLinks.tagFor("/a/b.txt").startsWith(ChatLinks.TAG_SCHEME))
    }

    // ---- agent-generated file metadata card (stage-3 remainder) -------------------

    @Test
    fun `extractPaths collects path spans in first-appearance order and deduplicates`() {
        val text = listOf(
            "Saved the report to /data/user/0/com.lamsa.mobile/files/artifacts/report.csv",
            "and the chart to /storage/emulated/0/Pictures/chart.png",
            "the same report path again: /data/user/0/com.lamsa.mobile/files/artifacts/report.csv",
            "(inaccessible app-external paths are excluded by the parser: /storage/emulated/0/Android/data/com.lamsa.mobile/files/chart.png)",
        ).joinToString("\n")
        val paths = Markdown.extractPaths(text)
        assertEquals(
            listOf(
                "/data/user/0/com.lamsa.mobile/files/artifacts/report.csv",
                "/storage/emulated/0/Pictures/chart.png",
            ),
            paths,
        )
    }

    @Test
    fun `extractPaths finds paths in lists, quotes and table cells but not in fences`() {
        val text = """
            |Files:
            |- /data/user/0/com.lamsa.mobile/files/workspaces/a.txt
            |> quoted: /data/user/0/com.lamsa.mobile/files/workspaces/b.txt
            |
            |``` /data/user/0/com.lamsa.mobile/files/inside-fence.txt ```
        """.trimMargin()
        val paths = Markdown.extractPaths(text)
        assertTrue(paths.contains("/data/user/0/com.lamsa.mobile/files/workspaces/a.txt"))
        assertTrue(paths.contains("/data/user/0/com.lamsa.mobile/files/workspaces/b.txt"))
        // A fenced code block is code, never a file reference.
        assertTrue(paths.none { it.contains("inside-fence") })
    }

    @Test
    fun `fileMeta reads real name, mime, size and a text preview`() {
        val root = tmp.newFolder("files2")
        val text = File(root, "artifacts/summary.md").apply {
            parentFile.mkdirs()
            writeText("# Summary\nLine two\nLine three\n")
        }
        val meta = ChatLinks.fileMeta(text.absolutePath, listOf(root))!!
        assertEquals("summary.md", meta.name)
        assertEquals("text/plain", meta.mimeType)
        assertEquals(text.length(), meta.sizeBytes)
        assertTrue(meta.preview!!.startsWith("# Summary"))
    }

    @Test
    fun `fileMeta gives no preview for binary types and null for missing or outside-roots paths`() {
        val root = tmp.newFolder("files3")
        val bin = File(root, "artifacts/pic.png").apply {
            parentFile.mkdirs()
            writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
        }
        val meta = ChatLinks.fileMeta(bin.absolutePath, listOf(root))!!
        assertEquals("image/png", meta.mimeType)
        assertNull(meta.preview)
        // Missing file inside the roots: no card, not a placebo.
        assertNull(ChatLinks.fileMeta(root.absolutePath + "/artifacts/gone.txt", listOf(root)))
        // Outside the roots: never.
        assertNull(ChatLinks.fileMeta("/storage/emulated/0/Download/secret.txt", listOf(root)))
    }

    @Test
    fun `humanSize formats bytes, kilobytes and megabytes honestly`() {
        assertEquals("999 B", ChatLinks.humanSize(999))
        assertEquals("1.0 KB", ChatLinks.humanSize(1024))
        assertEquals("1.5 KB", ChatLinks.humanSize(1536))
        assertEquals("2.0 MB", ChatLinks.humanSize(2L * 1024 * 1024))
    }
}
