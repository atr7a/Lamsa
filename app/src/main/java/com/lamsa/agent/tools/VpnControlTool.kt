package com.lamsa.agent.tools

import android.content.Context
import android.content.Intent
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.vpn.LamsaVpnService
import com.lamsa.agent.vpn.VpnConfigStore
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * WP-10 no-root VPN control tools (`vpn_set_dns`, `vpn_adblock_toggle`, `vpn_app_bypass`,
 * `vpn_status`, `vpn_toggle`): DNS-over-HTTPS presets, ad-block toggle and per-app bypass.
 * Starting/stopping the actual [LamsaVpnService] needs the system VPN consent dialog, so the
 * toggle prepares the config and launches the consent intent; the status tool reports the state.
 */
class VpnControlTool(
    private val context: Context? = null,
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
) : ToolModule {

    private val store: VpnConfigStore? get() = context?.let { VpnConfigStore(it) }

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_SET_DNS,
            description = "Set the VPN DNS provider: adguard, cloudflare, nextdns, google, or a custom https:// DoH URL.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "provider" to ToolSchema.str("Preset name or custom DoH URL."),
                ),
                required = listOf("provider"),
            ),
        ),
        ToolSpec(
            name = TOOL_ADBLOCK_TOGGLE,
            description = "Turn the VPN ad/tracking blocker on or off ('true'/'false').",
            parameters = ToolSchema.obj(
                properties = mapOf("on" to ToolSchema.str("true or false")),
                required = listOf("on"),
            ),
        ),
        ToolSpec(
            name = TOOL_APP_BYPASS,
            description = "Route a package outside the VPN (add) or back through it (remove).",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "action" to ToolSchema.str("'add' or 'remove'"),
                    "package" to ToolSchema.str("Application package name, e.g. com.whatsapp"),
                ),
                required = listOf("action", "package"),
            ),
        ),
        ToolSpec(
            name = TOOL_STATUS,
            description = "Live VPN state: whether the tunnel is actually running, the requested config, DNS preset, ad-block state and bypass list.",
            parameters = ToolSchema.obj(),
        ),
        ToolSpec(
            name = TOOL_TOGGLE,
            description = "Enable or disable the Lamsa DNS VPN (launches the system VPN consent dialog on first use).",
            parameters = ToolSchema.obj(
                properties = mapOf("on" to ToolSchema.str("true or false")),
                required = listOf("on"),
            ),
        ),
    )

    override val offered: Set<String>
        get() = if (gate.isEnabled(ExtendedCapability.NETWORK_VPN)) {
            setOf(TOOL_SET_DNS, TOOL_ADBLOCK_TOGGLE, TOOL_APP_BYPASS, TOOL_STATUS, TOOL_TOGGLE)
        } else {
            emptySet()
        }

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val check = gate.check(ExtendedCapability.NETWORK_VPN)
        if (check is CapabilityGateResult.Denied) {
            return ToolResult("ERROR: ${check.reason}", null, null, null)
        }
        val conf = store ?: return ToolResult("ERROR: VPN control needs an Android context.", null, null, null)
        return runCatching {
            when (name) {
                TOOL_SET_DNS -> {
                    val provider = args["provider"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (provider.isEmpty()) {
                        ToolResult("ERROR: provider is required (${VpnConfigStore.PRESETS.joinToString(", ")} or an https:// URL).", null, null, null)
                    } else if (provider.startsWith("http")) {
                        conf.customDohUrl = provider
                        ToolResult("OK: Custom DoH endpoint set to $provider", null, null, null)
                    } else if (provider.lowercase() in VpnConfigStore.PRESETS) {
                        conf.dnsPreset = provider.lowercase()
                        ToolResult("OK: DNS provider set to ${conf.dnsPreset} (${conf.dohUrl()})", null, null, null)
                    } else {
                        ToolResult("ERROR: Unknown provider. Use one of ${VpnConfigStore.PRESETS.joinToString(", ")} or an https:// URL.", null, null, null)
                    }
                }
                TOOL_ADBLOCK_TOGGLE -> {
                    val on = args["on"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() == "true"
                    conf.adblockEnabled = on
                    ToolResult("OK: Ad-block ${if (on) "enabled" else "disabled"} (built-in blocklist: ${VpnConfigStore.BUILTIN_BLOCKLIST.size} domains).", null, null, null)
                }
                TOOL_APP_BYPASS -> {
                    val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                    val pkg = args["package"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (pkg.isEmpty()) {
                        ToolResult("ERROR: package is required.", null, null, null)
                    } else when (action) {
                        "add" -> ToolResult("OK: $pkg now bypasses the VPN. Bypass list: ${conf.addBypass(pkg).joinToString(", ")}", null, null, null)
                        "remove" -> ToolResult("OK: $pkg routes through the VPN again. Bypass list: ${conf.removeBypass(pkg).joinToString(", ")}", null, null, null)
                        else -> ToolResult("ERROR: action must be 'add' or 'remove'.", null, null, null)
                    }
                }
                TOOL_STATUS -> ToolResult(
                    "OK: tunnel=${if (LamsaVpnService.tunnelUp) "running" else "stopped"}; " +
                        "requested=${if (conf.enabled) "on" else "off"}; DNS=${conf.dnsPreset} (${conf.dohUrl()}); " +
                        "adblock=${conf.adblockEnabled}${if (LamsaVpnService.tunnelUp) "" else " (inactive: tunnel is stopped)"}; " +
                        "bypass=[${conf.bypassPackages().joinToString(", ")}]",
                    null,
                    null,
                    null,
                )
                TOOL_TOGGLE -> {
                    val on = args["on"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase() == "true"
                    conf.enabled = on
                    val appCtx = this@VpnControlTool.context
                    if (on) {
                        runCatching {
                            appCtx?.startService(Intent(appCtx, LamsaVpnService::class.java))
                        }
                        ToolResult(
                            "OK: Lamsa DNS VPN start requested (${conf.dohUrl()}, adblock=${conf.adblockEnabled}). " +
                                "This is a request, not a confirmed state: if Android shows the VPN consent dialog, approve it once; " +
                                "check vpn_status to see whether the tunnel is actually running.",
                            null,
                            null,
                            null,
                        )
                    } else {
                        runCatching {
                            appCtx?.startService(
                                Intent(appCtx, LamsaVpnService::class.java).setAction(LamsaVpnService.ACTION_STOP),
                            )
                        }
                        ToolResult("OK: Lamsa DNS VPN stop requested. Check vpn_status to confirm the tunnel stopped.", null, null, null)
                    }
                }
                else -> ToolResult("ERROR: Unknown vpn tool '$name'.", null, null, null)
            }
        }.getOrElse { err ->
            ToolResult("ERROR: ${err.message ?: err.javaClass.simpleName}", null, null, null)
        }
    }

    companion object {
        const val TOOL_SET_DNS = "vpn_set_dns"
        const val TOOL_ADBLOCK_TOGGLE = "vpn_adblock_toggle"
        const val TOOL_APP_BYPASS = "vpn_app_bypass"
        const val TOOL_STATUS = "vpn_status"
        const val TOOL_TOGGLE = "vpn_toggle"
    }
}
