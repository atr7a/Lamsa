package com.lamsa.agent.tools

import java.io.File

data class WorkspacePatchChange(
    val relativePath: String,
    val oldText: String,
    val newText: String,
    val deleted: Boolean = false,
)

data class WorkspacePatchResult(
    val changes: List<WorkspacePatchChange>,
    val sha256: String,
) {
    val summary: String get() = changes.joinToString("\n") { change ->
        if (change.deleted) "DELETED ${change.relativePath}" else "PATCHED ${change.relativePath}"
    }
}

class WorkspacePatchTool(private val workspaceRoot: File) {
    private data class Hunk(val oldStart: Int, val lines: List<Pair<Char, String>>)
    private data class FilePatch(val oldPath: String, val newPath: String, val hunks: List<Hunk>)

    fun apply(patchText: String): WorkspacePatchResult {
        val files = parse(patchText)
        require(files.isNotEmpty()) { "Patch contains no file changes." }
        val changes = files.map { filePatch ->
            val relativePath = filePatch.newPath.takeIf { it != "/dev/null" } ?: filePatch.oldPath
            val target = resolveSafe(relativePath)
            val oldText = if (filePatch.oldPath == "/dev/null" || !target.exists()) "" else target.readText(Charsets.UTF_8)
            val updated = applyHunks(oldText, filePatch.hunks, relativePath)
            val deleted = filePatch.newPath == "/dev/null"
            WorkspacePatchChange(relativePath, oldText, if (deleted) "" else updated, deleted)
        }
        changes.forEach { change ->
            val target = resolveSafe(change.relativePath)
            if (change.deleted) {
                if (target.exists() && !target.delete()) throw IllegalStateException("Could not delete $change.relativePath")
            } else {
                target.parentFile?.mkdirs()
                target.writeText(change.newText, Charsets.UTF_8)
            }
        }
        val sha256 = java.security.MessageDigest.getInstance("SHA-256")
            .digest(patchText.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return WorkspacePatchResult(changes, sha256)
    }

    private fun parse(patchText: String): List<FilePatch> {
        val lines = patchText.lines()
        val result = mutableListOf<FilePatch>()
        var index = 0
        while (index < lines.size) {
            if (!lines[index].startsWith("--- ")) {
                index++
                continue
            }
            val oldPath = headerPath(lines[index].removePrefix("--- "))
            if (index + 1 >= lines.size || !lines[index + 1].startsWith("+++ ")) {
                throw IllegalArgumentException("Missing +++ header after --- ${lines[index]}")
            }
            val newPath = headerPath(lines[index + 1].removePrefix("+++ "))
            index += 2
            val hunks = mutableListOf<Hunk>()
            while (index < lines.size && !isFileHeader(lines, index)) {
                val header = lines[index]
                if (!header.startsWith("@@ ")) {
                    index++
                    continue
                }
                val match = Regex("^@@ -(\\d+)(?:,\\d+)? \\+\\d+(?:,\\d+)? @@").find(header)
                    ?: throw IllegalArgumentException("Invalid hunk header: $header")
                val oldStart = match.groupValues[1].toInt()
                index++
                val hunkLines = mutableListOf<Pair<Char, String>>()
                while (index < lines.size && !lines[index].startsWith("@@ ") && !isFileHeader(lines, index)) {
                    val line = lines[index]
                    when {
                        line.startsWith("\\ No newline") -> Unit
                        line.isEmpty() || line.first() == ' ' || line.first() == '-' || line.first() == '+' -> {
                            if (line.isNotEmpty()) hunkLines += line.first() to line.substring(1)
                        }
                        else -> throw IllegalArgumentException("Invalid hunk line: $line")
                    }
                    index++
                }
                hunks += Hunk(oldStart, hunkLines)
            }
            result += FilePatch(oldPath, newPath, hunks)
        }
        return result
    }

    private fun isFileHeader(lines: List<String>, index: Int): Boolean =
        lines[index].startsWith("--- ") && index + 1 < lines.size && lines[index + 1].startsWith("+++ ")

    private fun headerPath(raw: String): String = raw.substringBefore('\t').trim().removeSurrounding("\"")
        .let { if (it.startsWith("a/") || it.startsWith("b/")) it.substring(2) else it }

    private fun applyHunks(oldText: String, hunks: List<Hunk>, path: String): String {
        if (hunks.isEmpty()) return oldText
        var lines = if (oldText.isEmpty()) mutableListOf<String>() else oldText.split("\n").toMutableList()
        var offset = 0
        hunks.forEach { hunk ->
            val oldSequence = hunk.lines.filter { it.first != '+' }.map { it.second }
            val newSequence = hunk.lines.filter { it.first != '-' }.map { it.second }
            val expected = (hunk.oldStart - 1 + offset).coerceIn(0, lines.size)
            val found = if (oldSequence.isEmpty()) expected else findSequence(lines, oldSequence, expected)
                ?: throw IllegalArgumentException("Hunk context does not match $path near line ${hunk.oldStart}")
            lines = (lines.take(found) + newSequence + lines.drop(found + oldSequence.size)).toMutableList()
            offset += newSequence.size - oldSequence.size
        }
        return lines.joinToString("\n")
    }

    private fun findSequence(lines: List<String>, sequence: List<String>, expected: Int): Int? {
        val candidates = (expected downTo 0) + (expected + 1 until lines.size)
        return candidates.firstOrNull { start ->
            start + sequence.size <= lines.size && sequence.indices.all { lines[start + it] == sequence[it] }
        }
    }

    private fun resolveSafe(relativePath: String): File {
        val root = workspaceRoot.canonicalFile
        val target = File(root, relativePath.removePrefix("/")).canonicalFile
        require(target.path == root.path || target.path.startsWith(root.path + File.separator)) {
            "Path escapes workspace root: $relativePath"
        }
        return target
    }
}
