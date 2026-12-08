package com.lamsa.agent.vpn

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsProxyEngineTest {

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

    /** Real wire-format DNS query: ID 0x1234, RD=1, QDCOUNT=1, QNAME ads.example.com A IN. */
    private fun buildQuery(name: String): ByteArray {
        val out = mutableListOf<Byte>()
        out.add(0x12); out.add(0x34) // ID
        out.add(0x01); out.add(0x00) // flags: RD=1
        out.add(0x00); out.add(0x01) // QDCOUNT
        out.add(0x00); out.add(0x00) // ANCOUNT
        out.add(0x00); out.add(0x00) // NSCOUNT
        out.add(0x00); out.add(0x00) // ARCOUNT
        name.split('.').forEach { label ->
            out.add(label.length.toByte())
            label.forEach { out.add(it.code.toByte()) }
        }
        out.add(0x00) // root
        out.add(0x00); out.add(0x01) // QTYPE A
        out.add(0x00); out.add(0x01) // QCLASS IN
        return out.toByteArray()
    }

    @Test fun queryNameExtractsQname() {
        val query = buildQuery("ads.example.com")
        assertEquals("ads.example.com", DnsProxyEngine.queryName(query))
    }

    @Test fun queryNameRejectsShortOrMalformedPackets() {
        assertNull(DnsProxyEngine.queryName(ByteArray(10)))
        assertNull(DnsProxyEngine.queryName(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        assertNull(DnsProxyEngine.queryName(buildQuery("").also { it[12] = 0xC0.toByte() }))
    }

    @Test fun blockedResponseHasQrBitAnswerCountOneAndSinkholeAddress() {
        val query = buildQuery("ads.example.com")
        val response = DnsProxyEngine.blockedResponse(query)
        val qr = (response[2].toInt() shr 7) and 0x1
        assertEquals(1, qr)
        val ancount = ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF)
        assertEquals(1, ancount)
        assertEquals(query[0], response[0])
        assertEquals(query[1], response[1])
        val rdataOffset = response.size - 4
        assertEquals(0, response[rdataOffset].toInt())
        assertEquals(0, response[rdataOffset + 1].toInt())
        assertEquals(0, response[rdataOffset + 2].toInt())
        assertEquals(0, response[rdataOffset + 3].toInt())
    }

    @Test fun handleDnsQuerySinkholesBlockedDomainWithoutForwarding() {
        val config = VpnConfigStore(InMemoryPrefs())
        var forwarded = 0
        val response = DnsProxyEngine.handleDnsQuery(buildQuery("ads.doubleclick.net"), config) { forwarded++; ByteArray(0) }
        assertNotNull(response)
        assertEquals(0, forwarded)
    }

    @Test fun handleDnsQueryForwardsUnblockedDomains() {
        val config = VpnConfigStore(InMemoryPrefs())
        val forwardedQuery = buildQuery("example.com")
        val forwarded = byteArrayOf(9, 9)
        val response = DnsProxyEngine.handleDnsQuery(forwardedQuery, config) { if (it === forwardedQuery) forwarded else null }
        assertTrue(response.contentEquals(forwarded))
    }

    @Test fun blockedResponseSupportsCustomSinkholeIp() {
        val response = DnsProxyEngine.blockedResponse(buildQuery("ads.example.com"), ip = "127.0.0.1")
        val rdataOffset = response.size - 4
        assertEquals(127, response[rdataOffset].toInt())
        assertEquals(1, response[rdataOffset + 3].toInt())
    }
}
