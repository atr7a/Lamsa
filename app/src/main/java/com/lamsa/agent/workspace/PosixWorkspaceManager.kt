package com.lamsa.agent.workspace

import java.io.File

/**
 * POSIX-style workspace manager with `.lamsaignore` filtering, lightweight AST-like symbol
 * Repo Map extraction (Kotlin/Java/Rust/Python), and shadow checkpoint snapshot/rewind.
 */
class PosixWorkspaceManager(private val workspaceRoot: File) {

    data class RepoMapEntry(
        val relativePath: String,
        val symbols: List<String>,
    )

    private val defaultIgnoredDirs = setOf(".git", ".gradle", "build", "node_modules", ".idea", "target")
    private data class Checkpoint(val files: Map<String, String>, val paths: Set<String>)
    private val checkpoints = mutableMapOf<String, Checkpoint>()

    fun loadIgnorePatterns(): List<String> {
        val ignoreFile = File(workspaceRoot, ".lamsaignore")
        if (!ignoreFile.exists() || !ignoreFile.isFile) return emptyList()
        return ignoreFile.readLines(Charsets.UTF_8)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    fun isIgnored(relativePath: String, extraPatterns: List<String> = loadIgnorePatterns()): Boolean {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        val segments = normalized.split('/')
        if (segments.any { it in defaultIgnoredDirs }) return true
        return extraPatterns.any { pattern ->
            val p = pattern.trimEnd('/')
            when {
                p.startsWith("*.") -> normalized.endsWith(p.removePrefix("*"))
                pattern.endsWith("/") -> normalized == p || normalized.startsWith("$p/") || segments.contains(p)
                else -> normalized == p || normalized.endsWith("/$p")
            }
        }
    }

    fun listTrackedFiles(): List<File> {
        val root = workspaceRoot.canonicalFile
        if (!root.exists()) return emptyList()
        val patterns = loadIgnorePatterns()
        return root.walkTopDown()
            .onEnter { dir ->
                dir == root || !isIgnored(dir.relativeTo(root).path, patterns)
            }
            .filter { it.isFile && !isIgnored(it.relativeTo(root).path, patterns) }
            .sortedBy { it.relativeTo(root).path }
            .toList()
    }

    /** Lightweight local Repo Map extracting top-level classes, objects, structs, and functions. */
    fun buildRepoMap(maxFiles: Int = 100): List<RepoMapEntry> {
        val root = workspaceRoot.canonicalFile
        val symbolRegex = Regex("""^\s*(?:public\s+|private\s+|internal\s+|pub\s+)?(?:data\s+|sealed\s+|enum\s+)?(?:class|object|interface|fun|fn|struct|def)\s+([A-Za-z_][A-Za-z0-9_]*)""")
        return listTrackedFiles()
            .filter { it.extension.lowercase() in setOf("kt", "java", "rs", "py", "ts", "js") }
            .take(maxFiles)
            .map { file ->
                val symbols = file.readLines(Charsets.UTF_8)
                    .mapNotNull { line -> symbolRegex.find(line)?.groupValues?.getOrNull(1) }
                    .distinct()
                    .take(20)
                RepoMapEntry(file.relativeTo(root).path.replace('\\', '/'), symbols)
            }
    }

    /** Create an in-memory shadow checkpoint for instant rewind if a code edit breaks tests. */
    fun createShadowCheckpoint(id: String): Int {
        val root = workspaceRoot.canonicalFile
        val tracked = listTrackedFiles()
        val snapshot = tracked
            .filter { it.length() <= 512_000 }
            .associate { it.relativeTo(root).path.replace('\\', '/') to it.readText(Charsets.UTF_8) }
        checkpoints[id] = Checkpoint(snapshot, tracked.map { it.relativeTo(root).path.replace('\\', '/') }.toSet())
        return snapshot.size
    }

    fun rewindToCheckpoint(id: String): Boolean {
        val checkpoint = checkpoints[id] ?: return false
        val root = workspaceRoot.canonicalFile
        listTrackedFiles().forEach { file ->
            val relative = file.relativeTo(root).path.replace('\\', '/')
            if (relative !in checkpoint.paths) file.delete()
        }
        checkpoint.files.forEach { (rel, content) ->
            val target = File(root, rel)
            target.parentFile?.mkdirs()
            target.writeText(content, Charsets.UTF_8)
        }
        return true
    }
}
