package com.lamsa.agent.mcp

import com.lamsa.agent.app.LiveToolBadgeEvent
import com.lamsa.agent.app.ToolBadgeStatus

enum class McpTransportKind {
    LOCAL_KOTLIN,
    REMOTE_HTTP_SSE,
    REMOTE_STREAMABLE_HTTP,
}

enum class McpCatalogCategory(val label: String, val icon: String) {
    LOCAL_BUILTIN("Built-in Lamsa", "📱"),
    DOCS_RESEARCH("Docs & Research", "📚"),
    DEVELOPER("Developer & Git", "🧑‍💻"),
    WEB_BROWSER("Web & Browser", "🌐"),
    FILES_DOCUMENTS("Files & Documents", "🗂️"),
    CLOUD_STORAGE("Cloud & Drive", "☁️"),
    DATA_SCIENCE("Data & APIs", "📊"),
    PRODUCTIVITY("Productivity", "✅"),
    MEDIA_CREATIVE("Media & Audio", "🎬"),
    NETWORK_SYSTEM("Network & System", "🔌"),
}

/**
 * One honest catalog record. A GitHub source URL is a project/repository reference, not a live endpoint.
 * Self-hosted entries intentionally have no endpoint URL and cannot be added until the user hosts them
 * behind an HTTP/SSE MCP endpoint supported by the current Android client.
 */
data class McpCatalogEntry(
    val id: String,
    val name: String,
    val description: String,
    val endpointUrl: String?,
    val transport: McpTransportKind,
    val category: McpCatalogCategory,
    val requiresAuth: Boolean,
    val autoEnabled: Boolean,
    val keywords: List<String>,
    val sampleTools: List<String>,
    val verifiedLive: Boolean = false,
    val icon: String = category.icon,
    val sourceRepository: String? = null,
    val selfHostedOnly: Boolean = false,
) {
    val canConnectFromApp: Boolean
        get() = !selfHostedOnly && transport != McpTransportKind.LOCAL_KOTLIN &&
            transport != McpTransportKind.REMOTE_HTTP_SSE &&
            endpointUrl?.startsWith("https://", ignoreCase = true) == true

    /** Honest per-entry tag: a GitHub source URL is a reference, not a verified live endpoint. */
    val testedLabel: String
        get() = if (verifiedLive) "\u0645\u064f\u062e\u062a\u0628\u0631" else "\u063a\u064a\u0631 \u0645\u064f\u062e\u062a\u0628\u0631"

    /** Returns null for native built-ins and recipes without a running remote endpoint. */
    fun toMcpServer(enabled: Boolean = autoEnabled): McpServer? {
        val url = endpointUrl?.takeIf { canConnectFromApp } ?: return null
        return McpServer(id = id, name = id, url = url, enabled = enabled)
    }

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
 * A curated catalogue, not a fabricated server count.
 * Only first-party native tools are marked verified. Remote endpoints remain unverified until
 * ConnectorsScreen successfully performs tools/list; self-hosted projects are recipes, not connections.
 */
object MassiveMcpCatalog {
    const val TARGET_CATALOG_SIZE = 45

    private val entriesInternal: List<McpCatalogEntry> = listOf(
        // Native Kotlin features already shipped inside Lamsa. These are not remote MCP servers.
        McpCatalogEntry(
            id = "local_open_meteo",
            name = "Open-Meteo Weather",
            description = "On-device integration for live weather forecasts; exposed as a native Lamsa tool.",
            endpointUrl = null, transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.DATA_SCIENCE, requiresAuth = false, autoEnabled = true,
            keywords = listOf("weather", "forecast", "temperature", "rain", "طقس", "حرارة", "مطر"),
            sampleTools = listOf("get_weather"), verifiedLive = true, icon = "🌤️",
        ),
        McpCatalogEntry(
            id = "local_web_fetch",
            name = "Web Fetch & Docs Reader",
            description = "Native Lamsa HTTPS page fetch and readable text extraction.",
            endpointUrl = null, transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.WEB_BROWSER, requiresAuth = false, autoEnabled = true,
            keywords = listOf("fetch", "url", "webpage", "article", "جلب", "صفحة", "رابط"),
            sampleTools = listOf("code_web_fetch_markdown"), verifiedLive = true, icon = "🌍",
        ),
        McpCatalogEntry(
            id = "local_documents",
            name = "Universal Document Studio",
            description = "Native PDF, DOCX, XLSX, CSV, JSON, Markdown, HTML, TXT and ZIP tools.",
            endpointUrl = null, transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.FILES_DOCUMENTS, requiresAuth = false, autoEnabled = true,
            keywords = listOf("pdf", "docx", "xlsx", "csv", "json", "document", "مستند", "ملف"),
            sampleTools = listOf("read_document", "create_document"), verifiedLive = true, icon = "📄",
        ),
        McpCatalogEntry(
            id = "local_dev_workbench",
            name = "Mobile Coding Workbench",
            description = "Native patch, grep, glob, outline, todo and Git tools in the Lamsa workspace.",
            endpointUrl = null, transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = false, autoEnabled = true,
            keywords = listOf("git", "diff", "grep", "glob", "patch", "outline", "code", "كود", "مشروع"),
            sampleTools = listOf("code_patch_edit", "code_grep_ast", "code_glob", "code_outline", "code_todo_tracker", "git_status"),
            verifiedLive = true, icon = "💻",
        ),
        McpCatalogEntry(
            id = "local_videos_player",
            name = "In-Chat Video Player",
            description = "Find gallery videos and discover direct MP4/HLS sources for the chat player.",
            endpointUrl = null, transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.MEDIA_CREATIVE, requiresAuth = false, autoEnabled = true,
            keywords = listOf("video", "stream", "mp4", "m3u8", "movie", "play", "فيديو", "فيلم", "تشغيل"),
            sampleTools = listOf("videos_find", "extract_video_stream"), verifiedLive = true, icon = "🎞️",
        ),
        McpCatalogEntry(
            id = "local_media_downloader",
            name = "Direct Media Downloader",
            description = "Native direct-file downloads; does not imply that yt-dlp is bundled.",
            endpointUrl = null, transport = McpTransportKind.LOCAL_KOTLIN,
            category = McpCatalogCategory.MEDIA_CREATIVE, requiresAuth = false, autoEnabled = true,
            keywords = listOf("download", "mp3", "mp4", "url", "file", "تحميل", "تنزيل"),
            sampleTools = listOf("download_media", "download_url"), verifiedLive = true, icon = "⬇️",
        ),

        // Remote HTTP endpoints from projects/services with an explicit user-triggered connection test.
        McpCatalogEntry(
            id = "remote_composio",
            name = "Composio Universal MCP",
            description = "Connect 250+ apps (Gmail, GitHub, Slack, Google Drive, Calendar, Notion) via one browser OAuth MCP server.",
            endpointUrl = "https://connect.composio.dev/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = true, autoEnabled = false,
            keywords = listOf("composio", "gmail", "github", "slack", "drive", "calendar", "oauth", "apps", "أدوات", "ربط"),
            sampleTools = listOf("COMPOSIO_SEARCH_TOOLS", "COMPOSIO_MULTI_EXECUTE_TOOL"),
            icon = "⚡", sourceRepository = "https://github.com/ComposioHQ/composio",
        ),
        McpCatalogEntry(
            id = "remote_tavily",
            name = "Tavily Search & Extract MCP",
            description = "Hosted web search and deep page extraction MCP endpoint. API token / OAuth verified on connect.",
            endpointUrl = "https://mcp.tavily.com/mcp/",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = true, autoEnabled = false,
            keywords = listOf("tavily", "search", "research", "extract", "crawl", "بحث", "ويب"),
            sampleTools = listOf("tavily-search", "tavily-extract"),
            icon = "🔍", sourceRepository = "https://github.com/tavily-ai/tavily-mcp",
        ),
        McpCatalogEntry(
            id = "remote_firecrawl",
            name = "Firecrawl Web Scraper MCP",
            description = "Hosted crawling and structured Markdown extraction MCP endpoint.",
            endpointUrl = "https://mcp.firecrawl.dev/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.WEB_BROWSER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("firecrawl", "scrape", "crawl", "markdown", "web", "سحب", "كشط"),
            sampleTools = listOf("firecrawl_scrape", "firecrawl_search", "firecrawl_crawl"),
            icon = "🔥", sourceRepository = "https://github.com/mendableai/firecrawl-mcp-server",
        ),
        McpCatalogEntry(
            id = "remote_context7",
            name = "Context7 Documentation",
            description = "Version-aware library documentation and examples. Connection is tested when added.",
            endpointUrl = "https://mcp.context7.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("docs", "documentation", "library", "api", "kotlin", "compose", "react", "sdk"),
            sampleTools = listOf("resolve-library-id", "query-docs"),
            icon = "📘", sourceRepository = "https://github.com/upstash/context7",
        ),
        McpCatalogEntry(
            id = "remote_deepwiki",
            name = "DeepWiki GitHub Explorer",
            description = "Hosted repository documentation and architecture Q&A. Connection must be tested by Lamsa.",
            endpointUrl = "https://mcp.deepwiki.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("deepwiki", "github", "repo", "architecture", "مستودع", "شرح كود"),
            sampleTools = listOf("read_wiki_structure", "ask_question"), icon = "🧭",
        ),
        McpCatalogEntry(
            id = "remote_cloudflare_docs",
            name = "Cloudflare Developer Docs",
            description = "Hosted Cloudflare documentation MCP endpoint. Verify availability when connecting.",
            endpointUrl = "https://docs.mcp.cloudflare.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("cloudflare", "workers", "r2", "tunnel", "cdn", "dns"),
            sampleTools = listOf("search_cloudflare_documentation"), icon = "☁️",
        ),
        McpCatalogEntry(
            id = "remote_semgrep",
            name = "Semgrep Security MCP",
            description = "Hosted security-analysis integration. Availability and exposed tools are verified on connect.",
            endpointUrl = "https://mcp.semgrep.ai/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("security", "semgrep", "sast", "audit", "vulnerability", "أمان", "ثغرة"),
            sampleTools = listOf("semgrep_scan"), icon = "🛡️",
        ),
        McpCatalogEntry(
            id = "remote_github",
            name = "GitHub Official MCP",
            description = "GitHub's official MCP server; authentication and GitHub permissions are required.",
            endpointUrl = "https://api.githubcopilot.com/mcp/",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("github", "issue", "pr", "pull request", "gist", "commit", "release"),
            sampleTools = listOf("search_repositories", "get_file_contents", "list_issues"),
            icon = "🐙", sourceRepository = "https://github.com/github/github-mcp-server",
        ),
        McpCatalogEntry(
            id = "remote_vercel",
            name = "Vercel Official MCP",
            description = "Manage Vercel deployments, domains, build logs and projects via OAuth.",
            endpointUrl = "https://mcp.vercel.com",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("vercel", "deploy", "nextjs", "preview", "logs", "نشر", "سيرفر"),
            sampleTools = listOf("list_projects", "list_deployments", "get_deployment_build_logs"),
            icon = "▲",
        ),
        McpCatalogEntry(
            id = "remote_figma",
            name = "Figma Official MCP",
            description = "Inspect Figma frames, design tokens, components and layout specs directly.",
            endpointUrl = "https://mcp.figma.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("figma", "design", "ui", "ux", "tokens", "تصميم", "فيجما"),
            sampleTools = listOf("get_design_context", "get_variable_defs", "get_screenshot"),
            icon = "🎨",
        ),
        McpCatalogEntry(
            id = "remote_neon",
            name = "Neon Postgres MCP",
            description = "Serverless Postgres branches, SQL queries and schema migrations via OAuth.",
            endpointUrl = "https://mcp.neon.tech/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DATA_SCIENCE, requiresAuth = true, autoEnabled = false,
            keywords = listOf("neon", "postgres", "sql", "database", "branch", "قاعدة بيانات"),
            sampleTools = listOf("list_projects", "run_sql", "describe_table_schema"),
            icon = "🗄️",
        ),
        McpCatalogEntry(
            id = "remote_paypal",
            name = "PayPal Official MCP",
            description = "PayPal orders, invoices and payment links (mutating actions remain confirmation-gated).",
            endpointUrl = "https://mcp.paypal.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = true, autoEnabled = false,
            keywords = listOf("paypal", "payments", "invoices", "orders"),
            sampleTools = listOf("list_invoices", "get_order"),
            icon = "💳",
        ),
        McpCatalogEntry(
            id = "remote_linear",
            name = "Linear Official MCP",
            description = "Linear issue and project integration; login and workspace permissions may be required.",
            endpointUrl = "https://mcp.linear.app/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = true, autoEnabled = false,
            keywords = listOf("linear", "issue", "sprint", "ticket"),
            sampleTools = listOf("list_issues", "create_issue"), icon = "📋",
        ),
        McpCatalogEntry(
            id = "remote_sentry",
            name = "Sentry Official MCP",
            description = "Sentry issue and crash-analysis integration; connect and verify your organization access.",
            endpointUrl = "https://mcp.sentry.dev/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("sentry", "crash", "error", "stacktrace"),
            sampleTools = listOf("list_issues", "get_issue_details"), icon = "🐛",
        ),

        // Official vendor-hosted remote MCP endpoints. OAuth/account authorization is completed by the user.
        McpCatalogEntry(
            id = "remote_notion",
            name = "Notion Official MCP",
            description = "Search and manage pages and databases in the user's authorized Notion workspace.",
            endpointUrl = "https://mcp.notion.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = true, autoEnabled = false,
            keywords = listOf("notion", "pages", "database", "workspace", "notes"),
            sampleTools = listOf("search", "fetch", "create_page", "update_page"), icon = "📝",
        ),
        McpCatalogEntry(
            id = "remote_supabase",
            name = "Supabase Official MCP",
            description = "Project-scoped Supabase tools for database, migrations and project inspection; review access carefully.",
            endpointUrl = "https://mcp.supabase.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DATA_SCIENCE, requiresAuth = true, autoEnabled = false,
            keywords = listOf("supabase", "postgres", "database", "sql", "migrations", "edge functions"),
            sampleTools = listOf("list_projects", "list_tables", "execute_sql"), icon = "🟩",
        ),
        McpCatalogEntry(
            id = "remote_stripe",
            name = "Stripe Official MCP",
            description = "Stripe account and billing operations. Mutating financial actions must remain confirmation-gated.",
            endpointUrl = "https://mcp.stripe.com",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = true, autoEnabled = false,
            keywords = listOf("stripe", "billing", "payments", "customers", "invoices"),
            sampleTools = listOf("search_customers", "list_invoices"), icon = "💳",
        ),
        McpCatalogEntry(
            id = "remote_atlassian",
            name = "Atlassian Rovo MCP",
            description = "Jira and Confluence workspace integration with the permissions granted during OAuth.",
            endpointUrl = "https://mcp.atlassian.com/v2/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = true, autoEnabled = false,
            keywords = listOf("atlassian", "jira", "confluence", "tickets", "documentation"),
            sampleTools = listOf("search", "get_issue", "create_issue"), icon = "🟦",
        ),
        McpCatalogEntry(
            id = "remote_cloudflare",
            name = "Cloudflare Official MCP",
            description = "Cloudflare account and developer platform integration. API token scopes determine access.",
            endpointUrl = "https://mcp.cloudflare.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.NETWORK_SYSTEM, requiresAuth = true, autoEnabled = false,
            keywords = listOf("cloudflare", "workers", "dns", "r2", "kv", "d1", "cdn"),
            sampleTools = listOf("search", "list_workers", "query_analytics"), icon = "☁️",
        ),

        // Additional hosted documentation/search endpoints. These are candidates, not pre-verified connections;
        // Lamsa must complete initialize + tools/list before showing a connected state.
        McpCatalogEntry(
            id = "remote_exa_search",
            name = "Exa Search MCP",
            description = "Semantic web search and page retrieval. Exa credentials may be required by the service.",
            endpointUrl = "https://mcp.exa.ai/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = true, autoEnabled = false,
            keywords = listOf("exa", "web search", "deep search", "research", "بحث", "بحث عميق"),
            sampleTools = listOf("web_search_exa", "web_fetch_exa"), icon = "🔎",
        ),
        McpCatalogEntry(
            id = "remote_microsoft_learn",
            name = "Microsoft Learn MCP",
            description = "Search and fetch Microsoft Learn documentation. Connection is verified by Lamsa on add.",
            endpointUrl = "https://learn.microsoft.com/api/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("microsoft", "learn", "azure", "dotnet", "windows", "documentation"),
            sampleTools = listOf("microsoft_docs_search", "microsoft_code_sample_search", "microsoft_docs_fetch"), icon = "🪟",
        ),
        McpCatalogEntry(
            id = "remote_aws_knowledge",
            name = "AWS Knowledge MCP",
            description = "Search AWS technical documentation and regional service information. Verify on connect.",
            endpointUrl = "https://knowledge-mcp.global.api.aws",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("aws", "amazon web services", "cloud", "regions", "architecture"),
            sampleTools = listOf("aws___search_documentation", "aws___read_documentation", "aws___list_regions"), icon = "☁️",
        ),
        McpCatalogEntry(
            id = "remote_svelte_docs",
            name = "Svelte Documentation MCP",
            description = "Search Svelte documentation and code examples. Connection is verified by Lamsa on add.",
            endpointUrl = "https://mcp.svelte.dev/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("svelte", "frontend", "javascript", "typescript", "ui"),
            sampleTools = listOf("get-documentation", "list-sections", "svelte-autofixer"), icon = "🧡",
        ),
        McpCatalogEntry(
            id = "remote_astro_docs",
            name = "Astro Documentation MCP",
            description = "Search official Astro documentation. Connection is verified by Lamsa on add.",
            endpointUrl = "https://mcp.docs.astro.build/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("astro", "web", "frontend", "static site", "documentation"),
            sampleTools = listOf("search_astro_docs"), icon = "🚀",
        ),

        McpCatalogEntry(
            id = "remote_claude_academy",
            name = "Claude Academy",
            description = "Official Anthropic public learning MCP. Four read-only tools search, list, fetch and show courses, tutorials and use cases; no sign-in required.",
            endpointUrl = "https://academy.claude.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("claude", "anthropic", "academy", "courses", "tutorials", "learning"),
            sampleTools = listOf("search_academy", "list_content", "get_content", "show_content"),
            icon = "🎓",
        ),
        McpCatalogEntry(
            id = "remote_openai_docs",
            name = "OpenAI Developer Docs",
            description = "Official OpenAI documentation MCP. Read-only documentation search; no API key required for the public docs endpoint.",
            endpointUrl = "https://developers.openai.com/mcp",
            transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DOCS_RESEARCH, requiresAuth = false, autoEnabled = false,
            keywords = listOf("openai", "api", "responses", "agents", "models", "documentation"),
            sampleTools = listOf("search_openai_docs"),
            icon = "🤖",
        ),

        // Open-source reference servers / community implementations. The Android client cannot launch stdio.
        McpCatalogEntry(
            id = "host_postgres",
            name = "PostgreSQL MCP",
            description = "Read-only schema inspection and SQL queries. Host behind Streamable HTTP.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DATA_SCIENCE, requiresAuth = true, autoEnabled = false,
            keywords = listOf("postgres", "postgresql", "sql", "database", "query"),
            sampleTools = listOf("query"),
            sourceRepository = "https://github.com/modelcontextprotocol/servers-archived/tree/main/src/postgres",
            selfHostedOnly = true, icon = "🐘",
        ),
        McpCatalogEntry(
            id = "host_docker",
            name = "Docker MCP",
            description = "Manage containers, images, compose stacks and logs via a hosted HTTP bridge.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("docker", "container", "compose", "logs", "devops"),
            sampleTools = listOf("list_containers", "get_container_logs"),
            sourceRepository = "https://github.com/docker/mcp-servers",
            selfHostedOnly = true, icon = "🐳",
        ),
        McpCatalogEntry(
            id = "host_slack",
            name = "Slack MCP",
            description = "Read channels, search threads and post messages (confirmation-gated). Host via HTTP.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = true, autoEnabled = false,
            keywords = listOf("slack", "chat", "channels", "messages", "team"),
            sampleTools = listOf("slack_list_channels", "slack_post_message"),
            sourceRepository = "https://github.com/modelcontextprotocol/servers-archived/tree/main/src/slack",
            selfHostedOnly = true, icon = "💬",
        ),
        McpCatalogEntry(
            id = "host_firebase",
            name = "Firebase MCP",
            description = "Inspect Firestore, Auth, Crashlytics and Hosting. Host via Streamable HTTP.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("firebase", "firestore", "auth", "android", "crashlytics"),
            sampleTools = listOf("firestore_get_documents", "auth_get_users"),
            sourceRepository = "https://github.com/firebase/firebase-tools",
            selfHostedOnly = true, icon = "🔥",
        ),
        McpCatalogEntry(
            id = "host_filesystem",
            name = "Filesystem MCP",
            description = "Scoped file operations. Host it as Streamable HTTP before connecting from Android.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.FILES_DOCUMENTS, requiresAuth = false, autoEnabled = false,
            keywords = listOf("filesystem", "files", "read", "write", "directory"),
            sampleTools = listOf("read_file", "list_directory"), sourceRepository = "https://github.com/modelcontextprotocol/servers/tree/main/src/filesystem",
            selfHostedOnly = true, icon = "📁",
        ),
        McpCatalogEntry(
            id = "host_git",
            name = "Git MCP",
            description = "Repository status, history and diffs. Host as Streamable HTTP; bind only approved repositories.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.DEVELOPER, requiresAuth = false, autoEnabled = false,
            keywords = listOf("git", "repository", "commit", "diff", "branch"),
            sampleTools = listOf("git_status", "git_log", "git_diff"), sourceRepository = "https://github.com/modelcontextprotocol/servers/tree/main/src/git",
            selfHostedOnly = true, icon = "🌿",
        ),
        McpCatalogEntry(
            id = "host_memory",
            name = "Knowledge Graph Memory MCP",
            description = "Persistent entity and relationship memory. Host privately and define retention before use.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = false, autoEnabled = false,
            keywords = listOf("memory", "knowledge graph", "entities", "relationships", "ذاكرة"),
            sampleTools = listOf("create_entities", "search_nodes", "open_nodes"), sourceRepository = "https://github.com/modelcontextprotocol/servers/tree/main/src/memory",
            selfHostedOnly = true, icon = "🧠",
        ),
        McpCatalogEntry(
            id = "host_fetch",
            name = "Fetch MCP",
            description = "Fetches and converts web pages to model-friendly text. Host behind an HTTP transport.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.WEB_BROWSER, requiresAuth = false, autoEnabled = false,
            keywords = listOf("fetch", "web", "url", "html", "page"),
            sampleTools = listOf("fetch"), sourceRepository = "https://github.com/modelcontextprotocol/servers/tree/main/src/fetch",
            selfHostedOnly = true, icon = "🕸️",
        ),
        McpCatalogEntry(
            id = "host_sequential_thinking",
            name = "Sequential Thinking MCP",
            description = "Structured task decomposition tool. It is a server recipe, not an exposed model reasoning trace.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = false, autoEnabled = false,
            keywords = listOf("sequential", "thinking", "planning", "steps", "خطة"),
            sampleTools = listOf("sequentialthinking"), sourceRepository = "https://github.com/modelcontextprotocol/servers/tree/main/src/sequentialthinking",
            selfHostedOnly = true, icon = "🧩",
        ),
        McpCatalogEntry(
            id = "host_time",
            name = "Time MCP",
            description = "Time-zone and time conversion utilities. Host as Streamable HTTP to use from Android.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.PRODUCTIVITY, requiresAuth = false, autoEnabled = false,
            keywords = listOf("time", "timezone", "date", "clock", "وقت"),
            sampleTools = listOf("get_current_time", "convert_time"), sourceRepository = "https://github.com/modelcontextprotocol/servers/tree/main/src/time",
            selfHostedOnly = true, icon = "🕒",
        ),
        McpCatalogEntry(
            id = "host_playwright",
            name = "Microsoft Playwright MCP",
            description = "Browser automation and page interaction. Runs as a server; host it remotely before Android can connect.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.WEB_BROWSER, requiresAuth = false, autoEnabled = false,
            keywords = listOf("playwright", "browser", "automation", "click", "web"),
            sampleTools = listOf("browser_navigate", "browser_click", "browser_snapshot"),
            sourceRepository = "https://github.com/microsoft/playwright-mcp", selfHostedOnly = true, icon = "🎭",
        ),
        McpCatalogEntry(
            id = "host_youtube_transcript",
            name = "YouTube Transcript MCP",
            description = "Extracts video captions/transcripts where available; it does not download or bypass DRM.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.MEDIA_CREATIVE, requiresAuth = false, autoEnabled = false,
            keywords = listOf("youtube", "transcript", "captions", "subtitle", "ترجمة", "يوتيوب"),
            sampleTools = listOf("get_transcript"), sourceRepository = "https://github.com/kimtaeyoon83/mcp-server-youtube-transcript",
            selfHostedOnly = true, icon = "▶️",
        ),
        McpCatalogEntry(
            id = "host_brave_search",
            name = "Brave Search MCP",
            description = "Web search server. Self-hosting requires a Brave Search API key and outbound network access.",
            endpointUrl = null, transport = McpTransportKind.REMOTE_STREAMABLE_HTTP,
            category = McpCatalogCategory.WEB_BROWSER, requiresAuth = true, autoEnabled = false,
            keywords = listOf("brave", "search", "web search", "internet", "بحث"),
            sampleTools = listOf("brave_web_search", "brave_local_search"),
            sourceRepository = "https://github.com/brave/brave-search-mcp-server", selfHostedOnly = true, icon = "🦁",
        ),
    )

    val entries: List<McpCatalogEntry> get() = entriesInternal

    fun verifiedEntries(): List<McpCatalogEntry> = entries.filter { it.verifiedLive }

    fun totalCount(): Int = entries.size

    /**
     * Stage-5 honesty rule: only live-verified, app-connectable entries may be offered to the model.
     * Unverified entries stay listed in the UI with their [McpCatalogEntry.testedLabel] tag, and
     * never become a tool call the agent can make before ConnectorsScreen verified tools/list.
     */
    fun offerableToModel(): List<McpCatalogEntry> =
        entries.filter { it.verifiedLive && it.canConnectFromApp }

    fun autoEnabledEntries(): List<McpCatalogEntry> = entries.filter { it.autoEnabled }

    /**
     * Built-in native Kotlin modules. These run locally on-device with no remote MCP handshake
     * required and are the only entries with `autoEnabled = true` and `verifiedLive = true`.
     */
    fun builtInLocalEntries(): List<McpCatalogEntry> =
        entries.filter { it.transport == McpTransportKind.LOCAL_KOTLIN }

    /**
     * Honest remote Streamable HTTP MCP catalog entries. All start with `autoEnabled = false` and
     * `verifiedLive = false` and are never offered to the model until a live `tools/list` probe
     * succeeds in ConnectorsScreen.
     */
    fun connectableRemoteEntries(): List<McpCatalogEntry> =
        entries.filter {
            it.canConnectFromApp &&
                !it.selfHostedOnly &&
                it.transport == McpTransportKind.REMOTE_STREAMABLE_HTTP
        }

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
            if (entry.selfHostedOnly) score -= 2
            entry to score
        }
        return scored.sortedByDescending { it.second }.take(maxResults).map { it.first }
    }
}
