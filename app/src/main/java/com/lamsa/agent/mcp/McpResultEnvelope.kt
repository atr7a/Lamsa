package com.lamsa.agent.mcp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.io.InterruptedIOException

/** Explicit execution status returned by [McpResultEnvelope]. */
enum class McpResultStatus(val wireName: String) {
    SUCCESS("success"),
    TIMEOUT("timeout"),
    CANCELLED("cancelled"),
    PERMISSION_DENIED("permission_denied"),
    FAILED("failed"),
}

/**
 * Unified result envelope for MCP operations across [com.lamsa.agent.mcp].
 *
 * Always carries an explicit [status], sanitized [errorMessage] on failure, elapsed [durationMs],
 * optional [httpStatus], and total [attempts] performed (max 2 for read-only network retries, 1 for mutations).
 */
data class McpResultEnvelope(
    val status: McpResultStatus,
    val text: String = "",
    val errorMessage: String? = null,
    val durationMs: Long = 0L,
    val httpStatus: Int? = null,
    val attempts: Int = 1,
) {
    val isSuccess: Boolean get() = status == McpResultStatus.SUCCESS
    val isError: Boolean get() = status != McpResultStatus.SUCCESS

    fun toCallResult(): McpCallResult = when (status) {
        McpResultStatus.SUCCESS -> McpCallResult(text = text, isError = false)
        else -> McpCallResult(text = errorMessage ?: status.wireName, isError = true)
    }
}

/** Strips tokens, credentials, and sensitive query parameters from error messages before surfacing them. */
object McpErrorSanitizer {
    private val BEARER_REGEX = Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-+=/]+""")
    private val AUTH_HEADER_REGEX = Regex("""(?i)\bAuthorization\s*:\s*[^\r\n,;]+""")
    private val QUERY_SECRET_REGEX = Regex("""(?i)([?&](?:token|access_token|api_?key|key|secret|password)=)[^&\s]+""")
    private val PREFIX_SECRET_REGEX = Regex("""\b(?:ghp|gho|ghu|ghs|ghr|sk|xoxb|xoxp|AIza)[A-Za-z0-9_\-]{8,}""")
    const val MAX_ERROR_CHARS = 300

    fun sanitize(raw: String?, maxChars: Int = MAX_ERROR_CHARS): String {
        val base = raw?.trim().orEmpty()
        if (base.isEmpty()) return "Unknown error"
        val cleaned = base
            .replace(BEARER_REGEX, "Bearer <redacted>")
            .replace(AUTH_HEADER_REGEX, "Authorization: <redacted>")
            .replace(QUERY_SECRET_REGEX, "$1<redacted>")
            .replace(PREFIX_SECRET_REGEX, "<redacted>")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars)
    }
}

/**
 * Enforces the unified MCP retry rule and maps outcomes to [McpResultEnvelope]:
 * - At most **1 automatic retry** for **read-only network failures only**.
 * - **0 silent retries** for mutating / side-effect calls.
 * - Never retries authentication (401/403), client errors (4xx), or cancellations.
 */
object McpRetryPolicy {
    const val MAX_READ_ONLY_RETRIES = 1

    fun isRetryableNetworkFailure(error: Throwable): Boolean = when (error) {
        is CancellationException -> false
        is McpException -> {
            val code = error.status
            when {
                code == 401 || code == 403 -> false
                code != null && code in 400..499 -> false
                code != null && code in 502..504 -> true
                error.isNetworkError || error.isTimeout -> true
                else -> false
            }
        }
        is InterruptedIOException, is IOException -> true
        else -> false
    }

    suspend fun executeWithEnvelope(
        readOnly: Boolean,
        nowMs: () -> Long = System::currentTimeMillis,
        block: suspend () -> McpCallResult,
    ): McpResultEnvelope {
        val startMs = nowMs()
        val maxAttempts = if (readOnly) 1 + MAX_READ_ONLY_RETRIES else 1
        var attempts = 0
        var lastError: Throwable? = null

        while (attempts < maxAttempts) {
            attempts++
            try {
                val result = block()
                val elapsed = (nowMs() - startMs).coerceAtLeast(0L)
                return if (result.isError) {
                    McpResultEnvelope(
                        status = McpResultStatus.FAILED,
                        text = result.text,
                        errorMessage = McpErrorSanitizer.sanitize(result.text),
                        durationMs = elapsed,
                        attempts = attempts,
                    )
                } else {
                    McpResultEnvelope(
                        status = McpResultStatus.SUCCESS,
                        text = result.text,
                        durationMs = elapsed,
                        attempts = attempts,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                lastError = e
                if (attempts >= maxAttempts || !readOnly) {
                    return toErrorEnvelope(e, startMs, nowMs, attempts)
                }
            } catch (e: CancellationException) {
                return toErrorEnvelope(e, startMs, nowMs, attempts)
            } catch (e: Throwable) {
                lastError = e
                val shouldRetry = readOnly && attempts < maxAttempts && isRetryableNetworkFailure(e)
                if (!shouldRetry) {
                    return toErrorEnvelope(e, startMs, nowMs, attempts)
                }
            }
        }

        return toErrorEnvelope(
            lastError ?: IllegalStateException("MCP call failed"),
            startMs,
            nowMs,
            attempts,
        )
    }

    private fun toErrorEnvelope(
        error: Throwable,
        startMs: Long,
        nowMs: () -> Long,
        attempts: Int,
    ): McpResultEnvelope {
        val elapsed = (nowMs() - startMs).coerceAtLeast(0L)
        val httpStatus = (error as? McpException)?.status
        val status = when {
            error is TimeoutCancellationException -> McpResultStatus.TIMEOUT
            error is CancellationException -> McpResultStatus.CANCELLED
            error is InterruptedIOException -> McpResultStatus.TIMEOUT
            error is McpException && error.isTimeout -> McpResultStatus.TIMEOUT
            httpStatus == 401 || httpStatus == 403 -> McpResultStatus.PERMISSION_DENIED
            else -> McpResultStatus.FAILED
        }
        val msg = McpErrorSanitizer.sanitize(error.message ?: status.wireName)
        return McpResultEnvelope(
            status = status,
            errorMessage = msg,
            durationMs = elapsed,
            httpStatus = httpStatus,
            attempts = attempts,
        )
    }
}
