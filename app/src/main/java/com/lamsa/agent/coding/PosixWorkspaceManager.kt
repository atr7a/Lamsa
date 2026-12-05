package com.lamsa.agent.coding

import java.io.File

/**
 * Manages per-chat isolated internal POSIX workspaces under app-private storage,
 * enforcing `.lamsaignore` rules, `LAMSA.md` project memory, and path-traversal safety.
 */
class PosixWorkspaceManager(
    private val workspacesRoot: File,
    private val maxBinaryFileBytes: Long = DEFAULT_MAX_BINARY_BYTES,
) {
    data class WorkspaceHandle(
        val workspaceId: String,
        val rootDir: File,
        val lamsaMemoryFile: File,
        val ignoreFile: File,
        val checkpointDir: File,
    )

    fun openOrCreate(workspaceId: String): WorkspaceHandle {
        val safeId = sanitizeId(workspaceId)
        val rootDir = File(workspacesRoot, safeId).apply { mkdirs() }
        val ignoreFile = File(rootDir, LAMSA_IGNORE_FILE)
        if (!ignoreFile.exists()) {
            ignoreFile.writeText(DEFAULT_LAMSA_IGNORE)
        }
        val memoryFile = File(rootDir, LAMSA_MEMORY_FILE)
        if (!memoryFile.exists()) {
            memoryFile.writeText(
                "# LAMSA Project Memory\n\n" +
                    "- Workspace ID: `$safeId`\n" +
                    "- Notes: Add architecture conventions, build commands, and constraints here.\n",
            )
        }
        val checkpointDir = File(rootDir, CHECKPOINTS_DIR).apply { mkdirs() }
        return WorkspaceHandle(
            workspaceId = safeId,
            rootDir = rootDir,
            lamsaMemoryFile = memoryFile,
            ignoreFile = ignoreFile,
            checkpointDir = checkpointDir,
        )
    }

    /**
     * Resolves [relativePath] safely inside [handle.rootDir], throwing [SecurityException]
     * if canonical resolution attempts to escape the bound workspace.
     */
    fun resolveSafe(handle: WorkspaceHandle, relativePath: String): File {
        val cleaned = relativePath.trim().removePrefix("/")
        val baseCanonical = handle.rootDir.canonicalFile
        val target = File(baseCanonical, cleaned).canonicalFile
        val basePrefix = baseCanonical.path.trimEnd(File.separatorChar) + File.separator
        if (target != baseCanonical && !target.path.startsWith(basePrefix)) {
            throw SecurityException("Path traversal blocked outside workspace: $relativePath")
        }
        return target
    }

    fun readProjectMemory(handle: WorkspaceHandle): String =
        if (handle.lamsaMemoryFile.exists()) handle.lamsaMemoryFile.readText() else ""

    fun updateProjectMemory(handle: WorkspaceHandle, content: String) {
        handle.lamsaMemoryFile.writeText(content)
    }

    fun shouldIgnore(handle: WorkspaceHandle, relativePath: String, fileSizeBytes: Long = 0L): Boolean {
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return false
        if (normalized == CHECKPOINTS_DIR || normalized.startsWith("$CHECKPOINTS_DIR/")) return true
        if (normalized == ".git" || normalized.startsWith(".git/")) return true
        if (fileSizeBytes > maxBinaryFileBytes) return true

        val rules = loadIgnoreRules(handle)
        val segments = normalized.split('/')
        val fileName = segments.last()

        for (rule in rules) {
            when {
                rule.endsWith("/") -> {
                    val dirName = rule.removeSuffix("/")
                    if (segments.any { it == dirName }) return true
                }
                rule.startsWith("*.") -> {
                    val ext = rule.removePrefix("*")
                    if (fileName.endsWith(ext, ignoreCase = true)) return true
                }
                else -> {
                    if (normalized == rule || fileName == rule) return true
                }
            }
        }
        return false
    }

    fun listTrackedFiles(handle: WorkspaceHandle): List<String> {
        val rootPath = handle.rootDir.canonicalFile.toPath()
        return handle.rootDir
            .walkTopDown()
            .filter { it.isFile }
            .map { rootPath.relativize(it.canonicalFile.toPath()).toString().replace('\\', '/') }
            .filterNot { path ->
                val size = File(handle.rootDir, path).length()
                shouldIgnore(handle, path, size)
            }
            .sorted()
            .toList()
    }

    private fun loadIgnoreRules(handle: WorkspaceHandle): List<String> {
        val source = if (handle.ignoreFile.exists()) {
            handle.ignoreFile.readLines()
        } else {
            DEFAULT_LAMSA_IGNORE.lines()
        }
        return source
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        require(cleaned.isNotEmpty() && cleaned != "." && cleaned != "..") {
            "Invalid workspaceId: '$raw'"
        }
        return cleaned
    }

    companion object {
        const val DEFAULT_MAX_BINARY_BYTES: Long = 25L * 1024L * 1024L
        const val LAMSA_IGNORE_FILE = ".lamsaignore"
        const val LAMSA_MEMORY_FILE = "LAMSA.md"
        const val CHECKPOINTS_DIR = ".lamsa-checkpoints"

        val DEFAULT_LAMSA_IGNORE = """
            # Lamsa default workspace exclusions
            node_modules/
            build/
            .gradle/
            target/
            dist/
            .venv/
            __pycache__/
            .ssh/
            .env
            *.pem
            *.key
            *.apk
        """.trimIndent() + "\n"
    }
}
