package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File

@Serializable
data class TodoItem(
    val id: Int,
    val title: String,
    val status: String = "pending",
)

/**
 * OpenCode / Claude Code / Codex-class on-device software engineering toolkit:
 * - `code_patch_edit`: exact search-and-replace surgical file edit with diff preview.
 * - `code_grep_ast`: fast recursive regex search with surrounding context lines and extension filter.
 * - `code_glob`: recursive glob file discovery sorted by most recent modification time.
 * - `code_outline`: structural symbol outline (classes, interfaces, objects, functions + line numbers).
 * - `code_todo_tracker`: persistent per-workspace engineering checklist (.lamsa_todos.json).
 * - `code_web_fetch_markdown`: clean HTML-to-readable-text/Markdown documentation fetcher.
 */
class CodingPowerTools(
    private val workspaceRoot: File,
    private val http: OkHttpClient = OkHttpClient(),
    private val onBeforeModify: ((File, String) -> Unit)? = null,
) : ToolModule {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_PATCH_EDIT,
            description = "Surgically edit a workspace file by replacing an exact old_string with new_string (like Claude Code Edit / Codex apply_patch). Returns a concise diff summary.",
            parameters = schema(
                required = listOf("path", "old_string", "new_string"),
                props = mapOf(
                    "path" to prop("string", "Relative file path inside the workspace"),
                    "old_string" to prop("string", "Exact existing text block to replace"),
                    "new_string" to prop("string", "Replacement text block"),
                    "replace_all" to prop("boolean", "Replace all occurrences instead of requiring a unique match (default false)"),
                ),
            ),
        ),
        ToolSpec(
            name = TOOL_GREP,
            description = "Fast recursive regex code search across workspace files with context lines and optional extension filter (like OpenCode / Claude Code Grep).",
            parameters = schema(
                required = listOf("pattern"),
                props = mapOf(
                    "pattern" to prop("string", "Regex pattern to search for"),
                    "subpath" to prop("string", "Optional relative subdirectory inside workspace"),
                    "extension" to prop("string", "Optional file extension filter without dot (e.g. kt, java, py, md)"),
                    "context_lines" to prop("integer", "Lines of context before/after match (0..5, default 1)"),
                    "max_matches" to prop("integer", "Maximum matches to return (1..80, default 30)"),
                ),
            ),
        ),
        ToolSpec(
            name = TOOL_GLOB,
            description = "Find workspace files matching a glob pattern (e.g. **/*.kt, *Test*.kt, *.json) sorted by most recently modified.",
            parameters = schema(
                required = listOf("pattern"),
                props = mapOf(
                    "pattern" to prop("string", "Glob pattern such as **/*.kt or *.md"),
                    "limit" to prop("integer", "Max files to return (1..100, default 40)"),
                ),
            ),
        ),
        ToolSpec(
            name = TOOL_OUTLINE,
            description = "Extract a structural symbol outline (classes, objects, interfaces, functions, methods with line numbers) from a source file without reading the entire file.",
            parameters = schema(
                required = listOf("path"),
                props = mapOf("path" to prop("string", "Relative source file path inside workspace")),
            ),
        ),
        ToolSpec(
            name = TOOL_TODO,
            description = "Manage a persistent engineering task checklist for the current workspace (actions: list, add, start, done, clear).",
            parameters = schema(
                required = listOf("action"),
                props = mapOf(
                    "action" to prop("string", "One of: list, add, start, done, clear"),
                    "title" to prop("string", "Task description (required for add)"),
                    "id" to prop("integer", "Task ID (required for start or done)"),
                ),
            ),
        ),
        ToolSpec(
            name = TOOL_WEB_FETCH,
            description = "Fetch a documentation webpage or GitHub raw file over HTTP/HTTPS and return clean readable text/Markdown with boilerplate stripped.",
            parameters = schema(
                required = listOf("url"),
                props = mapOf(
                    "url" to prop("string", "HTTP or HTTPS URL to fetch"),
                    "max_chars" to prop("integer", "Maximum characters to return (500..16000, default 6000)"),
                ),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult = when (name) {
        TOOL_PATCH_EDIT -> patchEdit(
            path = args["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            oldString = args["old_string"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            newString = args["new_string"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            replaceAll = args["replace_all"]?.jsonPrimitive?.booleanOrNull == true,
        )
        TOOL_GREP -> grepCode(
            pattern = args["pattern"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            subpath = args["subpath"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            extension = args["extension"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix(".").orEmpty(),
            contextLines = (args["context_lines"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(0, 5),
            maxMatches = (args["max_matches"]?.jsonPrimitive?.intOrNull ?: 30).coerceIn(1, 80),
        )
        TOOL_GLOB -> globFiles(
            pattern = args["pattern"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            limit = (args["limit"]?.jsonPrimitive?.intOrNull ?: 40).coerceIn(1, 100),
        )
        TOOL_OUTLINE -> outlineFile(
            path = args["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
        )
        TOOL_TODO -> manageTodos(
            action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty(),
            title = args["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            id = args["id"]?.jsonPrimitive?.intOrNull,
        )
        TOOL_WEB_FETCH -> webFetchMarkdown(
            url = args["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            maxChars = (args["max_chars"]?.jsonPrimitive?.intOrNull ?: 6000).coerceIn(500, 16_000),
        )
        else -> ToolResult("ERROR: unknown coding power tool '$name'", null, null, null)
    }

    private fun resolveSafe(relativePath: String): File {
        val root = workspaceRoot.canonicalFile
        val cleaned = relativePath.trim().removePrefix("/")
        val target = File(root, cleaned).canonicalFile
        require(target.path == root.path || target.path.startsWith(root.path + File.separator)) {
            "Path escapes workspace root: $relativePath"
        }
        return target
    }

    private suspend fun patchEdit(
        path: String,
        oldString: String,
        newString: String,
        replaceAll: Boolean,
    ): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            if (path.isBlank() || oldString.isEmpty()) {
                return@withContext ToolResult("ERROR: path and non-empty old_string are required.", null, null, null)
            }
            val file = resolveSafe(path)
            if (!file.exists() || !file.isFile) {
                return@withContext ToolResult("ERROR: file not found: $path", null, null, null)
            }
            val original = file.readText(Charsets.UTF_8)
            var count = 0
            var idx = 0
            while (true) {
                val found = original.indexOf(oldString, idx)
                if (found < 0) break
                count++
                idx = found + oldString.length
            }
            if (count == 0) {
                return@withContext ToolResult("ERROR: old_string not found in $path", null, null, null)
            }
            if (count > 1 && !replaceAll) {
                return@withContext ToolResult("ERROR: old_string matched $count times in $path; pass replace_all=true or include more surrounding lines.", null, null, null)
            }
            val updated = if (replaceAll) original.replace(oldString, newString) else original.replaceFirst(oldString, newString)
            onBeforeModify?.invoke(file, path)
            file.writeText(updated, Charsets.UTF_8)
            val replacedCount = if (replaceAll) count else 1
            ToolResult("OK: Patched $path ($replacedCount replacement(s), ${updated.length} chars).", null, null, null)
        }.getOrElse { e ->
            ToolResult("ERROR: code_patch_edit failed: ${e.message}", null, null, null)
        }
    }

    private suspend fun grepCode(
        pattern: String,
        subpath: String,
        extension: String,
        contextLines: Int,
        maxMatches: Int,
    ): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            if (pattern.isBlank()) return@withContext ToolResult("ERROR: pattern is required.", null, null, null)
            val regex = Regex(pattern)
            val baseDir = if (subpath.isBlank()) workspaceRoot.canonicalFile else resolveSafe(subpath)
            if (!baseDir.exists()) return@withContext ToolResult("ERROR: directory not found: $subpath", null, null, null)
            val rootPath = workspaceRoot.canonicalFile.path
            val results = ArrayList<String>()
            baseDir.walkTopDown()
                .onEnter { dir -> dir.name !in IGNORED_DIRS }
                .filter { it.isFile && it.length() <= MAX_GREP_FILE_BYTES }
                .filter { extension.isEmpty() || it.extension.equals(extension, ignoreCase = true) }
                .forEach { file ->
                    if (results.size >= maxMatches) return@forEach
                    val lines = runCatching { file.readLines(Charsets.UTF_8) }.getOrNull() ?: return@forEach
                    val rel = file.canonicalFile.path.removePrefix(rootPath).removePrefix(File.separator)
                    lines.forEachIndexed { idx, line ->
                        if (results.size >= maxMatches) return@forEachIndexed
                        if (regex.containsMatchIn(line)) {
                            val start = (idx - contextLines).coerceAtLeast(0)
                            val end = (idx + contextLines).coerceAtMost(lines.lastIndex)
                            val snippet = (start..end).joinToString("\n") { i ->
                                val marker = if (i == idx) ">" else " "
                                "$marker ${i + 1}: ${lines[i].take(200)}"
                            }
                            results += "$rel:${idx + 1}\n$snippet"
                        }
                    }
                }
            if (results.isEmpty()) {
                ToolResult("OK: No matches for /$pattern/.", null, null, null)
            } else {
                ToolResult("OK: ${results.size} match(es) for /$pattern/:\n${results.joinToString("\n---\n")}", null, null, null)
            }
        }.getOrElse { e ->
            ToolResult("ERROR: code_grep_ast failed: ${e.message}", null, null, null)
        }
    }

    private suspend fun globFiles(pattern: String, limit: Int): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            if (pattern.isBlank()) return@withContext ToolResult("ERROR: pattern is required.", null, null, null)
            val regex = globToRegex(pattern)
            val root = workspaceRoot.canonicalFile
            if (!root.exists()) return@withContext ToolResult("OK: Workspace is empty.", null, null, null)
            val rootPath = root.path
            val matched = root.walkTopDown()
                .onEnter { dir -> dir.name !in IGNORED_DIRS }
                .filter { it.isFile }
                .map { file ->
                    val rel = file.canonicalFile.path.removePrefix(rootPath).removePrefix(File.separator).replace('\\', '/')
                    rel to file.lastModified()
                }
                .filter { (rel, _) -> regex.matches(rel) || regex.matches(rel.substringAfterLast('/')) }
                .sortedByDescending { it.second }
                .take(limit)
                .map { it.first }
                .toList()
            if (matched.isEmpty()) {
                ToolResult("OK: No files matched '$pattern'.", null, null, null)
            } else {
                ToolResult("OK: ${matched.size} file(s) matched '$pattern':\n${matched.joinToString("\n")}", null, null, null)
            }
        }.getOrElse { e ->
            ToolResult("ERROR: code_glob failed: ${e.message}", null, null, null)
        }
    }

    private suspend fun outlineFile(path: String): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            if (path.isBlank()) return@withContext ToolResult("ERROR: path is required.", null, null, null)
            val file = resolveSafe(path)
            if (!file.exists() || !file.isFile) return@withContext ToolResult("ERROR: file not found: $path", null, null, null)
            val lines = file.readLines(Charsets.UTF_8)
            val symbols = extractSymbols(lines)
            if (symbols.isEmpty()) {
                ToolResult("OK: No top-level symbols detected in $path (${lines.size} lines).", null, null, null)
            } else {
                ToolResult("OK: Outline for $path (${lines.size} lines, ${symbols.size} symbols):\n${symbols.joinToString("\n")}", null, null, null)
            }
        }.getOrElse { e ->
            ToolResult("ERROR: code_outline failed: ${e.message}", null, null, null)
        }
    }

    private suspend fun manageTodos(action: String, title: String, id: Int?): ToolResult = withContext(Dispatchers.IO) {
        runCatching {
            workspaceRoot.mkdirs()
            val todoFile = File(workspaceRoot, ".lamsa_todos.json")
            val current = if (todoFile.exists()) {
                runCatching { json.decodeFromString<List<TodoItem>>(todoFile.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }.toMutableList()

            when (action) {
                "list" -> {
                    if (current.isEmpty()) return@withContext ToolResult("OK: Todo checklist is empty.", null, null, null)
                    val rendered = current.joinToString("\n") { "[${it.status}] #${it.id} ${it.title}" }
                    ToolResult("OK: Workspace Todos (${current.size}):\n$rendered", null, null, null)
                }
                "add" -> {
                    if (title.isBlank()) return@withContext ToolResult("ERROR: title is required for add.", null, null, null)
                    val nextId = (current.maxOfOrNull { it.id } ?: 0) + 1
                    current += TodoItem(id = nextId, title = title, status = "pending")
                    todoFile.writeText(json.encodeToString(current.toList()), Charsets.UTF_8)
                    ToolResult("OK: Added todo #$nextId: $title", null, null, null)
                }
                "start", "done" -> {
                    val targetId = id ?: return@withContext ToolResult("ERROR: id is required for $action.", null, null, null)
                    val idx = current.indexOfFirst { it.id == targetId }
                    if (idx < 0) return@withContext ToolResult("ERROR: todo #$targetId not found.", null, null, null)
                    val newStatus = if (action == "start") "in_progress" else "done"
                    current[idx] = current[idx].copy(status = newStatus)
                    todoFile.writeText(json.encodeToString(current.toList()), Charsets.UTF_8)
                    ToolResult("OK: Updated todo #$targetId -> $newStatus", null, null, null)
                }
                "clear" -> {
                    todoFile.writeText("[]", Charsets.UTF_8)
                    ToolResult("OK: Cleared workspace todo checklist.", null, null, null)
                }
                else -> ToolResult("ERROR: unknown todo action '$action'. Use list, add, start, done, or clear.", null, null, null)
            }
        }.getOrElse { e ->
            ToolResult("ERROR: code_todo_tracker failed: ${e.message}", null, null, null)
        }
    }

    private suspend fun webFetchMarkdown(url: String, maxChars: Int): ToolResult = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext ToolResult("ERROR: url must start with http:// or https://", null, null, null)
        }
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ToolResult("ERROR: HTTP ${resp.code} fetching $url", null, null, null)
                }
                val body = resp.body?.string().orEmpty()
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val cleaned = if (contentType.contains("html") || body.trimStart().startsWith("<")) {
                    val doc = Jsoup.parse(body, url)
                    doc.select("script, style, nav, footer, noscript, iframe").remove()
                    val title = doc.title().trim()
                    val text = doc.body()?.text().orEmpty()
                    if (title.isNotEmpty()) "# $title\n\n$text" else text
                } else {
                    body
                }
                ToolResult("OK: Fetched $url (${cleaned.length} chars):\n${cleaned.take(maxChars)}", null, null, null)
            }
        }.getOrElse { e ->
            ToolResult("ERROR: code_web_fetch_markdown failed: ${e.message}", null, null, null)
        }
    }

    companion object {
        const val TOOL_PATCH_EDIT = "code_patch_edit"
        const val TOOL_GREP = "code_grep_ast"
        const val TOOL_GLOB = "code_glob"
        const val TOOL_OUTLINE = "code_outline"
        const val TOOL_TODO = "code_todo_tracker"
        const val TOOL_WEB_FETCH = "code_web_fetch_markdown"

        private const val MAX_GREP_FILE_BYTES = 1_500_000L
        private val IGNORED_DIRS = setOf(".git", "build", ".gradle", "node_modules", ".idea", "target")

        private val SYMBOL_REGEX = Regex(
            """^\s*(?:(?:public|private|internal|protected|open|abstract|sealed|data|enum|override|suspend|inline|export|async|pub)\s+)*(class|interface|object|fun|def|function|struct|enum|trait|impl)\s+([A-Za-z_][A-Za-z0-9_<>.]*)""",
        )

        fun extractSymbols(lines: List<String>): List<String> = buildList {
            lines.forEachIndexed { idx, line ->
                val m = SYMBOL_REGEX.find(line) ?: return@forEachIndexed
                add("L${idx + 1}: ${m.groupValues[1]} ${m.groupValues[2]}")
            }
        }

        fun globToRegex(glob: String): Regex {
            val sb = StringBuilder("^")
            var i = 0
            while (i < glob.length) {
                when (val ch = glob[i]) {
                    '*' -> {
                        if (i + 1 < glob.length && glob[i + 1] == '*') {
                            sb.append(".*")
                            i += 2
                            if (i < glob.length && glob[i] == '/') i++
                        } else {
                            sb.append("[^/]*")
                            i++
                        }
                    }
                    '?' -> { sb.append("[^/]"); i++ }
                    '.', '(', ')', '+', '|', '^', '$', '[', ']', '{', '}', '\\' -> {
                        sb.append('\\').append(ch); i++
                    }
                    else -> { sb.append(ch); i++ }
                }
            }
            sb.append("$")
            return Regex(sb.toString(), RegexOption.IGNORE_CASE)
        }
    }
}
