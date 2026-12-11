package com.lamsa.agent.workspace

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Stage 5: a project workspace — a named folder under the app's files with its own description,
 * standing instructions, files directory and project-scoped memories (memory.workspaceId).
 * Everything here is plain java.io + kotlinx.serialization, so the store is JVM-testable and the
 * data is real files a user can also see in a backup.
 */
@Serializable
data class ProjectWorkspace(
    val id: String,
    val name: String,
    val description: String = "",
    /** Standing instructions injected into the agent's context whenever this workspace is active. */
    val instructions: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * The registry of project workspaces on disk: one directory per workspace holding
 * [PROJECT_FILE] (metadata, written atomically via temp+rename) and a [FILES_DIR] subdirectory
 * for the project's own files. Deletion only ever touches directories inside [root].
 *
 * [clock] is injectable so ordering and update-time behavior can be tested without sleeps or
 * dependence on the host scheduler's clock resolution.
 */
class WorkspaceRegistry(
    private val root: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    init {
        root.mkdirs()
    }

    /** Creates a workspace; a blank name is refused (a workspace without a name is not a project). */
    fun create(name: String, description: String = "", instructions: String = ""): ProjectWorkspace? {
        val cleanName = name.trim().take(MAX_NAME)
        if (cleanName.isEmpty()) return null
        val now = clock()
        val workspace = ProjectWorkspace(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            description = description.trim().take(MAX_TEXT),
            instructions = instructions.trim().take(MAX_TEXT),
            createdAt = now,
            updatedAt = now,
        )
        val dir = dirOf(workspace.id)
        dir.mkdirs()
        if (!writeProjectFile(workspace)) return null
        File(dir, FILES_DIR).mkdirs()
        return workspace
    }

    /** All workspaces, most recently updated first. */
    fun list(): List<ProjectWorkspace> =
        root.listFiles { f -> f.isDirectory && File(f, PROJECT_FILE).isFile }
            .orEmpty()
            .mapNotNull { readProjectFile(it) }
            .sortedByDescending { it.updatedAt }

    fun get(id: String): ProjectWorkspace? {
        if (!validId(id)) return null
        return readProjectFile(dirOf(id))
    }

    /** Edits name/description/instructions; null when the workspace is gone or every field is blank. */
    fun update(id: String, name: String? = null, description: String? = null, instructions: String? = null): ProjectWorkspace? {
        val current = get(id) ?: return null
        val newName = name?.trim()?.take(MAX_NAME) ?: current.name
        if (newName.isEmpty()) return null
        val updated = current.copy(
            name = newName,
            description = (description?.trim() ?: current.description).take(MAX_TEXT),
            instructions = (instructions?.trim() ?: current.instructions).take(MAX_TEXT),
            updatedAt = clock(),
        )
        return if (writeProjectFile(updated)) updated else null
    }

    /** Deletes the workspace directory (metadata + files); true when it existed and is gone. */
    fun delete(id: String): Boolean {
        if (!validId(id)) return false
        val dir = dirOf(id)
        if (!dir.isDirectory) return false
        // Defence in depth: the resolved directory must be a direct child of the registry root.
        if (dir.canonicalFile.parentFile != root.canonicalFile) return false
        return dir.deleteRecursively()
    }

    /** The workspace's own files directory (its isolated file root); null for an unknown id. */
    fun filesDir(id: String): File? {
        if (get(id) == null) return null
        return File(dirOf(id), FILES_DIR).apply { mkdirs() }
    }

    fun count(): Int = list().size

    private fun dirOf(id: String) = File(root, id)

    private fun validId(id: String): Boolean =
        id.isNotBlank() && !id.contains("..") && !id.contains('/') && !id.contains('\\') && !id.contains('\u0000')

    private fun readProjectFile(dir: File): ProjectWorkspace? = runCatching {
        json.decodeFromString<ProjectWorkspace>(File(dir, PROJECT_FILE).readText())
    }.getOrNull()

    private fun writeProjectFile(workspace: ProjectWorkspace): Boolean {
        val target = File(dirOf(workspace.id), PROJECT_FILE)
        return runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, PROJECT_FILE + ".tmp")
            tmp.writeText(json.encodeToString(workspace))
            if (target.exists()) target.delete()
            // Atomic publish: a crash between write and rename leaves the old metadata, never a half file.
            tmp.renameTo(target)
        }.getOrDefault(false)
    }

    companion object {
        const val PROJECT_FILE = "project.json"
        const val FILES_DIR = "files"
        const val MAX_NAME = 120
        const val MAX_TEXT = 8000

        /**
         * Stage 5: the standing instructions of the active workspace, as a model-facing block appended
         * to the run's instructions (null when there is nothing real to add — never an empty block).
         * Pure and JVM-testable; the prompt cache note in AgentRunner still holds: this only changes
         * when the user switches or edits the workspace, not message to message.
         */
        fun promptBlock(workspace: ProjectWorkspace): String? {
            val name = workspace.name.trim()
            if (name.isEmpty()) return null
            val desc = workspace.description.trim()
            val ins = workspace.instructions.trim()
            return buildString {
                append("Active project workspace: ")
                append(name)
                append('.')
                if (desc.isNotEmpty()) {
                    append(" About: ")
                    append(desc)
                    append('.')
                }
                if (ins.isNotEmpty()) {
                    append("\nStanding instructions for this workspace (follow them):\n")
                    append(ins)
                }
            }.take(MAX_TEXT * 2)
        }

        /**
         * Prompt-path memory scoping (stage 5): with [activeWorkspaceId] set, the agent sees the
         * global user memories (workspaceId == null) plus that workspace's project memories — and
         * never another workspace's. With no active workspace, only global memories are used.
         */
        fun scopedMemories(all: List<com.lamsa.agent.memory.Memory>, activeWorkspaceId: String?): List<com.lamsa.agent.memory.Memory> =
            if (activeWorkspaceId == null) {
                all.filter { it.workspaceId == null }
            } else {
                all.filter { it.workspaceId == null || it.workspaceId == activeWorkspaceId }
            }
    }
}
