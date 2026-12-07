package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.screen.CompressedScreen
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

    private val fakeCtx = object : ToolContext {
        override val screen: CompressedScreen? = null
        override suspend fun settled(head: String, afterTool: String?, launched: String?): ToolResult =
            ToolResult(head, null, null, null)
    }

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

        val globRes = tools.run(CodingPowerTools.TOOL_GLOB, buildJsonObject { put("pattern", "**/*.kt") }, fakeCtx)
        assertTrue(globRes.output.contains("src/Main.kt"))

        val outlineRes = tools.run(CodingPowerTools.TOOL_OUTLINE, buildJsonObject { put("path", "src/Main.kt") }, fakeCtx)
        assertTrue(outlineRes.output.contains("class Calculator"))
        assertTrue(outlineRes.output.contains("fun add"))

        val patchRes = tools.run(
            CodingPowerTools.TOOL_PATCH_EDIT,
            buildJsonObject {
                put("path", "src/Main.kt")
                put("old_string", "a + b")
                put("new_string", "a + b + 1")
            },
            fakeCtx,
        )
        assertTrue(patchRes.output.startsWith("OK:"))
        assertTrue(src.readText().contains("a + b + 1"))

        val grepRes = tools.run(
            CodingPowerTools.TOOL_GREP,
            buildJsonObject {
                put("pattern", "a \\+ b \\+ 1")
                put("extension", "kt")
            },
            fakeCtx,
        )
        assertTrue(grepRes.output.contains("src/Main.kt"))

        val addTodo = tools.run(CodingPowerTools.TOOL_TODO, buildJsonObject { put("action", "add"); put("title", "Ship release") }, fakeCtx)
        assertTrue(addTodo.output.contains("#1"))
        val doneTodo = tools.run(CodingPowerTools.TOOL_TODO, buildJsonObject { put("action", "done"); put("id", 1) }, fakeCtx)
        assertTrue(doneTodo.output.contains("done"))
    }
}
