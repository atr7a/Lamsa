package com.lamsa.agent.tools

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ToolCapability
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * WP-10 app-inspection tools (`inspect_app_activities`, `search_installed_apps`): let the agent
 * see what is installed on the device and which activities/deep links an app exposes, so it can
 * plan Direct-Intent (L1) and Accessibility (L2) actions without guessing package names.
 */
class AppInspectorTool(
    private val context: android.content.Context? = null,
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_INSPECT,
            description = "Inspect an installed app: launch activity, exported activities and deep-link schemes.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "package" to ToolSchema.str("Application package name, e.g. com.whatsapp"),
                ),
                required = listOf("package"),
            ),
        ),
        ToolSpec(
            name = TOOL_SEARCH_APPS,
            description = "Search installed apps by app label or package name substring.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "query" to ToolSchema.str("Label or package substring, e.g. 'telegram'"),
                ),
                required = listOf("query"),
            ),
        ),
    )

    override val offered: Set<String>
        get() = if (gate.isEnabled(ToolCapability.DIRECT_INTENT)) {
            setOf(TOOL_INSPECT, TOOL_SEARCH_APPS)
        } else {
            emptySet()
        }

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val check = gate.check(ToolCapability.DIRECT_INTENT)
        if (check is CapabilityGateResult.Denied) {
            return ToolResult("ERROR: ${check.reason}", null, null, null)
        }
        val pm = this.context?.packageManager
            ?: return ToolResult("ERROR: App inspection needs an Android context.", null, null, null)
        return runCatching {
            when (name) {
                TOOL_INSPECT -> inspect(args, pm)
                TOOL_SEARCH_APPS -> search(args, pm)
                else -> ToolResult("ERROR: Unknown app-inspector tool '$name'.", null, null, null)
            }
        }.getOrElse { err ->
            ToolResult("ERROR: ${err.message ?: err.javaClass.simpleName}", null, null, null)
        }
    }

    private fun inspect(args: JsonObject, pm: PackageManager): ToolResult {
        val pkg = args["package"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (pkg.isEmpty()) return ToolResult("ERROR: package is required.", null, null, null)
        val info = runCatching {
            pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
        }.getOrNull() ?: return ToolResult("ERROR: Package '$pkg' is not installed.", null, null, null)
        val sb = StringBuilder()
        sb.append("OK: App '$pkg'")
        val appInfo = info.applicationInfo
        if (appInfo != null) {
            runCatching { pm.getApplicationLabel(appInfo) }.getOrNull()?.let { label ->
                sb.append(" (label: $label)")
            }
        }
        val launch = pm.getLaunchIntentForPackage(pkg)
        if (launch?.component != null) {
            sb.append("\nLaunch activity: ${launch.component?.className}")
        } else {
            sb.append("\nLaunch activity: none (no launcher entry)")
        }
        val activities = info.activities?.filterNotNull().orEmpty()
        val exported = activities.filter { it.exported }
        sb.append("\nActivities: ${activities.size} total, ${exported.size} exported")
        exported.take(40).forEachIndexed { idx, act ->
            sb.append("\n${idx + 1}. ${act.name}${if (act.exported) " (exported)" else ""}")
        }
        if (exported.size > 40) sb.append("\n... and ${exported.size - 40} more")
        val linkCount = runCatching {
            pm.queryIntentActivities(
                Intent(Intent.ACTION_VIEW).setData(Uri.parse("http://")),
                PackageManager.MATCH_DEFAULT_ONLY,
            ).size
        }.getOrDefault(0)
        sb.append("\nDeep-link schemes: use DirectIntent with explicit components; $linkCount handlers match generic http VIEW.")
        return ToolResult(sb.toString(), null, null, null)
    }

    private fun search(args: JsonObject, pm: PackageManager): ToolResult {
        val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        if (query.isEmpty()) return ToolResult("ERROR: query is required.", null, null, null)
        val packages = pm.getInstalledPackages(0)
        val hits = packages.mapNotNull { info ->
            val pkgName = info.packageName
            val label = info.applicationInfo
                ?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
                ?: pkgName
            if (pkgName.lowercase().contains(query) || label.lowercase().contains(query)) {
                pkgName to label
            } else {
                null
            }
        }.take(25)
        if (hits.isEmpty()) return ToolResult("OK: No installed app matches '$query'.", null, null, null)
        val sb = StringBuilder("OK: ${hits.size} matching apps:")
        hits.forEach { (pkgName, label) -> sb.append("\n- $pkgName ($label)") }
        return ToolResult(sb.toString(), null, null, null)
    }

    companion object {
        const val TOOL_INSPECT = "inspect_app_activities"
        const val TOOL_SEARCH_APPS = "search_installed_apps"
    }
}
