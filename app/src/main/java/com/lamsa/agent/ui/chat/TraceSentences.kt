package com.lamsa.agent.ui.chat

import com.lamsa.agent.app.ToolBadgeStatus
import com.lamsa.agent.app.TraceBeat
import com.lamsa.agent.i18n.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

/** What the timeline says about a call: a plain sentence, never the tool's name or a raw command. */
internal fun traceSentence(call: TraceBeat.Call): String {
    val name = call.tool.substringAfterLast("__").replace('-', '_').lowercase(Locale.ROOT)
    fun s(en: String, ar: String) = tr(en, ar)
    return when {
        name in setOf("web_search", "websearch", "deep_research", "last30days", "drive_search", "search_conversations") -> s("Searched", "بحثت")
        name in setOf("code_web_fetch_markdown", "webfetch", "web_fetch", "browse", "browser") -> s("Read a web page", "قرأت صفحة")
        name in setOf("search_files", "search_code", "code_grep_ast", "code_glob", "workspace_search", "grep", "glob") -> s("Searched the files", "بحثت في الملفات")
        name in setOf("read_file", "workspace_read", "read_document", "code_outline", "gdrive_read_file", "read") -> s("Read a file", "قرأت ملفاً")
        name in setOf("list_dir", "list_files", "workspace_list", "gdrive_list_files", "file_tree", "list") -> s("Looked through the files", "تصفحت الملفات")
        name in setOf("workspace_write", "code_patch_edit", "create_document", "gdrive_write_file", "write", "edit", "apply_patch") -> s("Edited a file", "عدّلت ملفاً")
        name in setOf("mem_search", "mem_timeline", "mem_get", "mem_summary", "session_search") -> s("Checked project memory", "راجعت ذاكرة المشروع")
        name in setOf("download_media", "download_url", "download_file") -> s("Downloaded a file", "نزّلت ملفاً")
        name in setOf("terminal_run", "run_command", "terminal_session_send") -> s("Ran a command", "نفّذت أمراً")
        name in setOf("get_screen", "screenshot") -> s("Looked at the screen", "نظرت إلى الشاشة")
        name in setOf("tap", "long_press") -> s("Tapped the screen", "ضغطت على الشاشة")
        name in setOf("scroll", "swipe") -> s("Scrolled", "مررت في الشاشة")
        name == "type_text" -> s("Typed text", "كتبت نصاً")
        name in setOf("open_app", "open_uri") -> s("Opened", "فتحت")
        name == "git_commit" -> s("Saved the changes", "حفظت التغييرات")
        name.startsWith("git_") -> s("Reviewed the changes", "راجعت التغييرات")
        name == "update_plan" -> s("Updated the plan", "حدّثت الخطة")
        name == "remember" -> s("Saved to memory", "حفظت في الذاكرة")
        name == "recall" -> s("Checked memory", "راجعت الذاكرة")
        name == "skill_load" -> s("Read a skill", "قرأت مهارة")
        name == "skill_install" -> s("Installed a skill", "ثبّتّ مهارة")
        name == "mcp_connect" -> s("Connected a server", "ربطت خادماً")
        name == "gmail_search" -> s("Searched the mail", "بحثت في البريد")
        name == "gmail_send" -> s("Sent an email", "أرسلت بريداً")
        name == "gmail_draft" -> s("Drafted an email", "جهّزت مسودة بريد")
        name.startsWith("calendar_") -> s("Checked the calendar", "راجعت التقويم")
        name == "finish" -> s("Finished", "أنهيت المهمة")
        name == "ask_user" -> s("Asked you", "سألتك")
        call.tool.startsWith("mcp__") -> {
            val server = call.tool.split("__").getOrElse(1) { "" }.replaceFirstChar { it.uppercase() }
            s("Used $server", "استخدمت $server")
        }
        else -> toolActivityLabel(call.tool)
    }
}

/** The one detail worth a second line: what was searched, which page, which file, which app. */
internal fun traceDetail(call: TraceBeat.Call): String? {
    if (call.status in setOf(ToolBadgeStatus.FAILED, ToolBadgeStatus.BLOCKED, ToolBadgeStatus.CANCELLED, ToolBadgeStatus.DECLINED)) {
        val why = call.detailRef?.stderr?.lineSequence()?.firstOrNull { it.isNotBlank() }
        return why?.removePrefix("ERROR:")?.trim()?.take(90) ?: tr("It did not work", "لم تنجح الخطوة")
    }
    val args = runCatching { Json.parseToJsonElement(call.args) as? JsonObject }.getOrNull() ?: return null
    val value = listOf("query", "url", "uri", "path", "file_path", "name", "app", "package", "package_name", "title")
        .firstNotNullOfOrNull { key -> (args[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } }
        ?: return null
    return value.replace('\n', ' ').removePrefix("https://").removePrefix("www.").take(70)
}

/** The collapsed line of a finished run: the first two things done, then how many more. */
internal fun traceSummary(calls: List<TraceBeat.Call>): String? {
    val shown = calls.filterNot { it.tool == "finish" || it.tool == "update_plan" }
    if (shown.isEmpty()) return null
    val kinds = shown.map { traceSentence(it) }.distinct()
    val head = kinds.take(2).joinToString(tr(", ", "، "))
    val more = shown.size - kinds.take(2).size
    return if (more <= 0) head else head + tr(" and $more more", " و$more غيرها")
}
