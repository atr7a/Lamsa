package com.lamsa.agent.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * The About screen's external destinations, centralized. Opening is always an external ACTION_VIEW —
 * never an in-app WebView — and only https URLs may leave the app.
 */
object AboutLinks {
    const val OFFICIAL_WEBSITE = "https://lamsa-agent.cv/"

    /** Only https URLs may leave the app — null means the row refuses to launch. */
    internal fun externalUrl(url: String): String? = url.takeIf { it.startsWith("https://") }

    /** The external browser launch; false when no app can take it (the caller answers with a toast). */
    fun open(context: Context, url: String): Boolean {
        val safe = externalUrl(url) ?: return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}
