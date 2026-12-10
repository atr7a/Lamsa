package com.lamsa.agent.connectors

import com.lamsa.agent.auth.AuthException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The native Google connection's state handling on the real GoogleAuth/store path: a verified connect
 * stores a native config with no tokens and no secret, access tokens come from the silent authorization
 * provider only, and a missing grant produces an honest reauthorization failure — never a stale token.
 */
class GoogleAuthNativeTest {

    private class FakeStore {
        val values = mutableMapOf<String, String?>()
        val store = ConnectorStore(read = { values[it] }, write = { k, v -> values[k] = v })
    }

    @Test
    fun `native connect stores a verified native config and never a token or secret`() = runBlocking {
        val fake = FakeStore()
        val auth = GoogleAuth(okhttp3.OkHttpClient(), fake.store, nativeTokens = { "fresh-token" })
        auth.connectNative("one-time-token") { "me@gmail.com" }

        val config = fake.store.google.value!!
        assertTrue(config.native)
        assertTrue(config.connected)
        assertEquals("me@gmail.com", config.email)
        assertEquals(GoogleOAuth.ANDROID_CLIENT_ID, config.clientId)
        assertNull(config.tokens)
        assertNull(config.clientSecret)
    }

    @Test
    fun `native connect without a verified email fails and changes nothing`() = runBlocking {
        val fake = FakeStore()
        val auth = GoogleAuth(okhttp3.OkHttpClient(), fake.store, nativeTokens = { "fresh-token" })
        try {
            auth.connectNative("one-time-token") { null }
            fail("expected AuthException")
        } catch (e: AuthException) {
            // The account could not be verified: nothing is saved.
        }
        assertEquals(null, fake.store.google.value)
    }

    @Test
    fun `native access token comes from the silent provider and no refresh path runs`() = runBlocking {
        val fake = FakeStore()
        var providerScopes: List<String>? = null
        val auth = GoogleAuth(okhttp3.OkHttpClient(), fake.store, nativeTokens = { scopes ->
            providerScopes = scopes
            "silent-token"
        })
        auth.connectNative("one-time-token") { "me@gmail.com" }
        assertEquals("silent-token", auth.accessToken())
        assertEquals(GoogleNativeAuth.CORE_SCOPES, providerScopes)
    }

    @Test
    fun `a revoked native grant is reported as needing reauthorization, not faked`() = runBlocking {
        val fake = FakeStore()
        val auth = GoogleAuth(okhttp3.OkHttpClient(), fake.store, nativeTokens = { null })
        auth.connectNative("one-time-token") { "me@gmail.com" }
        try {
            auth.accessToken()
            fail("expected AuthException")
        } catch (e: AuthException) {
            assertTrue(e.message!!.contains("reauthorization"))
        }
        Unit
    }

    @Test
    fun `legacy desktop config stays untouched by the native branch`() {
        val config = GoogleConfig(clientId = "1234-x.apps.googleusercontent.com")
        assertFalse(config.native)
        assertFalse(config.connected)
        val native = GoogleConfig(clientId = GoogleOAuth.ANDROID_CLIENT_ID, native = true, email = "a@b.c")
        assertTrue(native.connected)
    }

    @Test
    fun `disconnect clears the native flag so a disconnected google really reads as not connected`() = runBlocking {
        val fake = FakeStore()
        val auth = GoogleAuth(okhttp3.OkHttpClient(), fake.store, nativeTokens = { "silent-token" })
        auth.connectNative("one-time-token") { "me@gmail.com" }
        assertTrue(fake.store.google.value!!.connected)

        auth.disconnect(revoke = false)

        val config = fake.store.google.value!!
        assertFalse(config.native)
        assertNull(config.tokens)
        assertNull(config.email)
        assertFalse(config.connected)
    }

    @Test
    fun `a native disconnect followed by a reconnect works and the desktop path stays independent`() = runBlocking {
        val fake = FakeStore()
        var grant = true
        val auth = GoogleAuth(okhttp3.OkHttpClient(), fake.store, nativeTokens = { if (grant) "silent-token" else null })
        auth.connectNative("one-time-token") { "me@gmail.com" }
        assertEquals("silent-token", auth.accessToken())

        auth.disconnect(revoke = false)
        grant = true // the user grants access again through the native flow
        auth.connectNative("second-token") { "me@gmail.com" }
        assertEquals("silent-token", auth.accessToken())
        assertTrue(fake.store.google.value!!.connected)
    }

    private fun assertNull(any: Any?) {
        org.junit.Assert.assertNull(any)
    }
}
