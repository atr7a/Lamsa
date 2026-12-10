package com.lamsa.agent.ui.connectors

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.api.identity.Identity
import com.lamsa.agent.connectors.GoogleNativeAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The Compose side of the native Google authorization: resolves scopes through Google Play services'
 * AuthorizationClient — silently when the grant already stands, through Google's own consent UI when it
 * does not. The returned token lives in memory only; nothing about it is persisted, logged or reported.
 */
class GoogleAuthorizationFlow internal constructor(
    private val appContext: Context,
    private val launchConsent: (IntentSender, (Intent?) -> Unit) -> Unit,
) {
    /** A fresh access token for [scopes], or null when the user cancelled / Play services said no. */
    suspend fun token(scopes: List<String>): String? {
        val client = Identity.getAuthorizationClient(appContext)
        val first = try {
            GoogleNativeAuth.awaitTask(client.authorize(GoogleNativeAuth.request(scopes)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null // Play services unavailable or API failure: the caller reports it as it happened.
        }
        first.accessToken?.let { return it }
        val pending = first.pendingIntent ?: return null
        val consentIntent = suspendCancellableCoroutine<Intent?> { cont ->
            launchConsent(pending.intentSender) { intent ->
                if (cont.isActive) cont.resume(intent)
            }
        } ?: return null // The user backed out of Google's consent screen.
        val final = try {
            client.getAuthorizationResultFromIntent(consentIntent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        return final.accessToken
    }
}

/** Registers the consent launcher once; null when this screen is somehow not hosted by an activity. */
@Composable
fun rememberGoogleAuthorizationFlow(): GoogleAuthorizationFlow? {
    val context = LocalContext.current
    val appContext = remember { context.applicationContext }
    var onConsentResult by remember { mutableStateOf<((Intent?) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        onConsentResult?.invoke(result.data)
        onConsentResult = null
    }
    return if (context is ComponentActivity) {
        remember(appContext) {
            GoogleAuthorizationFlow(appContext) { sender, onDone ->
                onConsentResult = onDone
                launcher.launch(IntentSenderRequest.Builder(sender).build())
            }
        }
    } else {
        null
    }
}
