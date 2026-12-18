package com.lamsa.agent.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {
    @Test
    fun redactsBearerAuthorizationAndJsonApiKeys() {
        val source = """{"Authorization":"Bearer abc.def","api_key":"private-value"}"""

        val redacted = SecretRedactor.redact(source)

        assertTrue(redacted.contains("[REDACTED]"))
        assertFalse(redacted.contains("abc.def"))
        assertFalse(redacted.contains("private-value"))
    }
}
