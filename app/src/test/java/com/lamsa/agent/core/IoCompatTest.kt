package com.lamsa.agent.core

import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IoCompatTest {

    private fun slowStream(bytes: ByteArray, chunk: Int): InputStream =
        object : FilterInputStream(ByteArrayInputStream(bytes)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                super.read(b, off, minOf(len, chunk))
        }

    @Test
    fun `reads up to maxBytes from a larger stream`() {
        val data = ByteArray(20_000) { (it % 251).toByte() }
        val read = ByteArrayInputStream(data).readUpTo(10_000)
        assertEquals(10_000, read.size)
        assertTrue(data.copyOfRange(0, 10_000).contentEquals(read))
    }

    @Test
    fun `returns all bytes when the stream ends before maxBytes`() {
        val data = "short skill markdown".toByteArray()
        val read = ByteArrayInputStream(data).readUpTo(10_000)
        assertEquals(data.size, read.size)
        assertEquals(String(data), String(read))
    }

    @Test
    fun `matches readNBytes semantics on a chunked blocking stream`() {
        val data = ByteArray(9_999) { (it and 0xFF).toByte() }
        val read = slowStream(data, 1024).readUpTo(10_000)
        assertEquals(data.size, read.size)
        assertTrue(data.contentEquals(read))
    }

    @Test
    fun `zero limit yields an empty array`() {
        assertEquals(0, "x".toByteArray().inputStream().readUpTo(0).size)
    }
}
