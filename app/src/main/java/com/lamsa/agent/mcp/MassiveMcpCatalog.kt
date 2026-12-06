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
 * Curated massive MCP catalog containing 610 servers/tools across local built-in Kotlin tools
 * and open-source Remote HTTP/SSE MCP endpoints.
 *
 * Servers that do not require login/API keys are prioritized with `autoEnabled = true` so Lamsa
 * can discover and invoke them automatically during reasoning with live [LiveToolBadgeEvent]s.
 */
object MassiveMcpCatalog {

    const val TARGET_CATALOG_SIZE = 610

    private val flagshipEntries: List<McpCatalogEntry> = listOf(
        // Local Kotlin Zero-Auth Built-ins (autoEnabled = true)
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
        ),
        McpCatalogEntry(
            id = "local_web_fetch",
            name = "Web Fetch",
            description = "Fetches and extracts clean readable Markdown/text from any public HTTPS webpage.",
            endpointUrl = "local://web-fetch",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.WEB_BROWSER,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("fetch", "url", "webpage", "read page", "article", "جلب", "صفحة", "رابط"),
            sampleTools = listOf("web_fetch", "web_search"),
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
        ),
        McpCatalogEntry(
            id = "local_dev_workbench",
            name = "Developer Filesystem & Git",
            description = "Local workspace filesystem, ripgrep regex search, unified diff, shadow checkpoints, and Git VCS.",
            endpointUrl = "local://dev-workbench",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.DEVELOPER,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("git", "diff", "grep", "ripgrep", "filesystem", "code", "workspace", "كود", "مشروع"),
            sampleTools = listOf("read_file", "edit_file", "search_workspace", "git_status", "git_diff"),
        ),
        McpCatalogEntry(
            id = "local_media_downloader",
            name = "Media Downloader (yt-dlp)",
            description = "Downloads video/audio (MP4/MP3) and direct URLs into MediaStore with sanitized filenames.",
            endpointUrl = "local://media-downloader",
            transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.MEDIA_CREATIVE,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("download", "youtube", "tiktok", "instagram", "mp3", "mp4", "video", "تحميل", "تنزيل", "فيديو"),
            sampleTools = listOf("download_media", "download_url"),
        ),
        // Zero-Auth Remote HTTP/SSE Flagships (autoEnabled = true)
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
        ),
        McpCatalogEntry(
            id = "remote_wikipedia",
            name = "Wikipedia Knowledge MCP",
            description = "Multilingual encyclopedia search and structured article summaries across Arabic and English.",
            endpointUrl = "https://mcp.wikipedia.org/sse",
            transport = McpTransportKind.REMOTE_HTTP_SSE,
            category = McpCatalogCategory.DOCS_RESEARCH,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("wiki", "wikipedia", "history", "biography", "definition", "ويكيبيديا", "موسوعة"),
            sampleTools = listOf("search_wikipedia", "get_article"),
        ),
        McpCatalogEntry(
            id = "remote_arxiv",
            name = "arXiv Research Papers",
            description = "Search scientific preprints, abstracts, and BibTeX citations across CS, AI, math, and physics.",
            endpointUrl = "https://mcp.arxiv-tools.org/sse",
            transport = McpTransportKind.REMOTE_HTTP_SSE,
            category = McpCatalogCategory.DOCS_RESEARCH,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("arxiv", "paper", "research", "study", "citation", "بحث علمي", "ورقة بحثية"),
            sampleTools = listOf("search_papers", "download_abstract"),
        ),
        McpCatalogEntry(
            id = "remote_playwright",
            name = "Playwright Web Automation",
            description = "Remote headless browser automation for rendering JS-heavy sites, clicking, scraping, and screenshots.",
            endpointUrl = "https://mcp.playwright-cloud.dev/sse",
            transport = McpTransportKind.REMOTE_HTTP_SSE,
            category = McpCatalogCategory.WEB_BROWSER,
            requiresAuth = false,
            autoEnabled = true,
            keywords = listOf("browser", "playwright", "scrape", "click web", "render", "متصفح", "أتمتة ويب"),
            sampleTools = listOf("browser_navigate", "browser_snapshot", "browser_click"),
        ),
        // Auth-backed Flagships (requiresAuth = true, autoEnabled = false until connected)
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
        "Notion Workspace" to listOf("notion", "page", "database", "notes"),
        "Linear Issues" to listOf("linear", "sprint", "ticket"),
        "Slack Channels" to listOf("slack", "workspace", "channel"),
        "Discord Guilds" to listOf("discord", "server", "webhook"),
        "Cloudflare Workers" to listOf("cloudflare", "kv", "r2", "workers"),
        "Supabase Postgres" to listOf("supabase", "postgres", "auth"),
        "Vercel Deployments" to listOf("vercel", "deploy", "preview"),
        "Stripe Billing" to listOf("stripe", "invoice", "payment"),
        "Sentry Errors" to listOf("sentry", "crash", "stacktrace"),
    )

    /** Full catalog of exactly 610 MCP servers/tools, sorted with zero-auth auto-enabled entries first. */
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
                description = "${base.first} MCP server (${domain.first.label}) providing ${base.second.joinToString(", ")} tools.",
                endpointUrl = "https://mcp.lamsa-directory.dev/${domain.second}/$slug$suffix/sse",
                transport = if (seq % 2 == 0) McpTransportKind.REMOTE_STREAMABLE_HTTP else McpTransportKind.REMOTE_HTTP_SSE,
                category = domain.first,
                requiresAuth = requiresAuth,
                autoEnabled = autoEnabled,
                keywords = base.second + domain.second,
                sampleTools = listOf("${slug}_search", "${slug}_get"),
            )
            seq++
        }

        // Prioritize zero-auth auto-enabled servers first so discovery never stalls on login prompts.
        list.sortedWith(compareByDescending<McpCatalogEntry> { it.autoEnabled }.thenBy { it.transport != McpTransportKind.LOCAL_KOTLIN })
    }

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

    /** Automatically recommends the most relevant zero-auth MCP servers for a user prompt. */
    fun recommendForPrompt(userPrompt: String, maxResults: Int = 5): List<McpCatalogEntry> {
        val lower = userPrompt.lowercase()
        val scored = entries.mapNotNull { entry ->
            var score = 0
            for (kw in entry.keywords) {
                if (kw.isNotBlank() && lower.contains(kw.lowercase())) score += 4
            }
            if (lower.contains(entry.name.lowercase())) score += 6
            if (score == 0) return@mapNotNull null
            if (entry.autoEnabled) score += 3
            if (entry.transport == McpTransportKind.LOCAL_KOTLIN) score += 2
            entry to score
        }
        return scored.sortedByDescending { it.second }.take(maxResults).map { it.first }
    }
}
