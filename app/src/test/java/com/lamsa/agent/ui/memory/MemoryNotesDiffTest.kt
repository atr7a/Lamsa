package com.lamsa.agent.ui.memory

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryNotesDiffTest {
    @Test
    fun addedLinesGoToAdd() {
        val (add, delete) = MemoryNotesDiff.diff(listOf("Likes tea"), listOf("Likes tea", "Lives in Sanaa"))
        assertEquals(listOf("Lives in Sanaa"), add)
        assertEquals(emptyList<String>(), delete)
    }

    @Test
    fun removedLinesGoToDelete() {
        val (add, delete) = MemoryNotesDiff.diff(listOf("Likes tea", "Lives in Sanaa"), listOf("Likes tea"))
        assertEquals(emptyList<String>(), add)
        assertEquals(listOf("Lives in Sanaa"), delete)
    }

    @Test
    fun orderAndBlankLinesAndDuplicatesDoNotMatter() {
        val (add, delete) = MemoryNotesDiff.diff(
            listOf("Likes tea", "Lives in Sanaa"),
            listOf("", " Lives in Sanaa ", "Likes tea", "Likes tea"),
        )
        assertEquals(emptyList<String>(), add)
        assertEquals(emptyList<String>(), delete)
    }

    @Test
    fun clearingTheFieldDeletesEverything() {
        val (add, delete) = MemoryNotesDiff.diff(listOf("Likes tea", "Lives in Sanaa"), listOf(""))
        assertEquals(emptyList<String>(), add)
        assertEquals(listOf("Likes tea", "Lives in Sanaa"), delete)
    }

    @Test
    fun emptyStoredLinesAreIgnored() {
        val (add, delete) = MemoryNotesDiff.diff(listOf("", "  "), listOf("New fact"))
        assertEquals(listOf("New fact"), add)
        assertEquals(emptyList<String>(), delete)
    }
}
