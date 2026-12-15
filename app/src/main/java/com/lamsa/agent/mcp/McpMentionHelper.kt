package com.lamsa.agent.mcp

import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.i18n.tr
import java.util.Locale

data class McpMentionEntry(
    val handle: String,
    val title: String,
    val description: String,
    val badgeColorHex: Long,
    val connected: Boolean,
    val serverId: String? = null,
    val toolName: String? = null,
    val presetKey: String? = null,
)

/**
 * Provides `@` mention autocomplete across:
 * 1. Live connected MCP servers and their discovered `tools/list` tools,
 * 2. Active native Lamsa tool modules (`@web`, `@media`, `@code`, `@terminal`, `@network`, etc.),
 * 3. Unconnected OAuth catalog shortcuts (explicitly marked `connected = false` — zero placebo).
 */
object McpMentionHelper {
    private val TOKEN_CHAR = Regex("[A-Za-z0-9_.:-]")

    /**
     * Finds an active `@query` ending at [cursor] (preceded by start-of-string or whitespace).
     * Returns `(tokenRangeIncludingAt to queryWithoutAt)`, or null if cursor is not inside an `@` token.
     */
    fun activeAtToken(text: String, cursor: Int): Pair<IntRange, String>? {
        val safeCursor = cursor.coerceIn(0, text.length)
        if (safeCursor == 0) return null
        var start = safeCursor
        while (start > 0) {
            val ch = text[start - 1]
            if (ch == '@') {
                val atPos = start - 1
                val validBoundary = atPos == 0 || text[atPos - 1].isWhitespace()
                if (!validBoundary) return null
                val query = text.substring(atPos + 1, safeCursor)
                return (atPos until safeCursor) to query
            }
            if (!TOKEN_CHAR.matches(ch.toString())) return null
            start--
        }
        return null
    }

    /**
     * Replaces [range] with `entry.handle + " "` and returns updated `(text, newCursor)`.
     */
    fun applySelection(text: String, range: IntRange, entry: McpMentionEntry): Pair<String, Int> {
        val safeStart = range.first.coerceIn(0, text.length)
        val safeEnd = (range.last + 1).coerceIn(safeStart, text.length)
        val before = text.substring(0, safeStart)
        val after = text.substring(safeEnd)
        val insert = if (after.startsWith(" ")) entry.handle else "${entry.handle} "
        val updated = before + insert + after
        return updated to (before.length + insert.length)
    }

    fun buildEntries(
        servers: List<McpServer>,
        cachedTools: List<ExposedTool>,
    ): List<McpMentionEntry> {
        val ar = Lang.arabic
        val list = ArrayList<McpMentionEntry>()

        // 1. Live connected MCP servers & discovered tools
        val enabledServers = servers.filter { it.enabled }
        for (server in enabledServers) {
            val serverTools = cachedTools.filter { it.server.id == server.id }
            val hasAuth = server.oauth != null || server.token != null
            list += McpMentionEntry(
                handle = "@${server.name}",
                title = server.name.replaceFirstChar { it.uppercase() },
                description = if (serverTools.isNotEmpty()) {
                    if (ar) "خادم MCP متصل · ${serverTools.size} أداة" else "Connected MCP · ${serverTools.size} tools"
                } else if (hasAuth) {
                    if (ar) "خادم MCP مضاف" else "Added MCP server"
                } else {
                    if (ar) "خادم MCP · اضغط للتحقق" else "MCP server · verify in Connectors"
                },
                badgeColorHex = 0xFF0284C7L,
                connected = true,
                serverId = server.id,
            )
            for (tool in serverTools.take(24)) {
                val shortTool = McpRegistry.part(tool.tool.name, "tool")
                list += McpMentionEntry(
                    handle = "@${server.name}:$shortTool",
                    title = "${server.name} · ${tool.tool.name}",
                    description = tool.tool.description.ifBlank { tool.exposedName },
                    badgeColorHex = 0xFF0EA5E9L,
                    connected = true,
                    serverId = server.id,
                    toolName = tool.exposedName,
                )
            }
        }

        // 2. Composio / Notion quick OAuth shortcuts if not already connected
        val hasComposio = servers.any { it.preset == McpPreset.COMPOSIO.key || it.url.contains("composio.dev", ignoreCase = true) }
        if (!hasComposio) {
            list += McpMentionEntry(
                handle = "@composio",
                title = "Composio Universal MCP",
                description = if (ar) "غير مربوط — اربط 250+ تطبيقاً عبر المتصفح (OAuth)" else "Not connected — connect 250+ apps via browser OAuth",
                badgeColorHex = 0xFF6366F1L,
                connected = false,
                presetKey = McpPreset.COMPOSIO.key,
            )
        }
        val hasNotion = servers.any { it.preset == McpPreset.NOTION.key || it.url.contains("notion.com", ignoreCase = true) }
        if (!hasNotion) {
            list += McpMentionEntry(
                handle = "@notion",
                title = "Notion MCP",
                description = if (ar) "غير مربوط — اربط Notion من الموصلات" else "Not connected — connect Notion in Connectors",
                badgeColorHex = 0xFF475569L,
                connected = false,
                presetKey = McpPreset.NOTION.key,
            )
        }

        // 3. Built-in native Lamsa modules (always on-device)
        list += NATIVE_MENTIONS
        return list
    }

    fun suggestionsFor(
        rawText: String,
        cursor: Int,
        servers: List<McpServer>,
        cachedTools: List<ExposedTool>,
        limit: Int = 20,
    ): List<McpMentionEntry> {
        val active = activeAtToken(rawText, cursor) ?: return emptyList()
        val query = active.second.lowercase(Locale.US)
        val all = buildEntries(servers, cachedTools)
        if (query.isEmpty()) return all.take(limit)
        return all.filter { entry ->
            entry.handle.removePrefix("@").lowercase(Locale.US).contains(query) ||
                entry.title.lowercase(Locale.US).contains(query) ||
                entry.description.lowercase(Locale.US).contains(query)
        }.take(limit)
    }

    /**
     * Extracts `@server` / `@tool` / `@module` mentions from [text] and appends a concise routing hint
     * for [AgentRunner]. Never invents unconnected servers as live.
     */
    fun buildPromptRoutingHint(
        text: String,
        servers: List<McpServer>,
        cachedTools: List<ExposedTool>,
    ): String {
        val tokens = Regex("(?<!\\S)@([A-Za-z0-9_.:-]+)").findAll(text).map { it.groupValues[1] }.distinct().toList()
        if (tokens.isEmpty()) return ""
        val entries = buildEntries(servers, cachedTools)
        val matched = tokens.mapNotNull { tok ->
            entries.firstOrNull { it.handle.equals("@$tok", ignoreCase = true) }
        }
        if (matched.isEmpty()) return ""
        return buildString {
            appendLine()
            appendLine("[MENTIONED MCP SERVERS / TOOLS]")
            for (m in matched) {
                when {
                    !m.connected -> appendLine("- ${m.handle} (${m.title}): NOT CONNECTED YET. Inform the user to connect it in Connectors -> ${m.title} via OAuth; do not pretend it is connected.")
                    m.toolName != null -> appendLine("- Prioritize MCP tool `${m.toolName}` (${m.title}).")
                    m.serverId != null -> appendLine("- Prioritize tools from connected MCP server `${m.title}` (`mcp__${m.handle.removePrefix("@")}__*`).")
                    else -> appendLine("- Prioritize native Lamsa toolkit `${m.handle}` (${m.title}: ${m.description}).")
                }
            }
            append("[END MENTIONED TOOLS]")
        }
    }

    val NATIVE_MENTIONS: List<McpMentionEntry>
        get() = listOf(
            McpMentionEntry(
                handle = "@terminal",
                title = tr("Live Terminal & Python", "الطرفية وبايثون"),
                description = tr("Run shell commands, scripts, or Termux bridge", "تشغيل أوامر الطرفية والسكربتات وجسر Termux"),
                badgeColorHex = 0xFF0F766EL,
                connected = true,
            ),
            McpMentionEntry(
                handle = "@web",
                title = tr("Web & Deep Research", "الويب والبحث العميق"),
                description = tr("Search web sources & fetch readable pages", "بحث معمق وجلب صفحات الويب"),
                badgeColorHex = 0xFF0284C7L,
                connected = true,
            ),
            McpMentionEntry(
                handle = "@media",
                title = tr("Media Downloader", "تنزيل الوسائط"),
                description = tr("Save clean public video/audio without watermark", "حفظ الفيديو والصوت العام بدون علامة مائية"),
                badgeColorHex = 0xFF059669L,
                connected = true,
            ),
            McpMentionEntry(
                handle = "@code",
                title = tr("Coding Workbench", "بيئة البرمجة"),
                description = tr("Edit files, grep, outline, Git & diffs", "تعديل الملفات والبحث البرمجي وGit"),
                badgeColorHex = 0xFF2563EBL,
                connected = true,
            ),
            McpMentionEntry(
                handle = "@docs",
                title = tr("Document Studio", "استوديو المستندات"),
                description = tr("Read/create PDF, DOCX, XLSX, CSV, JSON", "قراءة وإنشاء مستندات PDF وDOCX وXLSX"),
                badgeColorHex = 0xFFD97706L,
                connected = true,
            ),
            McpMentionEntry(
                handle = "@network",
                title = tr("Network & VPN Monitor", "مراقبة الشبكة والـVPN"),
                description = tr("Inspect live connectivity, DNS/DoH & tunnel status", "فحص الاتصال والشبكة وحالة النفق"),
                badgeColorHex = 0xFF0369A1L,
                connected = true,
            ),
            McpMentionEntry(
                handle = "@memory",
                title = tr("Persistent Memory", "الذاكرة الدائمة"),
                description = tr("Save or recall profile, project & chat facts", "حفظ واسترجاع حقائق المستخدم والمشروع"),
                badgeColorHex = 0xFF0EA5E9L,
                connected = true,
            ),
            McpMentionEntry(
                handle = "@settings",
                title = tr("Self-Configuration", "التحكم بإعدادات التطبيق"),
                description = tr("Add providers, skills, or change settings (approval-gated)", "إضافة مزودين أو مهارات أو تعديل الإعدادات بموافقتك"),
                badgeColorHex = 0xFF4F46E5L,
                connected = true,
            ),
        )
}
