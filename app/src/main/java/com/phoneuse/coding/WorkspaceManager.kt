package com.phoneuse.coding

import com.phoneuse.security.AuditCategory
import com.phoneuse.security.AuditLog
import com.phoneuse.security.PromptInjectionGuard
import com.phoneuse.security.SecretRedactor
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class WorkspaceProject(
    val id: String,
    val name: String,
    val rootDir: File,
    val fileCount: Int,
    val lastModifiedMs: Long,
)

data class WorkspaceEntry(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
)

data class SearchHit(
    val relativePath: String,
    val lineNumber: Int,
    val lineText: String,
)

class WorkspaceException(message: String) : Exception(message)

/**
 * Root-confined coding workspace manager for phone projects.
 * Enforces canonical path confinement, Zip-Slip protection on import,
 * secret redaction, and prompt-injection isolation for model-bound reads.
 */
class WorkspaceManager(
    root: File,
    private val auditLog: AuditLog? = null,
) {
    val workspaceRoot: File = root.canonicalFile.apply { mkdirs() }

    fun listProjects(): List<WorkspaceProject> {
        val dirs = workspaceRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") } ?: emptyList()
        return dirs.sortedByDescending { it.lastModified() }.map { dir ->
            val count = dir.walkTopDown()
                .onEnter { it.name !in IGNORED_DIRS }
                .count { it.isFile }
            WorkspaceProject(
                id = dir.name,
                name = dir.name,
                rootDir = dir,
                fileCount = count,
                lastModifiedMs = dir.lastModified(),
            )
        }
    }

    fun createProject(name: String, template: String = "kotlin"): WorkspaceProject {
        val safeName = sanitizeName(name)
        val projectDir = File(workspaceRoot, safeName)
        if (projectDir.exists()) throw WorkspaceException("Project already exists: $safeName")
        projectDir.mkdirs()
        when (template.lowercase()) {
            "kotlin" -> {
                File(projectDir, "src").mkdirs()
                File(projectDir, "src/Main.kt").writeText(
                    """
                    fun main() {
                        println("Hello from Lamsa workspace: $safeName")
                    }
                    """.trimIndent() + "\n",
                )
                File(projectDir, "README.md").writeText("# $safeName\n\nCreated in Lamsa local workspace.\n")
            }
            "python" -> {
                File(projectDir, "main.py").writeText("def main():\n    print(\"Hello from $safeName\")\n\nif __name__ == \"__main__\":\n    main()\n")
                File(projectDir, "README.md").writeText("# $safeName\n")
            }
            else -> {
                File(projectDir, "README.md").writeText("# $safeName\n")
            }
        }
        auditLog?.record(AuditCategory.FILE, "create_project", safeName, "ok", "template=$template")
        return listProjects().first { it.id == safeName }
    }

    fun resolveInProject(projectId: String, relativePath: String = ""): File {
        val projectDir = File(workspaceRoot, sanitizeName(projectId)).canonicalFile
        if (!projectDir.exists() || !projectDir.isDirectory) {
            throw WorkspaceException("Project not found: $projectId")
        }
        val cleanRel = relativePath.trim().trimStart('/')
        val target = if (cleanRel.isEmpty()) projectDir else File(projectDir, cleanRel)
        val canonical = target.canonicalFile
        val rootPrefix = projectDir.path + File.separator
        if (canonical != projectDir && !canonical.path.startsWith(rootPrefix)) {
            auditLog?.record(AuditCategory.SECURITY, "path_escape_blocked", "$projectId/$relativePath", "blocked")
            throw WorkspaceException("Path escapes project root: $relativePath")
        }
        if (Files.isSymbolicLink(target.toPath())) {
            throw WorkspaceException("Symlinks are not permitted inside workspace: $relativePath")
        }
        return canonical
    }

    fun listFiles(projectId: String, relativeDir: String = "", recursive: Boolean = false): List<WorkspaceEntry> {
        val projectDir = resolveInProject(projectId)
        val dir = resolveInProject(projectId, relativeDir)
        if (!dir.isDirectory) throw WorkspaceException("Not a directory: $relativeDir")

        val items = if (recursive) {
            dir.walkTopDown()
                .onEnter { it.name !in IGNORED_DIRS && !Files.isSymbolicLink(it.toPath()) }
                .filter { it != dir }
                .toList()
        } else {
            dir.listFiles()?.filter { it.name !in IGNORED_DIRS } ?: emptyList()
        }

        return items
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            .map { file ->
                val rel = file.canonicalFile.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                WorkspaceEntry(
                    relativePath = rel,
                    name = file.name,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                    lastModifiedMs = file.lastModified(),
                )
            }
    }

    fun readFile(projectId: String, relativePath: String, maxBytes: Int = MAX_READ_BYTES): String {
        val file = resolveInProject(projectId, relativePath)
        if (!file.isFile) throw WorkspaceException("File not found: $relativePath")
        if (file.length() > maxBytes) {
            val bytes = file.inputStream().use { it.readUpTo(maxBytes) }
            return String(bytes, Charsets.UTF_8) + "\n\n... [truncated at $maxBytes bytes]"
        }
        return file.readText(Charsets.UTF_8)
    }

    /** Model-safe read wrapped in untrusted data isolation + secret redaction. */
    fun readForModel(projectId: String, relativePath: String): String {
        val raw = readFile(projectId, relativePath)
        return PromptInjectionGuard.isolate("workspace:$projectId/$relativePath", raw)
    }

    fun writeFile(projectId: String, relativePath: String, content: String): File {
        val file = resolveInProject(projectId, relativePath)
        // Git config and hooks can run programs, so nothing inside .git is writable.
        val inside = file.relativeTo(resolveInProject(projectId)).invariantSeparatorsPath
        if (inside.split('/').any { it.equals(".git", ignoreCase = true) }) {
            throw WorkspaceException("Writing inside .git is blocked by security policy")
        }
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)
        auditLog?.record(AuditCategory.FILE, "write_file", "$projectId/$relativePath", "ok", "bytes=${content.toByteArray().size}")
        return file
    }

    fun deleteFile(projectId: String, relativePath: String): Boolean {
        val file = resolveInProject(projectId, relativePath)
        if (file == resolveInProject(projectId)) {
            throw WorkspaceException("Cannot delete project root directly")
        }
        val deleted = file.deleteRecursively()
        auditLog?.record(AuditCategory.FILE, "delete_file", "$projectId/$relativePath", if (deleted) "ok" else "failed")
        return deleted
    }

    fun searchText(projectId: String, query: String, maxHits: Int = 80): List<SearchHit> {
        if (query.isBlank()) return emptyList()
        val projectDir = resolveInProject(projectId)
        val hits = ArrayList<SearchHit>()
        val needle = query.lowercase()
        projectDir.walkTopDown()
            .onEnter { it.name !in IGNORED_DIRS && !Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && it.length() <= MAX_SEARCH_FILE_BYTES }
            .forEach { file ->
                if (hits.size >= maxHits) return@forEach
                val rel = file.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                runCatching {
                    file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                        if (hits.size < maxHits && line.lowercase().contains(needle)) {
                            hits += SearchHit(rel, idx + 1, SecretRedactor.redact(line.trim()))
                        }
                    }
                }
            }
        return hits
    }

    /** Imports a ZIP archive into a new project folder with strict Zip-Slip path validation. */
    fun importZip(projectName: String, zipStream: InputStream): WorkspaceProject {
        val safeName = sanitizeName(projectName)
        val destDir = File(workspaceRoot, safeName).canonicalFile
        if (destDir.exists()) throw WorkspaceException("Project already exists: $safeName")
        destDir.mkdirs()

        val rootPrefix = destDir.path + File.separator
        var extractedFiles = 0
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(zipStream)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name).canonicalFile
                if (!outFile.path.startsWith(rootPrefix) && outFile != destDir) {
                    destDir.deleteRecursively()
                    auditLog?.record(AuditCategory.SECURITY, "zip_slip_blocked", entry.name, "blocked")
                    throw WorkspaceException("Blocked unsafe ZIP entry: ${entry.name}")
                }
                val insideGit = outFile.path.removePrefix(rootPrefix).split(File.separatorChar)
                    .any { it.equals(".git", ignoreCase = true) }
                if (insideGit) {
                    // An imported .git could carry hooks or config that execute commands.
                    zis.closeEntry()
                    entry = zis.nextEntry
                    continue
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        val buffer = ByteArray(8192)
                        var read = zis.read(buffer)
                        while (read > 0) {
                            totalBytes += read
                            if (totalBytes > MAX_IMPORT_BYTES) {
                                destDir.deleteRecursively()
                                throw WorkspaceException("ZIP archive exceeds max import size ($MAX_IMPORT_BYTES bytes)")
                            }
                            fos.write(buffer, 0, read)
                            read = zis.read(buffer)
                        }
                    }
                    extractedFiles++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        auditLog?.record(AuditCategory.FILE, "import_zip", safeName, "ok", "files=$extractedFiles,bytes=$totalBytes")
        return listProjects().first { it.id == safeName }
    }

    /** Exports a project to a clean ZIP archive and returns the file + SHA-256 hex digest. */
    fun exportZip(projectId: String, outputFile: File, includeGit: Boolean = false): Pair<File, String> {
        val projectDir = resolveInProject(projectId)
        outputFile.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            projectDir.walkTopDown()
                .onEnter { dir ->
                    if (dir == projectDir) true
                    else if (!includeGit && dir.name == ".git") false
                    else dir.name !in EXPORT_EXCLUDED_DIRS && !Files.isSymbolicLink(dir.toPath())
                }
                .filter { it.isFile }
                .sortedBy { it.path }
                .forEach { file ->
                    val rel = file.relativeTo(projectDir).path.replace(File.separatorChar, '/')
                    zos.putNextEntry(ZipEntry(rel))
                    FileInputStream(file).use { fis -> fis.copyTo(zos) }
                    zos.closeEntry()
                }
        }

        FileInputStream(outputFile).use { fis ->
            val buf = ByteArray(8192)
            var n = fis.read(buf)
            while (n > 0) {
                digest.update(buf, 0, n)
                n = fis.read(buf)
            }
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        auditLog?.record(AuditCategory.FILE, "export_zip", projectId, "ok", "sha256=$sha256")
        return outputFile to sha256
    }

    companion object {
        private const val MAX_READ_BYTES = 256 * 1024
        private const val MAX_SEARCH_FILE_BYTES = 512 * 1024L
        private const val MAX_IMPORT_BYTES = 64L * 1024 * 1024
        private val IGNORED_DIRS = setOf(".git", "build", ".gradle", "node_modules", ".idea", "__pycache__")
        private val EXPORT_EXCLUDED_DIRS = setOf("build", ".gradle", "node_modules", ".idea", "__pycache__")

        fun sanitizeName(raw: String): String {
            val cleaned = raw.trim().replace(Regex("""[^A-Za-z0-9._\-]"""), "_").trim('.')
            if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
                throw WorkspaceException("Invalid project name: $raw")
            }
            return cleaned
        }
    }
}
