package com.lamsa.agent.skills

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Installs dynamic `SKILL.md` skills into dual local storage:
 * 1. Primary (source of truth): `<app_files>/lamsa_skills/<skill-name>/SKILL.md` (survives updates, zero storage perms).
 * 2. Visible mirror (optional export): `<public_docs>/Lamsa/skills/<skill-name>/SKILL.md` for user sharing/backup.
 */
class SkillInstaller(
    private val primaryRoot: File,
    private val visibleMirrorRoot: File? = null,
    private val http: OkHttpClient = OkHttpClient(),
) {
    data class InstallPreview(
        val skill: LoadedSkill,
        val safeFolderName: String,
        val sizeBytes: Int,
    )

    data class InstallResult(
        val skill: LoadedSkill,
        val primaryPath: String,
        val mirrorPath: String?,
    )

    fun validateAndPreview(rawMarkdown: String): InstallPreview {
        require(rawMarkdown.length <= MAX_SKILL_BYTES) { "Skill exceeds 512 KB limit." }
        val parsed = SkillLoader.parseSkillMarkdown(rawMarkdown)
        val safeName = sanitizeSkillName(parsed.name)
        require(safeName.isNotBlank()) { "Invalid skill name in Frontmatter." }
        require(parsed.instructions.isNotBlank()) { "SKILL.md body cannot be empty." }
        return InstallPreview(
            skill = parsed.copy(name = safeName),
            safeFolderName = safeName,
            sizeBytes = rawMarkdown.toByteArray(Charsets.UTF_8).size,
        )
    }

    fun installMarkdown(rawMarkdown: String): InstallResult {
        val preview = validateAndPreview(rawMarkdown)
        val primaryDir = File(primaryRoot, preview.safeFolderName).apply { mkdirs() }
        val primaryFile = File(primaryDir, "SKILL.md")
        writeUtf8Atomically(primaryFile, rawMarkdown)

        // The visible mirror is an export convenience, never the source of truth. A failure
        // here must not roll back the validated private installation.
        var mirrorPath: String? = null
        if (visibleMirrorRoot != null) {
            runCatching {
                val mirrorDir = File(visibleMirrorRoot, preview.safeFolderName)
                val mirrorFile = File(mirrorDir, "SKILL.md")
                writeUtf8Atomically(mirrorFile, rawMarkdown)
                mirrorPath = mirrorFile.path
            }
        }

        return InstallResult(
            skill = preview.skill.copy(sourcePath = primaryFile.path),
            primaryPath = primaryFile.path,
            mirrorPath = mirrorPath,
        )
    }

    fun downloadFromUrl(httpsUrl: String): String {
        val clean = httpsUrl.trim()
        require(clean.startsWith("https://")) { "Only HTTPS skill URLs are allowed." }
        val req = Request.Builder()
            .url(clean)
            .header("User-Agent", "LamsaSkillInstaller/1.0")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "Download failed (HTTP ${resp.code})" }
            return resp.body?.string().orEmpty()
        }
    }

    fun deleteSkill(skillName: String): Boolean {
        val safe = sanitizeSkillName(skillName)
        if (safe.isBlank()) return false
        val dir = File(primaryRoot, safe)
        return if (dir.exists()) dir.deleteRecursively() else false
    }

    fun listInstalled(): List<LoadedSkill> = SkillLoader(primaryRoot).loadAll()

    companion object {
        private const val MAX_SKILL_BYTES = 512_000

        fun sanitizeSkillName(raw: String): String {
            require(!raw.contains("..") && !raw.contains('/') && !raw.contains('\\')) {
                "Path traversal is not allowed in skill name: $raw"
            }
            return raw.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-").trim('-')
        }
    }
}

/** Writes beside the destination then swaps it in, so readers never see a truncated SKILL.md. */
private fun writeUtf8Atomically(target: File, content: String) {
    val parent = target.parentFile ?: error("Skill destination has no parent directory.")
    if (!parent.isDirectory && !parent.mkdirs()) error("Could not create skill directory: ${parent.path}")
    val temp = File(parent, ".${target.name}.${java.util.UUID.randomUUID()}.tmp")
    try {
        temp.writeText(content, StandardCharsets.UTF_8)
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        if (temp.exists()) temp.delete()
    }
}
