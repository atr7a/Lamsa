package com.lamsa.agent.vpn

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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

/** Stage-6 (issue #6): AAAA sinkhole, TC/truncated replies and the DoH-failure TCP fallback. */
class VpnDnsTcpV6Test {

    private fun config() = VpnConfigStore(InMemoryPrefs())

    private fun query(name: String = "ads.example.com", qtype: Int = 1): ByteArray {
        val labels = name.split('.')
        val out = ArrayList<Byte>()
        // Header: ID 0x1234, RD=1.
        out += listOf(0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0).map { it.toByte() }
        labels.forEach { label ->
            out += label.length.toByte()
            label.forEach { c -> out += c.code.toByte() }
        }
        out += 0.toByte()
        out += ((qtype shr 8) and 0xFF).toByte()
        out += (qtype and 0xFF).toByte()
        out += 0.toByte(); out += 1.toByte() // QCLASS IN
        return out.toByteArray()
    }

    @Test
    fun `aaaa queries get a 16-byte zero sinkhole answer`() {
        val blocked = DnsProxyEngine.blockedResponse(query(qtype = 28))
        val rdataLen = ((blocked[blocked.size - 18].toInt() and 0xFF) shl 8) or (blocked[blocked.size - 17].toInt() and 0xFF)
        assertEquals(16, rdataLen)
        assertEquals(28, ((blocked[blocked.size - 26].toInt() and 0xFF) shl 8) or (blocked[blocked.size - 25].toInt() and 0xFF))
        val rdata = blocked.copyOfRange(blocked.size - 16, blocked.size)
        assertTrue(rdata.all { it.toInt() == 0 })
    }

    @Test
    fun `a queries keep the ipv4 sinkhole`() {
        val blocked = DnsProxyEngine.blockedResponse(query(qtype = 1))
        val rdataLen = ((blocked[blocked.size - 6].toInt() and 0xFF) shl 8) or (blocked[blocked.size - 5].toInt() and 0xFF)
        assertEquals(4, rdataLen)
        assertEquals(1, ((blocked[blocked.size - 14].toInt() and 0xFF) shl 8) or (blocked[blocked.size - 13].toInt() and 0xFF))
        val rdata = blocked.copyOfRange(blocked.size - 4, blocked.size)
        assertTrue(rdata.all { it.toInt() == 0 })
    }

    @Test
    fun `truncated response sets TC and keeps the question`() {
        val tc = DnsProxyEngine.truncatedResponse(query("example.com"))
        assertTrue((tc[3].toInt() and 0x20) != 0) // TC
        assertTrue((tc[2].toInt() and 0x80) != 0) // QR
        assertEquals(0, ((tc[6].toInt() and 0xFF) shl 8) or (tc[7].toInt() and 0xFF)) // ANCOUNT=0
    }

    @Test
    fun `doh failure falls back to a TC reply instead of a plaintext leak`() {
        val answer = DnsProxyEngine.handleDnsQuery(query("unknown.example"), config()) { null }
        assertTrue(answer != null && (answer[3].toInt() and 0x20) != 0)

        val strict = DnsProxyEngine.handleDnsQuery(query("unknown.example"), config(), fallbackToTcp = false) { null }
        assertTrue(strict == null)
    }

    @Test
    fun `blocked domains still sinkhole on both address families`() {
        val config = config()
        val a = DnsProxyEngine.handleDnsQuery(query("doubleclick.net", qtype = 1), config) { fail() }
        val aaaa = DnsProxyEngine.handleDnsQuery(query("doubleclick.net", qtype = 28), config) { fail() }
        assertTrue(a != null && (a[3].toInt() and 0x20) == 0)
        assertTrue(aaaa != null && (aaaa[3].toInt() and 0x20) == 0)
    }

    private fun fail(): ByteArray = throw AssertionError("blocked domain must not reach DoH")
}
