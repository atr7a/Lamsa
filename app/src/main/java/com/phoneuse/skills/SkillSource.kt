package com.phoneuse.skills

import java.net.URI

/** Turns a GitHub link to a SKILL.md (or its folder) into the raw file address; null for anything else. */
object SkillSource {
    fun rawUrl(link: String): String? {
        val uri = runCatching { URI(link.trim()) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.userInfo != null || uri.port != -1) return null
        val parts = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." || it.contains("%2e", ignoreCase = true) }) return null
        return when (uri.host?.lowercase()) {
            "raw.githubusercontent.com" ->
                if (parts.size >= 4 && parts.last() == "SKILL.md") raw(parts) else null
            "github.com" -> {
                if (parts.size < 4 || parts[2] !in setOf("blob", "tree")) return null
                val path = parts.drop(3).let { if (parts[2] == "tree") it + "SKILL.md" else it }
                if (path.size < 2 || path.last() != "SKILL.md") null else raw(parts.take(2) + path)
            }
            else -> null
        }
    }

    private fun raw(parts: List<String>) = "https://raw.githubusercontent.com/" + parts.joinToString("/")
}
