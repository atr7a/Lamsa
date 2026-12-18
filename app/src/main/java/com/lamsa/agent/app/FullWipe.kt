package com.lamsa.agent.app

import com.lamsa.agent.i18n.tr
import android.app.NotificationManager
import android.content.Context
import com.lamsa.agent.chat.ChatDb
import com.lamsa.agent.chat.ChatDbSchema
import com.lamsa.agent.phone.NotificationStore
import com.lamsa.agent.proactive.ProactiveSystem
import com.lamsa.agent.routine.DeferredRun
import com.lamsa.agent.routine.RoutineSystem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/**
 * notification history, nudges and typed asks, usage counts, routines with their reminders, queued runs and
 * cache, and finally the database file is compacted so deleted text leaves the disk. Connector sign-ins stay
 * (the dialog says so). Each part fails on its own, so one broken store never keeps the rest; the result names
 * the parts that failed.
 */
object FullWipe {
    private val LOG: java.util.logging.Logger = java.util.logging.Logger.getLogger("FullWipe")

    /** Runs every part; returns the names of those that failed. */
    suspend fun run(context: Context): List<String> = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        runParts(
            listOf(
                tr("Chats") to {
                    ReadAloud.stop()
                    for (c in AppGraph.chats.conversations().first()) AppGraph.chats.delete(c.id)
                },
                tr("Notification history") to { NotificationStore.get(app).clear() },
                tr("Proactive help") to { ProactiveSystem.get(app).clearNow() },
                tr("Usage") to { AppGraph.usage.clear() },
                tr("Routines") to {
                    val routines = RoutineSystem.get(app)
                    val store = routines.store
                    for (r in store.all()) store.delete(r.id)
                    store.removeReminders(store.reminders().mapTo(HashSet()) { it.id })
                    store.editDeferred { emptyList<DeferredRun>() to Unit }
                    store.fires = emptyList()
                    routines.geofences.clear()
                    // Re-plans from the now-empty store: the next alarm is cancelled.
                    routines.changed()
                },
                tr("Memories") to {
                    AppGraph.memories.deleteAll()
                    AppGraph.memories.deleteAllTips()
                },
                tr("About me") to {
                    val p = AppGraph.settings.personalization.first()
                    if (p.about.isNotEmpty()) AppGraph.settings.setPersonalization(p.copy(about = ""))
                },
                tr("Notifications") to { app.getSystemService(NotificationManager::class.java)?.cancelAll() },
                tr("Temporary photos") to { File(app.cacheDir, "camera").deleteRecursively() },
                // Last, after every delete: deleted text leaves the full-text segments and the free pages.
                tr("Storage cleanup") to {
                    val db = ChatDb.get(app).writable
                    ChatDbSchema.compactStatements(ChatDb.hasFts5(db)).forEach(db::execSQL)
                },
            ),
        )
    }

    /** Runs each part in order whatever the others do; the names of the parts that threw. */
    suspend fun runParts(parts: List<Pair<String, suspend () -> Unit>>): List<String> =
        parts.mapNotNull { (name, block) ->
            try {
                block()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LOG.warning("wiping $name failed: ${e.javaClass.simpleName}")
                name
            }
        }

    /** What the toast says after [run]. */
    fun resultText(failed: List<String>): String =
        if (failed.isEmpty()) tr("Erased all chats and memories")
        else tr("Couldn't erase some items: ${failed.joinToString(", ")}")
}
