package com.lamsa.agent.mcp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Stage-5 JSON Schema sanitizer for MCP tool schemas before they reach the model APIs. Several
 * providers (and most MCP servers, e.g. GitHub's and Supabase's) ship schemas with keywords the
 * model APIs reject — notably `format`, `$schema`/`$id`/`$comment`, and nullable `type` arrays
 * like `["string","null"]`. The sanitizer keeps the schema semantically readable: dropped keywords
 * are folded into the property's `description` instead of vanishing.
 */
object JsonSchemaSanitizer {

    private val DROPPED_KEYWORDS = setOf("format", "\$schema", "\$id", "\$comment", "\$defs", "definitions")

    fun sanitize(schema: JsonObject): JsonObject = rewrite(schema) as JsonObject

    private fun rewrite(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> {
            val out = LinkedHashMap<String, JsonElement>()
            var nullable = false
            var formatNote: String? = null

            for ((key, value) in element) {
                when {
                    key in DROPPED_KEYWORDS -> {
                        if (key == "format" && value is JsonPrimitive && value.isString) {
                            formatNote = value.content
                        }
                    }
                    key == "type" && value is JsonArray -> {
                        val types = value.filterIsInstance<JsonPrimitive>().map { it.content }
                        val primary = types.firstOrNull { it != "null" } ?: "object"
                        out["type"] = JsonPrimitive(primary)
                        nullable = nullable || "null" in types
                    }
                    else -> out[key] = rewrite(value)
                }
            }

            val note = listOfNotNull(
                formatNote?.let { "format: $it" },
                if (nullable) "nullable" else null,
            ).joinToString("; ")
            if (note.isNotEmpty()) {
                val existing = (out["description"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                out["description"] = JsonPrimitive(
                    if (existing.isNullOrBlank()) "($note)" else "$existing ($note)",
                )
            }
            JsonObject(out)
        }
        is JsonArray -> JsonArray(element.map { rewrite(it) })
        else -> element
    }
}
