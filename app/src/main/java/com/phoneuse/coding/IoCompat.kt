package com.phoneuse.coding

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Reads at most [max] bytes. `InputStream.readNBytes` needs API 33; this works on every supported Android. */
fun InputStream.readUpTo(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < max) {
        val n = read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
