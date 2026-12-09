package com.lamsa.agent.vpn

/**
 * WP-10 DNS wire helpers + the DoH proxy decision engine (pure JVM, fully testable).
 * [LamsaVpnService] feeds intercepted UDP:53 payloads to [handleDnsQuery] and writes the returned
 * response packet bytes back to the TUN device.
 */
object DnsProxyEngine {

    /** Extracts the first question name (QNAME) of a DNS query packet, or null. */
    fun queryName(packet: ByteArray): String? {
        if (packet.size < 17) return null
        var i = 12
        val labels = mutableListOf<String>()
        while (i < packet.size) {
            val len = packet[i].toInt() and 0xFF
            if (len == 0) break
            if (len and 0xC0 != 0) return null
            if (i + 1 + len > packet.size) return null
            labels.add(String(packet, i + 1, len, Charsets.US_ASCII))
            i += 1 + len
        }
        if (labels.isEmpty()) return null
        return labels.joinToString(".")
    }

    /** The question's QTYPE: 1 = A, 28 = AAAA, or null when unreadable. */
    fun queryType(packet: ByteArray): Int? {
        if (packet.size < 17) return null
        var i = 12
        while (i < packet.size) {
            val len = packet[i].toInt() and 0xFF
            if (len == 0) break
            if (len and 0xC0 != 0) return null
            i += 1 + len
        }
        if (i + 3 > packet.size) return null
        return ((packet[i + 1].toInt() and 0xFF) shl 8) or (packet[i + 2].toInt() and 0xFF)
    }

    /**
     * The DNS response for a blocked domain: same header with QR/RA set and one answer record.
     * Type-aware sinkhole (issue #6): A queries get [ip] (0.0.0.0 by default), AAAA (IPv6) queries
     * get `::` so an IPv6 leak cannot bypass the block.
     */
    fun blockedResponse(query: ByteArray, ip: String = "0.0.0.0"): ByteArray {
        val questionEnd = questionEnd(query)
        val isAaaa = queryType(query) == TYPE_AAAA
        val rdata = if (isAaaa) ByteArray(16) else ip.split('.').map { it.trim().toInt().coerceIn(0, 255).toByte() }.toByteArray()
        val out = ByteArray(questionEnd + 12 + rdata.size)
        // Header: copy ID, set QR=1, AA=0, TC=0, RD kept, RA=1, RCODE=0, QDCOUNT kept, ANCOUNT=1.
        query.copyInto(out, 0, 0, 6)
        out[2] = ((query[2].toInt() and 0x01) or 0x80).toByte()
        out[3] = 0x80.toByte()
        out[6] = 0
        out[7] = 1 // ANCOUNT = 1
        out[8] = 0; out[9] = 0 // NSCOUNT
        out[10] = 0; out[11] = 0 // ARCOUNT
        // Question section copied verbatim.
        query.copyInto(out, 12, 12, questionEnd)
        // Answer: name pointer 0xC00C, TYPE A(1)/AAAA(28), CLASS IN(1), TTL 60, RDLENGTH, RDATA.
        val base = questionEnd
        out[base] = 0xC0.toByte(); out[base + 1] = 0x0C
        out[base + 2] = 0; out[base + 3] = if (isAaaa) 28 else 1
        out[base + 4] = 0; out[base + 5] = 1
        out[base + 6] = 0; out[base + 7] = 0; out[base + 8] = 0; out[base + 9] = 60
        out[base + 10] = (rdata.size shr 8).toByte(); out[base + 11] = rdata.size.toByte()
        rdata.copyInto(out, base + 12)
        return out
    }

    /**
     * A QR=1, TC=1, ANCOUNT=0 reply: tells the stub resolver the answer did not fit in UDP and it
     * must retry the same question over TCP — the fallback path for oversized or failed answers.
     */
    fun truncatedResponse(query: ByteArray): ByteArray {
        val questionEnd = questionEnd(query)
        val out = ByteArray(questionEnd)
        query.copyInto(out, 0, 0, 6)
        out[2] = ((query[2].toInt() and 0x01) or 0x80).toByte()
        out[3] = ((query[3].toInt() and 0x7F) or 0xA0).toByte() // RA=1, TC=1
        out[6] = 0; out[7] = 0 // ANCOUNT = 0
        out[8] = 0; out[9] = 0
        out[10] = 0; out[11] = 0
        query.copyInto(out, 12, 12, questionEnd)
        return out
    }

    /**
     * Handles one intercepted DNS query: blocked domains sinkhole locally (A and AAAA alike),
     * everything else is forwarded through [dohPost] (the configured DoH endpoint). When DoH fails
     * and [fallbackToTcp] is on (issue #6), the client receives a TC reply and retries over TCP
     * instead of leaking the question in plaintext UDP to a bootstrap resolver.
     */
    fun handleDnsQuery(
        query: ByteArray,
        config: VpnConfigStore,
        fallbackToTcp: Boolean = true,
        dohPost: (ByteArray) -> ByteArray?,
    ): ByteArray? {
        if (query.size < 12) return null
        val name = queryName(query)
        if (name != null && config.isAdDomain(name)) {
            return blockedResponse(query)
        }
        return dohPost(query) ?: truncatedResponse(query).takeIf { fallbackToTcp }
    }

    private const val TYPE_AAAA = 28

    /** Where the question section ends (start of the answer authority space). */
    private fun questionEnd(packet: ByteArray): Int {
        var i = 12
        while (i < packet.size) {
            val len = packet[i].toInt() and 0xFF
            if (len == 0) return i + 5 // null byte + QTYPE(2) + QCLASS(2)
            i += 1 + len
        }
        return packet.size
    }
}
