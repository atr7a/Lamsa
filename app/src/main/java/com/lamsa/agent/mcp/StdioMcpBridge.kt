package com.lamsa.agent.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicLong

/**
 * WP-5 local `stdio` bridge: runs a standard MCP server (a command speaking JSON-RPC 2.0 over stdin/stdout,
 * newline-delimited — the Claude Code / OpenCode `mcp.json` shape) as a child process, and [LocalMcpHttpBridge]
 * exposes it as a Streamable-HTTP MCP endpoint on **127.0.0.1 only**, so the existing [McpClient] can connect
 * to local servers exactly like remote ones. The listener never binds a public interface.
 */
class StdioMcpProcess(
    private val command: List<String>,
    private val workDir: File? = null,
    private val env: Map<String, String> = emptyMap(),
) : Closeable {
    private val json = Json { ignoreUnknownKeys = true }
    private val ids = AtomicLong(0)
    private var process: Process? = null
    private var reader: BufferedReader? = null
    private var writer: BufferedWriter? = null

    @Volatile private var stderrDrain: Thread? = null

    /** Last [STDERR_TAIL_LINES] stderr lines (secret-redacted via [redactedTail]), for diagnostics. */
    @Volatile var stderrTail: List<String> = emptyList()
        private set

    val isAlive: Boolean get() = process?.isAlive == true

    fun start() {
        check(process == null) { "stdio MCP process already started" }
        val pb = ProcessBuilder(command).apply {
            workDir?.let { directory(it) }
            redirectErrorStream(false)
            if (env.isNotEmpty()) environment().putAll(env)
        }
        val p = try {
            pb.start()
        } catch (e: IOException) {
            throw McpException("couldn't start ${command.firstOrNull().orEmpty()}: ${e.message?.take(200)}")
        }
        process = p
        reader = BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8))
        writer = BufferedWriter(OutputStreamWriter(p.outputStream, Charsets.UTF_8))
        drainStderr(p)
    }

    /** Stops and relaunches the child process; the caller re-initializes the MCP session after. */
    fun restart() {
        close()
        start()
    }

    /** A daemon drain keeps the stderr pipe empty so a chatty server can never block on it. */
    private fun drainStderr(p: Process) {
        stderrDrain = Thread({
            val recent = ArrayDeque<String>(STDERR_TAIL_LINES)
            try {
                p.errorStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                    synchronized(this@StdioMcpProcess) {
                        if (recent.size >= STDERR_TAIL_LINES) recent.removeFirst()
                        recent.addLast(line.take(STDERR_LINE_MAX))
                        stderrTail = recent.toList()
                    }
                }
            } catch (e: IOException) {
                // Stream closed: process exited, the tail is final.
            }
            synchronized(this@StdioMcpProcess) { stderrTail = recent.toList() }
        }, "lamsa-mcp-stderr").apply {
            isDaemon = true
            start()
        }
    }

    fun initialize() {
        request(
            "initialize",
            buildJsonObject {
                put("protocolVersion", "2025-06-18")
                put("capabilities", buildJsonObject { })
                put("clientInfo", buildJsonObject { put("name", "Lamsa"); put("version", "1.0") })
            },
        )
        notify("notifications/initialized")
    }

    fun listTools(): List<McpTool> {
        val result = request("tools/list", buildJsonObject { })
        val tools = ArrayList<McpTool>()
        (result["tools"] as? JsonArray)?.forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val name = o.str("name")?.takeIf { it.isNotBlank() } ?: return@forEach
            val hints = o["annotations"] as? JsonObject
            tools += McpTool(
                name,
                o.str("description").orEmpty(),
                o["inputSchema"] as? JsonObject ?: EMPTY_SCHEMA,
                readOnly = (hints?.get("readOnlyHint") as? JsonPrimitive)?.booleanOrNull,
                destructive = (hints?.get("destructiveHint") as? JsonPrimitive)?.booleanOrNull,
            )
        }
        return tools
    }

    fun callTool(name: String, arguments: JsonObject): McpCallResult {
        val result = request(
            "tools/call",
            buildJsonObject {
                put("name", name)
                put("arguments", arguments)
            },
        )
        val text = (result["content"] as? JsonArray)
            ?.filterIsInstance<JsonObject>()
            ?.mapNotNull { it.str("text") }
            ?.joinToString("\n")
            .orEmpty()
        return McpCallResult(text.take(MAX_RESULT_CHARS), (result["isError"] as? JsonPrimitive)?.booleanOrNull == true)
    }

    /** One JSON-RPC request; replies are matched by id, notifications and server requests are skipped. */
    fun request(method: String, params: JsonObject): JsonObject {
        val w = writer ?: throw McpException("stdio MCP process not started")
        val id = ids.incrementAndGet()
        val line = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }.toString()
        try {
            w.write(line)
            w.newLine()
            w.flush()
        } catch (e: IOException) {
            throw McpException("stdio MCP server write failed: ${e.message?.take(200)}")
        }
        val r = reader ?: throw McpException("stdio MCP process not started")
        while (true) {
            val response = try {
                r.readLine() ?: throw McpException("stdio MCP server closed the pipe")
            } catch (e: SocketTimeoutException) {
                throw McpException("stdio MCP server didn't answer in time")
            } catch (e: IOException) {
                throw McpException("stdio MCP server read failed: ${e.message?.take(200)}")
            }
            if (response.isBlank()) continue
            val element = try {
                json.parseToJsonElement(response)
            } catch (e: Exception) {
                continue
            }
            val o = element as? JsonObject ?: continue
            if ("result" !in o && "error" !in o) continue
            val got = (o["id"] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }
            if (got != id) continue
            (o["error"] as? JsonObject)?.let { err ->
                throw McpException("MCP error: ${err.str("message")?.take(300) ?: "unknown"}")
            }
            return o["result"] as? JsonObject ?: JsonObject(emptyMap())
        }
    }

    fun notify(method: String) {
        val w = writer ?: return
        try {
            w.write(buildJsonObject { put("jsonrpc", "2.0"); put("method", method) }.toString())
            w.newLine()
            w.flush()
        } catch (e: IOException) {
            throw McpException("stdio MCP server write failed: ${e.message?.take(200)}")
        }
    }

    override fun close() {
        try {
            writer?.flush()
        } catch (e: IOException) {
            // The pipe may already be gone; closing still continues below.
        }
        process?.destroy()
        process = null
        reader = null
        writer = null
        stderrDrain = null
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    companion object {
        val EMPTY_SCHEMA: JsonObject = JsonObject(emptyMap())
        const val MAX_RESULT_CHARS = 64 * 1024
        const val STDERR_TAIL_LINES = 20
        const val STDERR_LINE_MAX = 300

        /** Diagnostics show the redacted stderr tail — server logs must never leak secrets. */
        fun redactedTail(proc: StdioMcpProcess): List<String> =
            com.lamsa.agent.security.SecretRedactor.redact(proc.stderrTail.joinToString("\n")).lines()
    }
}

/**
 * A loopback-only Streamable-HTTP MCP endpoint in front of a [StdioMcpProcess]. [start] launches the local
 * server and listens on `127.0.0.1:<port>/mcp`; [stop] shuts both down. Bind is explicitly to the loopback
 * interface: the bridge is never reachable from the network.
 */
class LocalMcpHttpBridge(
    private val command: List<String>,
    private val workDir: File? = null,
    private val env: Map<String, String> = emptyMap(),
) : Closeable {
    private val proc = StdioMcpProcess(command, workDir, env)
    private var serverSocket: ServerSocket? = null

    @Volatile private var accepting = false
    private var acceptThread: Thread? = null

    /** The endpoint for [McpClient]; valid after [start]. */
    val url: String get() = "http://127.0.0.1:${serverSocket?.localPort ?: 0}/mcp"

    fun start() {
        proc.start()
        proc.initialize()
        val socket = ServerSocket(0, BACKLOG, InetAddress.getByName(LOOPBACK))
        serverSocket = socket
        socket.soTimeout = 1000
        accepting = true
        acceptThread = Thread({ acceptLoop(socket) }, "lamsa-mcp-bridge").apply {
            isDaemon = true
            start()
        }
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (accepting) {
            val sock = try {
                socket.accept()
            } catch (e: IOException) {
                break
            }
            try {
                handle(sock)
            } catch (e: Exception) {
                try {
                    sock.close()
                } catch (e2: IOException) {
                    // The socket is already dead; the next accept continues the loop.
                }
            }
        }
    }

    /** One request: reads the POST body, forwards it to the stdio process, writes one JSON reply. */
    private fun handle(sock: Socket) {
        sock.use { s ->
            s.soTimeout = 10000
            val reader = s.getInputStream().bufferedReader(Charsets.UTF_8)
            val requestLine = reader.readLine() ?: return
            var contentLength = 0
            while (true) {
                val header = reader.readLine() ?: return
                if (header.isEmpty()) break
                val colon = header.indexOf(':')
                if (colon > 0 && header.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                    contentLength = header.substring(colon + 1).trim().toIntOrNull() ?: 0
                }
            }
            val body = if (contentLength > 0) {
                val chars = CharArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = reader.read(chars, read, contentLength - read)
                    if (n < 0) break
                    read += n
                }
                String(chars, 0, read)
            } else {
                ""
            }
            val json = Json { ignoreUnknownKeys = true }
            val element = try {
                json.parseToJsonElement(body)
            } catch (e: Exception) {
                null
            } as? JsonObject
            val method = (element?.get("method") as? JsonPrimitive)?.contentOrNull
            val id = element?.get("id")
            val hasId = id != null && (id as? JsonPrimitive)?.longOrNull != null
            val reply: String = when {
                element == null -> errorReply(JsonPrimitive(1), "invalid JSON body")
                !hasId -> "" // notification: nothing to answer
                method == "initialize" -> resultReply(
                    id,
                    buildJsonObject {
                        put("protocolVersion", "2025-06-18")
                        put("capabilities", buildJsonObject { put("tools", buildJsonObject { }) })
                        put("serverInfo", buildJsonObject { put("name", "lamsa-stdio-bridge"); put("version", "1.0") })
                    },
                )
                method == "tools/list" -> {
                    val tools = proc.listTools()
                    resultReply(
                        id,
                        buildJsonObject {
                            put(
                                "tools",
                                JsonArray(tools.map { t ->
                                    buildJsonObject {
                                        put("name", t.name)
                                        put("description", t.description)
                                        put("inputSchema", t.inputSchema)
                                        t.readOnly?.let { putJsonObject("annotations") { put("readOnlyHint", it) } }
                                        t.destructive?.let { destructive ->
                                            if (t.readOnly == null) {
                                                putJsonObject("annotations") { put("destructiveHint", destructive) }
                                            } else {
                                                // Both MCP hints belong in one annotations object.
                                                putJsonObject("annotations") {
                                                    put("readOnlyHint", t.readOnly)
                                                    put("destructiveHint", destructive)
                                                }
                                            }
                                        }
                                }),
                            )
                        },
                    )
                }
                method == "tools/call" -> {
                    val params = element["params"] as? JsonObject
                    val name = (params?.get("name") as? JsonPrimitive)?.contentOrNull.orEmpty()
                    val args = params?.get("arguments") as? JsonObject ?: JsonObject(emptyMap())
                    val call = proc.callTool(name, args)
                    resultReply(
                        id,
                        buildJsonObject {
                            put(
                                "content",
                                JsonArray(listOf(buildJsonObject { put("type", "text"); put("text", call.text) })),
                            )
                            put("isError", call.isError)
                        },
                    )
                }
                else -> errorReply(id, "method not supported: ${method?.take(60)}")
            }
            val out = s.getOutputStream()
            val status = if (reply.isEmpty()) "202 Accepted" else "200 OK"
            val head = "HTTP/1.1 $status\r\n" +
                "Content-Type: application/json\r\n" +
                "Content-Length: ${reply.toByteArray(Charsets.UTF_8).size}\r\n" +
                "Connection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.UTF_8))
            if (reply.isNotEmpty()) out.write(reply.toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    private fun resultReply(id: JsonElement, result: JsonObject): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        }.toString()

    private fun errorReply(id: JsonElement, message: String): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("error", buildJsonObject { put("code", -32601); put("message", message) })
        }.toString()

    fun stop() {
        accepting = false
        try {
            serverSocket?.close()
        } catch (e: IOException) {
            // Closing an already-closed listener is fine.
        }
        serverSocket = null
        proc.close()
    }

    override fun close() = stop()

    companion object {
        const val LOOPBACK = "127.0.0.1"
        const val BACKLOG = 8
    }
}
