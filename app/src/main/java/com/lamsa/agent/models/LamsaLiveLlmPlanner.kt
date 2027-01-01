package com.lamsa.agent.models

import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.app.ModelProviders
import com.lamsa.agent.app.SettingsStore
import com.lamsa.agent.app.StitchPersistedSettings
import com.lamsa.agent.core.ModelTurnDecision
import com.lamsa.agent.core.PLAN_MODE_HINT
import com.lamsa.agent.core.PLAN_READ_ONLY_TOOL_NAMES
import com.lamsa.agent.core.SovereignModelPlanner
import com.lamsa.agent.core.SovereignToolCall
import com.lamsa.agent.core.SovereignToolOutput
import com.lamsa.agent.core.ToolRiskLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class LlmEndpointConfig(
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val providerName: String,
    val isLocalServer: Boolean = false,
) {
    fun requiresApiKey(): Boolean = !isLocalServer && apiKey.isBlank()

    companion object {
        suspend fun resolve(
            stitchPrefs: StitchPersistedSettings,
            settings: SettingsStore,
        ): LlmEndpointConfig {
            // Prefer persistent Stitch Settings if user configured them directly
            if (stitchPrefs.customApiKey.isNotBlank() || stitchPrefs.customBaseUrl.isNotBlank()) {
                val base = stitchPrefs.customBaseUrl.ifBlank { "https://openrouter.ai/api/v1/" }
                val local = base.contains("127.0.0.1") || base.contains("localhost") || base.contains("192.168.") || base.contains("10.0.")
                return LlmEndpointConfig(
                    baseUrl = if (base.endsWith("/")) base else "$base/",
                    apiKey = stitchPrefs.customApiKey,
                    modelId = stitchPrefs.customModelId.ifBlank { RuntimeModelFallback.DEFAULT_FREE_VISION_CHAIN.first() },
                    providerName = if (base.contains("openrouter", ignoreCase = true)) "OpenRouter" else "Custom",
                    isLocalServer = local,
                )
            }
            return fromSettings(settings)
        }

        suspend fun fromSettings(settings: SettingsStore): LlmEndpointConfig {
            val mode = settings.authMode.first()
            val chosenModel = settings.model.first().ifBlank { ModelProviders.defaultModel(mode) }
            return when (mode) {
                AuthMode.API_KEY, AuthMode.CHATGPT -> LlmEndpointConfig(
                    baseUrl = "https://api.openai.com/v1/",
                    apiKey = settings.apiKey.first(),
                    modelId = chosenModel.ifBlank { "gpt-4o-mini" },
                    providerName = "OpenAI",
                )
                AuthMode.GEMINI -> LlmEndpointConfig(
                    baseUrl = ModelProviders.GEMINI_BASE_URL,
                    apiKey = settings.providerKey(AuthMode.GEMINI).first(),
                    modelId = chosenModel.ifBlank { ModelProviders.GEMINI_DEFAULT },
                    providerName = "Gemini",
                )
                AuthMode.GROK -> LlmEndpointConfig(
                    baseUrl = ModelProviders.XAI_BASE_URL,
                    apiKey = settings.providerKey(AuthMode.GROK).first(),
                    modelId = chosenModel.ifBlank { ModelProviders.GROK_DEFAULT },
                    providerName = "Grok",
                )
                AuthMode.CLAUDE -> LlmEndpointConfig(
                    baseUrl = "https://api.anthropic.com/v1/",
                    apiKey = settings.providerKey(AuthMode.CLAUDE).first(),
                    modelId = chosenModel.ifBlank { "claude-sonnet-4-20250514" },
                    providerName = "Claude",
                )
                AuthMode.COMPATIBLE -> {
                    val base = settings.compatibleBaseUrl.first().ifBlank { "https://openrouter.ai/api/v1/" }
                    val local = base.contains("127.0.0.1") || base.contains("localhost") || base.contains("192.168.") || base.contains("10.0.")
                    LlmEndpointConfig(
                        baseUrl = if (base.endsWith("/")) base else "$base/",
                        apiKey = settings.providerKey(AuthMode.COMPATIBLE).first(),
                        modelId = chosenModel.ifBlank { RuntimeModelFallback.DEFAULT_FREE_VISION_CHAIN.first() },
                        providerName = if (base.contains("openrouter", ignoreCase = true)) "OpenRouter" else "Compatible",
                        isLocalServer = local,
                    )
                }
            }
        }
    }
}

class LamsaLiveLlmPlanner(
    private val config: LlmEndpointConfig,
    private val http: OkHttpClient,
    private val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    private val longTermMemorySummary: String = "",
    private val fallback: RuntimeModelFallback = RuntimeModelFallback(),
    private val allowSubagents: Boolean = true,
    private val additionalTools: List<com.lamsa.agent.model.ToolSpec> = emptyList(),
) : SovereignModelPlanner {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val conversationHistory = mutableListOf<Pair<String, String>>()

    fun appendPriorTurn(role: String, text: String) {
        conversationHistory.add(role to text)
        if (conversationHistory.size > 16) conversationHistory.removeAt(0)
    }

    override suspend fun nextTurn(
        goal: String,
        history: List<SovereignToolOutput>,
        systemHints: List<String>,
        stepIndex: Int,
    ): ModelTurnDecision {
        if (config.requiresApiKey()) {
            return ModelTurnDecision.FinalAnswer(
                message = "الرجاء إدخال مفتاح API في الإعدادات أولاً.",
            )
        }

        val messages = buildMessagesJson(goal, history, systemHints)
        val readOnly = systemHints.contains(PLAN_MODE_HINT)
        val tools = buildToolsSchemaJson(
            readOnly = readOnly,
            includeSubagent = allowSubagents,
        ).apply {
            additionalTools.forEach { spec ->
                val allowedInPlan = spec.name in PLAN_READ_ONLY_TOOL_NAMES ||
                    spec.name in com.lamsa.agent.core.ToolExecutor.PLAN_READ_ONLY ||
                    (spec.name.startsWith("mcp__") && com.lamsa.agent.core.ToolExecutor.planAllows(spec.name))
                if (!readOnly || allowedInPlan) {
                    put(
                        JSONObject()
                            .put("type", "function")
                            .put(
                                "function",
                                JSONObject()
                                    .put("name", spec.name)
                                    .put("description", spec.description)
                                    .put("parameters", JSONObject(spec.parameters.toString())),
                            ),
                    )
                }
            }
        }
        val endpointUrl = buildCompletionsUrl(config.baseUrl)

        val canFallback = supportsModelFallback(config.providerName)
        var activeModel = if (canFallback) fallback.selectActiveModel(config.modelId) else config.modelId
        var lastError = ""

        repeat(2) { attempt ->
            val payload = JSONObject()
                .put("model", activeModel)
                .put("messages", messages)
                .put("tools", tools)
                .put("tool_choice", "auto")

            val reqBuilder = Request.Builder()
                .url(endpointUrl)
                .header("Content-Type", "application/json")
                .header("HTTP-Referer", "https://github.com/atro779/Lamsa")
                .header("X-Title", "Lamsa Pocket OS")
                .post(payload.toString().toRequestBody(jsonMediaType))

            if (config.apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
            }

            try {
                http.newCall(reqBuilder.build()).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val providerError = runCatching { JSONObject(bodyStr).optJSONObject("error") }.getOrNull()
                        if (providerError != null) {
                            return ModelTurnDecision.FinalAnswer(
                                message = "فشل الاتصال بالنموذج (${config.providerName} / $activeModel): HTTP 200: ${providerError.optString("message", providerError.toString())}",
                            )
                        }
                        return parseChatCompletionResponse(bodyStr)
                    }
                    lastError = "HTTP ${resp.code}: ${extractErrorMessage(bodyStr)}"
                    if (canFallback && (resp.code == 429 || resp.code in 500..599) && attempt == 0) {
                        fallback.recordFailure(activeModel, resp.code)
                        val nextModel = fallback.selectActiveModel(config.modelId)
                        if (nextModel == activeModel) {
                            return ModelTurnDecision.FinalAnswer(
                                message = "فشل الاتصال بالنموذج (${config.providerName} / $activeModel): $lastError",
                            )
                        }
                        activeModel = nextModel
                    } else {
                        return ModelTurnDecision.FinalAnswer(
                            message = "فشل الاتصال بالنموذج (${config.providerName} / $activeModel): $lastError",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                return ModelTurnDecision.FinalAnswer(
                    message = "خطأ شبكة أثناء الاتصال بـ ${config.providerName} / $activeModel: ${e.message}",
                )
            } catch (e: JSONException) {
                return ModelTurnDecision.FinalAnswer(
                    message = "استجابة غير صالحة من ${config.providerName} / $activeModel: ${e.message}",
                )
            }
        }

        return ModelTurnDecision.FinalAnswer(
            message = "تعذر الحصول على رد من ${config.providerName} / $activeModel بعد محاولتين: $lastError",
        )
    }

    private fun buildCompletionsUrl(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions"
    }

    private fun supportsModelFallback(providerName: String): Boolean =
        providerName.equals("OpenRouter", ignoreCase = true)

    private fun buildMessagesJson(
        goal: String,
        toolHistory: List<SovereignToolOutput>,
        systemHints: List<String>,
    ): JSONArray {
        val arr = JSONArray()
        val fullSystem = buildString {
            append(systemPrompt)
            if (longTermMemorySummary.isNotBlank()) {
                append("\n\nLong-term conversation memory summary:\n")
                append(longTermMemorySummary)
            }
            if (systemHints.isNotEmpty()) {
                append("\n\nRuntime guidance:\n")
                systemHints.forEach { append("- ").append(it).append('\n') }
            }
        }
        arr.put(JSONObject().put("role", "system").put("content", fullSystem))
        conversationHistory.forEach { (role, content) ->
            arr.put(JSONObject().put("role", role).put("content", content))
        }
        arr.put(JSONObject().put("role", "user").put("content", goal))

        toolHistory.forEachIndexed { idx, out ->
            val callId = "call_${idx + 1}"
            arr.put(
                JSONObject()
                    .put("role", "assistant")
                    .put(
                        "tool_calls",
                        JSONArray().put(
                            JSONObject()
                                .put("id", callId)
                                .put("type", "function")
                                .put(
                                    "function",
                                    JSONObject()
                                        .put("name", out.toolName)
                                        .put("arguments", "{}"),
                                ),
                        ),
                    ),
            )
            arr.put(
                JSONObject()
                    .put("role", "tool")
                    .put("tool_call_id", callId)
                    .put("name", out.toolName)
                    .put("content", out.output),
            )
        }
        return arr
    }

    private fun parseChatCompletionResponse(bodyStr: String): ModelTurnDecision {
        val root = JSONObject(bodyStr)
        val choice = root.optJSONArray("choices")?.optJSONObject(0)
            ?: return ModelTurnDecision.FinalAnswer("لم يُرجع النموذج أي استجابة.")
        val message = choice.optJSONObject("message") ?: JSONObject()
        val thought = message.optString("reasoning", message.optString("reasoning_content", ""))
        val toolCalls = message.optJSONArray("tool_calls")

        if (toolCalls != null && toolCalls.length() > 0) {
            val firstCall = toolCalls.getJSONObject(0)
            val fn = firstCall.getJSONObject("function")
            val toolName = fn.getString("name")
            val rawArgs = fn.optString("arguments", "{}")
            val argsMap = parseArgsMap(rawArgs)
            val risk = if (toolName == "memory" &&
                (argsMap["action"] ?: "read").trim().lowercase() !in setOf("read", "list")
            ) {
                ToolRiskLevel.MUTATING_REVERSIBLE
            } else {
                when (toolName) {
                    "edit", "edit_file", "write", "write_file", "apply_patch", "code_patch_edit", "run_command", "zip_extract", "phone_control", "write_folder_summary", "todowrite" -> ToolRiskLevel.MUTATING_REVERSIBLE
                    else -> ToolRiskLevel.READ_ONLY
                }
            }
            return ModelTurnDecision.InvokeTool(
                call = SovereignToolCall(toolName = toolName, arguments = argsMap, riskLevel = risk),
                thought = thought,
            )
        }

        val content = message.optString("content", "").trim()
        return ModelTurnDecision.FinalAnswer(
            message = content.ifBlank { "Error: the model returned no answer. Retry or choose another model." },
            thought = thought,
        )
    }

    private fun parseArgsMap(rawArgs: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        runCatching {
            val obj = JSONObject(rawArgs)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.opt(k)?.toString().orEmpty()
            }
        }
        return map
    }

    private fun extractErrorMessage(bodyStr: String): String = runCatching {
        val obj = JSONObject(bodyStr)
        obj.optJSONObject("error")?.optString("message")
            ?: obj.optString("message")
            ?: bodyStr.take(200)
    }.getOrDefault(bodyStr.take(200))

    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "You are Lamsa (لمسة), an autonomous native Android Pocket OS & Coding Agent. " +
                "Respond in the user's language (Arabic or English). " +
                "Always use your real tools (`read`, `list`, `glob`, `grep`, `write`, `edit`, `apply_patch`, " +
                "`websearch`, `webfetch`, `last30days`, `todowrite`, `memory`, `session_search`, `skill`, `task`) to inspect real data before answering. " +
                "Legacy tool names remain compatible aliases; never invent a tool or claim an action without its real output. " +
                "Never guess UI tap coordinates blindly — use `analyze_game` / UI bounds first and verify after tapping."

        fun buildToolsSchemaJson(readOnly: Boolean = false, includeSubagent: Boolean = true): JSONArray {
            fun tool(name: String, desc: String, props: Map<String, String>, required: List<String> = emptyList()): JSONObject {
                val propsJson = JSONObject()
                props.forEach { (k, d) ->
                    propsJson.put(k, JSONObject().put("type", "string").put("description", d))
                }
                return JSONObject()
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", name)
                            .put("description", desc)
                            .put(
                                "parameters",
                                JSONObject()
                                    .put("type", "object")
                                    .put("properties", propsJson)
                                    .put("required", JSONArray(required)),
                            ),
                    )
            }

            val allTools = JSONArray()
                .put(tool("read", "Read numbered workspace lines with offset and a 2000-line/50-KiB limit.", mapOf("path" to "Relative file path", "offset" to "Zero-based first line", "limit" to "Maximum lines"), listOf("path")))
                .put(tool("read_file", "Read a UTF-8 file from the active workspace, optionally by line range.", mapOf("path" to "Relative file path", "start_line" to "Optional first line (1-based)", "end_line" to "Optional last line"), listOf("path")))
                .put(tool("view", "Read a file or an inclusive line range without modifying it.", mapOf("path" to "Relative file path", "start_line" to "Optional first line", "end_line" to "Optional last line"), listOf("path")))
                .put(tool("list", "List directory entries with real file sizes.", mapOf("path" to "Relative directory path"), emptyList()))
                .put(tool("list_dir", "List files and directories inside the active workspace.", mapOf("path" to "Relative directory path"), emptyList()))
                .put(tool("edit", "Replace an exact snippet in an existing workspace file.", mapOf("path" to "Relative file path", "oldString" to "Exact text to replace", "newString" to "Replacement text"), listOf("path", "oldString", "newString")))
                .put(tool("edit_file", "Patch a file by replacing an exact snippet (creates ShadowCheckpoint for Rewind).", mapOf("path" to "Relative file path", "old_text" to "Exact text to replace", "new_text" to "Replacement text"), listOf("path", "old_text", "new_text")))
                .put(tool("write", "Create or replace a workspace text file and its parent directories.", mapOf("path" to "Relative file path", "content" to "Complete UTF-8 file content"), listOf("path", "content")))
                .put(tool("write_file", "Create or replace a workspace text file with a checkpoint and diff card.", mapOf("path" to "Relative file path", "content" to "Complete UTF-8 file content"), listOf("path", "content")))
                .put(tool("apply_patch", "Apply a unified diff containing one or more workspace file changes.", mapOf("patch" to "Unified diff text"), listOf("patch")))
                .put(tool("search_workspace", "Search workspace files with a regex pattern.", mapOf("regex" to "Regex pattern"), listOf("regex")))
                .put(tool("glob", "Find workspace files matching a glob such as **/*.kt.", mapOf("pattern" to "Glob pattern", "limit" to "Maximum results"), listOf("pattern")))
                .put(tool("grep", "Search workspace contents with Regex and line numbers.", mapOf("pattern" to "Regex pattern", "subpath" to "Optional subdirectory", "extension" to "Optional extension"), listOf("pattern")))
                .put(tool("todowrite", "Create or update the session checklist.", mapOf("action" to "list, add, start, done, or clear", "title" to "Task title", "id" to "Task id"), listOf("action")))
                .put(tool("question", "Ask the user one specific clarification question when blocked.", mapOf("question" to "Specific question"), listOf("question")))
                .put(tool("memory", "Read, save, or clear local session memory.", mapOf("action" to "read, add, save, or clear", "text" to "Memory text", "limit" to "Maximum entries"), listOf("action")))
                .put(tool("session_search", "Search previous local conversation sessions.", mapOf("query" to "Search text"), listOf("query")))
                .put(tool("mem_search", "Search compressed local observation IDs and titles.", mapOf("query" to "FTS query", "project" to "Optional project", "type" to "decision, bugfix, discovery, or change", "limit" to "Maximum results"), listOf("query")))
                .put(tool("mem_timeline", "Read neighboring local observations around one observation ID.", mapOf("observationId" to "Observation ID", "before" to "Neighbors before", "after" to "Neighbors after"), listOf("observationId")))
                .put(tool("mem_get", "Read full details only for selected observation IDs.", mapOf("ids" to "Observation IDs"), listOf("ids")))
                .put(tool("mem_summary", "Summarize this session with Request, Investigated, Learned, Completed, and Next Steps.", emptyMap()))
                .put(tool("skill", "Load instructions for an installed skill.", mapOf("name" to "Installed skill name"), listOf("name")))
                .put(tool("run_command", "Run a safe allowlisted shell command inside workspace.", mapOf("cmd" to "Command string"), listOf("cmd")))
                .put(tool("websearch", "Discover public web result links only; never downloads media.", mapOf("query" to "Search query", "maxResults" to "Maximum results (1..10)"), listOf("query")))
                .put(tool("web_search", "Search through the configured public text provider.", mapOf("query" to "Search query"), listOf("query")))
                .put(tool("last30days", "Search keyless public sources from the last 30 days with parallel source errors and ranked deduplicated results.", mapOf("query" to "Search query", "mode" to "brief or compare"), listOf("query")))
                .put(tool("webfetch", "Fetch one textual HTTP(S) URL as markdown, text, or html with a bounded timeout.", mapOf("url" to "Page URL", "format" to "markdown, text, or html", "timeoutSeconds" to "1..30 seconds"), listOf("url")))
                .put(tool("deep_research", "Perform multiple independent live web searches before answering, covering the main topic, official sources, and current facts.", mapOf("query" to "Research topic"), listOf("query")))
                .put(tool("youtube_inspect", "Read public YouTube title, channel, description, and captions as text only; never download media.", mapOf("url" to "YouTube watch or youtu.be URL"), listOf("url")))
                .put(tool("social_inspect", "Read public Facebook, Instagram, or TikTok metadata through official oEmbed APIs only.", mapOf("url" to "Public post URL"), listOf("url")))
                .put(tool("zip_extract", "Safely extract a ZIP archive inside the workspace.", mapOf("path" to "Relative ZIP path", "dest" to "Destination subfolder"), listOf("path")))
                .put(tool("phone_control", "Trigger official Android intents (open_app, open_settings, compose_sms).", mapOf("action" to "Action name", "target" to "Package or recipient", "payload" to "Optional message body"), listOf("action", "target")))
                .put(tool("analyze_game", "Inspect exact Accessibility/OCR UI bounds and return grounded tap centers.", mapOf("target" to "Optional button/text label to locate")))
                .put(tool("list_workspace_files", "List all tracked files in the active workspace.", emptyMap()))
                .put(tool("summarize_folder", "Read-only inspect a workspace folder and list its largest files.", mapOf("path" to "Folder path", "limit" to "Maximum number of largest files")))
                .put(tool("write_folder_summary", "Create a Markdown summary file for a folder and return its path. This changes the workspace.", mapOf("path" to "Folder path", "limit" to "Maximum number of largest files")))
                .put(tool("find_media_files", "Find photos and media files in the workspace.", mapOf("query" to "Optional filename filter")))
                .put(tool("inspect_archive", "Inspect entries and DEX/Manifest metadata inside an APK or JAR.", mapOf("path" to "Relative archive path"), listOf("path")))
                .put(tool("summarize_device_context", "Summarize current workspace status, indexed files, and symbols.", emptyMap()))

            if (includeSubagent) {
                allTools.put(tool("task", "Delegate one bounded Plan/Build task and return its real structured result.", mapOf("task" to "Subtask for the subagent"), listOf("task")))
                allTools.put(tool("delegate_task", "Run a bounded isolated Plan/Build subagent and return its real structured result; the child inherits the current mode.", mapOf("task" to "Subtask for the subagent"), listOf("task")))
            }

            if (!readOnly) return allTools
            return JSONArray().apply {
                for (index in 0 until allTools.length()) {
                    val candidate = allTools.getJSONObject(index)
                    val name = candidate.getJSONObject("function").getString("name")
                    if (name in PLAN_READ_ONLY_TOOL_NAMES) put(candidate)
                }
            }
        }
    }
}
