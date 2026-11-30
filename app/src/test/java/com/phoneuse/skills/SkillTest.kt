package com.phoneuse.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SkillTest {
    @get:Rule val tmp = TemporaryFolder()

    private val sample = "---\nname: daily-report\ndescription: >\n  Writes the\n  daily report.\ncategory: coding\n---\n\n# Steps\n1. Ask.\n"

    @Test fun parsesAndRoundTrips() {
        val skill = (SkillParser.parse(sample) as SkillParser.Result.Ok).skill
        assertEquals("daily-report", skill.name)
        assertEquals("Writes the daily report.", skill.description)
        assertEquals(SkillCategory.CODING, skill.category)
        assertEquals(skill, (SkillParser.parse(SkillParser.write(skill)) as SkillParser.Result.Ok).skill)
    }

    @Test fun rejectsBadInput() {
        assertTrue(SkillParser.parse("hello") is SkillParser.Result.Invalid)
        assertTrue(SkillParser.parse(sample.replace("daily-report", "../evil")) is SkillParser.Result.Invalid)
        assertTrue(SkillParser.parse(sample + "x".repeat(SkillParser.MAX_CHARS)) is SkillParser.Result.Invalid)
    }

    @Test fun storeSavesListsAndDeletes() {
        val store = SkillStore(tmp.newFolder("skills"))
        store.save(sample)
        assertEquals(listOf("daily-report"), store.list().map { it.name })
        assertTrue(!store.delete(".."))
        assertTrue(store.delete("daily-report"))
        assertTrue(store.list().isEmpty())
    }

    @Test fun onlyGitHubSkillFilesAreAccepted() {
        val raw = "https://raw.githubusercontent.com/o/r/main/skills/a/SKILL.md"
        assertEquals(raw, SkillSource.rawUrl("https://github.com/o/r/blob/main/skills/a/SKILL.md"))
        assertEquals(raw, SkillSource.rawUrl("https://github.com/o/r/tree/main/skills/a"))
        assertEquals(raw, SkillSource.rawUrl(raw))
        assertNull(SkillSource.rawUrl("http://github.com/o/r/blob/main/SKILL.md"))
        assertNull(SkillSource.rawUrl("https://evil.test/o/r/blob/main/SKILL.md"))
        assertNull(SkillSource.rawUrl("https://github.com/o/r/blob/main/../SKILL.md"))
    }
}
