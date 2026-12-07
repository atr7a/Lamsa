package com.lamsa.agent.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AttachmentStorageTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun totalBytesCountsOnlyRegularFiles() {
        val dir = tmp.newFolder("attachments")
        File(dir, "one.jpg").writeBytes(ByteArray(4))
        File(dir, "two.jpg").writeBytes(ByteArray(7))
        File(dir, "subdir").mkdir()

        assertEquals(11L, AttachmentFiles.totalBytes(dir))
    }

    @Test
    fun sweepKeepsReferencedAndRecentFiles() {
        val dir = tmp.newFolder("attachments")
        val referenced = File(dir, "kept.jpg").apply { writeBytes(ByteArray(2)); setLastModified(1L) }
        val staleOrphan = File(dir, "orphan.jpg").apply { writeBytes(ByteArray(3)); setLastModified(1L) }
        val recentDraft = File(dir, "draft.jpg").apply { writeBytes(ByteArray(5)) }
        val now = 10_000_000L

        assertEquals(1, AttachmentFiles.sweep(dir, setOf(referenced.name), now, maxAgeMs = 1000L))
        assertTrue(referenced.exists())
        assertFalse(staleOrphan.exists())
        assertTrue(recentDraft.exists())
        assertEquals(7L, AttachmentFiles.totalBytes(dir))
    }
}
