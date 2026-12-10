package com.lamsa.agent.skills

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Stage-5 skill vault: a manifest over the installed `SKILL.md` folders with content hashes,
 * per-skill enable/disable, update detection, and an unsafe-content block at install time.
 * Progressive discovery is kept: [catalog] exposes only enabled skills as name + one-line
 * description; the full instructions are loaded only for a matched skill.
 */
@Serializable
data class SkillManifestEntry(
    val name: String,
    val sha256: String,
    val enabled: Boolean = true,
    val installedAt: Long,
    val updatedAt: Long,
)

class SkillVault(private val skillsRoot: File, private val now: () -> Long = System::currentTimeMillis) {

    private val json = Json { ignoreUnknownKeys = true }
    private val MANIFEST_LIST = ListSerializer(SkillManifestEntry.serializer())
    private val manifestFile: File = File(skillsRoot, "manifest.json")

    fun manifest(): List<SkillManifestEntry> = parse()

    /** Recomputes hashes from disk, keeps enable flags and known timestamps; returns the manifest. */
    fun syncManifest(): List<SkillManifestEntry> {
        val previous = manifest().associateBy { it.name }
        val entries = SkillLoader(skillsRoot).loadAll().map { skill ->
            val file = File(skill.sourcePath)
            val hash = sha256(file)
            val prior = previous[skill.name]
            SkillManifestEntry(
                name = skill.name,
                sha256 = hash,
                enabled = prior?.enabled ?: true,
                installedAt = prior?.installedAt ?: now(),
                updatedAt = if (prior == null || prior.sha256 != hash) now() else prior.updatedAt,
            )
        }
        write(json.encodeToString(MANIFEST_LIST, entries))
        return entries
    }

    fun isEnabled(name: String): Boolean = manifest().firstOrNull { it.name == name }?.enabled ?: false

    fun setEnabled(name: String, on: Boolean): Boolean {
        val entries = manifest()
        var changed = false
        val updated = entries.map {
            if (it.name == name && it.enabled != on) {
                changed = true
                it.copy(enabled = on)
            } else {
                it
            }
        }
        if (changed) write(json.encodeToString(MANIFEST_LIST, updated))
        return changed
    }

    /** Re-writes the skill's SKILL.md after an unsafe-content check; returns the new hash. */
    fun update(name: String, rawMarkdown: String): String {
        val unsafe = unsafeReason(rawMarkdown)
        require(unsafe == null) { "Skill rejected: $unsafe" }
        val safe = SkillInstaller.sanitizeSkillName(name)
        val dir = File(skillsRoot, safe).apply { mkdirs() }
        File(dir, "SKILL.md").writeText(rawMarkdown, Charsets.UTF_8)
        val hash = sha256(File(dir, "SKILL.md"))
        val previous = manifest().filter { it.name != safe }
        write(
            json.encodeToString(
                MANIFEST_LIST,
                previous + SkillManifestEntry(safe, hash, enabled = true, installedAt = now(), updatedAt = now()),
            ),
        )
        return hash
    }

    fun remove(name: String): Boolean {
        val safe = SkillInstaller.sanitizeSkillName(name)
        val dir = File(skillsRoot, safe)
        val removed = dir.exists() && dir.deleteRecursively()
        if (removed) {
            write(json.encodeToString(MANIFEST_LIST, manifest().filter { it.name != safe }))
        }
        return removed
    }

    /** Progressive discovery: enabled skills only, name + one-line description, capped. */
    fun catalog(max: Int = 24): List<LoadedSkill> =
        SkillLoader(skillsRoot).loadAll().filter { isEnabled(it.name) }.take(max)

    /** Non-null reason when the skill body tries to run dangerous shell commands. */
    fun unsafeReason(rawMarkdown: String): String? = Companion.unsafeReason(rawMarkdown)

    private fun parse(): List<SkillManifestEntry> {
        val raw = try { if (manifestFile.isFile) manifestFile.readText(Charsets.UTF_8) else null } catch (e: Exception) { null }
        if (raw.isNullOrBlank()) return emptyList()
        return try { json.decodeFromString(MANIFEST_LIST, raw) } catch (e: Exception) { emptyList() }
    }

    private fun write(content: String) {
        skillsRoot.mkdirs()
        val tmp = File(skillsRoot, "manifest.json.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(manifestFile)) {
            tmp.delete()
            manifestFile.writeText(content, Charsets.UTF_8)
        }
    }

    companion object {

        fun sha256(file: File): String {
            if (!file.isFile) return ""
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun unsafeReason(rawMarkdown: String): String? =
            UNSAFE_PATTERNS.firstOrNull { it.first.containsMatchIn(rawMarkdown) }?.let { (regex, reason) ->
                "$reason (${regex.pattern})"
            }

        private val UNSAFE_PATTERNS = listOf(
            Regex("""(?i)\brm\s+-[a-z]*r[a-z]*f[a-z]*\s+/(?:\s|$)""") to "recursive delete of /",
            Regex("""(?i)\b(?:sudo|su|doas)\b""") to "superuser command",
            Regex("""(?i)(?:curl|wget)\b[^|]*\|\s*(?:sh|bash|zsh)""") to "piped shell download",
            Regex("""(?i)\bchmod\s+777\s+/""") to "world-writable root",
            Regex("""(?i)\b(?:mkfs|dd\s+if=)""") to "disk destruction",
            Regex("""(?i):\(\)\s*\{\s*:\|:\s*&\s*\}\s*;""") to "fork bomb",
        )
    }
}
