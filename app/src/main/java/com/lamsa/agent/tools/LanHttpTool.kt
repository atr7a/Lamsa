package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.prop
import com.lamsa.agent.core.schema
import com.lamsa.agent.model.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LanHttpResponse(
    val statusCode: Int,
    val contentType: String,
    val title: String,
    val bodySnippet: String,
    val tables: List<List<List<String>>>,
    val formFields: List<String>,
)

/**
 * First-party LAN HTTP and router inspection tool (OkHttp + Jsoup).
 * Supports GET/POST, Basic Auth, session cookies, HTML table extraction, and TCP ping checks
 * without opening an external browser or app.
 */
class LanHttpTool(
    baseClient: OkHttpClient = OkHttpClient(),
    private val enabledProvider: () -> Boolean = { true },
    private val allowExternalHosts: Boolean = false,
) : ToolModule {

    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        // Redirects are followed manually below so every hop is revalidated against the LAN allowlist.
        .followRedirects(false)
        .followSslRedirects(false)
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                val list = cookieStore.computeIfAbsent(url.host) { mutableListOf() }
                synchronized(list) {
                    for (c in cookies) {
                        list.removeAll { it.name == c.name && it.path == c.path }
                        list.add(c)
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                val list = cookieStore[url.host] ?: return emptyList()
                val now = System.currentTimeMillis()
                synchronized(list) {
                    list.removeAll { it.expiresAt < now }
                    return list.toList()
                }
            }
        })
        .build()

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = "lan_http_request",
            description = "Perform a direct HTTP GET or POST request to a local LAN device or router (e.g. http://192.168.1.1), with optional Basic Auth, session cookies, and Jsoup HTML table/form parsing.",
            parameters = schema(
                required = listOf("url"),
                props = mapOf(
                    "url" to prop("string", "Target URL, e.g. http://192.168.1.1/status.html"),
                    "method" to prop("string", "HTTP method: GET or POST (default GET)"),
                    "username" to prop("string", "Optional Basic Auth username"),
                    "password" to prop("string", "Optional Basic Auth password"),
                    "body" to prop("string", "Optional raw JSON/text request body for POST"),
                    "form" to prop("object", "Optional key-value form fields for application/x-www-form-urlencoded POST"),
                ),
            ),
        ),
        ToolSpec(
            name = "lan_ping",
            description = "Check TCP reachability and round-trip latency (ms) to a local LAN host/router port.",
            parameters = schema(
                required = listOf("host"),
                props = mapOf(
                    "host" to prop("string", "LAN IP or hostname, e.g. 192.168.1.1"),
                    "port" to prop("integer", "TCP port to probe (default 80)"),
                    "timeout_ms" to prop("integer", "Timeout in milliseconds (default 2000)"),
                ),
            ),
        ),
    )

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        if (!enabledProvider()) {
            return ToolResult("BLOCKED: LAN HTTP capability is disabled in Lamsa Settings.", null, null, null)
        }
        return when (name) {
            "lan_http_request" -> {
                val url = args["url"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return ToolResult("ERROR: url is required", null, null, null)
                val method = (args["method"]?.jsonPrimitive?.contentOrNull ?: "GET").uppercase()
                val user = args["username"]?.jsonPrimitive?.contentOrNull
                val pass = args["password"]?.jsonPrimitive?.contentOrNull
                val body = args["body"]?.jsonPrimitive?.contentOrNull
                val formMap = args["form"]?.jsonObject?.mapValues { (_, v) ->
                    (v as? JsonPrimitive)?.contentOrNull.orEmpty()
                }
                val result = execute(url, method, user, pass, body, formMap)
                ToolResult(result, null, null, null)
            }
            "lan_ping" -> {
                val host = args["host"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return ToolResult("ERROR: host is required", null, null, null)
                val port = args["port"]?.jsonPrimitive?.intOrNull ?: 80
                val timeoutMs = (args["timeout_ms"]?.jsonPrimitive?.intOrNull ?: 2000).coerceIn(200, 10_000)
                ToolResult(ping(host, port, timeoutMs), null, null, null)
            }
            else -> ToolResult("ERROR: unknown tool $name", null, null, null)
        }
    }

    suspend fun execute(
        url: String,
        method: String = "GET",
        username: String? = null,
        password: String? = null,
        rawBody: String? = null,
        formFields: Map<String, String>? = null,
    ): String = withContext(Dispatchers.IO) {
        val parsed = runCatching {
            val reqUrl = Request.Builder().url(url).build().url
            if (!allowExternalHosts && !isPrivateLanHost(reqUrl.host)) {
                return@withContext "BLOCKED: host '${reqUrl.host}' is not a private LAN address."
            }
            val builder = Request.Builder().url(reqUrl)
            if (!username.isNullOrEmpty()) {
                builder.header("Authorization", Credentials.basic(username, password.orEmpty()))
            }
            if (method == "POST") {
                val reqBody = when {
                    !formFields.isNullOrEmpty() -> FormBody.Builder().apply {
                        formFields.forEach { (k, v) -> add(k, v) }
                    }.build()
                    rawBody != null -> rawBody.toRequestBody("application/json; charset=utf-8".toMediaType())
                    else -> "".toRequestBody("text/plain; charset=utf-8".toMediaType())
                }
                builder.post(reqBody)
            } else {
                builder.get()
            }
            var request = builder.build()
            var redirects = 0
            while (true) {
                val resp = client.newCall(request).execute()
                if (resp.isRedirect) {
                    val status = resp.code
                    val currentUrl = resp.request.url
                    val location = resp.header("Location")
                    val nextUrl = location?.let(currentUrl::resolve)
                    resp.close()
                    if (nextUrl == null) return@withContext "ERROR: LAN redirect response had no valid Location header."
                    if (nextUrl.scheme != "http" && nextUrl.scheme != "https") {
                        return@withContext "BLOCKED: unsupported LAN redirect scheme '" + nextUrl.scheme + "'."
                    }
                    if (!allowExternalHosts && !isPrivateLanHost(nextUrl.host)) {
                        return@withContext "BLOCKED: LAN redirect target '" + nextUrl.host + "' is not a private LAN address."
                    }
                    if (redirects++ >= 5) return@withContext "ERROR: LAN request exceeded the 5-redirect safety limit."
                    val crossOrigin = currentUrl.host != nextUrl.host || currentUrl.port != nextUrl.port
                    val nextMethod = if (status == 303 || ((status == 301 || status == 302) && request.method == "POST")) "GET" else request.method
                    val nextBody = if (nextMethod == "GET") null else request.body
                    val nextBuilder = request.newBuilder().url(nextUrl).method(nextMethod, nextBody)
                    if (crossOrigin) nextBuilder.removeHeader("Authorization")
                    request = nextBuilder.build()
                    continue
                }
                resp.use { response ->
                    val raw = response.body?.string().orEmpty()
                    val contentType = response.header("Content-Type").orEmpty()
                    val parsedResp = parseResponse(response.code, contentType, raw)
                    return@withContext formatResponse(parsedResp) + "\\nFinal URL: " + response.request.url
                }
            }
            "ERROR: LAN redirect handling stopped unexpectedly."
        }
        parsed.getOrElse { "ERROR: LAN HTTP request failed: ${it.message}" }
    }

    suspend fun ping(host: String, port: Int = 80, timeoutMs: Int = 2000): String = withContext(Dispatchers.IO) {
        if (!allowExternalHosts && !isPrivateLanHost(host)) {
            return@withContext "BLOCKED: host '$host' is not a private LAN address."
        }
        val start = System.nanoTime()
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            val ms = (System.nanoTime() - start) / 1_000_000L
            "OK: $host:$port reachable in ${ms}ms"
        }.getOrElse {
            "UNREACHABLE: $host:$port (${it.message})"
        }
    }

    companion object {
        fun isPrivateLanHost(host: String): Boolean {
            val h = host.trim().lowercase()
            if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h.endsWith(".local") || h.endsWith(".lan")) {
                return true
            }
            val addr = runCatching { InetAddress.getByName(h) }.getOrNull() ?: return false
            return addr.isSiteLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress
        }

        fun parseResponse(statusCode: Int, contentType: String, raw: String): LanHttpResponse {
            if (!contentType.contains("html", ignoreCase = true) && !raw.trimStart().startsWith("<")) {
                return LanHttpResponse(
                    statusCode = statusCode,
                    contentType = contentType,
                    title = "",
                    bodySnippet = raw.take(2000),
                    tables = emptyList(),
                    formFields = emptyList(),
                )
            }
            val doc = Jsoup.parse(raw)
            val tables = doc.select("table").take(5).map { table ->
                table.select("tr").take(30).map { row ->
                    row.select("th, td").map { it.text().trim() }.filter { it.isNotEmpty() }
                }.filter { it.isNotEmpty() }
            }.filter { it.isNotEmpty() }
            val fields = doc.select("input[name], select[name], textarea[name]")
                .mapNotNull { it.attr("name").takeIf(String::isNotBlank) }
                .distinct()
                .take(40)
            val text = doc.body()?.text()?.trim().orEmpty().take(1500)
            return LanHttpResponse(
                statusCode = statusCode,
                contentType = contentType,
                title = doc.title().trim(),
                bodySnippet = text,
                tables = tables,
                formFields = fields,
            )
        }

        private fun formatResponse(r: LanHttpResponse): String = buildString {
            appendLine("HTTP ${r.statusCode} (${r.contentType.ifBlank { "unknown" }})")
            if (r.title.isNotBlank()) appendLine("Title: ${r.title}")
            if (r.tables.isNotEmpty()) {
                appendLine("Tables (${r.tables.size}):")
                r.tables.forEachIndexed { idx, rows ->
                    appendLine("  Table #${idx + 1}:")
                    rows.forEach { cols -> appendLine("    | ${cols.joinToString(" | ")} |") }
                }
            }
            if (r.formFields.isNotEmpty()) {
                appendLine("Form fields: ${r.formFields.joinToString(", ")}")
            }
            if (r.bodySnippet.isNotBlank()) {
                appendLine("Body:")
                append(r.bodySnippet)
            }
        }.trim()
    }
}
