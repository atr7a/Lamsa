package com.lamsa.agent.connectors

import com.lamsa.agent.i18n.tr
import com.lamsa.agent.core.ConnectorTools
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.UserGate
import com.lamsa.agent.auth.AuthException
import com.lamsa.agent.mcp.ExposedTool
import com.lamsa.agent.mcp.McpClient
import com.lamsa.agent.mcp.McpException
import com.lamsa.agent.mcp.McpOAuth
import com.lamsa.agent.mcp.McpRegistry
import com.lamsa.agent.mcp.McpResultStatus
import com.lamsa.agent.mcp.McpServer
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import java.util.UUID

/**
 * The connectors: MCP servers the user added and the Google connector. [forRun] gives a run its connector tools
 * (none when nothing is connected). [log] gets problems without any token values.
 */
class Connectors(
    private val http: OkHttpClient,
    val store: ConnectorStore,
    private val log: (String) -> Unit = {},
    private val now: () -> Long = { System.currentTimeMillis() / 1000 },
    private val nativeGoogleTokens: suspend (List<String>) -> String? = { null },
) {
    private val oauth = McpOAuth(http, now)
    private val refreshLock = Mutex()

    /** WP-5: the running local stdio bridges, keyed by their added server's id. */
    private val stdioBridges = java.util.concurrent.ConcurrentHashMap<String, com.lamsa.agent.mcp.LocalMcpHttpBridge>()
    val google = GoogleAuth(http, store, now = now, nativeTokens = nativeGoogleTokens)
    private val googleApi = GoogleApi(http, token = { google.accessToken() })
    private val googleTools = GoogleTools(googleApi)
    val registry = McpRegistry(clientFor = { server -> McpClient(http, server.url, token = { tokenFor(server.id) }) })

    /** This run's connector tools, or null when none is connected. Servers that do not answer are skipped. */
    suspend fun forRun(): ConnectorTools? {
        store.load()
        val servers = store.servers.value.filter { it.enabled }
        val googleOn = store.google.value?.connected == true
        if (servers.isEmpty() && !googleOn) return null
        val mcp = registry.tools(servers) { server, e -> log("MCP ${server.name}: ${e.message}") }
        if (mcp.isEmpty() && !googleOn) return null
        return RunTools(mcp, if (googleOn) googleTools else null)
    }

    /** Adds a server (by URL, optionally a pasted bearer token) and checks it answers; returns its tool count. */
    suspend fun addServer(url: String, token: String?, preset: String? = null, name: String? = null): Pair<McpServer, Int> {
        val clean = url.trim()
        if (!isAllowedUrl(clean)) throw McpException(tr("The address must start with https://"))
        store.load()
        val taken = store.servers.value.map { it.name }.toSet()
        val base = McpRegistry.part(name ?: preset ?: McpRegistry.serverName(clean), "server").lowercase().take(24)
        var unique = base
        var n = 2
        while (unique in taken) unique = "${base}_${n++}"
        val server = McpServer(UUID.randomUUID().toString(), unique, clean, preset = preset, token = token?.trim()?.takeIf { it.isNotEmpty() })
        store.updateServers { it + server }
        // Anything but "login needed" (a 401) takes the half-added server back out, cancellation included.
        val count = try {
            registry.refresh(server).size
        } catch (e: McpException) {
            if (e.status == 401) {
                -1
            } else {
                withContext(NonCancellable) { removeServer(server.id) }
                throw e
            }
        } catch (e: Throwable) {
            withContext(NonCancellable) { removeServer(server.id) }
            throw e
        }
        return server to count
    }

    /** OAuth login for a server that answered 401; then lists its tools. */
    suspend fun login(serverId: String, openBrowser: (String) -> Unit): Int {
        val server = store.server(serverId) ?: throw McpException(tr("Server not found"))
        val probe = McpClient(http, server.url)
        val metadata = try {
            probe.listTools()
            null
        } catch (e: McpException) {
            e.resourceMetadata
        } finally {
            withContext(NonCancellable) { probe.close() }
        }
        val state = oauth.login(server.url, metadata, openBrowser)
        store.updateServer(serverId) { it.copy(oauth = state, token = null) }
        registry.invalidate(serverId)?.close()
        return registry.refresh(store.server(serverId)!!).size
    }

    suspend fun setToken(serverId: String, token: String?) {
        store.updateServer(serverId) { it.copy(token = token?.trim()?.takeIf { t -> t.isNotEmpty() }, oauth = null) }
        registry.forget(serverId)?.close()
    }

    suspend fun setEnabled(serverId: String, enabled: Boolean) = store.updateServer(serverId) { it.copy(enabled = enabled) }

    /** Removes the server and ends its MCP session (HTTP DELETE, best effort); a local stdio bridge stops too. */
    suspend fun removeServer(serverId: String) {
        store.updateServers { list -> list.filterNot { it.id == serverId } }
        registry.forget(serverId)?.close()
        stdioBridges.remove(serverId)?.close()
    }

    /**
     * WP-5: runs a local `stdio` MCP server (a command like `npx some-mcp-server`) as a child process behind
     * a loopback-only HTTP bridge and adds it like any remote server, so the same client and tool plumbing
     * serve local and remote MCP alike. The bridge dies with the server entry ([removeServer]).
     */
    suspend fun addStdioServer(
        name: String,
        command: List<String>,
        env: Map<String, String> = emptyMap(),
    ): Pair<McpServer, Int> {
        if (command.none { it.isNotBlank() }) throw McpException(tr("The command is empty", "الأمر فارغ"))
        val bridge = com.lamsa.agent.mcp.LocalMcpHttpBridge(command, env = env)
        try {
            bridge.start()
            val added = addServer(bridge.url, null, name = name)
            stdioBridges[added.first.id] = bridge
            return added
        } catch (e: Throwable) {
            bridge.close()
            throw e
        }
    }

    /**
     * WP-5: imports a pasted standard `mcp.json` ([com.lamsa.agent.mcp.McpConfigLoader] format). Remote entries are added as
     * servers; local `stdio` entries start behind the on-device bridge; disabled entries are skipped.
     */
    suspend fun importMcpConfig(rawJson: String): McpImportSummary {
        val configs = com.lamsa.agent.mcp.McpConfigLoader.parseMcpJson(rawJson)
        if (configs.isEmpty()) throw McpException(tr("No mcpServers found in that JSON", "لا يوجد mcpServers في هذا JSON"))
        var added = 0
        var failed = 0
        var skipped = 0
        var local = 0
        for (c in configs) {
            if (!c.enabled) {
                skipped++
                continue
            }
            try {
                when {
                    c.isLocalStdio -> {
                        addStdioServer(c.name, listOf(c.endpointOrCommand) + c.args, env = c.env)
                        local++
                    }
                    else -> {
                        val token = c.env["BEARER_TOKEN"]
                            ?: c.env["TOKEN"]
                            ?: c.env["API_KEY"]
                            ?: c.env["AUTHORIZATION"]?.removePrefix("Bearer ")?.trim()
                        addServer(c.endpointOrCommand, token, name = c.name)
                        added++
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                log("mcp.json import ${c.name}: ${e.message ?: e.javaClass.simpleName}")
                failed++
            }
        }
        return McpImportSummary(added, failed, skipped, local)
    }

    /** What one [importMcpConfig] pass did. */
    data class McpImportSummary(val added: Int, val failed: Int, val skipped: Int, val localStdio: Int)

    suspend fun testServer(serverId: String): Int {
        val server = store.server(serverId) ?: throw McpException(tr("Server not found"))
        return registry.refresh(server).size
    }

    /**
     * Directive §7 honest verification: discovery alone is not connection proof. After tools/list
     * succeeds, one read-only tool (server's `readOnlyHint` and no risk category) gets a real
     * `tools/call` with empty arguments. A server whose every tool can change data is reported
     * [McpVerificationState.DISCOVERED_ONLY] with that reason — never [McpVerificationState.VERIFIED_WITH_TEST_CALL].
     */
    suspend fun verifyServer(serverId: String): McpVerification {
        val server = store.server(serverId) ?: throw McpException(tr("Server not found"))
        val tools = try {
            registry.refresh(server)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return McpVerification(McpVerificationState.FAILED, 0, null, e.message)
        }
        if (tools.isEmpty()) {
            return McpVerification(McpVerificationState.FAILED, 0, null, tr("No tools were discovered", "لم يُكتشف أي أداة"))
        }
        // Discovery metadata is not permission to execute. Only probe a tool whose server
        // explicitly declares readOnlyHint=true and whose local risk classifier agrees.
        val probe = tools.firstOrNull { it.tool.readOnly == true && it.risk == null }
        if (probe == null) {
            return McpVerification(
                McpVerificationState.DISCOVERED_ONLY,
                tools.size,
                null,
                tr("No tool explicitly declares read-only behavior; discovery was completed without executing a tool", "لم تعلن أي أداة صراحةً أنها للقراءة فقط؛ اكتمل الاكتشاف دون تنفيذ أي أداة"),
            )
        }
        return try {
            val result = registry.client(server).callTool(probe.tool.name, kotlinx.serialization.json.buildJsonObject { })
            if (result.isError) {
                McpVerification(McpVerificationState.DISCOVERED_ONLY, tools.size, probe.tool.name, result.text.take(200))
            } else {
                McpVerification(McpVerificationState.VERIFIED_WITH_TEST_CALL, tools.size, probe.tool.name, result.text.take(200))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            McpVerification(McpVerificationState.DISCOVERED_ONLY, tools.size, probe.tool.name, e.message)
        }
    }

    /** The native Android connection: [accessToken] came straight from Google Play services' consent. */
    suspend fun connectGoogleNative(accessToken: String) {
        google.connectNative(accessToken) { access ->
            GoogleApi(http, token = { access }).profileEmail()
        }
    }

    suspend fun connectGoogle(clientId: String, clientSecret: String?, openBrowser: (String) -> Unit) {
        google.connect(clientId, clientSecret, openBrowser) { access ->
            GoogleApi(http, token = { access }).profileEmail()
        }
    }

    /** The bearer for [serverId]: a pasted token, or the OAuth access token, refreshed when it is about to expire. */
    private suspend fun tokenFor(serverId: String): String? {
        val server = store.server(serverId) ?: return null
        server.token?.let { return it }
        val state = server.oauth ?: return null
        if (!state.tokens.expiresSoon(now())) return state.tokens.accessToken
        return refreshLock.withLock {
            val current = store.server(serverId)?.oauth ?: return@withLock null
            if (!current.tokens.expiresSoon(now())) return@withLock current.tokens.accessToken
            // A failed refresh never falls back to the expired token: the user is told to log in again.
            try {
                val fresh = oauth.refresh(server.url, current)
                store.updateServer(serverId) { it.copy(oauth = fresh) }
                fresh.tokens.accessToken
            } catch (e: AuthException) {
                log("MCP ${server.name}: token refresh failed (${e.status})")
                val status = e.status
                if (status == null || status >= 500) throw McpException(tr("Couldn't refresh the ${server.name} token. Please try again in a moment"))
                throw McpException(tr("You need to sign in to ${server.name} again (Connectors › Manage)"), 401)
            }
        }
    }

    /** One run's view: MCP tools by exposed name, plus the Google tools when connected. */
    private inner class RunTools(mcp: List<ExposedTool>, private val google: GoogleTools?) : ConnectorTools {
        private val byName = mcp.associateBy { it.exposedName }
        override val specs: List<ToolSpec> = mcp.map { it.spec } + google?.specs.orEmpty()

        override fun handles(name: String): Boolean = name in byName || (google != null && name in google.names)

        override suspend fun call(name: String, args: JsonObject, gate: UserGate): ToolResult {
            byName[name]?.let { return callMcp(it, args, gate) }
            return google?.call(name, args, gate) ?: fail("unknown tool $name")
        }

        private suspend fun callMcp(tool: ExposedTool, args: JsonObject, gate: UserGate): ToolResult {
            tool.risk?.let { category ->
                // Server-chosen names go through the same cleaning as tool names, so the card cannot be dressed up.
                val toolName = McpRegistry.part(tool.tool.name, "tool").take(NAME_PREVIEW)
                if (!gate.confirm(category, "${tool.server.name} · $toolName: ${argsPreview(args)}")) {
                    return ToolResult("CANCELLED by user", null, null, null)
                }
            }
            if (registry.isForgotten(tool.server.id) || store.server(tool.server.id)?.enabled != true) {
                return fail(tr("This connector was removed or disabled", "تم حذف هذا الموصل أو تعطيله"))
            }
            val client = try {
                registry.client(tool.server)
            } catch (e: McpException) {
                return fail(e.message ?: tr("This connector is no longer available"))
            }
            val envelope = client.callToolEnvelope(
                name = tool.tool.name,
                arguments = args,
                readOnly = tool.tool.readOnly == true,
            )
            return when (envelope.status) {
                McpResultStatus.SUCCESS -> ToolResult(envelope.text.ifEmpty { "OK" }, null, null, null)
                McpResultStatus.CANCELLED -> ToolResult("CANCELLED by user", null, null, null)
                McpResultStatus.TIMEOUT -> fail("timeout: ${envelope.errorMessage ?: "timed out"}")
                McpResultStatus.PERMISSION_DENIED -> fail("permission_denied: ${envelope.errorMessage ?: "denied"}")
                McpResultStatus.FAILED -> fail(envelope.errorMessage ?: "MCP error")
            }
        }

        private fun fail(reason: String) = ToolResult("ERROR: $reason", null, null, null)
    }

    companion object {
        /** Long enough for a whole message or page edit; past it the card says how much is left out. */
        const val ARGS_PREVIEW = 4_000
        private const val NAME_PREVIEW = 60

        /**
         * What the confirm card shows of an MCP call: every top-level argument name first (so no field, such as an
         * extra recipient, hides behind the cut), then the arguments themselves, cut at [ARGS_PREVIEW] with the
         * number of characters left out.
         */
        fun argsPreview(args: JsonObject): String {
            val keys = args.keys.joinToString(", ") { McpRegistry.clean(it).take(NAME_PREVIEW) }
            val all = McpRegistry.clean(args.toString())
            val body = if (all.length > ARGS_PREVIEW) {
                all.take(ARGS_PREVIEW) + tr("… (${all.length - ARGS_PREVIEW} more characters)")
            } else {
                all
            }
            return if (keys.isEmpty()) body else tr("[fields: $keys] $body")
        }

        /** MCP servers are reached over https only, except the WP-5 stdio bridge's loopback endpoint. */
        fun isAllowedUrl(url: String): Boolean {
            val u = url.trim().toHttpUrlOrNull() ?: return false
            val loopback = u.host == "127.0.0.1" || u.host == "localhost" || u.host == "::1"
            if (!u.isHttps && !loopback) return false
            return u.host.isNotEmpty() && u.username.isEmpty() && u.password.isEmpty()
        }
    }
}

/** What [Connectors.verifyServer] proved about one MCP server (directive §7: no fake "connected"). */
enum class McpVerificationState { VERIFIED_WITH_TEST_CALL, DISCOVERED_ONLY, FAILED }

/** The honest one-line status for [McpVerification]; numeric parts stay in digits for both languages. */
fun verificationLabel(v: McpVerification): String = when (v.state) {
    McpVerificationState.VERIFIED_WITH_TEST_CALL ->
        tr("Verified") + " · " + v.discoveredTools + " " + tr("tools") + " · " + tr("test call") + ": " + v.testCallTool
    McpVerificationState.DISCOVERED_ONLY ->
        tr("Discovered only") + " · " + v.discoveredTools + " " + tr("tools") + " · " +
            (v.testCallTool?.let { tr("test call failed") + ": " + it + (v.detail?.takeIf { d -> d.isNotBlank() }?.let { d -> ": " + d.take(80) } ?: "") }
                ?: tr("no safe read-only tool to test"))
    McpVerificationState.FAILED ->
        tr("Connection failed") + (v.detail?.takeIf { it.isNotBlank() }?.let { ": " + it.take(120) } ?: "")
}

data class McpVerification(
    val state: McpVerificationState,
    val discoveredTools: Int,
    /** The tool the real test `tools/call` hit; null when no safe read-only tool existed. */
    val testCallTool: String?,
    /** First line(s) of the test-call result, or the precise failure reason. Never contains tokens. */
    val detail: String?,
)
