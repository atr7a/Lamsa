package com.phoneuse.coding

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Bounded stream read compatible with Android API 30.
 * Reads at most [maxBytes] and never assumes InputStream.readNBytes is available.
 */
fun InputStream.readUpTo(maxBytes: Int): ByteArray {
    require(maxBytes >= 0) { "maxBytes must not be negative" }
    if (maxBytes == 0) return ByteArray(0)
    val output = ByteArrayOutputStream(minOf(maxBytes, 8192))
    val buffer = ByteArray(minOf(8192, maxBytes))
    var remaining = maxBytes
    while (remaining > 0) {
        val count = read(buffer, 0, minOf(buffer.size, remaining))
        if (count < 0) break
        if (count == 0) continue
        output.write(buffer, 0, count)
        remaining -= count
    }
    return output.toByteArray()
}
