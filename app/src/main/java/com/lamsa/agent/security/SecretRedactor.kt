package com.lamsa.agent.security

/**
 * Redacts API keys, tokens, credentials in URLs, and private keys from logs, terminal output,
 * exports, and model-bound diagnostics so secrets never leak to disk or remote providers.
 */
object SecretRedactor {
    private val PATTERNS: List<Pair<Regex, String>> = listOf(
        // PEM private keys
        Regex("""-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----""") to "[REDACTED_PRIVATE_KEY]",
        // JSON and key-value credentials, including api_key and Authorization fields.
        Regex("""(?i)(["']?(?:authorization|api[_-]?key|access[_-]?token|refresh[_-]?token|token|client[_-]?secret|secret|password|passphrase|private[_-]?key)["']?\s*[:=]\s*)(?:"[^"]*"|'[^']*'|[^,\s}]+)""") to "$1[REDACTED]",
        // Provider API keys
        Regex("""\bsk-ant-[A-Za-z0-9_\-]{12,}""") to "sk-ant-[REDACTED]",
        Regex("""\bsk-proj-[A-Za-z0-9_\-]{12,}""") to "sk-proj-[REDACTED]",
        Regex("""\bsk-or-v1-[A-Za-z0-9]{16,}""") to "sk-or-v1-[REDACTED]",
        Regex("""\bsk-[A-Za-z0-9_\-]{16,}""") to "sk-[REDACTED]",
        Regex("""\bAIza[0-9A-Za-z\-_]{20,}""") to "AIza[REDACTED]",
        Regex("""\bxai-[A-Za-z0-9_\-]{16,}""") to "xai-[REDACTED]",
        Regex("""\bghp_[A-Za-z0-9]{20,}""") to "ghp_[REDACTED]",
        Regex("""\bgithub_pat_[A-Za-z0-9_]{20,}""") to "github_pat_[REDACTED]",
        Regex("""\bgsk_[A-Za-z0-9]{20,}""") to "gsk_[REDACTED]",
        // Bearer / Authorization headers
        Regex("""(?i)(Authorization\s*:\s*Bearer\s+)[^\s"']+""") to "$1[REDACTED]",
        Regex("""(?i)(Bearer\s+)[A-Za-z0-9\-._~+/]+=*""") to "$1[REDACTED]",
        // Credentials embedded in URLs: https://user:pass@host
        Regex("""(https?://)([^:/\s@]+):([^@/\s]+)@""") to "$1$2:[REDACTED]@",
        // Generic env-style assignments: KEY=value
        Regex("""(?i)\b([A-Z0-9_]*(?:API_KEY|SECRET|TOKEN|PASSWORD|PASSPHRASE|PRIVATE_KEY)[A-Z0-9_]*)\s*=\s*("[^"]+"|'[^']+'|[^\s]+)""") to "$1=[REDACTED]",
    )

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        for ((regex, replacement) in PATTERNS) {
            out = regex.replace(out, replacement)
        }
        return out
    }

    fun containsSecret(text: String): Boolean = PATTERNS.any { (regex, _) -> regex.containsMatchIn(text) }
}
