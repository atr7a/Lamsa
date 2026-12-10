package com.lamsa.agent.connectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM checks of the native Google connection's scope contract: the narrow core set for the single
 * "Connect Google" consent, the wider drive.file only for the separately explained browser, and the
 * backup validation that must reject anything it cannot apply safely. The live OAuth/Drive round trip
 * itself needs a real device (DEVICE_TEST_REQUIRED).
 */
class GoogleNativeAuthTest {

    @Test
    fun `core scopes cover the real uses and never include drive_file`() {
        assertEquals(
            listOf(
                "https://www.googleapis.com/auth/gmail.readonly",
                "https://www.googleapis.com/auth/gmail.compose",
                "https://www.googleapis.com/auth/drive.appdata",
                "https://www.googleapis.com/auth/drive.readonly",
            ),
            GoogleNativeAuth.CORE_SCOPES,
        )
        assertFalse(GoogleNativeAuth.CORE_SCOPES.contains(GoogleNativeAuth.SCOPE_DRIVE_FILE))
    }

    @Test
    fun `browser scopes are the core set plus drive_file`() {
        assertEquals(GoogleNativeAuth.CORE_SCOPES + GoogleNativeAuth.SCOPE_DRIVE_FILE, GoogleNativeAuth.BROWSER_SCOPES)
    }

    @Test
    fun `legacy desktop scopes gained appdata without losing anything`() {
        assertTrue(GoogleOAuth.SCOPES.contains(GoogleNativeAuth.SCOPE_DRIVE_APPDATA))
        assertTrue(GoogleOAuth.SCOPES.contains(GoogleNativeAuth.SCOPE_DRIVE_FILE))
        assertEquals(5, GoogleOAuth.SCOPES.size)
    }

    @Test
    fun `android client id is the configured public identifier`() {
        assertEquals("611870403497-g2489j8jmenqtlo5avr5lra2shdb6k48.apps.googleusercontent.com", GoogleOAuth.ANDROID_CLIENT_ID)
    }

    @Test
    fun `backup validation accepts a well-formed bundle`() {
        assertNull(
            DriveAppDataBackup.validateBundle(
                LamsaBackupBundleForTest.bundle(skills = mapOf("pdf-master" to "body")),
            ),
        )
    }

    @Test
    fun `backup validation rejects a foreign format version`() {
        assertNotNull(
            DriveAppDataBackup.validateBundle(
                LamsaBackupBundleForTest.bundle(formatVersion = 99),
            ),
        )
    }

    @Test
    fun `backup validation rejects traversal skill slugs before anything is applied`() {
        assertNotNull(
            DriveAppDataBackup.validateBundle(
                LamsaBackupBundleForTest.bundle(skills = mapOf("../evil" to "body")),
            ),
        )
        assertNotNull(
            DriveAppDataBackup.validateBundle(
                LamsaBackupBundleForTest.bundle(skills = mapOf("a/b" to "body")),
            ),
        )
    }
}

/** Minimal bundle builder; LamsaBackupBundle lives in the sync package and has defaults everywhere. */
private object LamsaBackupBundleForTest {
    fun bundle(formatVersion: Int = 1, skills: Map<String, String> = emptyMap()) =
        com.lamsa.agent.sync.LamsaBackupBundle(formatVersion = formatVersion, skills = skills)
}
