package com.lamsa.agent.memory

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.arr
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

enum class ObservationType(val wire: String) {
    DECISION("decision"),
    BUGFIX("bugfix"),
    DISCOVERY("discovery"),
    CHANGE("change"),
    ;

    companion object {
        fun fromWire(value: String?): ObservationType? = entries.firstOrNull { it.wire == value?.trim()?.lowercase() }
    }
}

data class Observation(
    val id: Long,
    val sessionId: String,
    val project: String,
    val type: ObservationType,
    val title: String,
    val facts: String,
    val files: String,
    val createdAt: Long,
)

data class ObservationInput(
    val sessionId: String,
    val project: String,
    val type: ObservationType,
    val title: String,
    val facts: String,
    val files: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

data class ObservationSummary(
    val id: Long,
    val project: String,
    val type: ObservationType,
    val title: String,
)

data class ToolObservationEvent(
    val tool: String,
    val arguments: Map<String, String> = emptyMap(),
    val output: String,
    val success: Boolean,
)

interface ObservationRepository {
    suspend fun add(input: ObservationInput): Long

    suspend fun addAll(inputs: List<ObservationInput>) {
        inputs.forEach { add(it) }
    }

    suspend fun search(query: String, project: String?, type: ObservationType?, limit: Int): List<ObservationSummary>
    suspend fun timeline(observationId: Long, before: Int, after: Int): List<Observation>
    suspend fun get(ids: List<Long>): List<Observation>
    suspend fun recent(project: String?, limit: Int): List<ObservationSummary>
    suspend fun session(sessionId: String): List<Observation>
}

/** Deterministic, LLM-free capture of tool results that are useful after the session. */
object ObservationCapture {
    private val writeTools = setOf(
        "write", "write_file", "edit", "edit_file", "apply_patch", "code_patch_edit",
        "create_document", "workspace_write",
    )
    private val discoveryTools = setOf(
        "read", "read_file", "view", "list", "ls", "glob", "grep", "search",
        "webfetch", "web_search", "websearch", "browse", "browser",
    )
    private val fixedPattern = Regex("fixed|resolved|patched|error\\s+(?:was\\s+)?corrected", RegexOption.IGNORE_CASE)
    private val decisionPattern = Regex("architect|decision|trade-off|because|chosen", RegexOption.IGNORE_CASE)

    fun determine(
        events: List<ToolObservationEvent>,
        sessionId: String,
        project: String,
        now: Long = System.currentTimeMillis(),
    ): List<ObservationInput> = events.mapNotNull { event ->
        val output = event.output.trim()
        if (output.isEmpty()) return@mapNotNull null
        val name = event.tool.trim().lowercase()
        val path = event.arguments["path"]
            ?: event.arguments["file_path"]
            ?: event.arguments["file"]
            ?: event.arguments["url"]
            ?: event.arguments["query"]
            .orEmpty()
        val isWrite = name in writeTools
        val isDiscovery = name in discoveryTools
        val isFix = fixedPattern.containsMatchIn(output)
        val isDecision = isWrite && decisionPattern.containsMatchIn(output)
        val type = when {
            !event.success && isFix -> ObservationType.BUGFIX
            isWrite && isDecision -> ObservationType.DECISION
            isWrite && isFix -> ObservationType.BUGFIX
            isWrite -> ObservationType.CHANGE
            isDiscovery && event.success -> ObservationType.DISCOVERY
            else -> return@mapNotNull null
        }
        val title = when (type) {
            ObservationType.DISCOVERY -> "Discovered ${path.ifBlank { name }}"
            else -> path.ifBlank { name }.ifBlank { "Workspace change" }
        }
        ObservationInput(
            sessionId = sessionId,
            project = project,
            type = type,
            title = title.take(240),
            facts = output.take(1_200),
            files = path.take(1_200),
            createdAt = now,
        )
    }.distinctBy { Triple(it.type, it.title, it.facts) }
}

class ObservationService(
    private val repository: ObservationRepository,
    private val projectProvider: () -> String,
    private val sessionProvider: () -> String,
    private val requestProvider: () -> String = sessionProvider,
) {
    suspend fun capture(
        toolName: String,
        arguments: Map<String, String> = emptyMap(),
        output: String,
        success: Boolean,
    ) = captureBatch(listOf(ToolObservationEvent(toolName, arguments, output, success)))

    suspend fun captureBatch(events: List<ToolObservationEvent>) {
        val inputs = ObservationCapture.determine(
            events = events,
            sessionId = sessionProvider(),
            project = projectProvider(),
        )
        if (inputs.isNotEmpty()) repository.addAll(inputs)
    }

    suspend fun recentIndex(project: String? = null, limit: Int = 5): String {
        val rows = repository.recent(project ?: projectProvider(), limit.coerceIn(1, 20))
        if (rows.isEmpty()) return "No recent decisions for this project."
        return rows.joinToString("\n") { "#${it.id} [${it.type.wire}] ${it.title}" }
    }

    suspend fun sessionSummary(request: String? = null): String {
        val rows = repository.session(sessionProvider())
        val investigated = rows.filter { it.type == ObservationType.DISCOVERY }
        val learned = rows.filter { it.type == ObservationType.DECISION || it.type == ObservationType.BUGFIX }
        val completed = rows.filter { it.type == ObservationType.CHANGE }
        val requestText = request?.takeIf { it.isNotBlank() } ?: requestProvider()
        return buildString {
            appendLine("Request: $requestText")
            appendLine("Investigated: ${if (investigated.isEmpty()) "None" else investigated.joinToString("; ") { it.title }}")
            appendLine("Learned: ${if (learned.isEmpty()) "None" else learned.joinToString("; ") { "${it.title}: ${it.facts.take(240)}" }}")
            appendLine("Completed: ${if (completed.isEmpty()) "None" else completed.joinToString("; ") { it.title }}")
            append("Next Steps: Review recent decisions and verify changed files.")
        }
    }
}

class ObservationToolModule(
    private val repository: ObservationRepository,
    private val service: ObservationService,
) : ToolModule {
    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            "mem_search",
            "Search compressed observation IDs and titles with optional project, type, and limit filters.",
            schema(
                required = listOf("query"),
                props = mapOf(
                    "query" to prop("string", "FTS query; blank lists recent observations"),
                    "project" to prop("string", "Optional project filter"),
                    "type" to prop("string", "decision, bugfix, discovery, or change"),
                    "limit" to prop("integer", "Maximum results (1..50)"),
                ),
            ),
        ),
        ToolSpec(
            "mem_timeline",
            "Read neighboring observations around one observation in the same session and project.",
            schema(
                required = listOf("observationId"),
                props = mapOf(
                    "observationId" to prop("integer", "Observation ID"),
                    "before" to prop("integer", "Neighbors before (default 2)"),
                    "after" to prop("integer", "Neighbors after (default 2)"),
                ),
            ),
        ),
        ToolSpec(
            "mem_get",
            "Read full details only for the selected observation IDs.",
            schema(
                required = listOf("ids"),
                props = mapOf(
                    "ids" to arr(prop("integer", "Observation ID"), "Observation IDs to read in full"),
                ),
            ),
        ),
        ToolSpec(
            "mem_summary",
            "Summarize the current session with Request, Investigated, Learned, Completed, and Next Steps.",
            schema(),
        ),
    )

    override val userText: Set<String> get() = specs.mapTo(HashSet()) { it.name }

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        return try {
            when (name) {
                "mem_search" -> {
                    val query = args.string("query").orEmpty()
                    val project = args.string("project")?.takeIf { it.isNotBlank() }
                    val type = ObservationType.fromWire(args.string("type"))
                    val limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 10).coerceIn(1, 50)
                    val rows = repository.search(query, project, type, limit)
                    ok(if (rows.isEmpty()) "No observations found." else rows.joinToString("\n") { "#${it.id} ${it.title}" })
                }
                "mem_timeline" -> {
                    val id = args.long("observationId")
                    if (id == null) {
                        error("observationId is required")
                    } else {
                        val rows = repository.timeline(id, args.int("before") ?: 2, args.int("after") ?: 2)
                        ok(if (rows.isEmpty()) "Observation not found." else rows.joinToString("\n\n") { render(it) })
                    }
                }
                "mem_get" -> {
                    val ids = observationIds(args["ids"])
                    if (ids.isEmpty()) {
                        error("ids must contain at least one observation ID")
                    } else {
                        val rows = repository.get(ids)
                        ok(if (rows.isEmpty()) "No observations found for the requested IDs." else rows.joinToString("\n\n") { render(it) })
                    }
                }
                "mem_summary" -> ok(service.sessionSummary())
                else -> error("unknown observation tool $name")
            }
        } catch (error: Exception) {
            error("Observation read failed: ${error.message ?: error::class.simpleName}")
        }
    }

    suspend fun captureBatch(events: List<ToolObservationEvent>) = service.captureBatch(events)

    suspend fun recentIndex(project: String? = null, limit: Int = 5): String = service.recentIndex(project, limit)

    suspend fun sessionSummary(request: String? = null): String = service.sessionSummary(request)

    private fun render(observation: Observation): String = buildString {
        appendLine("#${observation.id} [${observation.type.wire}] ${observation.title}")
        appendLine("session=${observation.sessionId} project=${observation.project} created_at=${observation.createdAt}")
        appendLine("facts=${observation.facts}")
        append("files=${observation.files}")
    }

    private fun observationIds(element: kotlinx.serialization.json.JsonElement?): List<Long> = when (element) {
        is JsonArray -> element.mapNotNull {
            it.jsonPrimitive.contentOrNull?.trim()?.toLongOrNull()
        }
        else -> element?.jsonPrimitive?.contentOrNull
            ?.split(',')
            ?.mapNotNull { it.trim().toLongOrNull() }
            .orEmpty()
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
    private fun JsonObject.long(key: String): Long? = this[key]?.jsonPrimitive?.longOrNull
    private fun ok(output: String) = ToolResult(output, null, null, null)
    private fun error(message: String) = ToolResult("ERROR: $message", null, null, null)
}
