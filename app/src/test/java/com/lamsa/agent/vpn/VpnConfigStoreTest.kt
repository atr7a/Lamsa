package com.lamsa.agent.vpn

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnConfigStoreTest {

    private class InMemoryPrefs : SharedPreferences {
        private val map = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = defValue
        override fun getLong(key: String?, defValue: Long): Long = defValue
        override fun getFloat(key: String?, defValue: Float): Float = defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(k: String?, v: String?) = apply { if (k != null) map[k] = v }
            override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) map[k] = v?.toSet() }
            override fun putInt(k: String?, v: Int) = this
            override fun putLong(k: String?, v: Long) = this
            override fun putFloat(k: String?, v: Float) = this
            override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) map[k] = v }
            override fun remove(k: String?) = apply { map.remove(k) }
            override fun clear() = apply { map.clear() }
            override fun commit(): Boolean = true
            override fun apply() {}
        }
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test fun defaultsAreSane() {
        val store = VpnConfigStore(InMemoryPrefs())
        assertFalse(store.enabled)
        assertEquals(VpnConfigStore.PRESET_ADGUARD, store.dnsPreset)
        assertTrue(store.adblockEnabled)
        assertTrue(store.bypassPackages().isEmpty())
        assertTrue(store.userBlocklist().isEmpty())
    }

    @Test fun presetsResolveToKnownDohEndpoints() {
        val store = VpnConfigStore(InMemoryPrefs())
        assertEquals("https://dns.adguard-dns.com/dns-query", store.dohUrl())
        store.dnsPreset = VpnConfigStore.PRESET_CLOUDFLARE
        assertEquals("https://cloudflare-dns.com/dns-query", store.dohUrl())
        store.dnsPreset = VpnConfigStore.PRESET_NEXTDNS
        assertEquals("https://dns.nextdns.io", store.dohUrl())
        store.dnsPreset = VpnConfigStore.PRESET_GOOGLE
        assertEquals("https://dns.google/dns-query", store.dohUrl())
    }

    @Test fun customDohUrlOverridesPreset() {
        val store = VpnConfigStore(InMemoryPrefs())
        store.customDohUrl = "https://doh.example.test/dns-query"
        assertEquals("https://doh.example.test/dns-query", store.dohUrl())
        store.customDohUrl = "not-a-url"
        assertEquals("https://dns.adguard-dns.com/dns-query", store.dohUrl())
    }

    @Test fun isAdDomainMatchesSubdomainsThroughSuffixWalk() {
        val store = VpnConfigStore(InMemoryPrefs())
        assertTrue(store.isAdDomain("doubleclick.net"))
        assertTrue(store.isAdDomain("ads.example.doubleclick.net"))
        assertTrue(store.isAdDomain("www.pagead2.googlesyndication.com"))
        assertFalse(store.isAdDomain("example.com"))
        assertFalse(store.isAdDomain("notdoubleclick.net"))
    }

    @Test fun adblockToggleDisablesMatching() {
        val store = VpnConfigStore(InMemoryPrefs())
        store.adblockEnabled = false
        assertFalse(store.isAdDomain("doubleclick.net"))
    }

    @Test fun userBlocklistExtendsMatching() {
        val store = VpnConfigStore(InMemoryPrefs())
        assertFalse(store.isAdDomain("tracker.example.net"))
        store.addUserBlockEntry("tracker.example.net")
        assertTrue(store.isAdDomain("tracker.example.net"))
        assertTrue(store.isAdDomain("sub.tracker.example.net"))
    }

    @Test fun bypassAddRemove() {
        val store = VpnConfigStore(InMemoryPrefs())
        store.addBypass("com.whatsapp")
        assertEquals(setOf("com.whatsapp"), store.bypassPackages())
        store.addBypass("org.telegram.messenger")
        assertEquals(setOf("com.whatsapp", "org.telegram.messenger"), store.bypassPackages())
        store.removeBypass("com.whatsapp")
        assertEquals(setOf("org.telegram.messenger"), store.bypassPackages())
    }

    @Test fun normalizeDomainStripsSchemeWwwAndPort() {
        assertEquals("example.com", VpnConfigStore.normalizeDomain("https://www.Example.com:8443/path?q=1"))
        assertEquals("example.com", VpnConfigStore.normalizeDomain("  EXAMPLE.com "))
    }
}
