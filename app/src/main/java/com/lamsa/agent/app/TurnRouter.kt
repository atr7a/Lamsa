package com.lamsa.agent.app

import java.util.Locale

enum class TurnKind {
    CHAT,
    WORK,
}

object TurnRouter {
    private val actionWords = Regex(
        """(?<![\p{L}\p{N}_])(?:نفّذ|نفذ|ابحث|ابنِ|ابني|عدّل|عدل|أنشئ|انشئ|افتح|شغّل|شغل|احذف|ثبّت|ثبت|اربط|أضف|اضف|connect|add|نزّل|نزل|حلّل|حلل|اكتب|اقرأ|رتّب|رتب|build|search|find|edit|modify|create|install|run|execute|open|delete|write|read|fix|debug|deploy)(?![\p{L}\p{N}_])""",
        RegexOption.IGNORE_CASE,
    )
    private val projectWords = Regex(
        """(?:\bfile\b|\bfolder\b|\bproject\b|\brepo(?:sitory)?\b|\bworkspace\b|\bbuild\b|\bsource\b|ملف|مجلد|مشروع|مستودع|كود|شفرة|مسار|فرع|بناء)""",
        RegexOption.IGNORE_CASE,
    )
    private val filePathOrExtension = Regex(
        """(?:[\w.-]+/[\w./-]+|\b[\w.-]+\.(?:kt|kts|java|xml|json|gradle|md|txt|py|js|ts|yaml|yml|toml|sh)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val toolMention = Regex("""(?:^|\s)@(file|tool|mcp)\b""", RegexOption.IGNORE_CASE)
    private val greeting = Regex(
        """^(?:سلام(?:\s+عليكم)?|السلام\s+عليكم|مرحبا|مرحباً|أهلا(?:\s+وسهلا)?|اهلا(?:\s+وسهلا)?|كيفك|كيف\s+حالك|شكرا|شكراً|يعطيك\s+العافية|hi|hello|hey|thanks|thank\s+you|good\s+morning|good\s+evening)[.!؟?،\s]*$""",
        RegexOption.IGNORE_CASE,
    )

    fun route(text: String, hasAttachments: Boolean = false): TurnKind {
        val input = text.trim()
        if (hasAttachments || input.startsWith("/") || toolMention.containsMatchIn(input)) return TurnKind.WORK
        if (input.isEmpty()) return TurnKind.CHAT

        val normalized = input.lowercase(Locale.ROOT)
        if (actionWords.containsMatchIn(normalized) ||
            projectWords.containsMatchIn(normalized) ||
            filePathOrExtension.containsMatchIn(normalized)
        ) {
            return TurnKind.WORK
        }
        if (greeting.matches(input)) return TurnKind.CHAT

        // A short conversational question is still CHAT; a greeting followed by a request is not.
        return if (input.length <= 40) TurnKind.CHAT else TurnKind.WORK
    }
}

/** Monotonic generation ids let every asynchronous event reject work from an interrupted turn. */
class RunGeneration {
    private val sequence = java.util.concurrent.atomic.AtomicLong(0L)
    private val current = java.util.concurrent.atomic.AtomicLong(0L)

    @Synchronized
    fun begin(): Long = sequence.incrementAndGet().also(current::set)

    @Synchronized
    fun isCurrent(runId: Long): Boolean = runId != 0L && current.get() == runId

    @Synchronized
    fun dispatch(runId: Long, update: () -> Unit): Boolean {
        if (!isCurrent(runId)) return false
        update()
        return true
    }

    @Synchronized
    fun invalidate(runId: Long): Boolean {
        if (current.get() != runId) return false
        current.set(0L)
        return true
    }
}
