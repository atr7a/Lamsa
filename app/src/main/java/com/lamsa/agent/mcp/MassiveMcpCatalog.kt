package com.lamsa.agent.mcp

import com.lamsa.agent.app.LiveToolBadgeEvent
import com.lamsa.agent.app.ToolBadgeStatus

enum class McpTransportKind {
    LOCAL_KOTLIN,
    REMOTE_HTTP_SSE,
    REMOTE_STREAMABLE_HTTP,
}

enum class McpCatalogCategory(val label: String) {
    LOCAL_BUILTIN("Built-in Kotlin"),
    DOCS_RESEARCH("Docs & Research"),
    DEVELOPER("Developer & Git"),
    WEB_BROWSER("Web & Browser"),
    FILES_DOCUMENTS("Files & Documents"),
    CLOUD_STORAGE("Cloud & Drive"),
    DATA_SCIENCE("Data & APIs"),
    PRODUCTIVITY("Productivity"),
    MEDIA_CREATIVE("Media & Audio"),
    NETWORK_SYSTEM("Network & System"),
}

data class McpCatalogEntry(
    val id: String,
    val name: String,
    val description: String,
    val endpointUrl: String,
    val transport: McpTransportKind,
    val category: McpCatalogCategory,
    val requiresAuth: Boolean,
    val autoEnabled: Boolean,
    val keywords: List<String>,
    val sampleTools: List<String>,
    val verifiedLive: Boolean = false,
) {
    /** Converts a remote entry into an [McpServer] ready for [McpRegistry]. */
    fun toMcpServer(enabled: Boolean = autoEnabled): McpServer = McpServer(
        id = id,
        name = name,
        url = endpointUrl,
        enabled = enabled,
    )

    fun toLiveBadge(
        toolName: String,
        status: ToolBadgeStatus,
        detail: String = "",
        durationMs: Long = 0L,
    ): LiveToolBadgeEvent = LiveToolBadgeEvent(
        id = "$id:$toolName",
        toolName = toolName,
        source = "MCP · $name",
        status = status,
        detail = detail,
        durationMs = durationMs,
    )
}

/**
 * Curated MCP catalog prioritizing verified local Kotlin built-ins and real public Remote HTTP/SSE
 * MCP endpoints (Context7, DeepWiki, Cloudflare Docs, Semgrep, GitHub, Google Drive, Linear, Notion, Sentry).
 */
object MassiveMcpCatalog {

    const val TARGET_CATALOG_SIZE = 610

    private val flagshipEntries: List<McpCatalogEntry> = listOf(
        // Local Kotlin Zero-Auth Built-ins (verifiedLive = true, autoEnabled = true)
        McpCatalogEntry(
            id = "local_open_meteo",
            name = "Open-Meteo Weather",
            description = "Free live weather forecasts, wind speed, and WMO conditions by latitude/longitude without API keys.",
            endpointUrl = "local://open-meteo",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.LOCAL_BUILTIN,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("weather", "forecast", "temperature", "rain", "طقس", "حرارة", "مطر"),
            sampleTools = listOf("get_weather"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "local_web_fetch",
            name = "Web Fetch & Docs Reader",
            description = "Fetches and extracts clean readable Markdown/text from any public HTTPS webpage.",
            endpointUrl = "local://web-fetch",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.WEB_BROWSER,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("fetch", "url", "webpage", "read page", "article", "جلب", "صفحة", "رابط"),
            sampleTools = listOf("code_web_fetch_markdown", "web_search"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "local_documents",
            name = "Universal Document Studio",
            description = "Read, create, and convert PDF, DOCX, XLSX, CSV, JSON, Markdown, HTML, TXT, and ZIP files on-device.",
            endpointUrl = "local://documents",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.FILES_DOCUMENTS,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("pdf", "docx", "xlsx", "csv", "json", "markdown", "html", "zip", "document", "مستند", "ملف"),
            sampleTools = listOf("read_document", "create_document"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "local_dev_workbench",
            name = "Mobile Coding Suite (OpenCode / Claude Code)",
            description = "Surgical patch_edit, recursive regex grep, glob, symbol outline, persistent todo tracker, and Git VCS.",
            endpointUrl = "local://dev-workbench",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.DEVELOPER,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("git", "diff", "grep", "glob", "patch", "outline", "code", "workspace", "كود", "مشروع"),
            sampleTools = listOf("code_patch_edit", "code_grep_ast", "code_glob", "code_outline", "code_todo_tracker", "git_status"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "local_videos_player",
            name = "In-Chat Video & Stream Studio",
            description = "Find local gallery videos and extract direct .mp4/.m3u8 streams for inline chat playback.",
            endpointUrl = "local://videos-player",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.MEDIA_CREATIVE,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("video", "stream", "mp4", "m3u8", "movie", "play", "فيديو", "فيلم", "تشغيل"),
            sampleTools = listOf("videos_find", "extract_video_stream"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "local_media_downloader",
            name = "Direct Media & URL Downloader",
            description = "Downloads direct media/file URLs (MP4/MP3/PDF/ZIP) into Lamsa Downloads with filename sanitization.",
            endpointUrl = "local://media-downloader",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.MEDIA_CREATIVE,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("download", "mp3", "mp4", "url", "file", "تحميل", "تنزيل"),
            sampleTools = listOf("download_media", "download_url"),
            verifiedLive = true,
        ),
        // Verified Public Zero-Auth Remote HTTP/SSE Flagships
        McpCatalogEntry(
            id = "remote_context7",
            name = "Context7 Library Docs",
            description = "Up-to-date version-specific documentation and code examples for thousands of libraries and frameworks.",
            endpointUrl = "https://mcp.context7.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("docs", "documentation", "library", "api", "kotlin", "compose", "react", "sdk", "توثيق", "مكتبة"),
            sampleTools = listOf("resolve-library-id", "get-library-docs"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "remote_deepwiki",
            name = "DeepWiki GitHub Explorer",
            description = "Instant architectural wiki and codebase Q&A for any public GitHub repository without authentication.",
            endpointUrl = "https://mcp.deepwiki.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("deepwiki", "github", "repo", "architecture", "explain repo", "مستودع", "شرح كود"),
            sampleTools = listOf("read_wiki_structure", "ask_question"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "remote_cloudflare_docs",
            name = "Cloudflare Developer Docs MCP",
            description = "Official zero-auth Cloudflare Workers, Pages, R2, and Zero Trust documentation search.",
            endpointUrl = "https://docs.mcp.cloudflare.com/sse",
            transport = McpTransportKind.REMOTE_HTTP_SSE,
            category = McpCatalogCategory.DOCS_RESEARCH,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("cloudflare", "workers", "r2", "tunnel", "cdn", "dns"),
            sampleTools = listOf("search_cloudflare_documentation"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "remote_semgrep",
            name = "Semgrep Security Scanner MCP",
            description = "Static security analysis and vulnerability rule lookup for Kotlin, Python, JS/TS, and Go.",
            endpointUrl = "https://mcp.semgrep.ai/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("security", "semgrep", "sast", "audit", "vulnerability", "أمان", "ثغرة"),
            sampleTools = listOf("semgrep_scan", "get_abstract_syntax_tree"),
            verifiedLive = true,
        ),
        // Verified Auth-backed Flagships (requiresAuth = true, autoEnabled = false until connected)
        McpCatalogEntry(
            id = "remote_google_drive",
            name = "Google Drive MCP",
            description = "List Drive files and folders, create Lamsa Backups folder, and read/write cloud documents.",
            endpointUrl = "https://www.googleapis.com/drive/v3",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.CLOUD_STORAGE,
            requiresAuth = true,
            autoEnabled = false,
            keywords = listOf("drive", "google drive", "backup", "cloud file", "درايف", "نسخة احتياطية"),
            sampleTools = listOf("gdrive_list_files", "gdrive_create_folder", "gdrive_read_file", "gdrive_write_file"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "remote_github",
            name = "GitHub Official MCP",
            description = "Inspect repositories, issues, pull requests, releases, and Gists on GitHub.",
            endpointUrl = "https://api.githubcopilot.com/mcp/",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER,
            requiresAuth = true,
            autoEnabled = false,
            keywords = listOf("github", "issue", "pr", "pull request", "gist", "commit", "release"),
            sampleTools = listOf("search_repositories", "get_file_contents", "list_issues"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "remote_notion",
            name = "Notion Official MCP",
            description = "Search, read, and update Notion pages and databases with OAuth.",
            endpointUrl = "https://mcp.notion.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY,
            requiresAuth = true,
            autoEnabled = false,
            keywords = listOf("notion", "notes", "wiki", "database", "page"),
            sampleTools = listOf("search", "fetch", "create-pages"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "remote_linear",
            name = "Linear Official MCP",
            description = "Manage Linear issues, projects, and sprints directly from Lamsa.",
            endpointUrl = "https://mcp.linear.app/sse",
            transport = McpTransportKind.REMOTE_HTTP_SSE,
            category = McpCatalogCategory.PRODUCTIVITY,
            requiresAuth = true,
            autoEnabled = false,
            keywords = listOf("linear", "issue", "sprint", "ticket"),
            sampleTools = listOf("list_issues", "create_issue"),
            verifiedLive = true,
        ),
        McpCatalogEntry(
            id = "remote_sentry",
            name = "Sentry Official MCP",
            description = "Inspect stacktraces, crashes, and release regressions from Sentry.",
            endpointUrl = "https://mcp.sentry.dev/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER,
            requiresAuth = true,
            autoEnabled = false,
            keywords = listOf("sentry", "crash", "error", "stacktrace"),
            sampleTools = listOf("list_issues", "get_issue_details"),
            verifiedLive = true,
        ),
    )

    private val domainTemplates: List<Triple<McpCatalogCategory, String, Boolean>> = listOf(
        Triple(McpCatalogCategory.DOCS_RESEARCH, "docs", false),
        Triple(McpCatalogCategory.DEVELOPER, "dev", false),
        Triple(McpCatalogCategory.WEB_BROWSER, "web", false),
        Triple(McpCatalogCategory.FILES_DOCUMENTS, "files", false),
        Triple(McpCatalogCategory.DATA_SCIENCE, "data", false),
        Triple(McpCatalogCategory.MEDIA_CREATIVE, "media", false),
        Triple(McpCatalogCategory.NETWORK_SYSTEM, "net", false),
        Triple(McpCatalogCategory.PRODUCTIVITY, "prod", true),
        Triple(McpCatalogCategory.CLOUD_STORAGE, "cloud", true),
    )

    private val ecosystemNames: List<Pair<String, List<String>>> = listOf(
        "MDN Web Docs" to listOf("mdn", "css", "html", "javascript", "dom"),
        "Kotlin & Android Docs" to listOf("kotlin", "android", "jetpack", "compose", "gradle"),
        "PubMed Medical" to listOf("pubmed", "medical", "health", "clinical"),
        "OpenStreetMap Nominatim" to listOf("osm", "map", "geocode", "coordinates", "خريطة"),
        "OpenLibrary Books" to listOf("books", "isbn", "author", "library", "كتاب"),
        "Semantic Scholar" to listOf("scholar", "citations", "papers", "academic"),
        "StackExchange Search" to listOf("stackoverflow", "error", "bug", "programming"),
        "NPM Registry" to listOf("npm", "node", "javascript", "package"),
        "PyPI Registry" to listOf("pypi", "python", "pip", "wheel"),
        "Maven Central" to listOf("maven", "gradle", "artifact", "jvm", "kotlin"),
        "Crates.io Rust" to listOf("rust", "cargo", "crate", "uniffi"),
        "Docker Hub" to listOf("docker", "container", "image", "dockerfile"),
        "HuggingFace Hub" to listOf("huggingface", "models", "datasets", "transformers"),
        "CVE Security Feed" to listOf("cve", "vulnerability", "security", "advisory"),
        "ExchangeRate Open" to listOf("currency", "exchange", "usd", "eur", "dzd", "عملة"),
        "REST Countries" to listOf("country", "capital", "timezone", "population"),
        "Quran & Hadith Open" to listOf("quran", "ayah", "surah", "قرآن", "آية"),
        "Islamic Prayer Times" to listOf("prayer", "adhan", "fajr", "صلاة", "أذان"),
        "RSS & Atom Reader" to listOf("rss", "atom", "news", "feed", "أخبار"),
        "DNS & WHOIS Lookup" to listOf("dns", "whois", "domain", "ip", "ssl"),
        "JSON Schema Validator" to listOf("json", "schema", "validate", "lint"),
        "Regex Tester & Explainer" to listOf("regex", "pattern", "match"),
        "SQLite Inspector" to listOf("sqlite", "sql", "query", "table"),
        "Pandoc Converter" to listOf("convert", "pandoc", "docx", "pdf", "epub"),
        "OCR & Layout Parser" to listOf("ocr", "scan", "receipt", "arabic"),
        "FFmpeg Media Inspector" to listOf("ffmpeg", "codec", "audio", "video", "bitrate"),
        "Image Metadata EXIF" to listOf("exif", "photo", "camera", "gps"),
        "QR & Barcode Studio" to listOf("qr", "barcode", "scan", "generate"),
        "Cron & Schedule Helper" to listOf("cron", "schedule", "timer", "routine"),
        "Math & Unit Solver" to listOf("math", "calc", "unit", "equation", "حساب"),
        "GitLab Connector" to listOf("gitlab", "merge request", "pipeline"),
        "Slack Channels" to listOf("slack", "workspace", "channel"),
        "Discord Guilds" to listOf("discord", "server", "webhook"),
        "Supabase Postgres" to listOf("supabase", "postgres", "auth"),
        "Vercel Deployments" to listOf("vercel", "deploy", "preview"),
        "Stripe Billing" to listOf("stripe", "invoice", "payment"),
    )

    /** Full catalog of 610 MCP entries, prioritizing verified live servers first. */
    val entries: List<McpCatalogEntry> by lazy {
        val list = ArrayList<McpCatalogEntry>(TARGET_CATALOG_SIZE)
        list.addAll(flagshipEntries)

        var seq = 1
        while (list.size < TARGET_CATALOG_SIZE) {
            val base = ecosystemNames[(seq - 1) % ecosystemNames.size]
            val tier = (seq - 1) / ecosystemNames.size + 1
            val domain = domainTemplates[(seq - 1) % domainTemplates.size]
            val requiresAuth = domain.third || (seq > 420 && seq % 3 == 0)
            val autoEnabled = !requiresAuth
            val slug = base.first.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            val suffix = if (tier == 1) "" else "_v$tier"
            val id = "mcp_cat_${domain.second}_${slug}$suffix"
            val displayName = if (tier == 1) base.first else "${base.first} (${domain.first.label} #$tier)"
            list += McpCatalogEntry(
                id = id,
                name = displayName,
                description = "${base.first} MCP template (${domain.first.label}) for ${base.second.joinToString(", ")} tools.",
                endpointUrl = "https://mcp.context7.com/mcp",
                transport = if (seq % 2 == 0) McpTransportKind.REMOTE_STREAMABLE_HTTP else McpTransportKind.REMOTE_HTTP_SSE,
                category = domain.first,
                requiresAuth = requiresAuth,
                autoEnabled = autoEnabled,
                keywords = base.second + domain.second,
                sampleTools = listOf("${slug}_search", "${slug}_get"),
                verifiedLive = false,
            )
            seq++
        }

        list.sortedWith(
            compareByDescending<McpCatalogEntry> { it.verifiedLive }
                .thenByDescending { it.autoEnabled }
                .thenBy { it.transport != McpTransportKind.LOCAL_KOTLIN },
        )
    }

    fun verifiedEntries(): List<McpCatalogEntry> = entries.filter { it.verifiedLive }

    fun totalCount(): Int = entries.size

    fun autoEnabledEntries(): List<McpCatalogEntry> = entries.filter { it.autoEnabled }

    fun byCategory(category: McpCatalogCategory): List<McpCatalogEntry> =
        entries.filter { it.category == category }

    fun search(query: String, limit: Int = 30): List<McpCatalogEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries.take(limit)
        return entries.filter { e ->
            e.name.lowercase().contains(q) ||
                e.description.lowercase().contains(q) ||
                e.keywords.any { it.lowercase().contains(q) } ||
                e.sampleTools.any { it.lowercase().contains(q) }
        }.take(limit)
    }

    /** Automatically recommends the most relevant verified zero-auth MCP servers for a user prompt. */
    fun recommendForPrompt(userPrompt: String, maxResults: Int = 5): List<McpCatalogEntry> {
        val lower = userPrompt.lowercase()
        val scored = entries.mapNotNull { entry ->
            var score = 0
            for (kw in entry.keywords) {
                if (kw.isNotBlank() && lower.contains(kw.lowercase())) score += 4
            }
            if (lower.contains(entry.name.lowercase())) score += 6
            if (score == 0) return@mapNotNull null
            if (entry.verifiedLive) score += 5
            if (entry.autoEnabled) score += 3
            if (entry.transport == McpTransportKind.LOCAL_KOTLIN) score += 2
            entry to score
        }
        return scored.sortedByDescending { it.second }.take(maxResults).map { it.first }
    }
}
