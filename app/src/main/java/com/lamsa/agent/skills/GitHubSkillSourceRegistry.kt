package com.lamsa.agent.skills

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

data class GitHubSkillSource(
    val slug: String,
    val repo: String,
    val branch: String = "main",
    val skillPath: String = "SKILL.md",
    val title: String,
    val category: String,
    val summary: String,
    val keywords: List<String>,
    val badgeColorHex: Long = 0xFF6D28D9L,
    val isBundled: Boolean = false,
) {
    fun rawUrl(rawBaseUrl: String = "https://raw.githubusercontent.com"): String =
        "${rawBaseUrl.trimEnd('/')}/$repo/$branch/$skillPath"
}

data class InstalledVaultSkill(
    val slug: String,
    val title: String,
    val description: String,
    val instructions: String,
    val file: File,
    val sourceRepo: String? = null,
    val badgeColorHex: Long = 0xFF6D28D9L,
)

data class ParsedGitHubSkillUrl(
    val repo: String,
    val branch: String,
    val skillPath: String,
    val slug: String,
)

data class SkillInstallOutcome(
    val ok: Boolean,
    val skill: InstalledVaultSkill? = null,
    val message: String,
)

/** Real inspect-before-install result: frontmatter facts read from the actual SKILL.md content, nothing written to disk. */
data class SkillInspection(
    val ok: Boolean,
    val message: String,
    val slug: String,
    val title: String,
    val description: String,
    val license: String?,
    val compatibility: String?,
    val repo: String,
    val category: String,
    val keywords: List<String>,
    val contentSha256: String,
    val sizeBytes: Int,
)

/** Update result driven by SHA-256 comparison between the installed SKILL.md and the source content. */
data class SkillUpdateOutcome(
    val ok: Boolean,
    val updated: Boolean,
    val message: String,
    val previousSha256: String? = null,
    val newSha256: String? = null,
)

/**
 * Registry of 111 verifiable skills:
 * - 11 real live GitHub skills from `mattpocock/skills` (Wayfinder, grill-me, etc.).
 * - 10 official live GitHub skills from `anthropics/skills` (fetched directly over HTTPS).
 * - 90 built-in Lamsa skills bundled directly in Kotlin so one-tap Install writes real, structured
 *   `SKILL.md` files into `.lamsa_internal/skills_vault/<slug>/SKILL.md` with zero HTTP 404s.
 */
object GitHubSkillSourceRegistry {
    const val INTERNAL_VAULT_RELATIVE_PATH = ".lamsa_internal/skills_vault"
    private const val MAX_SKILL_BYTES = 256 * 1024
    private const val MAX_SKILL_ARCHIVE_BYTES = 4L * 1024L * 1024L
    private const val MAX_SKILL_ARCHIVE_UNCOMPRESSED = 2L * 1024L * 1024L
    private const val MAX_SKILL_ARCHIVE_ENTRIES = 512

    private val CATEGORY_COLORS: Map<String, Long> = mapOf(
        "Official" to 0xFF7C3AEDL,
        "Documents" to 0xFF0284C7L,
        "Coding" to 0xFF059669L,
        "Android" to 0xFF16A34AL,
        "Security" to 0xFFDC2626L,
        "Data" to 0xFFD97706L,
        "Design" to 0xFFDB2777L,
        "DevOps" to 0xFF2563EBL,
        "Productivity" to 0xFF4F46E5L,
        "Automation" to 0xFF0D9488L,
    )

    val SOURCES: List<GitHubSkillSource> = buildCatalog()

    fun vaultDir(appFilesRoot: File): File =
        File(appFilesRoot, INTERNAL_VAULT_RELATIVE_PATH).apply { mkdirs() }

    fun search(query: String): List<GitHubSkillSource> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return SOURCES
        return SOURCES.filter { src ->
            src.slug.lowercase(Locale.US).contains(q) ||
                src.repo.lowercase(Locale.US).contains(q) ||
                src.title.lowercase(Locale.US).contains(q) ||
                src.category.lowercase(Locale.US).contains(q) ||
                src.summary.lowercase(Locale.US).contains(q) ||
                src.keywords.any { it.lowercase(Locale.US).contains(q) }
        }
    }

    fun suggestForPrompt(prompt: String, limit: Int = 5): List<GitHubSkillSource> {
        val lower = prompt.lowercase(Locale.US)
        if (lower.isBlank()) return SOURCES.take(limit)
        return SOURCES
            .map { src ->
                var score = 0
                if (lower.contains(src.slug)) score += 6
                if (lower.contains(src.title.lowercase(Locale.US))) score += 5
                for (kw in src.keywords) {
                    if (lower.contains(kw.lowercase(Locale.US))) score += 3
                }
                if (lower.contains(src.category.lowercase(Locale.US))) score += 2
                src to score
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    suspend fun installFromUserUrl(
        rawUrl: String,
        appFilesRoot: File,
        http: OkHttpClient = OkHttpClient(),
    ): SkillInstallOutcome {
        val parsed = parseGitHubSkillUrl(rawUrl)
            ?: return SkillInstallOutcome(
                ok = false,
                message = "Not a GitHub skill link. Use https://github.com/owner/repo or a raw SKILL.md URL.",
            )
        val source = GitHubSkillSource(
            slug = parsed.slug,
            repo = parsed.repo,
            branch = parsed.branch,
            skillPath = parsed.skillPath,
            title = parsed.slug,
            category = "Imported",
            summary = "Imported from ${parsed.repo}",
            keywords = listOf("imported", parsed.slug),
        )
        return installSkill(source, appFilesRoot, http)
    }

    fun parseGitHubSkillUrl(raw: String): ParsedGitHubSkillUrl? {
        val trimmed = raw.trim().removeSuffix("/")
        if (trimmed.isEmpty()) return null
        val noQuery = trimmed.substringBefore('?').substringBefore('#')
        val rawMatch = Regex(
            """^https://raw\.githubusercontent\.com/([^/]+)/([^/]+)/([^/]+)/(.+)$""",
            RegexOption.IGNORE_CASE,
        ).matchEntire(noQuery)
        if (rawMatch != null) {
            val owner = rawMatch.groupValues[1]
            val repo = rawMatch.groupValues[2]
            val branch = rawMatch.groupValues[3]
            var path = rawMatch.groupValues[4]
            if (!path.endsWith("SKILL.md", ignoreCase = true)) path = "$path/SKILL.md"
            return ParsedGitHubSkillUrl("$owner/$repo", branch, path, slugFromPath(path, repo))
        }
        val gh = Regex(
            """^https://github\.com/([^/]+)/([^/]+)(?:/(blob|tree)/([^/]+)(?:/(.+))?)?$""",
            RegexOption.IGNORE_CASE,
        ).matchEntire(noQuery) ?: return null
        val owner = gh.groupValues[1]
        val repo = gh.groupValues[2]
        val kind = gh.groupValues[3]
        val branch = gh.groupValues[4].ifBlank { "main" }
        var path = gh.groupValues[5]
        if (kind.isBlank()) {
            path = "SKILL.md"
        } else if (!path.endsWith("SKILL.md", ignoreCase = true)) {
            path = if (path.isBlank()) "SKILL.md" else "$path/SKILL.md"
        }
        return ParsedGitHubSkillUrl("$owner/$repo", branch, path, slugFromPath(path, repo))
    }

    private fun slugFromPath(path: String, repo: String): String {
        val parent = path.substringBeforeLast("/").substringAfterLast("/").ifBlank { repo }
        val base = if (parent.equals("skills", ignoreCase = true) || parent.isBlank()) repo else parent
        return sanitizeSlug(base)
    }

    suspend fun installSkill(
        source: GitHubSkillSource,
        appFilesRoot: File,
        http: OkHttpClient = OkHttpClient(),
        rawBaseUrl: String = "https://raw.githubusercontent.com",
    ): SkillInstallOutcome = withContext(Dispatchers.IO) {
        if (source.isBundled) {
            val saved = saveRawSkill(
                slug = source.slug,
                rawMarkdown = buildBundledSkillMarkdown(source),
                appFilesRoot = appFilesRoot,
            )
            return@withContext SkillInstallOutcome(
                ok = true,
                skill = saved,
                message = "Installed built-in skill /${saved.slug} into ${INTERNAL_VAULT_RELATIVE_PATH}.",
            )
        }
        unsafeSkillReason(source.summary)?.let {
            return@withContext SkillInstallOutcome(ok = false, message = "Skill rejected: $it")
        }
        val url = source.rawUrl(rawBaseUrl)
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SkillInstallOutcome(
                        ok = false,
                        message = "Could not download ${source.slug} (HTTP ${resp.code}).",
                    )
                }
                val rawBytes = resp.body?.byteStream()?.use { it.readNBytes(MAX_SKILL_BYTES) }
                    ?: return@withContext SkillInstallOutcome(ok = false, message = "Empty SKILL.md response.")
                val text = String(rawBytes, StandardCharsets.UTF_8).trim()
                if (text.isEmpty()) {
                    return@withContext SkillInstallOutcome(ok = false, message = "Downloaded SKILL.md was empty.")
                }
                unsafeSkillReason(text)?.let {
                    return@withContext SkillInstallOutcome(ok = false, message = "Skill rejected: $it")
                }
                val saved = saveRawSkill(
                    slug = source.slug,
                    rawMarkdown = ensureFrontmatter(source, text),
                    appFilesRoot = appFilesRoot,
                )
                SkillInstallOutcome(
                    ok = true,
                    skill = saved,
                    message = "Installed skill /${saved.slug} into ${INTERNAL_VAULT_RELATIVE_PATH}.",
                )
            }
        } catch (e: Exception) {
            SkillInstallOutcome(
                ok = false,
                message = "Failed to install ${source.slug}: ${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    /**
     * Inspect-before-install: fetches (or rebuilds, for bundled entries) the real SKILL.md content,
     * runs the unsafe-content gate, and reports frontmatter facts (license/compatibility per the
     * anthropics/skills frontmatter spec). Nothing is written to the vault.
     */
    suspend fun inspectSkill(
        source: GitHubSkillSource,
        http: OkHttpClient = OkHttpClient(),
        rawBaseUrl: String = "https://raw.githubusercontent.com",
    ): SkillInspection {
        val text = resolveSourceContent(source, http, rawBaseUrl)
            ?: return SkillInspection(
                ok = false,
                message = "Could not fetch ${source.slug} (see message).",
                slug = source.slug,
                title = source.title,
                description = source.summary,
                license = null,
                compatibility = null,
                repo = source.repo,
                category = source.category,
                keywords = source.keywords,
                contentSha256 = "",
                sizeBytes = 0,
            )
        return inspectText(source, text)
    }

    fun inspectText(source: GitHubSkillSource, text: String): SkillInspection {
        val unsafe = unsafeSkillReason(text)
        return SkillInspection(
            ok = unsafe == null,
            message = unsafe?.let { "Skill rejected: $it" } ?: "Safe SKILL.md content (${text.length} bytes).",
            slug = source.slug,
            title = frontmatterField(text, "title") ?: source.title,
            description = frontmatterField(text, "description") ?: source.summary,
            license = frontmatterField(text, "license"),
            compatibility = frontmatterField(text, "compatibility"),
            repo = frontmatterField(text, "source") ?: source.repo,
            category = source.category,
            keywords = source.keywords,
            contentSha256 = sha256Hex(text),
            sizeBytes = text.length,
        )
    }

    /**
     * Real update flow: compares the installed SKILL.md SHA-256 with the source content; only a
     * changed hash (passing the unsafe gate) is written, so an update never fakes progress.
     */
    suspend fun updateSkill(
        source: GitHubSkillSource,
        appFilesRoot: File,
        http: OkHttpClient = OkHttpClient(),
        rawBaseUrl: String = "https://raw.githubusercontent.com",
    ): SkillUpdateOutcome = withContext(Dispatchers.IO) {
        val installedFile = File(File(vaultDir(appFilesRoot), sanitizeSlug(source.slug)), "SKILL.md")
        if (!installedFile.isFile) {
            return@withContext SkillUpdateOutcome(ok = false, updated = false, message = "Skill /${source.slug} is not installed.")
        }
        val previous = SkillVault.sha256(installedFile)
        val text = resolveSourceContent(source, http, rawBaseUrl)
            ?: return@withContext SkillUpdateOutcome(ok = false, updated = false, message = "Could not download ${source.slug} for update.")
        val candidate = if (source.isBundled) text else ensureFrontmatter(source, text)
        val newHash = sha256Hex(candidate)
        if (newHash == previous) {
            return@withContext SkillUpdateOutcome(
                ok = true,
                updated = false,
                message = "Skill /${source.slug} is already up to date.",
                previousSha256 = previous,
                newSha256 = newHash,
            )
        }
        unsafeSkillReason(candidate)?.let {
            return@withContext SkillUpdateOutcome(
                ok = false,
                updated = false,
                message = "Skill rejected: $it",
                previousSha256 = previous,
            )
        }
        saveRawSkill(slug = source.slug, rawMarkdown = candidate, appFilesRoot = appFilesRoot)
        SkillUpdateOutcome(
            ok = true,
            updated = true,
            message = "Updated skill /${source.slug} (${previous.take(8)}… → ${newHash.take(8)}…).",
            previousSha256 = previous,
            newSha256 = newHash,
        )
    }

    /**
     * Import a real local SKILL.md file into the vault. Requires genuine frontmatter (must start
     * with `---`), a resolvable name, and a clean unsafe-content scan. Size-capped like downloads.
     */
    /**
     * One-time, non-destructive migration from the former lamsa_skills directory into the unified vault.
     * Existing vault entries always win; a legacy directory is removed only after byte-for-byte verification
     * and only when SKILL.md is its sole file.
     */
    fun migrateLegacySkills(appFilesRoot: File): Int {
        val legacyRoot = File(appFilesRoot, "lamsa_skills")
        if (!legacyRoot.isDirectory) return 0
        var migrated = 0
        val vault = vaultDir(appFilesRoot)
        for (directory in legacyRoot.listFiles()?.filter { it.isDirectory }.orEmpty()) {
            val source = File(directory, "SKILL.md")
            if (!source.isFile) continue
            val original = runCatching { source.readText(StandardCharsets.UTF_8) }.getOrNull() ?: continue
            val raw = original.trim()
            if (raw.isEmpty() || raw.toByteArray(StandardCharsets.UTF_8).size > MAX_SKILL_BYTES) continue
            val name = frontmatterField(raw, "name")
                ?: frontmatterField(raw, "title")
                ?: directory.name
            val destination = File(File(vault, sanitizeSlug(name)), "SKILL.md")
            if (destination.exists()) {
                val normalized = if (raw.endsWith("\n")) raw else "$raw\n"
                if (runCatching { destination.readText(StandardCharsets.UTF_8) == normalized }.getOrDefault(false) &&
                    directory.listFiles()?.let { files -> files.size == 1 && files[0] == source } == true
                ) {
                    if (directory.deleteRecursively()) migrated++
                }
                continue
            }

            val installed = runCatching {
                importSkillMarkdown(raw, directory.name, appFilesRoot)
            }.getOrNull() ?: continue
            val normalized = if (raw.endsWith("\n")) raw else "$raw\n"
            val verified = runCatching {
                installed.file.isFile && installed.file.readText(StandardCharsets.UTF_8) == normalized
            }.getOrDefault(false)
            val onlySkillFile = directory.listFiles()?.let { files ->
                files.size == 1 && files[0] == source
            } == true
            if (verified && onlySkillFile && directory.deleteRecursively()) migrated++
        }
        return migrated
    }

    fun importSkillFromFile(file: File, appFilesRoot: File): InstalledVaultSkill {
        require(file.isFile) { "File not found: ${file.name}" }
        require(file.length() in 1..MAX_SKILL_BYTES.toLong()) {
            "Skill file is too large (${file.length()} bytes; limit $MAX_SKILL_BYTES)."
        }
        return importSkillMarkdown(
            rawMarkdown = file.readText(StandardCharsets.UTF_8),
            slugHint = file.nameWithoutExtension,
            appFilesRoot = appFilesRoot,
        )
    }

    /** Imports one ZIP containing exactly one SKILL.md without extracting untrusted paths to disk. */
    fun importSkillArchive(file: File, appFilesRoot: File): InstalledVaultSkill {
        require(file.isFile) { "Archive not found: ${file.name}" }
        require(file.length() in 1..MAX_SKILL_ARCHIVE_BYTES) {
            "Skill archive is too large (${file.length()} bytes; limit $MAX_SKILL_ARCHIVE_BYTES)."
        }

        var skillBytes: ByteArray? = null
        var skillEntry: String? = null
        var totalBytes = 0L
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            var entryCount = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_SKILL_ARCHIVE_ENTRIES) {
                    "Skill archive contains too many entries."
                }

                val normalized = entry.name.replace('\\', '/')
                val segments = normalized.split('/')
                require(
                    normalized.isNotBlank() &&
                        !normalized.startsWith('/') &&
                        !normalized.contains('\u0000') &&
                        !Regex("^[A-Za-z]:").containsMatchIn(normalized) &&
                        segments.none { it == ".." || it == "." },
                ) { "Unsafe path in skill archive: ${entry.name}" }

                val isSkillFile = !entry.isDirectory &&
                    normalized.substringAfterLast('/').equals("SKILL.md", ignoreCase = true)
                require(!isSkillFile || skillBytes == null) {
                    "Skill archive must contain exactly one SKILL.md file."
                }

                val output = if (isSkillFile) ByteArrayOutputStream(4096) else null
                val buffer = ByteArray(8 * 1024)
                var entryBytes = 0L
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    entryBytes += read
                    totalBytes += read
                    require(entryBytes <= MAX_SKILL_BYTES.toLong()) {
                        "An archive entry exceeds the $MAX_SKILL_BYTES byte safety limit."
                    }
                    require(totalBytes <= MAX_SKILL_ARCHIVE_UNCOMPRESSED) {
                        "Skill archive expands beyond the safety limit."
                    }
                    output?.write(buffer, 0, read)
                }
                if (isSkillFile) {
                    skillBytes = output?.toByteArray()
                    skillEntry = normalized
                }
                zip.closeEntry()
            }
        }

        val bytes = skillBytes ?: error("Archive does not contain a SKILL.md file.")
        val entry = requireNotNull(skillEntry)
        val hint = entry.substringBeforeLast('/', "").substringAfterLast('/').ifBlank {
            file.nameWithoutExtension
        }
        return importSkillMarkdown(String(bytes, StandardCharsets.UTF_8), hint, appFilesRoot)
    }

    /** Shared validation path for local files, ZIP imports and future content providers. */
    fun importSkillMarkdown(
        rawMarkdown: String,
        slugHint: String,
        appFilesRoot: File,
    ): InstalledVaultSkill {
        val raw = rawMarkdown.trim()
        require(raw.isNotEmpty() && raw.toByteArray(StandardCharsets.UTF_8).size <= MAX_SKILL_BYTES) {
            "SKILL.md is empty or exceeds the $MAX_SKILL_BYTES byte safety limit."
        }
        require(raw.startsWith("---") && raw.indexOf("\n---", startIndex = 3) > 3) {
            "Skill rejected: SKILL.md requires valid frontmatter."
        }
        val name = frontmatterField(raw, "name")
            ?: frontmatterField(raw, "title")
            ?: slugHint
        require(name.isNotBlank()) { "Skill rejected: frontmatter has no usable name." }
        unsafeSkillReason(raw)?.let { require(false) { "Skill rejected: $it" } }
        val normalized = if (raw.endsWith("\n")) raw else "$raw\n"
        return saveRawSkill(slug = sanitizeSlug(name), rawMarkdown = normalized, appFilesRoot = appFilesRoot)
    }

    private suspend fun resolveSourceContent(
        source: GitHubSkillSource,
        http: OkHttpClient,
        rawBaseUrl: String,
    ): String? = withContext(Dispatchers.IO) {
        if (source.isBundled) return@withContext buildBundledSkillMarkdown(source)
        val req = Request.Builder()
            .url(source.rawUrl(rawBaseUrl))
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val bytes = resp.body?.byteStream()?.use { it.readNBytes(MAX_SKILL_BYTES) } ?: return@withContext null
                val text = String(bytes, StandardCharsets.UTF_8).trim()
                text.ifEmpty { null }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Reads one YAML frontmatter key from a SKILL.md document; null when absent or empty. */
    fun frontmatterField(rawMarkdown: String, key: String): String? {
        val trimmed = rawMarkdown.trimStart()
        if (!trimmed.startsWith("---")) return null
        val endIdx = trimmed.indexOf("\n---", startIndex = 3)
        if (endIdx <= 3) return null
        val line = trimmed.substring(3, endIdx).lines().firstOrNull { it.trimStart().startsWith("$key:") } ?: return null
        val value = line.substringAfter(':').trim().trim('"', '\'')
        return value.ifEmpty { null }
    }

    private fun sha256Hex(content: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        return digest.digest(content.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun createCustomSkill(
        slug: String,
        title: String,
        description: String,
        instructions: String,
        appFilesRoot: File,
        sourceRepo: String? = null,
    ): InstalledVaultSkill {
        require(instructions.isNotBlank()) { "SKILL.md body cannot be empty." }
        unsafeSkillReason(instructions)?.let { require(false) { "Skill rejected: $it" } }
        val safeSlug = sanitizeSlug(slug)
        val md = buildString {
            appendLine("---")
            appendLine("name: $safeSlug")
            appendLine("title: ${title.trim().ifEmpty { safeSlug }}")
            appendLine("description: ${description.trim().ifEmpty { "Custom Lamsa skill" }}")
            if (!sourceRepo.isNullOrBlank()) appendLine("source: ${sourceRepo.trim()}")
            appendLine("---")
            appendLine()
            appendLine(instructions.trim())
        }
        return saveRawSkill(safeSlug, md, appFilesRoot)
    }

    fun listInstalledSkills(appFilesRoot: File): List<InstalledVaultSkill> {
        val root = vaultDir(appFilesRoot)
        val dirs = root.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name } ?: return emptyList()
        return dirs.mapNotNull { dir ->
            val file = File(dir, "SKILL.md")
            if (!file.isFile) return@mapNotNull null
            parseSkillFile(dir.name, file)
        }
    }

    fun deleteSkill(slug: String, appFilesRoot: File): Boolean {
        val safeSlug = sanitizeSlug(slug)
        val target = File(vaultDir(appFilesRoot), safeSlug)
        return target.exists() && target.deleteRecursively()
    }

    /** Non-null reason when the skill body tries to run dangerous shell commands (same rules as [SkillVault]). */
    fun unsafeSkillReason(rawMarkdown: String): String? = SkillVault.unsafeReason(rawMarkdown)

    fun sanitizeSlug(raw: String): String {
        val cleaned = raw.trim().lowercase(Locale.US)
            .removePrefix("/")
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-', '_')
        return cleaned.ifEmpty { "custom-skill" }.take(48)
    }

    private fun buildBundledSkillMarkdown(source: GitHubSkillSource): String = buildString {
        appendLine("---")
        appendLine("name: ${source.slug}")
        appendLine("title: ${source.title}")
        appendLine("description: ${source.summary}")
        appendLine("category: ${source.category}")
        appendLine("source: ${source.repo}")
        appendLine("---")
        appendLine()
        appendLine("# ${source.title}")
        appendLine()
        appendLine("## Purpose")
        appendLine(source.summary)
        appendLine()
        appendLine("## Execution Playbook")
        appendLine("1. Inspect the user's current workspace, files, or device context before proposing changes.")
        appendLine("2. Prefer direct Lamsa tools (`code_patch_edit`, `code_grep_ast`, `code_glob`, `code_outline`, `read_document`, `create_document`, `shizuku`) over blind screen tapping.")
        appendLine("3. Verify every claim against actual tool output; never fabricate paths, versions, or results.")
        appendLine("4. Summarize the concrete outcome, changed files, and any next action concisely in the user's language.")
        appendLine()
        appendLine("## Keywords")
        appendLine(source.keywords.joinToString(", "))
    }

    private fun saveRawSkill(slug: String, rawMarkdown: String, appFilesRoot: File): InstalledVaultSkill {
        val safeSlug = sanitizeSlug(slug)
        val dir = File(vaultDir(appFilesRoot), safeSlug).apply { mkdirs() }
        val file = File(dir, "SKILL.md")
        writeUtf8Atomically(file, rawMarkdown)
        return parseSkillFile(safeSlug, file)
    }

    private fun ensureFrontmatter(source: GitHubSkillSource, text: String): String {
        if (text.startsWith("---")) return text
        return buildString {
            appendLine("---")
            appendLine("name: ${source.slug}")
            appendLine("title: ${source.title}")
            appendLine("description: ${source.summary}")
            appendLine("source: ${source.repo}")
            appendLine("---")
            appendLine()
            append(text)
        }
    }

    private fun parseSkillFile(slug: String, file: File): InstalledVaultSkill {
        val raw = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrDefault("")
        var title = slug.replace('-', ' ').replaceFirstChar { it.uppercase() }
        var desc = "Installed Lamsa skill"
        var repo: String? = null
        var body = raw

        if (raw.startsWith("---")) {
            val end = raw.indexOf("\n---", startIndex = 3)
            if (end > 0) {
                val fm = raw.substring(3, end).lines()
                for (line in fm) {
                    val idx = line.indexOf(':')
                    if (idx <= 0) continue
                    val key = line.substring(0, idx).trim().lowercase(Locale.US)
                    val value = line.substring(idx + 1).trim().trim('"', '\'')
                    when (key) {
                        "title" -> if (value.isNotEmpty()) title = value
                        "description" -> if (value.isNotEmpty()) desc = value
                        "source", "repo" -> if (value.isNotEmpty()) repo = value
                    }
                }
                body = raw.substring(end + 4).trim()
            }
        }
        val catalogColor = SOURCES.firstOrNull { it.slug == slug }?.badgeColorHex ?: 0xFF6D28D9L
        return InstalledVaultSkill(
            slug = slug,
            title = title,
            description = desc,
            instructions = body.ifEmpty { raw },
            file = file,
            sourceRepo = repo,
            badgeColorHex = catalogColor,
        )
    }

    private fun src(
        slug: String,
        repo: String,
        skillPath: String,
        title: String,
        category: String,
        summary: String,
        isBundled: Boolean = false,
        vararg keywords: String,
    ): GitHubSkillSource = GitHubSkillSource(
        slug = slug,
        repo = repo,
        skillPath = skillPath,
        title = title,
        category = category,
        summary = summary,
        keywords = keywords.toList(),
        badgeColorHex = CATEGORY_COLORS[category] ?: 0xFF6D28D9L,
        isBundled = isBundled,
    )

    private fun buildCatalog(): List<GitHubSkillSource> {
        val curated = listOf(
            // Verified real GitHub collection from mattpocock/skills (Wayfinder & engineering workflows)
            src("mattpocock-wayfinder", "mattpocock/skills", "skills/engineering/wayfinder/SKILL.md", "Wayfinder Planner", "Productivity", "Plan multi-session efforts as a decision-ticket map on your issue tracker.", false, "wayfinder", "plan", "roadmap", "تخطيط"),
            src("mattpocock-grill-with-docs", "mattpocock/skills", "skills/engineering/grill-with-docs/SKILL.md", "Grill With Docs", "Productivity", "Sharp planning interview paired with live glossary and ADR upkeep.", false, "grill", "docs", "adr", "استجواب"),
            src("mattpocock-grill-me", "mattpocock/skills", "skills/productivity/grill-me/SKILL.md", "Grill Me", "Productivity", "Relentless one-question-at-a-time interview to sharpen any plan or design.", false, "grill", "interview", "plan", "أسئلة"),
            src("mattpocock-domain-modeling", "mattpocock/skills", "skills/engineering/domain-modeling/SKILL.md", "Domain Modeling", "Coding", "Define canonical domain vocabulary, boundaries, and architecture decisions.", false, "domain", "ddd", "architecture"),
            src("mattpocock-to-spec", "mattpocock/skills", "skills/engineering/to-spec/SKILL.md", "To Spec", "Productivity", "Synthesize decisions from a conversation into a concrete technical spec.", false, "spec", "rfc", "مواصفات"),
            src("mattpocock-to-tickets", "mattpocock/skills", "skills/engineering/to-tickets/SKILL.md", "To Tickets", "Productivity", "Break a technical spec into small, verifiable tracer-bullet tickets.", false, "tickets", "issues", "مهام"),
            src("mattpocock-research", "mattpocock/skills", "skills/engineering/research/SKILL.md", "Primary-Source Research", "Official", "Investigate technical questions against primary sources with citations.", false, "research", "sources", "بحث"),
            src("mattpocock-prototype", "mattpocock/skills", "skills/engineering/prototype/SKILL.md", "Rapid Prototype", "Design", "Settle UI and behavior questions quickly by building a focused prototype.", false, "prototype", "ui", "mockup", "نموذج"),
            src("mattpocock-code-review", "mattpocock/skills", "skills/engineering/code-review/SKILL.md", "Two-Axis Code Review", "Coding", "Review diffs against both repository standards and spec fidelity.", false, "review", "pr", "diff", "مراجعة"),
            src("mattpocock-diagnosing-bugs", "mattpocock/skills", "skills/engineering/diagnosing-bugs/SKILL.md", "Diagnosing Bugs", "Coding", "Disciplined root-cause loop for hard bugs and slow regressions.", false, "debug", "bug", "regression", "خطأ"),
            src("mattpocock-handoff", "mattpocock/skills", "skills/productivity/handoff/SKILL.md", "Session Handoff", "Productivity", "Compact the current session state into a clean handoff for the next agent.", false, "handoff", "summary", "تسليم"),

            // #1-#10: Real live GitHub collection from anthropics/skills
            src("anthropic-skills-core", "anthropics/skills", "skills/skill-creator/SKILL.md", "Anthropic Skill Creator", "Official", "Official Anthropic skill authoring blueprint and best practices.", false, "anthropic", "skill", "create", "مهارة"),
            src("anthropic-pdf", "anthropics/skills", "skills/pdf/SKILL.md", "Anthropic PDF Toolkit", "Documents", "Extract, merge, annotate, and generate clean PDF documents.", false, "pdf", "document", "ملف", "تقرير"),
            src("anthropic-docx", "anthropics/skills", "skills/docx/SKILL.md", "Anthropic DOCX Writer", "Documents", "Draft, edit, and review Microsoft Word (.docx) documents.", false, "docx", "word", "وثيقة", "مستند"),
            src("anthropic-xlsx", "anthropics/skills", "skills/xlsx/SKILL.md", "Anthropic Spreadsheet Analyst", "Documents", "Build and audit Excel (.xlsx) spreadsheets and formulas.", false, "xlsx", "excel", "جدول", "csv"),
            src("anthropic-pptx", "anthropics/skills", "skills/pptx/SKILL.md", "Anthropic Slides Designer", "Documents", "Structure executive slide decks and presentation outlines.", false, "pptx", "slides", "عرض"),
            src("anthropic-frontend-design", "anthropics/skills", "skills/frontend-design/SKILL.md", "Frontend Design Craft", "Design", "Craft distinctive, responsive, accessible web interfaces.", false, "ui", "frontend", "css", "تصميم"),
            src("anthropic-mcp-builder", "anthropics/skills", "skills/mcp-builder/SKILL.md", "MCP Server Builder", "Official", "Design and test Model Context Protocol servers and tools.", false, "mcp", "server", "tool"),
            src("anthropic-webapp-testing", "anthropics/skills", "skills/webapp-testing/SKILL.md", "WebApp Playwright Tester", "Automation", "Automate browser checks, DOM assertions, and screenshots.", false, "playwright", "test", "browser"),
            src("anthropic-canvas-design", "anthropics/skills", "skills/canvas-design/SKILL.md", "Visual Poster & Canvas", "Design", "Compose structured visual artifacts and clean posters.", false, "poster", "canvas", "graphic"),
            src("anthropic-doc-coauthoring", "anthropics/skills", "skills/doc-coauthoring/SKILL.md", "Document Co-Authoring", "Productivity", "Iteratively draft specifications, RFCs, and structured docs.", false, "rfc", "spec", "write", "كتابة"),

            // #11-#30: Built-in Lamsa engineering skills (offline-ready, zero HTTP 404)
            src("kotlin-compose-expert", "atro779/Lamsa (built-in)", "skills/kotlin-compose/SKILL.md", "Jetpack Compose Architect", "Android", "Build idiomatic Material 3 Compose screens and state holders.", true, "compose", "android", "kotlin", "واجهة"),
            src("android-accessibility-flows", "atro779/Lamsa (built-in)", "skills/accessibility-flows/SKILL.md", "Android Accessibility Flows", "Android", "Safe AccessibilityNodeInfo traversal and intent-first routing.", true, "accessibility", "android", "intent"),
            src("gradle-build-doctor", "atro779/Lamsa (built-in)", "skills/gradle-doctor/SKILL.md", "Gradle Build Doctor", "Android", "Diagnose Gradle dependency conflicts, KTS scripts, and APK builds.", true, "gradle", "apk", "build", "بناء"),
            src("android-security-hardening", "atro779/Lamsa (built-in)", "skills/security-hardening/SKILL.md", "Android Security Hardening", "Security", "Audit Keystore, FLAG_SECURE, scoped storage, and manifest permissions.", true, "security", "keystore", "أمان"),
            src("shizuku-power-workflows", "atro779/Lamsa (built-in)", "skills/shizuku-workflows/SKILL.md", "Shizuku Power Workflows", "Android", "Authorized Shizuku shell diagnostics and safe package inspection.", true, "shizuku", "adb", "shell"),
            src("room-sqlite-migrations", "atro779/Lamsa (built-in)", "skills/sqlite-migrations/SKILL.md", "SQLite & Room Migrations", "Android", "Write lossless schema migrations and indexed queries.", true, "sqlite", "room", "database"),
            src("okhttp-sse-streaming", "atro779/Lamsa (built-in)", "skills/okhttp-sse/SKILL.md", "OkHttp SSE & NDJSON", "Android", "Reliable streaming parsers with cancellation and backoff.", true, "okhttp", "sse", "stream"),
            src("python-automation-kit", "atro779/Lamsa (built-in)", "skills/python-automation/SKILL.md", "Python Automation Kit", "Coding", "Clean CLI scripts, data ETL, and reproducible virtualenvs.", true, "python", "script", "بايثون"),
            src("typescript-fullstack", "atro779/Lamsa (built-in)", "skills/typescript-fullstack/SKILL.md", "TypeScript Full-Stack", "Coding", "Strict TypeScript APIs, React hooks, and end-to-end typing.", true, "typescript", "react", "node"),
            src("rust-systems-audit", "atro779/Lamsa (built-in)", "skills/rust-audit/SKILL.md", "Rust Systems & CLI", "Coding", "Memory-safe Rust crates, async Tokio, and Cargo tests.", true, "rust", "cargo", "systems"),
            src("go-microservices", "atro779/Lamsa (built-in)", "skills/go-services/SKILL.md", "Go Microservices", "Coding", "Idiomatic Go HTTP services, contexts, and table-driven tests.", true, "golang", "go", "api"),
            src("git-branch-surgeon", "atro779/Lamsa (built-in)", "skills/git-surgeon/SKILL.md", "Git Branch & Diff Surgeon", "Coding", "Safe rebase, cherry-pick, bisect, and clean commit history.", true, "git", "diff", "commit", "branch"),
            src("code-review-sentinel", "atro779/Lamsa (built-in)", "skills/code-review/SKILL.md", "Code Review Sentinel", "Coding", "Deep static review for edge cases, leaks, and test gaps.", true, "review", "pr", "مراجعة"),
            src("refactor-without-regressions", "atro779/Lamsa (built-in)", "skills/safe-refactor/SKILL.md", "Safe Refactoring Playbook", "Coding", "Characterization tests first, surgical edits, zero behavior drift.", true, "refactor", "clean", "test"),
            src("regex-and-parsers", "atro779/Lamsa (built-in)", "skills/regex-parsers/SKILL.md", "Regex & Lexer Builder", "Coding", "ReDoS-safe regular expressions and deterministic parsers.", true, "regex", "parse", "lexer"),
            src("sql-query-optimizer", "atro779/Lamsa (built-in)", "skills/sql-optimizer/SKILL.md", "SQL Query Optimizer", "Data", "EXPLAIN plan analysis, composite indexes, and CTE tuning.", true, "sql", "postgres", "query"),
            src("api-schema-designer", "atro779/Lamsa (built-in)", "skills/openapi-designer/SKILL.md", "OpenAPI Schema Designer", "Coding", "Design versioned REST & JSON Schema contracts.", true, "openapi", "rest", "json"),
            src("unit-test-architect", "atro779/Lamsa (built-in)", "skills/unit-tests/SKILL.md", "Unit Test Architect", "Coding", "Write deterministic JUnit/MockWebServer tests with negative cases.", true, "junit", "test", "mock", "اختبار"),
            src("debugging-root-cause", "atro779/Lamsa (built-in)", "skills/root-cause/SKILL.md", "Root-Cause Debugger", "Coding", "Hypothesis-driven stacktrace diagnosis and minimal repros.", true, "debug", "crash", "bug", "خطأ"),
            src("algorithm-complexity", "atro779/Lamsa (built-in)", "skills/algorithms/SKILL.md", "Algorithm & Complexity Tutor", "Coding", "Step-by-step algorithm design and Big-O optimization.", true, "algorithm", "dsa", "leetcode"),
        )

        val generated = listOf(
            Triple("arabic-rtl-typography", "Design", "Arabic RTL UI polish, BiDi token handling, and Cairo/Readex Pro pairing"),
            Triple("algerian-darija-assistant", "Productivity", "Natural Algerian Arabic (Darija) comprehension with Modern Standard Arabic output"),
            Triple("bilingual-ar-en-translator", "Productivity", "High-fidelity technical & legal Arabic-English translation"),
            Triple("meeting-minutes-extractor", "Productivity", "Convert transcripts into decisions, owners, and deadlines"),
            Triple("email-drafting-pro", "Productivity", "Concise, polite executive emails in English and Arabic"),
            Triple("daily-briefing-planner", "Productivity", "Prioritize calendar events, reminders, and top 3 focus blocks"),
            Triple("academic-paper-summarizer", "Documents", "Extract methodology, limitations, and citations from research PDFs"),
            Triple("invoice-receipt-parser", "Documents", "Parse line items, VAT, and totals from bills into CSV/XLSX"),
            Triple("contract-clause-checker", "Documents", "Highlight unusual indemnity, renewal, and termination clauses"),
            Triple("markdown-knowledge-base", "Documents", "Organize Obsidian/Notion markdown vaults with clean frontmatter"),
            Triple("csv-data-cleaner", "Data", "Detect malformed rows, normalize dates, and deduplicate CSV datasets"),
            Triple("json-schema-validator", "Data", "Validate nested JSON payloads and produce migration diffs"),
            Triple("financial-budget-tracker", "Data", "Categorize expenses and compute monthly savings projections locally"),
            Triple("statistical-ab-testing", "Data", "Sample size calculations, p-values, and confidence intervals"),
            Triple("pandas-notebook-helper", "Data", "Clean pandas/polars pipelines and reproducible charts"),
            Triple("prompt-injection-auditor", "Security", "Test agents against indirect prompt injection and secret exfiltration"),
            Triple("owasp-mobile-checklist", "Security", "Audit mobile apps against OWASP MASVS security controls"),
            Triple("crypto-envelope-reviewer", "Security", "Verify AES-GCM nonces, PBKDF2/Argon2 parameters, and key zeroing"),
            Triple("privacy-policy-auditor", "Security", "Check data minimization, retention rules, and permission disclosures"),
            Triple("dependency-cve-triage", "Security", "Triage vulnerable dependencies and plan minimal upgrades"),
            Triple("docker-compose-architect", "DevOps", "Multi-stage Dockerfiles, healthchecks, and non-root containers"),
            Triple("github-actions-ci", "DevOps", "Fast Gradle/Node CI pipelines with caching and release gates"),
            Triple("linux-shell-diagnostics", "DevOps", "Safe POSIX shell diagnostics for disk, CPU, and network checks"),
            Triple("nginx-reverse-proxy", "DevOps", "TLS hardening, SSE proxy buffering off, and rate limits"),
            Triple("ollama-lan-tuning", "DevOps", "Tune Ollama num_ctx, keep_alive, and quantized vision/thinking models on LAN"),
            Triple("lmstudio-server-setup", "DevOps", "Configure LM Studio local OpenAI server for mobile LAN agents"),
            Triple("cloudflare-tunnel-guide", "DevOps", "Expose local inference endpoints securely over zero-trust tunnels"),
            Triple("kubernetes-manifest-lint", "DevOps", "Resource limits, probes, and least-privilege RBAC for pods"),
            Triple("terraform-plan-reviewer", "DevOps", "Spot destructive drift and IAM wildcards before apply"),
            Triple("backup-disaster-recovery", "DevOps", "Verify encrypted 3-2-1 backups and periodic restore drills"),
            Triple("youtube-research-notes", "Automation", "Summarize downloaded transcripts and timestamped study chapters"),
            Triple("media-batch-organizer", "Automation", "Rename and sort media folders safely with dry-run previews"),
            Triple("google-drive-organizer", "Automation", "Audit Drive folder trees, deduplicate exports, and manage Lamsa Backups"),
            Triple("web-research-synthesizer", "Automation", "Cross-check multiple web sources and cite verifiable domains"),
            Triple("rss-news-curator", "Automation", "Group daily technical feeds into a 2-minute signal brief"),
            Triple("calendar-timeblocker", "Automation", "Resolve overlapping meetings and protect deep-work blocks"),
            Triple("travel-itinerary-builder", "Productivity", "Build day-by-day city itineraries with transit times and budgets"),
            Triple("weather-trip-advisor", "Automation", "Combine Open-Meteo forecasts with packing and route suggestions"),
            Triple("price-comparison-analyst", "Productivity", "Compare product specs, warranties, and total ownership cost"),
            Triple("resume-cv-tailor", "Productivity", "Tailor CV bullet points cleanly to target job descriptions"),
            Triple("interview-prep-coach", "Productivity", "Conduct structured system design and coding mock interviews"),
            Triple("study-flashcard-maker", "Productivity", "Turn notes and PDFs into spaced-repetition Q&A decks"),
            Triple("language-tutor-coach", "Productivity", "Interactive grammar and conversation drills in English & Arabic"),
            Triple("recipe-meal-planner", "Productivity", "Generate weekly grocery lists from pantry ingredients"),
            Triple("fitness-workout-logger", "Productivity", "Structure progressive overload routines and recovery notes"),
            Triple("ui-accessibility-wcag", "Design", "Check contrast ratios, TalkBack labels, and 48dp touch targets"),
            Triple("svg-icon-craft", "Design", "Write crisp, minimal vector icons with consistent stroke weight"),
            Triple("design-system-tokens", "Design", "Create light/dark color palettes, typography scales, and spacing tokens"),
            Triple("landing-page-copywriter", "Design", "Write clear, hype-free product headlines and onboarding microcopy"),
            Triple("diagram-mermaid-architect", "Design", "Generate clean Mermaid sequence, ERD, and architecture diagrams"),
            Triple("changelog-release-writer", "Coding", "Generate semantic release notes from commits and PR summaries"),
            Triple("technical-blog-editor", "Productivity", "Structure engineering deep-dives with clear benchmarks"),
            Triple("open-source-maintainer", "Coding", "Triage issues, verify MIT/Apache notices, and review PRs"),
            Triple("game-strategy-planner", "Automation", "Plan deterministic board/puzzle moves before executing taps"),
            Triple("ocr-receipt-scanner", "Automation", "Clean noisy ML Kit OCR text into structured key-value tables"),
            Triple("voice-note-cleaner", "Productivity", "Transform raw speech transcripts into clean paragraphs and tasks"),
            Triple("photo-metadata-inspector", "Automation", "Inspect EXIF orientation, resolution, and batch-compress photos"),
            Triple("archive-zip-inspector", "Documents", "Safely inspect ZIP contents against Zip Slip before extraction"),
            Triple("html-email-builder", "Design", "Responsive dark-mode-safe HTML newsletter templates"),
            Triple("seo-metadata-auditor", "Design", "Audit OpenGraph tags, canonical links, and JSON-LD schemas"),
            Triple("graphql-schema-helper", "Coding", "Design paginated GraphQL schemas and prevent N+1 queries"),
            Triple("websocket-protocol-design", "Coding", "Design resilient heartbeats, ack sequences, and reconnection backoff"),
            Triple("bluetooth-routine-helper", "Android", "Design safe Bluetooth/Wi-Fi trigger routines for car and home"),
            Triple("battery-profile-optimizer", "Android", "Audit wakelocks, WorkManager constraints, and background sync"),
            Triple("notification-digest-curator", "Android", "Cluster high-priority alerts and mute noisy notification bursts"),
            Triple("clipboard-workflow-helper", "Android", "Format copied URLs, JSON snippets, and addresses without leaking OTPs"),
            Triple("file-workbench-power", "Android", "Batch organize SAF workspaces and preview diffs before writes"),
            Triple("mcp-tool-orchestrator", "Official", "Chain zero-auth MCP tools cleanly with verifiable citations"),
            Triple("local-first-rag-indexer", "Data", "Chunk local markdown and PDF docs for fast keyword/semantic search"),
            Triple("sovereign-agent-evaluator", "Official", "Benchmark reasoning traces, tool accuracy, and refusal safety"),
        ).map { (slug, category, summary) ->
            val title = slug.split('-').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            val kws = slug.split('-') + category.lowercase(Locale.US)
            GitHubSkillSource(
                slug = slug,
                repo = "atro779/Lamsa (built-in)",
                branch = "main",
                skillPath = "skills/$slug/SKILL.md",
                title = title,
                category = category,
                summary = summary,
                keywords = kws,
                badgeColorHex = CATEGORY_COLORS[category] ?: 0xFF6D28D9L,
                isBundled = true,
            )
        }

        val all = curated + generated
        require(all.size >= 100) { "Expected at least 100 skill sources, got ${all.size}" }
        return all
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
