package com.lamsa.agent.developer

import com.lamsa.agent.coding.InstallHistoryEntry
import com.lamsa.agent.coding.RuntimeManifestEntry
import com.lamsa.agent.coding.RuntimeSessionRecord
import com.lamsa.agent.core.CapabilitySnapshot
import com.lamsa.agent.security.SecretRedactor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stage-4 developer unit (spec §19): reads the real system state — runtime tools, verified binary
 * manifest, terminal sessions, capability snapshots, install audit — and renders one diagnostic
 * report. Secrets are redacted before anything is returned or exported; the unit never accepts raw
 * credential providers, only state snapshots.
 */
class DeveloperDiagnostics(
    private val runtimeTools: () -> List<RuntimeToolState> = { emptyList() },
    private val manifest: () -> List<RuntimeManifestEntry> = { emptyList() },
    private val sessions: () -> List<RuntimeSessionRecord> = { emptyList() },
    private val capabilities: () -> List<CapabilitySnapshot> = { emptyList() },
    private val history: () -> List<InstallHistoryEntry> = { emptyList() },
    private val extraSections: () -> Map<String, String> = { emptyMap() },
) {

    /** One installed runtime tool as the developer panel should see it. */
    data class RuntimeToolState(
        val name: String,
        val present: Boolean,
        val version: String = "",
        val verified: Boolean = false,
        val note: String = "",
    )

    fun report(): String {
        val sb = StringBuilder()
        sb.appendLine("# Lamsa diagnostic report")
        sb.appendLine()
        sb.appendLine(generatedAtLine())
        sb.appendLine()

        appendToolSection(sb)
        appendManifestSection(sb)
        appendSessionSection(sb)
        appendCapabilitySection(sb)
        appendHistorySection(sb)
        for ((title, body) in extraSections()) {
            sb.appendLine("## $title")
            sb.appendLine()
            sb.appendLine(body.trim().ifEmpty { "(empty)" })
            sb.appendLine()
        }
        return SecretRedactor.redact(sb.toString().trim() + "\n")
    }

    /** Export path: the same redacted report a developer can copy out of the app. */
    fun exportReport(): String = report()

    private fun appendToolSection(sb: StringBuilder) {
        val tools = runtimeTools()
        sb.appendLine("## Runtime tools (${tools.size})")
        sb.appendLine()
        if (tools.isEmpty()) {
            sb.appendLine("(none installed)")
        } else {
            for (tool in tools) {
                val status = when {
                    tool.present && tool.verified -> "verified"
                    tool.present -> "present (unverified)"
                    else -> "missing"
                }
                val version = tool.version.takeIf { it.isNotBlank() }?.let { " v$it" } ?: ""
                val note = tool.note.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                sb.appendLine("- ${tool.name}$version: $status$note")
            }
        }
        sb.appendLine()
    }

    private fun appendManifestSection(sb: StringBuilder) {
        val entries = manifest()
        sb.appendLine("## Verified binaries (${entries.size})")
        sb.appendLine()
        if (entries.isEmpty()) {
            sb.appendLine("(none)")
        } else {
            for (entry in entries) {
                sb.appendLine("- ${entry.name} ${entry.version} [${entry.abi}] sha256=${entry.sha256.take(12)}… size=${entry.sizeBytes}")
            }
        }
        sb.appendLine()
    }

    private fun appendSessionSection(sb: StringBuilder) {
        val records = sessions()
        val open = records.count { it.needsRecovery }
        sb.appendLine("## Terminal sessions (${records.size}, $open need recovery)")
        sb.appendLine()
        if (records.isEmpty()) {
            sb.appendLine("(none)")
        } else {
            for (record in records.takeLast(MAX_SESSION_LINES)) {
                val state = if (record.needsRecovery) "OPEN" else "exit=${record.exitCode}"
                sb.appendLine("- ${record.id} [${record.tool}] $state")
            }
        }
        sb.appendLine()
    }

    private fun appendCapabilitySection(sb: StringBuilder) {
        val snapshots = capabilities()
        sb.appendLine("## Capabilities (${snapshots.size})")
        sb.appendLine()
        if (snapshots.isEmpty()) {
            sb.appendLine("(none registered)")
        } else {
            for (snapshot in snapshots.sortedBy { it.id }) {
                val state = snapshot.state.name + if (snapshot.enabled) "" else " (disabled)"
                val failure = snapshot.lastFailureReason?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                sb.appendLine("- ${snapshot.id}: $state$failure")
            }
        }
        sb.appendLine()
    }

    private fun appendHistorySection(sb: StringBuilder) {
        val entries = history()
        sb.appendLine("## Runtime install history (${entries.size})")
        sb.appendLine()
        if (entries.isEmpty()) {
            sb.appendLine("(none)")
        } else {
            for (entry in entries.take(MAX_HISTORY_LINES)) {
                sb.appendLine("- ${format(entry.at)} ${entry.tool} ${entry.action} → ${entry.outcome}${entry.detail.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""}")
            }
        }
        sb.appendLine()
    }

    private fun generatedAtLine(): String = "Generated: ${format(nowMs())}"

    private fun format(timestampMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestampMs))

    private fun nowMs(): Long = System.currentTimeMillis()

    companion object {
        private const val MAX_SESSION_LINES = 20
        private const val MAX_HISTORY_LINES = 30
    }
}
