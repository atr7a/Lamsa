package com.lamsa.agent.ui.cards

object YoutubeUrlParser {
    fun embedUrl(raw: String): String? {
        val source = raw.trim()
        if (!source.startsWith("https://", ignoreCase = true)) return null
        val location = source.substring(8).substringBefore('#')
        val authority = location.substringBefore('/').substringBefore('?')
        val host = authority.lowercase().removePrefix("www.").removePrefix("m.")
        val pathAndQuery = location.substring(authority.length)
        val path = pathAndQuery.substringBefore('?').ifBlank { "/" }
        val query = pathAndQuery.substringAfter('?', "").substringBefore('#')
        val id = when {
            host == "youtu.be" -> path.trim('/').takeIf { it.isNotBlank() && "/" !in it }
            host == "youtube.com" && path == "/watch" ->
                query.split('&')
                    .map { it.split('=', limit = 2) }
                    .firstOrNull { it.firstOrNull() == "v" }
                    ?.getOrNull(1)
            else -> null
        }?.takeIf { id ->
            id.length == 11 && id.all { it.isLetterOrDigit() || it == '_' || it == '-' }
        } ?: return null
        return "https://www.youtube-nocookie.com/embed/$id?playsinline=1"
    }
}
