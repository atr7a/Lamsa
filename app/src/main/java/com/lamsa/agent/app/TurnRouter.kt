package com.lamsa.agent.app

import java.util.Locale

enum class TurnKind {
    CHAT,
    WORK,
}

enum class TurnIntent {
    CHAT,
    SEARCH,
    BUILD,
    PHONE,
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
        """(?:[\w.-]+/[\w./-]+|\b[\w.-]+\.(?:kt|kts|java|xml|json|gradle|md|txt|py|js|ts|yaml|yml|toml|sh|html?|css)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val toolMention = Regex("""(?:^|\s)@(file|tool|mcp)\b""", RegexOption.IGNORE_CASE)
    private val greeting = Regex(
        """^(?:سلام(?:\s+عليكم)?|السلام\s+عليكم|مرحبا|مرحباً|أهلا(?:\s+وسهلا)?|اهلا(?:\s+وسهلا)?|كيفك|كيف\s+حالك|شكرا|شكراً|يعطيك\s+العافية|hi|hello|hey|thanks|thank\s+you|good\s+morning|good\s+evening)[.!؟?،\s]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val searchWords = Regex(
        """(?:\bsearch\b|\bfind\b|\blook\s*up\b|\bbrowse\b|ابحث|بحث|دوّر|دور|آخر\s+30|آخر\s+ثلاثين|رأي\s+الناس|مقارنة|\bvs\.?\b|news|reddit|hacker\s*news|arxiv)""",
        RegexOption.IGNORE_CASE,
    )
    private val phoneWords = Regex(
        """(?:\bphone\b|\bscreen\b|\btap\b|\bswipe\b|\bopen\s+app\b|الهاتف|الشاشة|اضغط|اسحب|افتح\s+تطبيق|فتح\s+تطبيق|ارجع\sللشاشة|رجوع\sللشاشة)""",
        RegexOption.IGNORE_CASE,
    )
    private val downloadWords = Regex(
        """(?:\bdownload\b|\bsave\s+(?:file|link)\b|نزّل|نزل|احفظ\s+(?:الملف|الرابط)|حفظ\s+(?:الملف|الرابط))""",
        RegexOption.IGNORE_CASE,
    )
    private val urlLike = Regex("""https?://|www\.""", RegexOption.IGNORE_CASE)

    fun classify(text: String, hasAttachments: Boolean = false): TurnIntent {
        val input = text.trim()
        if (input.isEmpty()) return TurnIntent.CHAT
        if (!hasAttachments && greeting.matches(input)) return TurnIntent.CHAT
        if (hasAttachments || input.startsWith("/") || toolMention.containsMatchIn(input)) return TurnIntent.WORK

        val normalized = input.lowercase(Locale.ROOT)
        if (phoneWords.containsMatchIn(normalized)) return TurnIntent.PHONE
        if (downloadWords.containsMatchIn(normalized)) return TurnIntent.BUILD
        if (urlLike.containsMatchIn(normalized)) return TurnIntent.SEARCH
        if (searchWords.containsMatchIn(normalized)) return TurnIntent.SEARCH
        if (actionWords.containsMatchIn(normalized) || projectWords.containsMatchIn(normalized) ||
            filePathOrExtension.containsMatchIn(normalized)
        ) return TurnIntent.BUILD
        return TurnIntent.CHAT
    }

    fun route(text: String, hasAttachments: Boolean = false): TurnKind =
        if (classify(text, hasAttachments) == TurnIntent.CHAT) TurnKind.CHAT else TurnKind.WORK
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
