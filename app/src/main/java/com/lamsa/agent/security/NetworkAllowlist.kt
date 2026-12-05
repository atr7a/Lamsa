package com.lamsa.agent.security

import com.lamsa.agent.app.CompatibleEndpoints
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Enforces least-privilege network egress: only HTTPS (or loopback HTTP for local models like Ollama/LM Studio)
 * and explicitly allowlisted hosts are permitted by default. Blocks cloud metadata IPs and arbitrary raw IPs.
 */
class NetworkAllowlist(
    initialHosts: Set<String> = DEFAULT_HOSTS,
) {
    private val hosts = initialHosts.map { it.lowercase() }.toMutableSet()

    sealed interface Decision {
        data class Allowed(val host: String) : Decision
        data class Blocked(val reason: String) : Decision
    }

    @Synchronized
    fun allowHost(host: String) {
        val clean = host.trim().lowercase()
        if (clean.isNotEmpty()) hosts += clean
    }

    @Synchronized
    fun removeHost(host: String) {
        hosts -= host.trim().lowercase()
    }

    @Synchronized
    fun currentHosts(): Set<String> = hosts.toSet()

    @Synchronized
    fun checkUrl(rawUrl: String): Decision {
        val parsed = rawUrl.trim().toHttpUrlOrNull()
            ?: return Decision.Blocked("Invalid URL")
        val host = parsed.host.lowercase()

        if (host in BLOCKED_METADATA_HOSTS) {
            return Decision.Blocked("Blocked metadata or link-local host: $host")
        }
        if (parsed.scheme == "http" && host !in CompatibleEndpoints.CLEARTEXT_HOSTS) {
            return Decision.Blocked("Cleartext HTTP is only permitted for localhost/127.0.0.1/10.0.2.2")
        }
        if (parsed.scheme != "https" && parsed.scheme != "http") {
            return Decision.Blocked("Unsupported scheme: ${parsed.scheme}")
        }
        if (host in CompatibleEndpoints.CLEARTEXT_HOSTS) {
            return Decision.Allowed(host)
        }
        if (IPV4_REGEX.matches(host)) {
            return Decision.Blocked("Raw IP addresses are blocked by network allowlist: $host")
        }
        val matched = hosts.any { allowed -> host == allowed || host.endsWith(".$allowed") }
        return if (matched) Decision.Allowed(host) else Decision.Blocked("Host not in allowlist: $host")
    }

    companion object {
        private val IPV4_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
        private val BLOCKED_METADATA_HOSTS = setOf("169.254.169.254", "metadata.google.internal")

        val DEFAULT_HOSTS = setOf(
            "api.openai.com",
            "chatgpt.com",
            "api.anthropic.com",
            "generativelanguage.googleapis.com",
            "api.x.ai",
            "openrouter.ai",
            "api.groq.com",
            "api.mistral.ai",
            "api.together.xyz",
            "api.deepseek.com",
            "github.com",
            "api.github.com",
            "gitlab.com",
            "codeberg.org",
            "localhost",
            "127.0.0.1",
            "10.0.2.2",
        )
    }
}
