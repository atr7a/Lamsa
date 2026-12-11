package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.LiveToolBadgeEvent
import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.chat.StepLog

/**
 * Stage-3 remainder: the live thinking trace becomes a set of domain panes over the REAL tool
 * stream. Classification is name-based against the actual registered tool families (82 specs);
 * a pane with no matching activity shows an honest empty state — green only from real success.
 */
enum class LiveDomain(val titleEn: String) {
    TIMELINE("Timeline"),
    TERMINAL("Terminal"),
    WEB("Browser & search"),
    FILES("Files"),
    MCP("MCP"),
    SKILLS("Skills"),
    ANDROID("Android actions"),
}

object LiveDomains {

    /** All badge events of one tool call, first RUNNING then final — the final one wins. */
    fun finalEvents(badges: List<LiveToolBadgeEvent>): List<LiveToolBadgeEvent> =
        badges
            .groupBy { it.id }
            .map { (_, events) -> events.last() }
            .sortedBy { it.timestampMs }

    /** Which pane a tool call belongs to, or null for run-management calls (finish/ask_user/report). */
    fun classify(toolName: String, source: String): LiveDomain? {
        if (source.startsWith("MCP")) return LiveDomain.MCP
        return when {
            toolName == "terminal_run" || toolName == "shizuku_exec" -> LiveDomain.TERMINAL
            toolName.startsWith("git_") ||
                toolName == "artifact_build_zip" ||
                toolName == "task_queue_update" ||
                toolName.startsWith("workspace_") -> LiveDomain.TERMINAL

            toolName == "web_search" || toolName.startsWith("code_web_") -> LiveDomain.WEB

            toolName == "file_info" || toolName == "list_dir" || toolName == "search_files" ||
                toolName == "mkdir" || toolName.startsWith("copy_") || toolName.startsWith("move_") ||
                toolName == "rename_file" || toolName == "trash_files" -> LiveDomain.FILES

            toolName.contains("skill") -> LiveDomain.SKILLS

            // Everything else (screen actions, phone tools, device controls, memory, routines)
            // is the agent acting on the phone — but run management stays out of every pane.
            toolName in RUN_MANAGEMENT -> null
            else -> LiveDomain.ANDROID
        }
    }

    /** Calls that steer the run itself, not the world: they belong to no domain pane. */
    private val RUN_MANAGEMENT = setOf("finish", "ask_user", "hand_to_user", "report", "show_card", "batch", "wait")

    fun badgesFor(domain: LiveDomain, badges: List<LiveToolBadgeEvent>): List<LiveToolBadgeEvent> =
        finalEvents(badges).filter { classify(it.toolName, it.source) == domain }

    /** The panes to show: Timeline always (the step log lives there), the rest only with real activity. */
    fun visiblePanes(steps: List<StepLog>, badges: List<LiveToolBadgeEvent>): List<LiveDomain> {
        val withActivity = LiveDomain.entries.filter { it != LiveDomain.TIMELINE && badgesFor(it, badges).isNotEmpty() }
        return listOf(LiveDomain.TIMELINE) + withActivity
    }
}
