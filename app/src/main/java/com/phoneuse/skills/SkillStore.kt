package com.phoneuse.skills

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

data class InstalledSkill(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val markdown: String,
    val updatedAt: Long,
)

/**
 * Local-only Agent Skills store. Imported Markdown is data/instructions for the model, never executable code.
 * ZIP import is bounded, rejects path traversal, and only persists one SKILL.md document.
 */
class SkillStore(context: Context) {
    private val root = File(context.applicationContext.filesDir, "skills").apply { mkdirs() }

    @Synchronized
    fun list(): List<InstalledSkill> =
        root.listFiles()?.asSequence()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir -> File(dir, "SKILL.md").takeIf(File::isFile)?.let(::parse) }
            ?.sortedBy { it.name.lowercase() }
            ?.toList()
            ?: emptyList()

    @Synchronized
    fun create(name: String, description: String, category: String, instructions: String): InstalledSkill {
        val id = slug(name)
        require(description.isNotBlank()) { "Description is required" }
        require(instructions.isNotBlank()) { "Instructions are required" }
        val markdown = buildString {
            appendLine("---")
            appendLine("name: ${yamlScalar(name.trim())}")
            appendLine("description: ${yamlScalar(description.trim())}")
            appendLine("category: ${yamlScalar(category)}")
            appendLine("---")
            appendLine()
            appendLine("# ${name.trim()}")
            appendLine()
            appendLine(instructions.trim())
        }
        return write(id, markdown)
    }

    @Synchronized
    fun importDocument(fileName: String, input: InputStream): InstalledSkill {
        val bytes = input.use { readBounded(it, MAX_ARCHIVE_BYTES) }
        val isZip = fileName.endsWith(".zip", ignoreCase = true) ||
            (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte())
        val markdown = if (isZip) readSkillFromZip(bytes) else {
            require(bytes.size <= MAX_SKILL_BYTES) { "SKILL.md exceeds the 256 KB import limit" }
            bytes.toString(StandardCharsets.UTF_8)
        }
        val parsed = parseMarkdown(markdown)
        return write(parsed.first, markdown)
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val safe = slug(id)
        val dir = File(root, safe).canonicalFile
        require(dir.parentFile == root.canonicalFile) { "Invalid skill path" }
        return !dir.exists() || dir.deleteRecursively()
    }

    private fun write(id: String, markdown: String): InstalledSkill {
        val parsed = parseMarkdown(markdown)
        require(parsed.first == id) { "Skill name changed while importing" }
        val dir = File(root, id).canonicalFile
        require(dir.parentFile == root.canonicalFile) { "Invalid skill path" }
        if (!dir.exists() && !dir.mkdirs()) error("Could not create skill directory")
        val temp = File(dir, "SKILL.md.tmp")
        val target = File(dir, "SKILL.md")
        val backup = File(dir, "SKILL.md.bak")
        temp.writeText(markdown, Charsets.UTF_8)
        // Preserve the previous version if the filesystem cannot complete the replacement.
        if (backup.exists() && !backup.delete()) error("Could not clear previous skill backup")
        if (target.exists() && !target.renameTo(backup)) {
            temp.delete()
            error("Could not stage the previous skill version")
        }
        if (!temp.renameTo(target)) {
            temp.delete()
            if (backup.exists()) backup.renameTo(target)
            error("Could not save skill")
        }
        backup.delete()
        return parse(target) ?: error("Saved skill could not be read")
    }

    private fun parse(file: File): InstalledSkill? =
        runCatching { parseMarkdown(file.readText(Charsets.UTF_8), file.parentFile?.name) }.getOrNull()?.let {
            InstalledSkill(
                id = it.first,
                name = it.second,
                description = it.third,
                category = it.fourth,
                markdown = file.readText(Charsets.UTF_8),
                updatedAt = file.lastModified(),
            )
        }

    private data class ParsedSkill(
        val first: String,
        val second: String,
        val third: String,
        val fourth: String,
    )

    private fun parseMarkdown(markdown: String, fallbackName: String? = null): ParsedSkill {
        require(markdown.toByteArray(Charsets.UTF_8).size <= MAX_SKILL_BYTES) { "SKILL.md exceeds the 256 KB limit" }
        val normalized = markdown.removePrefix("\uFEFF").replace("\r\n", "\n")
        require(normalized.startsWith("---\n")) { "SKILL.md must start with YAML frontmatter (---)" }
        val end = normalized.indexOf("\n---", startIndex = 4)
        require(end > 0) { "SKILL.md frontmatter is not closed" }
        val frontmatter = normalized.substring(4, end)
        fun field(key: String): String? = Regex("(?m)^\\s*${Regex.escape(key)}\\s*:\\s*(.+?)\\s*$")
            .find(frontmatter)?.groupValues?.get(1)?.trim()?.trim('"', '\'')
        val displayName = field("name") ?: fallbackName ?: "imported-skill"
        val id = slug(displayName)
        val description = field("description")?.take(500).orEmpty()
        require(description.isNotBlank()) { "Skill frontmatter requires a description" }
        val category = field("category")?.trim('"', '\'')?.take(40) ?: "الكل"
        return ParsedSkill(id, displayName.trim(), description, category)
    }

    private fun readSkillFromZip(bytes: ByteArray): String {
        var found: ByteArray? = null
        var entries = 0
        var expandedBytes = 0
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= MAX_ZIP_ENTRIES) { "ZIP contains too many entries" }
                val normalized = entry.name.replace('\\', '/')
                require(!normalized.startsWith("/") && normalized.split('/').none { it == ".." }) {
                    "ZIP contains an unsafe path"
                }
                if (!entry.isDirectory && normalized.substringAfterLast('/').equals("SKILL.md", true)) {
                    require(found == null) { "ZIP must contain one skill only; import skills one at a time" }
                    val content = readBounded(zip, MAX_SKILL_BYTES)
                    expandedBytes += content.size
                    require(expandedBytes <= MAX_EXPANDED_BYTES) { "ZIP expanded content exceeds the 12 MB limit" }
                    found = content
                } else {
                    // Count expanded bytes too; do not extract files or execute scripts.
                    val discard = ByteArray(4096)
                    while (true) {
                        val read = zip.read(discard)
                        if (read < 0) break
                        expandedBytes += read
                        require(expandedBytes <= MAX_EXPANDED_BYTES) { "ZIP expanded content exceeds the 12 MB limit" }
                    }
                }
                zip.closeEntry()
            }
        }
        return (found ?: error("ZIP does not contain a SKILL.md file")).toString(StandardCharsets.UTF_8)
    }

    private fun readBounded(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(limit, 8192))
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "Import exceeds the size limit" }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun slug(raw: String): String {
        val value = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9-]+"), "-")
            .trim('-')
        require(value.isNotEmpty() && value.length <= 64 && !value.startsWith(".")) { "Skill name must use 1–64 letters, digits or hyphens" }
        return value
    }

    private fun yamlScalar(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""

    companion object {
        private const val MAX_SKILL_BYTES = 256 * 1024
        private const val MAX_ARCHIVE_BYTES = 12 * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = 12 * 1024 * 1024
        private const val MAX_ZIP_ENTRIES = 500
    }
}
