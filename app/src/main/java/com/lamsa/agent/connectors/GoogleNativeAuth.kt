package com.lamsa.agent.connectors

import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The native Android Google connection: the app's own Android OAuth client (resolved by Play services from
 * the package name `com.lamsa.mobile` and the signing certificate) authorizes the scopes; the user never
 * creates a Cloud project, pastes a client ID, or sees a client secret. This is Google's current recommended
 * authorization API (`AuthorizationClient`); no access token is persisted — each use re-authorizes silently
 * while the grant stands, and Google's own cache keeps it fresh.
 */
object GoogleNativeAuth {

    const val SCOPE_GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
    const val SCOPE_GMAIL_COMPOSE = "https://www.googleapis.com/auth/gmail.compose"
    const val SCOPE_DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"
    const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"

    /**
     * Requested with the single native "Connect Google" consent, each with a real existing use:
     * - gmail.readonly / gmail.compose: the existing Gmail tools (search, read, draft; sending always asks).
     * - drive.appdata: the private hidden Lamsa backup space (encrypted backup/restore).
     * - drive.readonly: the existing Drive search/read tools the user asks the agent to use.
     * The wider drive.file scope (writing files into the user's visible Drive) is NOT requested here; it is
     * asked for separately, with an explanation, only when the user opens the Drive browser.
     */
    val CORE_SCOPES = listOf(SCOPE_GMAIL_READONLY, SCOPE_GMAIL_COMPOSE, SCOPE_DRIVE_APPDATA, SCOPE_DRIVE_READONLY)

    /** Scopes for the optional visible-Drive browser: everything core, plus writing into the user's Drive. */
    val BROWSER_SCOPES = CORE_SCOPES + SCOPE_DRIVE_FILE

    fun request(scopes: List<String>): AuthorizationRequest =
        AuthorizationRequest.Builder()
            .setRequestedScopes(scopes.map { Scope(it) })
            .build()

    /**
     * Silent re-authorization for a connection whose grant already stands. Returns null when Play services
     * cannot authorize without showing UI (grant missing/revoked) — never a fabricated token.
     */
    suspend fun silentToken(context: Context, scopes: List<String>): String? {
        val client = Identity.getAuthorizationClient(context)
        val result = try {
            awaitTask(client.authorize(request(scopes)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null // No Play services, or the silent path is unavailable: the caller reports it honestly.
        }
        return result.accessToken
    }

    /** Await a GMS Task without pulling in kotlinx-coroutines-play-services. */
    internal suspend fun <T> awaitTask(task: com.google.android.gms.tasks.Task<T>): T =
        suspendCancellableCoroutine { cont ->
            task.addOnSuccessListener { if (cont.isActive) cont.resume(it) }
            task.addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        }
}
