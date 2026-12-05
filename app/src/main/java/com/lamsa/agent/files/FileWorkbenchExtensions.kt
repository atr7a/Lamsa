package com.lamsa.agent.files

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class RegexMatchHit(
    val relativePath: String,
    val lineNumber: Int,
    val lineText: String,
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val relativePaths: List<String>,
)

/**
 * First-party File Workbench operations (minSdk = 30 compatible, zero API 33+ calls):
 * - Safe ZIP extraction with strict Zip-Slip canonical path validation
 * - Recursive regex search across text files
 * - Streaming SHA-256 duplicate file detector
 */
object FileWorkbenchExtensions {
    private const val BUFFER_SIZE = 8192
    private const val MAX_EXTRACT_BYTES = 256L * 1024L * 1024L

    fun extractZip(rootDir: File, zipFile: File, destDir: File): List<String> {
        val canonicalRoot = rootDir.canonicalFile
        val canonicalDest = destDir.canonicalFile
        if (!isInside(canonicalRoot, canonicalDest)) {
            throw FileToolException("Destination escapes root directory")
        }
        if (!zipFile.isFile) {
            throw FileToolException("ZIP archive not found: ${zipFile.name}")
        }
        canonicalDest.mkdirs()
        val extracted = mutableListOf<String>()
        var totalBytes = 0L
        val buffer = ByteArray(BUFFER_SIZE)

        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val outFile = File(canonicalDest, entry.name).canonicalFile
                if (!isInside(canonicalDest, outFile)) {
                    throw FileToolException("Zip-Slip blocked for entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            totalBytes += read
                            if (totalBytes > MAX_EXTRACT_BYTES) {
                                throw FileToolException("ZIP extraction exceeded safety limit ($MAX_EXTRACT_BYTES bytes)")
                            }
                            fos.write(buffer, 0, read)
                        }
                    }
                    extracted += outFile.relativeTo(canonicalDest).path
                }
                zis.closeEntry()
            }
        }
        return extracted
    }

    fun searchRegex(
        rootDir: File,
        pattern: String,
        maxMatches: Int = 100,
        maxFileBytes: Long = 2L * 1024L * 1024L,
    ): List<RegexMatchHit> {
        val regex = runCatching { Regex(pattern) }
            .getOrElse { throw FileToolException("Invalid regex: ${it.message}") }
        val canonicalRoot = rootDir.canonicalFile
        if (!canonicalRoot.isDirectory) {
            throw FileToolException("Not a directory: ${rootDir.path}")
        }
        val hits = mutableListOf<RegexMatchHit>()
        val limit = maxMatches.coerceIn(1, 500)
        canonicalRoot.walkTopDown()
            .filter { it.isFile && it.length() <= maxFileBytes }
            .forEach { file ->
                if (hits.size >= limit) return@forEach
                val rel = file.canonicalFile.relativeTo(canonicalRoot).path
                runCatching {
                    file.useLines { seq ->
                        seq.forEachIndexed { idx, line ->
                            if (hits.size < limit && regex.containsMatchIn(line)) {
                                hits += RegexMatchHit(rel, idx + 1, line.take(200))
                            }
                        }
                    }
                }
            }
        return hits
    }

    fun findDuplicates(rootDir: File, minSizeBytes: Long = 1L): List<DuplicateGroup> {
        val canonicalRoot = rootDir.canonicalFile
        if (!canonicalRoot.isDirectory) {
            throw FileToolException("Not a directory: ${rootDir.path}")
        }
        val bySize = canonicalRoot.walkTopDown()
            .filter { it.isFile && it.length() >= minSizeBytes }
            .groupBy { it.length() }
            .filterValues { it.size > 1 }

        val groups = mutableListOf<DuplicateGroup>()
        for ((size, files) in bySize) {
            val byHash = files.groupBy { sha256(it) }.filterValues { it.size > 1 }
            for ((hash, dupes) in byHash) {
                groups += DuplicateGroup(
                    sha256 = hash,
                    sizeBytes = size,
                    relativePaths = dupes.map { it.canonicalFile.relativeTo(canonicalRoot).path }.sorted(),
                )
            }
        }
        return groups.sortedByDescending { it.sizeBytes * it.relativePaths.size }
    }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_SIZE)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isInside(parent: File, child: File): Boolean {
        val p = parent.canonicalPath
        val c = child.canonicalPath
        return c == p || c.startsWith(p + File.separator)
    }
}
