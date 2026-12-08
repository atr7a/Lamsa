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

    /**
     * The DNS response for a blocked domain: same header with QR/RA set, one A answer pointing at
     * [ip] (0.0.0.0 sinkhole by default).
     */
    fun blockedResponse(query: ByteArray, ip: String = "0.0.0.0"): ByteArray {
        val questionEnd = questionEnd(query)
        val out = ByteArray(questionEnd + 16)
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
        // Answer: name pointer 0xC00C, TYPE A(1), CLASS IN(1), TTL 60, RDLENGTH 4, RDATA.
        val base = questionEnd
        out[base] = 0xC0.toByte(); out[base + 1] = 0x0C
        out[base + 2] = 0; out[base + 3] = 1
        out[base + 4] = 0; out[base + 5] = 1
        out[base + 6] = 0; out[base + 7] = 0; out[base + 8] = 0; out[base + 9] = 60
        out[base + 10] = 0; out[base + 11] = 4
        ip.split('.').forEachIndexed { idx, part -> out[base + 12 + idx] = part.trim().toInt().coerceIn(0, 255).toByte() }
        return out
    }

    /**
     * Handles one intercepted DNS query: blocked domains sinkhole locally, everything else is
     * forwarded through [dohPost] (the configured DoH endpoint).
     */
    fun handleDnsQuery(query: ByteArray, config: VpnConfigStore, dohPost: (ByteArray) -> ByteArray?): ByteArray? {
        if (query.size < 12) return null
        val name = queryName(query)
        if (name != null && config.isAdDomain(name)) {
            return blockedResponse(query)
        }
        return dohPost(query)
    }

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
