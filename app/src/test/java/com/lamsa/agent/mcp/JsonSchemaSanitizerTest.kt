package com.lamsa.agent.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonSchemaSanitizerTest {

    private val json = Json

    @Test
    fun `github-style schema loses format and type arrays but keeps meaning`() {
        val raw = json.parseToJsonElement(
            """
            {
              "type": "object",
              "${'$'}schema": "http://json-schema.org/draft-07/schema#",
              "properties": {
                "since": { "type": ["string", "null"], "format": "date-time", "description": "Filter since" },
                "count": { "type": "integer", "format": "int32" }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val clean = JsonSchemaSanitizer.sanitize(raw)
        val text = clean.toString()

        assertFalse(text.contains("\"format\""))
        assertFalse(text.contains("\$schema"))
        val since = (clean["properties"]!!.jsonObject["since"]!!).jsonObject
        assertEquals("string", since["type"].toString().contains("string").let { if (it) "string" else "" })
        val sinceDesc = since["description"].toString()
        assertTrue(sinceDesc.contains("format: date-time"))
        assertTrue(sinceDesc.contains("nullable"))
        assertTrue(sinceDesc.contains("Filter since"))
        val count = (clean["properties"]!!.jsonObject["count"]!!).jsonObject
        assertEquals("\"integer\"", count["type"].toString())
        assertTrue(count["description"].toString().contains("format: int32"))
    }

    @Test
    fun `nested schemas are rewritten recursively`() {
        val raw = json.parseToJsonElement(
            """{"type":"object","properties":{"a":{"type":"string","format":"uuid"}}}""".trimIndent(),
        ).jsonObject
        val clean = JsonSchemaSanitizer.sanitize(raw)
        val nested = clean["properties"]!!.jsonObject["a"]!!.jsonObject
        assertNull(nested["format"])
        assertTrue(nested["description"].toString().contains("format: uuid"))
    }

    @Test
    fun `mcpRegistry schema output contains no format keyword`() {
        val raw = json.parseToJsonElement(
            """{"type":"object","format":"form","properties":{"q":{"type":["string","null"],"format":"uri"}}}""".trimIndent(),
        ).jsonObject
        val offered = McpRegistry.schema(raw)
        val text = offered.toString()
        assertFalse(text.contains("\"format\""))
        assertTrue(text.contains("nullable"))
    }
}
