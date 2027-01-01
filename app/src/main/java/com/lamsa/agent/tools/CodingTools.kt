package com.lamsa.agent.tools

import com.lamsa.agent.core.LamsaParam
import com.lamsa.agent.core.LamsaTool
import java.io.File

/**
 * OpenCode-style workspace coding tools strictly confined to [workspaceRoot].
 */
class CodingTools(private val workspaceRoot: File) {

    private fun resolveSafe(relativePath: String): File {
        val rootCanonical = workspaceRoot.canonicalFile
        val target = File(rootCanonical, relativePath).canonicalFile
        require(target.path == rootCanonical.path || target.path.startsWith(rootCanonical.path + File.separator)) {
            "Path escapes workspace root: $relativePath"
        }
        return target
    }

    @LamsaTool(name = "read_file", description = "Read a UTF-8 text file inside the Lamsa workspace.")
    fun readFile(@LamsaParam("Relative path inside workspace") path: String): String {
        val file = resolveSafe(path)
        require(file.exists() && file.isFile) { "File not found: $path" }
        val text = file.readText(Charsets.UTF_8)
        return text.ifEmpty { "OK: $path is empty" }
    }

    fun readFileRange(path: String, startLine: Int = 1, endLine: Int? = null): String {
        val file = resolveSafe(path)
        require(file.exists() && file.isFile) { "File not found: $path" }
        require(startLine >= 1) { "startLine must be at least 1" }
        val lines = file.readLines(Charsets.UTF_8)
        if (lines.isEmpty()) return "OK: $path is empty"
        val last = (endLine ?: lines.size).coerceAtMost(lines.size)
        require(last >= startLine) { "endLine must be greater than or equal to startLine" }
        return lines.subList(startLine - 1, last).mapIndexed { index, line -> "${startLine + index}: $line" }.joinToString("\n")
    }

    fun writeFile(path: String, content: String): String {
        val file = resolveSafe(path)
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        return "WROTE $path (${content.length} chars)"
    }

    @LamsaTool(name = "edit_file", description = "Replace an exact string inside a workspace text file and return a concise diff summary.")
    fun editFile(
        @LamsaParam("Relative path inside workspace") path: String,
        @LamsaParam("Exact existing text to replace") oldText: String,
        @LamsaParam("Replacement text") newText: String,
    ): String {
        val file = resolveSafe(path)
        require(file.exists() && file.isFile) { "File not found: $path" }
        val current = file.readText(Charsets.UTF_8)
        require(current.contains(oldText)) { "Target snippet not found in $path" }
        val updated = current.replaceFirst(oldText, newText)
        file.writeText(updated, Charsets.UTF_8)
        return "UPDATED $path\n--- old\n-$oldText\n+++ new\n+$newText"
    }

    @LamsaTool(name = "list_files", description = "List files and directories under a relative path inside the workspace.")
    fun listFiles(@LamsaParam("Relative directory path") path: String = "."): List<String> {
        val dir = resolveSafe(path)
        require(dir.exists() && dir.isDirectory) { "Directory not found: $path" }
        return dir.listFiles()
            ?.sortedBy { it.name }
            ?.map { if (it.isDirectory) "${it.name}/" else it.name }
            .orEmpty()
    }

    @LamsaTool(name = "search_code", description = "Search for a literal substring across workspace text files.")
    fun searchCode(@LamsaParam("Query substring") query: String, maxMatches: Int = 50): List<String> {
        if (query.isBlank()) return emptyList()
        val rootCanonical = workspaceRoot.canonicalFile
        val matches = mutableListOf<String>()
        rootCanonical.walkTopDown().filter { it.isFile && it.length() <= 512_000 }.forEach { file ->
            if (matches.size >= maxMatches) return@forEach
            val rel = file.relativeTo(rootCanonical).path
            file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                if (matches.size < maxMatches && line.contains(query, ignoreCase = true)) {
                    matches.add("$rel:${idx + 1}: ${line.trim().take(160)}")
                }
            }
        }
        return matches
    }
}
