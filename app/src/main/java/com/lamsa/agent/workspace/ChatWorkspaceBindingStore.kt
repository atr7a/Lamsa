package com.lamsa.agent.workspace

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

/**
 * Per-conversation workspace folder binding & visible default workspace root resolver.
 * - Default visible root: `/storage/emulated/0/Documents/Lamsa/workspaces` (when writable),
 *   falling back cleanly to `<app_files>/workspaces` if external storage is unavailable.
 * - Per-chat binding: links any user-selected SAF folder to a specific `conversationId`
 *   so each chat reads/writes projects and skills directly in the user's chosen folder.
 */
data class ChatWorkspaceBinding(
    val conversationId: Long,
    val displayName: String,
    val treeUri: String,
)

class ChatWorkspaceBindingStore(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    fun bindFolder(conversationId: Long, treeUri: Uri): ChatWorkspaceBinding {
        val name = extractDisplayName(treeUri)
        val uriStr = treeUri.toString()
        prefs.edit()
            .putString(keyName(conversationId), name)
            .putString(keyUri(conversationId), uriStr)
            .apply()
        return ChatWorkspaceBinding(conversationId, name, uriStr)
    }

    fun bindRaw(conversationId: Long, displayName: String, treeUri: String): ChatWorkspaceBinding {
        prefs.edit()
            .putString(keyName(conversationId), displayName)
            .putString(keyUri(conversationId), treeUri)
            .apply()
        return ChatWorkspaceBinding(conversationId, displayName, treeUri)
    }

    fun getBinding(conversationId: Long): ChatWorkspaceBinding? {
        val uri = prefs.getString(keyUri(conversationId), null)?.takeIf { it.isNotBlank() } ?: return null
        val name = prefs.getString(keyName(conversationId), null)?.takeIf { it.isNotBlank() } ?: "Workspace"
        return ChatWorkspaceBinding(conversationId, name, uri)
    }

    fun clearBinding(conversationId: Long) {
        prefs.edit()
            .remove(keyName(conversationId))
            .remove(keyUri(conversationId))
            .apply()
    }

    /** Every per-chat binding, newest conversation last; used by the WP-7 project grouping. */
    fun allBindings(): List<Pair<Long, ChatWorkspaceBinding>> =
        prefs.all.keys
            .filter { it.startsWith("chat_ws_uri_") }
            .mapNotNull { key ->
                val id = key.removePrefix("chat_ws_uri_").toLongOrNull() ?: return@mapNotNull null
                getBinding(id)?.let { id to it }
            }
            .sortedBy { it.first }

    /** Binds a conversation to a plain POSIX folder path (WP-7 New Project flow). */
    fun bindPosix(conversationId: Long, path: String): ChatWorkspaceBinding =
        bindRaw(conversationId, path.substringAfterLast('/').ifBlank { path }, path)

    private fun keyName(id: Long) = "chat_ws_name_$id"
    private fun keyUri(id: Long) = "chat_ws_uri_$id"

    companion object {
        private const val PREFS_NAME = "lamsa_chat_workspace_bindings_v1"

        fun extractDisplayName(treeUri: Uri): String {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
            return docId.substringAfterLast('/').substringAfterLast(':').ifBlank { "Workspace" }
        }

        /**
         * Resolves a user-visible default workspace root (`/Documents/Lamsa/workspaces`) when writable,
         * falling back to `context.filesDir/workspaces` when external storage is restricted.
         */
        fun resolveVisibleWorkspaceRoot(context: Context): File {
            val fallback = File(context.filesDir, "workspaces").apply { mkdirs() }
            return runCatching {
                val publicDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val visible = File(publicDocs, "Lamsa/workspaces")
                if (visible.exists() || visible.mkdirs()) {
                    val probe = File(visible, ".lamsa_write_probe")
                    probe.writeText("ok")
                    probe.delete()
                    visible
                } else {
                    fallback
                }
            }.getOrDefault(fallback)
        }
    }
}
