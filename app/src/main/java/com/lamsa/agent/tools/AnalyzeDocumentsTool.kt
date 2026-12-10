package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.context.MultiFileIntelligence
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

/**
 * Phase 3: one agent tool over the multi-file intelligence pipeline. The model attaches (or names)
 * several documents and gets back one unified, source-cited execution specification instead of
 * treating the files as unrelated uploads. Gated by the same DOCUMENT_FORMATS capability as
 * read_document/create_document, and path-guarded exactly like DocumentFormatTool.
 */
class AnalyzeDocumentsTool(
    private val workspaceRoot: File,
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL,
            description = "Analyze several documents as ONE task context: ingest PDF/DOCX/XLSX/CSV/JSON/MD/HTML/TXT/ZIP files, chunk them, consolidate duplicated requirements, record cross-document contradictions (never silently resolved), map document dependencies, and return a unified execution specification where every line keeps its [ref-N name] source citation.",
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    put(
                        "paths",
                        buildJsonObject {
                            put("type", "array")
                            put("description", "File paths to analyze together: relative paths inside the workspace, or absolute paths under /storage/emulated/0/.")
                            putJsonArray("items") { add(buildJsonObject { put("type", "string") }) }
                        },
                    )
                    put(
                        "focus",
                        ToolSchema.str("Optional focus: what the user wants done across these documents (the analysis tailors its specification to it)."),
                    )
                }
                putJsonArray("required") { add(JsonPrimitive("paths")) }
            },
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val verdict = gate.check(ExtendedCapability.DOCUMENT_FORMATS)
        if (verdict is CapabilityGateResult.Denied) return ToolResult(verdict.reason, null, null, null)
        return try {
            val paths = (args["paths"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            if (paths.isEmpty()) return ToolResult("ERROR: paths (array of file paths) is required.", null, null, null)
            if (paths.size < 2) return ToolResult("ERROR: pass at least two documents; a single file is better served by read_document.", null, null, null)
            val focus = (args["focus"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val files = paths.map { resolveReadable(it) }
            val engine = MultiFileIntelligence(reader = { file -> DocumentFormatTool(workspaceRoot, gate).readDocument(file) })
            val analysis = engine.analyze(files, focus.ifEmpty { null })
            val failed = analysis.refs.filter { !it.ok }
            val head = "OK: Analyzed ${analysis.refs.size} documents " +
                "(${analysis.refs.count { it.ok }} readable, ${failed.size} failed) → " +
                "${analysis.consolidated.size} consolidated requirements, " +
                "${analysis.conflicts.size} conflicts, ${analysis.dependencies.size} dependencies."
            ToolResult("$head\n\n${analysis.spec}", null, null, null)
        } catch (e: Exception) {
            ToolResult("ERROR: Multi-file analysis failed: ${e.message ?: e.javaClass.simpleName}", null, null, null)
        }
    }

    private fun resolveReadable(rawPath: String): File {
        val cleaned = rawPath.trim().removePrefix("file://")
        require(!cleaned.contains("..")) { "Path traversal is not allowed: $rawPath" }
        val direct = File(cleaned)
        if (direct.isAbsolute) {
            val canon = direct.canonicalFile
            val root = workspaceRoot.canonicalFile
            val allowed = canon.path.startsWith(root.path + File.separator) ||
                canon.path == root.path ||
                canon.path.startsWith("/storage/emulated/0/")
            require(allowed) { "Path escapes allowed storage roots: $rawPath" }
            if (canon.exists()) return canon
        }
        val inWorkspace = File(root(), cleaned.removePrefix("/")).canonicalFile
        require(inWorkspace.path.startsWith(root().path + File.separator)) { "Path escapes workspace root: $rawPath" }
        if (inWorkspace.exists()) return inWorkspace
        val inDownload = File("/storage/emulated/0/Download", cleaned.removePrefix("/"))
        if (inDownload.exists()) return inDownload
        return inWorkspace
    }

    private fun root(): File = workspaceRoot.canonicalFile

    companion object {
        const val TOOL = "analyze_documents"
    }
}
