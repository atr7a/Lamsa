package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CodingPowerToolsTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun patchEditGrepGlobOutlineAndTodosWorkEndToEnd() = runBlocking {
        val ws = temp.newFolder("ws")
        val src = File(ws, "src/Main.kt").apply {
            parentFile?.mkdirs()
            writeText(
                """
                package demo

                class Calculator {
                    fun add(a: Int, b: Int): Int = a + b
                }
                """.trimIndent(),
            )
        }
        val tools = CodingPowerTools(ws)
        val ctx = ToolContext()

        val globRes = tools.run(CodingPowerTools.TOOL_GLOB, buildJsonObject { put("pattern", "**/*.kt") }, ctx)
        assertTrue(globRes.output.contains("src/Main.kt"))

        val outlineRes = tools.run(CodingPowerTools.TOOL_OUTLINE, buildJsonObject { put("path", "src/Main.kt") }, ctx)
        assertTrue(outlineRes.output.contains("class Calculator"))
        assertTrue(outlineRes.output.contains("fun add"))

        val patchRes = tools.run(
            CodingPowerTools.TOOL_PATCH_EDIT,
            buildJsonObject {
                put("path", "src/Main.kt")
                put("old_string", "a + b")
                put("new_string", "a + b + 1")
            },
            ctx,
        )
        assertTrue(patchRes.output.startsWith("OK:"))
        assertTrue(src.readText().contains("a + b + 1"))

        val grepRes = tools.run(
            CodingPowerTools.TOOL_GREP,
            buildJsonObject {
                put("pattern", "a \\+ b \\+ 1")
                put("extension", "kt")
            },
            ctx,
        )
        assertTrue(grepRes.output.contains("src/Main.kt"))

        val addTodo = tools.run(CodingPowerTools.TOOL_TODO, buildJsonObject { put("action", "add"); put("title", "Ship release") }, ctx)
        assertTrue(addTodo.output.contains("#1"))
        val doneTodo = tools.run(CodingPowerTools.TOOL_TODO, buildJsonObject { put("action", "done"); put("id", 1) }, ctx)
        assertTrue(doneTodo.output.contains("done"))
    }
}
