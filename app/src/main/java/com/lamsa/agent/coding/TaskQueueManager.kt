package com.lamsa.agent.coding

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
enum class TaskStatus {
    QUEUED,
    RUNNING,
    AWAITING_APPROVAL,
    PAUSED,
    COMPLETED,
    FAILED,
}

@Serializable
data class CodingTask(
    val id: String = UUID.randomUUID().toString().take(8),
    val title: String,
    val description: String = "",
    val projectId: String = "",
    val status: TaskStatus = TaskStatus.QUEUED,
    val progressNote: String = "",
    val sessionCheckpoint: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Persistent task queue & resumable session state for long-running coding workflows on Android.
 */
class TaskQueueManager(
    private val storeFile: File? = null,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val tasks = mutableListOf<CodingTask>()

    init {
        load()
    }

    @Synchronized
    fun enqueue(title: String, description: String = "", projectId: String = ""): CodingTask {
        val task = CodingTask(
            title = title.trim(),
            description = description.trim(),
            projectId = projectId,
            status = TaskStatus.QUEUED,
            createdAtMs = now(),
            updatedAtMs = now(),
        )
        tasks.add(0, task)
        save()
        return task
    }

    @Synchronized
    fun updateStatus(id: String, status: TaskStatus, progressNote: String = "", checkpoint: String? = null): CodingTask? {
        val idx = tasks.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val prev = tasks[idx]
        val updated = prev.copy(
            status = status,
            progressNote = progressNote.ifBlank { prev.progressNote },
            sessionCheckpoint = checkpoint ?: prev.sessionCheckpoint,
            updatedAtMs = now(),
        )
        tasks[idx] = updated
        save()
        return updated
    }

    @Synchronized
    fun list(): List<CodingTask> = tasks.toList()

    @Synchronized
    fun resumableTasks(): List<CodingTask> =
        tasks.filter { it.status == TaskStatus.PAUSED || it.status == TaskStatus.AWAITING_APPROVAL || it.status == TaskStatus.QUEUED }

    @Synchronized
    fun remove(id: String): Boolean {
        val removed = tasks.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    private fun load() {
        val f = storeFile ?: return
        if (!f.isFile) return
        runCatching {
            val loaded = json.decodeFromString<List<CodingTask>>(f.readText())
            tasks.clear()
            tasks.addAll(loaded)
        }
    }

    private fun save() {
        val f = storeFile ?: return
        f.parentFile?.mkdirs()
        f.writeText(json.encodeToString(tasks))
    }
}
