package com.lamsa.agent.skills

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GitHubSkillArchiveImportTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private fun archive(entries: List<Pair<String, String>>): File {
        val file = temporary.newFile("skill-package.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (path, text) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    private val skill = """
        ---
        name: archive-helper
        title: Archive Helper
        description: A safe imported skill.
        ---
        # Archive Helper
        Use the supplied context and verify the result.
    """.trimIndent()

    @Test
    fun importsOneSkillMdWithoutExtractingTheArchive() {
        val archive = archive(listOf("skills/archive-helper/SKILL.md" to skill))
        val installed = GitHubSkillSourceRegistry.importSkillArchive(archive, temporary.root)

        assertEquals("archive-helper", installed.slug)
        assertEquals("Archive Helper", installed.title)
        assertTrue(installed.file.isFile)
        assertTrue(installed.file.readText(Charsets.UTF_8).contains("# Archive Helper"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZipSlipEntry() {
        val archive = archive(listOf("../outside/SKILL.md" to skill))
        GitHubSkillSourceRegistry.importSkillArchive(archive, temporary.root)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMultipleSkillFilesAsAmbiguous() {
        val archive = archive(
            listOf(
                "first/SKILL.md" to skill,
                "second/SKILL.md" to skill.replace("archive-helper", "other-helper"),
            ),
        )
        GitHubSkillSourceRegistry.importSkillArchive(archive, temporary.root)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsArchiveWithoutSkillMd() {
        val archive = archive(listOf("README.md" to "Not a skill."))
        GitHubSkillSourceRegistry.importSkillArchive(archive, temporary.root)
    }
}
