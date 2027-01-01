package com.lamsa.agent.core

import com.lamsa.agent.i18n.tr
import java.net.URI

enum class RunEventKind {
    REASON,
    SEARCH,
    BROWSE,
    COMMAND,
    FILE,
    MCP,
    MEMORY,
    TASK,
    MEDIA,
    DOWNLOAD,
}

enum class RunEventStatus {
    RUNNING,
    OK,
    FAILED,
}

data class RunEvent(
    val id: String,
    val kind: RunEventKind,
    val title: String,
    val subtitle: String? = null,
    val status: RunEventStatus,
    val output: String? = null,
    val domains: List<String> = emptyList(),
    val links: List<String> = emptyList(),
    val timestampMs: Long,
    val step: Int = 0,
    val phase: String = "",
)

fun runEventKindForTool(toolName: String): RunEventKind {
    val name = toolName.trim().lowercase()
    return when {
        name.startsWith("mcp__") || name.contains("mcp") -> RunEventKind.MCP
        name in setOf("web_search", "deep_research") -> RunEventKind.SEARCH
        name in setOf("youtube_inspect", "social_inspect") -> RunEventKind.MEDIA
        name in setOf("webfetch", "open_uri") -> RunEventKind.BROWSE
        name.startsWith("download_") -> RunEventKind.DOWNLOAD
        name in setOf("run_command", "terminal_run") || name.startsWith("git_") -> RunEventKind.COMMAND
        name in setOf("remember", "forget", "recall") || name.contains("memory") -> RunEventKind.MEMORY
        name in setOf("delegate", "subagent", "delegate_task", "update_plan", "finish", "show_card") -> RunEventKind.TASK
        name.startsWith("workspace_") || name in setOf(
            "read_file", "edit_file", "write_file", "write_folder_summary", "search_workspace",
            "list_workspace_files", "summarize_folder", "find_media_files", "inspect_archive",
            "list_files", "read_file", "search_code", "glob", "grep", "apply_patch",
        ) -> RunEventKind.FILE
        else -> RunEventKind.TASK
    }
}

fun runEventTitle(kind: RunEventKind, toolName: String = ""): String = when (kind) {
    RunEventKind.REASON -> tr("Reasoning", "تفكير")
    RunEventKind.SEARCH -> tr("Web search", "بحث الويب")
    RunEventKind.BROWSE -> tr("Browse page", "تصفح صفحة")
    RunEventKind.COMMAND -> tr("Run command", "تشغيل أمر")
    RunEventKind.FILE -> tr("Workspace file", "ملف المشروع")
    RunEventKind.MCP -> tr("MCP connector", "موصل MCP")
    RunEventKind.MEMORY -> tr("Memory", "الذاكرة")
    RunEventKind.TASK -> if (toolName == "finish") tr("Completed task", "مهمة مكتملة") else tr("Agent task", "مهمة الوكيل")
    RunEventKind.MEDIA -> tr("Inspect public link", "فحص رابط عام")
    RunEventKind.DOWNLOAD -> tr("Direct download", "تنزيل مباشر")
}

fun runEventSubtitle(toolName: String, arguments: Map<String, String> = emptyMap()): String? =
    arguments["path"] ?: arguments["file"] ?: arguments["query"] ?: arguments["url"] ?:
        arguments["regex"] ?: arguments["cmd"] ?: arguments["command"] ?: arguments["project"] ?: toolName

fun runEventLinks(vararg texts: String?): List<String> {
    val regex = Regex("""https?://[^\s\]\[)\"']+""", RegexOption.IGNORE_CASE)
    return texts.filterNotNull().flatMap { text -> regex.findAll(text).map { it.value.trimEnd('.', ',', ';', ':', '!', '?') } }
        .distinct()
}

fun runEventDomains(links: List<String>): List<String> = links.mapNotNull { link ->
    runCatching { URI(link).host }.getOrNull()?.lowercase()
}.distinct()

fun runEventStatus(success: Boolean, output: String): RunEventStatus =
    if (success && output.isNotBlank() && !output.startsWith("ERROR:", ignoreCase = true) &&
        !output.startsWith("BLOCKED:", ignoreCase = true)
    ) RunEventStatus.OK else RunEventStatus.FAILED

data class RunEventGroup(
    val kind: RunEventKind,
    val events: List<RunEvent>,
)

fun normalizeRunEvents(events: List<RunEvent>): List<RunEvent> {
    val positions = LinkedHashMap<String, Int>()
    val normalized = mutableListOf<RunEvent>()
    for (event in events) {
        val existing = positions[event.id]
        if (existing == null) {
            positions[event.id] = normalized.size
            normalized += event
        } else {
            normalized[existing] = event
        }
    }
    return normalized
}

fun groupRunEvents(events: List<RunEvent>): List<RunEventGroup> {
    val groups = mutableListOf<RunEventGroup>()
    for (event in normalizeRunEvents(events)) {
        val last = groups.lastOrNull()
        if (last != null && last.kind == event.kind) {
            groups[groups.lastIndex] = last.copy(events = last.events + event)
        } else {
            groups += RunEventGroup(event.kind, listOf(event))
        }
    }
    return groups
}

fun runEventFailureCount(events: List<RunEvent>): Int =
    normalizeRunEvents(events).count { it.status == RunEventStatus.FAILED }
