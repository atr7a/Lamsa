package com.lamsa.agent.workspace

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * WP-7 sidebar projects (OpenCode-style): a named folder binding shown in the chat drawer.
 * - [kind]: `"posix"` for a device path, `"saf"` for a persisted SAF tree URI.
 * - [path]: the POSIX directory path or the SAF tree URI string of the project folder.
 * Sources are the attached docs/links/repos grouped under the project in the drawer.
 */
@Serializable
data class SidebarProject(
    val id: String,
    val name: String,
    val kind: String,
    val path: String,
    val createdAt: Long,
    val customInstructions: String = "",
    val colorHex: Long = ProjectRegistry.DEFAULT_COLOR_HEX,
)

/** One attached doc/link/repo of a [SidebarProject]. */
@Serializable
data class ProjectSource(
    val id: String,
    val projectId: String,
    val kind: String,
    val label: String,
    val detail: String,
)

/** Persistent registry of sidebar projects and their sources (tolerant JSON in shared prefs). */
class ProjectRegistry(private val prefs: SharedPreferences) {

    private val json = Json { ignoreUnknownKeys = true }
    private val PROJECT_LIST = ListSerializer(SidebarProject.serializer())
    private val SOURCE_LIST = ListSerializer(ProjectSource.serializer())

    fun projects(): List<SidebarProject> = parseProjects(prefs.getString(KEY_PROJECTS, null))

    fun get(id: String): SidebarProject? = projects().firstOrNull { it.id == id }

    fun createProject(
        name: String,
        kind: String,
        path: String,
        customInstructions: String = "",
        colorHex: Long = DEFAULT_COLOR_HEX,
    ): SidebarProject {
        val project = SidebarProject(
            id = newId("proj"),
            name = name.trim().ifBlank { "Project" },
            kind = if (kind.equals("posix", true)) KIND_POSIX else KIND_SAF,
            path = path.trim(),
            createdAt = System.currentTimeMillis(),
            customInstructions = customInstructions.trim(),
            colorHex = colorHex,
        )
        prefs.edit().putString(KEY_PROJECTS, json.encodeToString(PROJECT_LIST, upsert(projects(), project))).apply()
        return project
    }

    fun updateProject(
        id: String,
        name: String? = null,
        kind: String? = null,
        path: String? = null,
        customInstructions: String? = null,
        colorHex: Long? = null,
    ): SidebarProject? {
        val existing = get(id) ?: return null
        val updated = existing.copy(
            name = name?.trim()?.ifBlank { existing.name } ?: existing.name,
            kind = kind?.let { if (it.equals("posix", true)) KIND_POSIX else KIND_SAF } ?: existing.kind,
            path = path?.trim() ?: existing.path,
            customInstructions = customInstructions?.trim() ?: existing.customInstructions,
            colorHex = colorHex ?: existing.colorHex,
        )
        prefs.edit().putString(KEY_PROJECTS, json.encodeToString(PROJECT_LIST, upsert(projects(), updated))).apply()
        return updated
    }

    fun deleteProject(id: String) {
        val kept = projects().filter { it.id != id }
        prefs.edit()
            .putString(KEY_PROJECTS, json.encodeToString(PROJECT_LIST, kept))
            .putString(KEY_SOURCES, json.encodeToString(SOURCE_LIST, sources().filter { it.projectId != id }))
            .apply()
    }

    fun sources(projectId: String): List<ProjectSource> = sources().filter { it.projectId == projectId }

    fun addSource(projectId: String, kind: String, label: String, detail: String): ProjectSource {
        val source = ProjectSource(
            id = newId("src"),
            projectId = projectId,
            kind = kind.trim().lowercase().ifBlank { KIND_DOC },
            label = label.trim().ifBlank { "Source" },
            detail = detail.trim(),
        )
        prefs.edit().putString(KEY_SOURCES, json.encodeToString(SOURCE_LIST, sources() + source)).apply()
        return source
    }

    fun removeSource(id: String) {
        prefs.edit().putString(KEY_SOURCES, json.encodeToString(SOURCE_LIST, sources().filter { it.id != id })).apply()
    }

    private fun sources(): List<ProjectSource> = parseSources(prefs.getString(KEY_SOURCES, null))

    private fun upsert(list: List<SidebarProject>, project: SidebarProject): List<SidebarProject> =
        (list.filter { it.id != project.id } + project).sortedBy { it.createdAt }

    private fun parseProjects(raw: String?): List<SidebarProject> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString(PROJECT_LIST, raw)
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun parseSources(raw: String?): List<ProjectSource> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString(SOURCE_LIST, raw)
        } catch (e: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val KEY_PROJECTS = "sidebar_projects"
        private const val KEY_SOURCES = "sidebar_project_sources"
        const val DEFAULT_COLOR_HEX = 0xFF0284C7L
        const val KIND_POSIX = "posix"
        const val KIND_SAF = "saf"
        const val KIND_DOC = "doc"
        const val KIND_LINK = "link"
        const val KIND_REPO = "repo"

        fun newId(prefix: String): String = "$prefix-${System.currentTimeMillis()}-${(0..9999).random()}"

        /**
         * Which project a chat's workspace binding belongs to: an exact SAF tree URI match, or a
         * POSIX binding that lives inside the project folder.
         */
        fun matches(project: SidebarProject, binding: ChatWorkspaceBinding): Boolean {
            val bound = binding.treeUri.trim()
            if (bound.isEmpty()) return false
            return if (project.kind == KIND_POSIX) {
                val root = project.path.trimEnd('/')
                root.isNotEmpty() && (bound == root || bound.startsWith("$root/"))
            } else {
                bound == project.path.trim()
            }
        }

        /** Conversation ids whose workspace binding belongs to [project]. */
        fun chatsUnder(project: SidebarProject, bindings: List<Pair<Long, ChatWorkspaceBinding>>): List<Long> =
            bindings.filter { matches(project, it.second) }.map { it.first }.distinct()

        /** Builds a system-prompt context block from [project]'s custom instructions, path, and sources. */
        fun promptBlock(project: SidebarProject, sources: List<ProjectSource>): String? {
            val hasInstructions = project.customInstructions.isNotBlank()
            val hasPath = project.path.isNotBlank()
            if (!hasInstructions && !hasPath && sources.isEmpty()) return null
            return buildString {
                appendLine("[ACTIVE PROJECT: ${project.name}]")
                if (hasPath) appendLine("Workspace root (${project.kind}): ${project.path}")
                if (hasInstructions) {
                    appendLine("Project instructions (follow unless they conflict with user safety):")
                    appendLine(project.customInstructions.trim())
                }
                if (sources.isNotEmpty()) {
                    appendLine("Project sources:")
                    sources.take(12).forEach { s ->
                        appendLine("- [${s.kind}] ${s.label}: ${s.detail}")
                    }
                }
                append("[END ACTIVE PROJECT]")
            }.trim()
        }
    }
}
