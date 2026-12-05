package com.lamsa.agent.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileWorkbenchExtensionsTest {
    @Rule @JvmField val temp = TemporaryFolder()

    @Test fun extractsValidZipAndBlocksZipSlip() {
        val root = temp.newFolder("work")
        val goodZip = File(root, "good.zip")
        ZipOutputStream(FileOutputStream(goodZip)).use { zos ->
            zos.putNextEntry(ZipEntry("notes/hello.txt"))
            zos.write("hello lamsa".toByteArray())
            zos.closeEntry()
        }
        val dest = File(root, "out")
        val extracted = FileWorkbenchExtensions.extractZip(root, goodZip, dest)
        assertEquals(listOf("notes/hello.txt"), extracted)
        assertEquals("hello lamsa", File(dest, "notes/hello.txt").readText())

        val evilZip = File(root, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escape.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
        }
        assertThrows(FileToolException::class.java) {
            FileWorkbenchExtensions.extractZip(root, evilZip, dest)
        }
    }

    @Test fun searchesRegexAndFindsSha256Duplicates() {
        val root = temp.newFolder("scan")
        File(root, "a.txt").writeText("line 1\norder_id=9941\n")
        File(root, "b.txt").writeText("line 1\norder_id=9941\n")
        File(root, "c.txt").writeText("different content")

        val hits = FileWorkbenchExtensions.searchRegex(root, "order_id=\\d+")
        assertEquals(2, hits.size)

        val dupes = FileWorkbenchExtensions.findDuplicates(root)
        assertEquals(1, dupes.size)
        assertEquals(listOf("a.txt", "b.txt"), dupes.single().relativePaths)
        assertTrue(dupes.single().sha256.length == 64)
    }
}
