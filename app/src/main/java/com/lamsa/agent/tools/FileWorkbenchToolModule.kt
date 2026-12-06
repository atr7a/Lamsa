package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.files.FileWorkbenchExtensions
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ToolCapability
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * First-party [ToolModule] wrapper around [FileWorkbenchExtensions] (safe ZIP extraction,
 * recursive regex search, and streaming SHA-256 duplicate detection), strictly gated by
 * [ToolCapability.FILE_WORKBENCH] (deny-by-default).
 */
class FileWorkbenchToolModule(
    private val workspaceRoot: File,
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_EXTRACT,
            description = "Safely extract a ZIP archive inside the Lamsa workspace with Zip-Slip protection.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "zip_path" to ToolSchema.str("Relative path to the ZIP archive inside the workspace."),
                    "dest_dir" to ToolSchema.str("Optional relative output directory (default 'extracted')."),
                ),
                required = listOf("zip_path"),
            ),
        ),
        ToolSpec(
            name = TOOL_REGEX_SEARCH,
            description = "Search text files recursively inside the Lamsa workspace using a regular expression.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "pattern" to ToolSchema.str("Regular expression pattern to search for."),
                    "max_matches" to ToolSchema.number("Maximum matches to return (1..500, default 60)."),
                ),
                required = listOf("pattern"),
            ),
        ),
        ToolSpec(
            name = TOOL_DUPLICATES,
            description = "Detect exact duplicate files inside the Lamsa workspace using streaming SHA-256 hashing.",
            parameters = ToolSchema.obj(),
        ),
    )

    override val offered: Set<String>
        get() = if (gate.isEnabled(ToolCapability.FILE_WORKBENCH)) {
            setOf(TOOL_EXTRACT, TOOL_REGEX_SEARCH, TOOL_DUPLICATES)
        } else {
            emptySet()
        }

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val check = gate.check(ToolCapability.FILE_WORKBENCH)
        if (check is CapabilityGateResult.Denied) {
            return ToolResult(check.reason, null, null, null)
        }
        return runCatching {
            val root = workspaceRoot.canonicalFile.apply { mkdirs() }
            when (name) {
                TOOL_EXTRACT -> {
                    val zipRel = args["zip_path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (zipRel.isEmpty()) return ToolResult("ERROR: zip_path is required.", null, null, null)
                    val destRel = args["dest_dir"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "extracted" }
                    val zipFile = File(root, zipRel).canonicalFile
                    if (!zipFile.path.startsWith(root.path + File.separator)) {
                        return ToolResult("ERROR: zip_path escapes workspace root.", null, null, null)
                    }
                    val destDir = File(root, destRel).canonicalFile
                    val extracted = FileWorkbenchExtensions.extractZip(root, zipFile, destDir)
                    ToolResult(
                        "OK: Extracted ${extracted.size} file(s) into $destRel:\n" +
                            extracted.take(30).joinToString("\n") { "- $it" },
                        null,
                        null,
                        null,
                    )
                }

                TOOL_REGEX_SEARCH -> {
                    val pattern = args["pattern"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (pattern.isEmpty()) return ToolResult("ERROR: pattern is required.", null, null, null)
                    val limit = args["max_matches"]?.jsonPrimitive?.intOrNull ?: 60
                    val hits = FileWorkbenchExtensions.searchRegex(root, pattern, maxMatches = limit)
                    val text = if (hits.isEmpty()) {
                        "No matches found for /$pattern/."
                    } else {
                        hits.joinToString("\n") { "${it.relativePath}:${it.lineNumber}: ${it.lineText}" }
                    }
                    ToolResult("OK: $text", null, null, null)
                }

                TOOL_DUPLICATES -> {
                    val groups = FileWorkbenchExtensions.findDuplicates(root)
                    val text = if (groups.isEmpty()) {
                        "No duplicate files detected in workspace."
                    } else {
                        groups.joinToString("\n") { g ->
                            "SHA-256 ${g.sha256.take(12)} (${g.sizeBytes} B): ${g.relativePaths.joinToString(", ")}"
                        }
                    }
                    ToolResult("OK: $text", null, null, null)
                }

                else -> ToolResult("ERROR: Unknown FileWorkbench tool '$name'.", null, null, null)
            }
        }.getOrElse { err ->
            ToolResult("ERROR: ${err.message}", null, null, null)
        }
    }

    companion object {
        const val TOOL_EXTRACT = "file_workbench_extract"
        const val TOOL_REGEX_SEARCH = "file_workbench_regex_search"
        const val TOOL_DUPLICATES = "file_workbench_duplicates"
    }
}
