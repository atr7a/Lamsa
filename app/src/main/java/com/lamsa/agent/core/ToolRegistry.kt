package com.lamsa.agent.core

import com.lamsa.agent.app.TurnIntent
import com.lamsa.agent.model.ToolSpec
import kotlinx.serialization.json.JsonObject

/**
 * The agent's tool modules, in the order their tools appear in the model's tool list. That list is part of the
 * prompt and its cache (pinned by ToolSpecsPinTest), so reordering it costs every user a cold cache: add a new
 * module just above the connectors, which change per run anyway. A module that needs the phone itself takes
 * [ToolDeps.context], which is null in unit tests, e.g. `d.context?.let { DeviceInfoModule(BatteryProvider.of(it)) }`.
 */
internal object ToolRegistry {
    private val commonTools = setOf("finish", "show_card", "ask_user", "hand_to_user", "update_plan")
    private val searchTools = setOf(
        "web_search", "websearch", "webfetch", "web_fetch", "code_web_fetch_markdown", "deep_research",
        "last30days", "youtube_inspect", "social_inspect", "browse", "browser", "open_url", "fetch_url",
        "search_conversations", "recall", "session_search", "mem_search", "mem_timeline", "mem_get", "mem_summary",
    )
    private val fileTools = setOf(
        "list_dir", "search_files", "file_info", "mkdir", "move_file", "move_files", "copy_file", "rename_file",
        "trash_files", "read", "list", "glob", "grep", "write", "edit", "apply_patch", "terminal_run",
        "workspace_projects", "workspace_create_project", "workspace_list", "workspace_read", "workspace_write",
        "workspace_search", "git_status", "git_diff", "git_commit", "task_queue_update", "code_glob", "code_grep_ast",
        "code_outline", "code_read", "code_write", "code_edit", "code_apply_patch",
        "download_media", "download_url", "download_file",
    )
    private val phoneTools = setOf(
        "tap", "long_press", "type_text", "scroll", "swipe", "pinch", "rotate", "two_finger_swipe", "press_key",
        "open_app", "open_uri", "list_apps", "screenshot", "wait", "batch", "get_screen", "get_location", "geocode",
        "open_route", "remind_at", "find_contact", "call", "calendar_list", "calendar_add", "next_alarm", "set_alarm",
        "set_timer", "photos_find", "photos_look", "photos_album", "set_wallpaper", "flashlight", "set_volume",
        "media_control", "device_status", "recent_calls", "add_contact", "notifications_recent", "sms_search",
    )

    fun modules(d: ToolDeps): List<ToolModule> {
        val phone = PhoneModule(
            d.phone, d.device, d.confirming, d.runTainted, d.historyTainted,
            asks = d.gate, userAskedCall = d.userAskedCall, userAskedAlarm = d.userAskedAlarm, userAskedTimer = d.userAskedTimer,
        )
        val all = listOfNotNull(
            d.screen,
            FileModule(d.files, d.confirming),
            UserModule(d.gate),
            MemoryModule(d.memory, d.gate) { d.historyTainted || d.runTainted() },
            phone,
            RoutineModule(d.routines),
            ReplyModule { phone.lastLocation },
            MessagingModule(d.messaging, d.gate, d.userFixedSend, d.userAskedDelete),
            PlanModule(),
            ControlsModule(d.phone?.controls),
            PeopleModule(d.phone?.callLog, d.phone?.contactAdder, d.gate, d.userGaveContact),
            d.coding?.let { CodingModule(it, d.confirming) },
            *d.extraModules.toTypedArray(),
            ConnectorModule(d.connectors, d.confirming),
        )
        if (d.turnIntent == TurnIntent.WORK) return all
        if (d.turnIntent == TurnIntent.CHAT) return emptyList()
        return all.mapNotNull { module ->
            val allowed = module.specs.map { it.name }.filter { name -> allows(d.turnIntent, name) }.toSet()
            if (allowed.isEmpty()) null else ScopedToolModule(module, allowed)
        }
    }

    internal fun allows(intent: TurnIntent, name: String): Boolean {
        if (name in commonTools) return true
        return when (intent) {
            TurnIntent.SEARCH -> name in searchTools || name.contains("web_search") || name.contains("webfetch") ||
                name.contains("fetch_url") || name.contains("browse")
            TurnIntent.BUILD -> name in fileTools || name.startsWith("workspace_") || name.startsWith("git_") ||
                name.startsWith("code_") && name !in searchTools
            TurnIntent.PHONE -> name in phoneTools
            TurnIntent.CHAT, TurnIntent.WORK -> true
        }
    }

    private class ScopedToolModule(
        private val delegate: ToolModule,
        private val allowed: Set<String>,
    ) : ToolModule {
        override val specs: List<ToolSpec> get() = delegate.specs.filter { it.name in allowed }
        override val offered: Set<String> get() = delegate.offered.intersect(allowed)
        override val userText: Set<String> get() = delegate.userText
        override fun handles(name: String): Boolean = name in offered
        override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult =
            delegate.run(name, args, context)
    }
}
