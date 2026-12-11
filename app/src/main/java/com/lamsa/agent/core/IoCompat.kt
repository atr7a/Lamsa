package com.lamsa.agent.core

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * API-30-compatible equivalent of InputStream.readNBytes(len): blocks until exactly [maxBytes] are
 * read or the stream ends.
 */
fun InputStream.readUpTo(maxBytes: Int): ByteArray {
    require(maxBytes >= 0) { "maxBytes must be >= 0" }
    if (maxBytes == 0) return ByteArray(0)
    val out = ByteArrayOutputStream(minOf(maxBytes, 8192))
    val buf = ByteArray(8192)
    var remaining = maxBytes
    while (remaining > 0) {
        val n = read(buf, 0, minOf(buf.size, remaining))
        if (n < 0) break
        out.write(buf, 0, n)
        remaining -= n
    }
    return out.toByteArray()
}
