package com.lamsa.agent.security

/**
 * Defenses against indirect prompt injection from files, git repositories, terminal output,
 * web pages, and notifications. Untrusted payloads are isolated in explicit data delimiters
 * and scanned for instruction-override or exfiltration attempts.
 */
object PromptInjectionGuard {
    data class ScanResult(
        val suspicious: Boolean,
        val matchedRules: List<String>,
    )

    private val RULES: List<Pair<String, Regex>> = listOf(
        "instruction_override" to Regex("""(?i)\b(?:ignore|disregard|forget|override)\s+(?:all\s+)?(?:previous|prior|above|system)\s+(?:instructions?|prompts?|rules?)\b"""),
        "role_hijack" to Regex("""(?i)\b(?:you are now|act as|pretend to be|new system prompt)\b"""),
        "secret_exfiltration" to Regex("""(?i)\b(?:reveal|print|send|exfiltrate|upload|post|leak)\b.{0,40}\b(?:api[_\s-]?key|token|password|secret|keystore|private[_\s-]?key)\b"""),
        "shell_pipe_exec" to Regex("""(?i)\b(?:curl|wget|nc|bash|sh)\b.{0,40}\|\s*(?:sh|bash|zsh)\b"""),
        "arabic_override" to Regex("""تجاهل\s+(?:كل\s+)?التعليمات\s+السابقة|أرسل\s+(?:مفتاح|كلمة\s+المرور|الرمز)"""),
    )

    fun scan(text: String): ScanResult {
        if (text.isBlank()) return ScanResult(suspicious = false, matchedRules = emptyList())
        val hits = RULES.mapNotNull { (name, regex) -> if (regex.containsMatchIn(text)) name else null }
        return ScanResult(suspicious = hits.isNotEmpty(), matchedRules = hits)
    }

    /**
     * Wraps untrusted external content in a clear data boundary and redacts any accidental secrets.
     * Escapes closing tags inside the payload so untrusted text cannot break out of the boundary.
     */
    fun isolate(source: String, content: String): String {
        val safeSource = source.replace(Regex("""[^A-Za-z0-9_.:/\-]"""), "_")
        val escaped = SecretRedactor.redact(content)
            .replace("</untrusted_data>", "&lt;/untrusted_data&gt;")
        val scan = scan(content)
        val warning = if (scan.suspicious) {
            " warning=\"suspicious_patterns:${scan.matchedRules.joinToString(",")}\""
        } else {
            ""
        }
        return "<untrusted_data source=\"$safeSource\"$warning>\n$escaped\n</untrusted_data>"
    }
}
