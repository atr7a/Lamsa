package com.lamsa.agent.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.coding.OnDeviceRuntime
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * WP-9 universal on-device converter & archive engine.
 *
 * [DocumentConverter] and [ArchiveEngine] are pure JVM (fully unit-tested); [ImageConverter] uses
 * Android graphics and [ConversionToolModule] routes media work through the WP-8 on-demand ffmpeg
 * runtime. Paths may be absolute (`/storage/emulated/0/Download/...`) or workspace-relative, and
 * Arabic filenames work everywhere because all IO is UTF-8.
 */
object DocumentConverter {

    val FORMATS = setOf("txt", "md", "html", "htm", "pdf", "docx", "xlsx", "csv", "epub")

    fun convert(source: File, targetFormat: String, title: String = ""): File {
        val to = targetFormat.trim().lowercase().removePrefix(".")
        val from = source.extension.lowercase()
        require(FORMATS.contains(to) || to == "json") { "Unsupported target document format: $to" }
        require(source.isFile) { "Source file not found: ${source.absolutePath}" }

        val text = readText(source)
        val target = File(source.parentFile, source.nameWithoutExtension + ".$to")
        when (to) {
            "txt", "json" -> target.writeText(text, Charsets.UTF_8)
            "md" -> target.writeText(toMarkdown(from, text), Charsets.UTF_8)
            "html", "htm" -> target.writeText(toHtml(text, source.nameWithoutExtension), Charsets.UTF_8)
            "pdf" -> target.writeBytes(DocumentFormatTool.buildSimplePdf(title.ifBlank { source.nameWithoutExtension }, text))
            "docx" -> target.writeBytes(DocumentFormatTool.buildDocx(title.ifBlank { source.nameWithoutExtension }, text))
            "xlsx" -> {
                val csv = if (from == "xlsx") DocumentFormatTool.readXlsxText(source) else text
                target.writeBytes(DocumentFormatTool.buildXlsx(csv))
            }
            "csv" -> target.writeText(
                if (from == "xlsx") DocumentFormatTool.readXlsxText(source) else text,
                Charsets.UTF_8,
            )
            "epub" -> target.writeBytes(buildEpub(title.ifBlank { source.nameWithoutExtension }, toHtml(text, source.nameWithoutExtension)))
            else -> throw IOException("Unsupported document conversion $from -> $to")
        }
        return target
    }

    /** Reads any supported document into plain text (UTF-8 everywhere, Arabic-safe). */
    fun readText(source: File): String = when (source.extension.lowercase()) {
        "pdf" -> DocumentFormatTool.readSimplePdfText(source.readBytes())
        "docx" -> DocumentFormatTool.readDocxText(source)
        "xlsx" -> DocumentFormatTool.readXlsxText(source)
        "epub" -> readEpubText(source)
        "html", "htm" -> htmlToText(source.readText(Charsets.UTF_8))
        "md" -> markdownToText(source.readText(Charsets.UTF_8))
        else -> source.readText(Charsets.UTF_8)
    }

    fun toHtml(text: String, title: String): String {
        val body = StringBuilder()
        var inList = false
        fun closeList() {
            if (inList) {
                body.append("</ul>\n")
                inList = false
            }
        }
        for (rawLine in text.lines()) {
            val line = rawLine.trimEnd()
            val escaped = escapeHtml(line)
            when {
                line.startsWith("# ") -> {
                    closeList()
                    body.append("<h1>").append(escaped.removePrefix("# ")).append("</h1>\n")
                }
                line.startsWith("## ") -> {
                    closeList()
                    body.append("<h2>").append(escaped.removePrefix("## ")).append("</h2>\n")
                }
                line.startsWith("### ") -> {
                    closeList()
                    body.append("<h3>").append(escaped.removePrefix("### ")).append("</h3>\n")
                }
                line.startsWith("- ") || line.startsWith("* ") -> {
                    if (!inList) {
                        body.append("<ul>\n")
                        inList = true
                    }
                    body.append("<li>").append(escaped.substring(2)).append("</li>\n")
                }
                else -> {
                    closeList()
                    if (line.isNotBlank()) {
                        body.append("<p>").append(escaped).append("</p>\n")
                    }
                }
            }
        }
        closeList()
        return "<!DOCTYPE html>\n<html lang=\"ar\"><head><meta charset=\"utf-8\"><title>${escapeHtml(title)}</title></head>\n<body>\n$body</body></html>\n"
    }

    fun htmlToText(html: String): String = html
        .replace(Regex("(?is)<(script|style).*?</\\1>"), "")
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|div|h[1-6]|li|tr)>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .lineSequence()
        .map { it.trim() }
        .joinToString("\n") { it }
        .trim()

    fun markdownToText(md: String): String = md
        .replace(Regex("(?m)^#{1,6}\\s+"), "")
        .replace(Regex("(?m)^\\s*[-*]\\s+"), "• ")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("`([^`]*)`"), "$1")
        .trim()

    private fun toMarkdown(from: String, text: String): String = when (from) {
        "html", "htm" -> htmlToText(text)
        else -> text
    }

    fun buildEpub(title: String, htmlBody: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val mime = ZipEntry("mimetype").apply { method = ZipEntry.STORED; size = "application/epub+zip".length.toLong(); crc = java.util.zip.CRC32().apply { update("application/epub+zip".toByteArray()) }.value }
            zip.putNextEntry(mime); zip.write("application/epub+zip".toByteArray()); zip.closeEntry()
            putEntry(zip, "META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            putEntry(zip, "OEBPS/content.opf", """<?xml version="1.0" encoding="utf-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="bookid">urn:lamsa:${System.currentTimeMillis()}</dc:identifier><dc:title>${escapeHtml(title)}</dc:title><dc:language>ar</dc:language></metadata><manifest><item id="c1" href="content.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c1"/></spine></package>""")
            putEntry(zip, "OEBPS/content.xhtml", "<!DOCTYPE html>\n<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><meta charset=\"utf-8\"/><title>${escapeHtml(title)}</title></head><body>$htmlBody</body></html>")
        }
        return out.toByteArray()
    }

    fun readEpubText(file: File): String {
        ZipFile(file).use { zf ->
            val xhtml = zf.entries().asSequence()
                .filter { !it.isDirectory && (it.name.endsWith(".xhtml") || it.name.endsWith(".html")) }
                .sortedBy { it.name }
                .firstOrNull() ?: return ""
            return htmlToText(zf.getInputStream(xhtml).bufferedReader(Charsets.UTF_8).readText())
        }
    }

    private fun putEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeHtml(s: String) = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}

/** On-device image pipeline: PNG/JPG/WEBP transcode, resize/crop, and target-KB compression. */
object ImageConverter {

    val FORMATS = setOf("png", "jpg", "jpeg", "webp")

    fun convert(
        source: File,
        targetFormat: String,
        targetKb: Int? = null,
        width: Int? = null,
        height: Int? = null,
        centerCrop: Boolean = false,
    ): File {
        val to = targetFormat.trim().lowercase().removePrefix(".").let { if (it == "jpeg") "jpg" else it }
        require(to in FORMATS) { "Unsupported target image format: $to" }
        val bitmap = BitmapFactory.decodeFile(source.absolutePath)
            ?: throw IOException("Cannot decode image: ${source.absolutePath}")
        val transformed = transform(bitmap, width, height, centerCrop)
        val target = File(source.parentFile, source.nameWithoutExtension + ".$to")
        val compressFormat = when (to) {
            "png" -> Bitmap.CompressFormat.PNG
            "webp" -> Bitmap.CompressFormat.WEBP
            else -> Bitmap.CompressFormat.JPEG
        }

        if (targetKb != null && to != "png") {
            var lo = 1
            var hi = 100
            var best: ByteArray = encode(transformed, compressFormat, hi)
            while (lo <= hi) {
                val mid = (lo + hi) / 2
                val bytes = encode(transformed, compressFormat, mid)
                best = bytes
                if (bytes.size / 1024 > targetKb) hi = mid - 1 else lo = mid + 1
            }
            target.writeBytes(best)
        } else {
            transformed.compress(compressFormat, 90, FileOutputStream(target))
        }
        return target
    }

    private fun transform(bitmap: Bitmap, width: Int?, height: Int?, centerCrop: Boolean): Bitmap {
        var out = bitmap
        if (centerCrop && width != null && height != null) {
            val srcW = bitmap.width
            val srcH = bitmap.height
            val scale = maxOf(width.toFloat() / srcW, height.toFloat() / srcH)
            val cropW = (width / scale).toInt().coerceAtMost(srcW)
            val cropH = (height / scale).toInt().coerceAtMost(srcH)
            val left = (srcW - cropW) / 2
            val top = (srcH - cropH) / 2
            val cropped = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
            out = Bitmap.createScaledBitmap(cropped, width, height, true)
        } else if (width != null && height != null) {
            out = Bitmap.createScaledBitmap(bitmap, width, height, true)
        } else if (width != null) {
            val h = (bitmap.height.toLong() * width / bitmap.width).toInt()
            out = Bitmap.createScaledBitmap(bitmap, width, h, true)
        } else if (height != null) {
            val w = (bitmap.width.toLong() * height / bitmap.height).toInt()
            out = Bitmap.createScaledBitmap(bitmap, w, height, true)
        }
        if (out != bitmap && out != null) bitmap.recycle()
        return out
    }

    private fun encode(bitmap: Bitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(format, quality.coerceIn(1, 100), out)
        return out.toByteArray()
    }
}

/** Pure-JVM archive engine: zip / tar / gz create & extract (zip-slip safe), UTF-8 names. */
object ArchiveEngine {

    val CREATE_FORMATS = setOf("zip", "tar", "gz")
    val EXTRACT_FORMATS = setOf("zip", "tar", "gz", "7z", "rar")

    fun formatOf(file: File): String = when (file.extension.lowercase()) {
        "zip" -> "zip"
        "tar" -> "tar"
        "gz" -> if (file.nameWithoutExtension.endsWith(".tar")) "tar" else "gz"
        "tgz" -> "tar"
        "7z" -> "7z"
        "rar" -> "rar"
        else -> file.extension.lowercase()
    }

    fun createZip(inputs: List<File>, outFile: File): File {
        require(inputs.isNotEmpty()) { "No input files" }
        val commonRoot = inputs.firstOrNull()?.parentFile
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            inputs.forEach { input ->
                val base = input.parentFile?.let { commonRoot }
                val prefix = base?.absolutePath?.trimEnd('/') ?: ""
                input.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.absolutePath.removePrefix(prefix).trimStart('/')
                    zip.putNextEntry(ZipEntry(rel.ifBlank { f.name }))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return outFile
    }

    fun extractZip(archive: File, destDir: File): List<File> {
        val extracted = mutableListOf<File>()
        val dest = destDir.canonicalFile
        dest.mkdirs()
        ZipFile(archive).use { zf ->
            val entries = zf.entries().asSequence().toList()
            for (entry in entries) {
                if (entry.isDirectory) continue
                val target = resolveSafely(dest, entry.name)
                target.parentFile?.mkdirs()
                zf.getInputStream(entry).use { input ->
                    target.outputStream().use { input.copyTo(it) }
                }
                extracted.add(target)
            }
        }
        return extracted
    }

    fun createTar(inputs: List<File>, outFile: File): File {
        require(inputs.isNotEmpty()) { "No input files" }
        val prefix = inputs.first().parentFile?.absolutePath?.trimEnd('/') ?: ""
        TarWriter(FileOutputStream(outFile)).use { writer ->
            inputs.forEach { input ->
                input.walkTopDown().forEach { f ->
                    val rel = f.absolutePath.removePrefix(prefix).trimStart('/').ifBlank { f.name }
                    if (f.isDirectory) {
                        writer.writeHeader(rel.trimEnd('/') + "/", 0L, '5')
                    } else {
                        writer.writeHeader(rel, f.length(), '0')
                        f.inputStream().use { it.copyTo(writer.dataStream, 64 * 1024) }
                        writer.padData(f.length())
                    }
                }
            }
            writer.finish()
        }
        return outFile
    }

    fun extractTar(archive: File, destDir: File): List<File> {
        val dest = destDir.canonicalFile
        dest.mkdirs()
        val extracted = mutableListOf<File>()
        TarReader(archive).use { reader ->
            while (true) {
                val header = reader.nextHeader() ?: break
                if (header.type == '5') {
                    resolveSafely(dest, header.name).mkdirs()
                    reader.skipData(header.size)
                    continue
                }
                if (header.type != '0' && header.type != ' ') {
                    reader.skipData(header.size)
                    continue
                }
                val target = resolveSafely(dest, header.name)
                target.parentFile?.mkdirs()
                reader.readData(header.size, target)
                extracted.add(target)
            }
        }
        return extracted
    }

    fun gzipFile(source: File, outFile: File): File {
        GZIPOutputStream(FileOutputStream(outFile)).use { gz ->
            source.inputStream().use { it.copyTo(gz, 64 * 1024) }
        }
        return outFile
    }

    fun gunzipFile(archive: File, destDir: File): File {
        destDir.mkdirs()
        val name = archive.name.removeSuffix(".gz").ifBlank { archive.name + ".out" }
        val target = File(destDir, name)
        GZIPInputStream(archive.inputStream()).use { gz ->
            target.outputStream().use { gz.copyTo(it, 64 * 1024) }
        }
        return target
    }

    /** 7z extraction, pure JVM (Commons Compress + xz; no binary needed). Zip-slip safe, UTF-8 names. */
    fun extract7z(archive: File, destDir: File): List<File> {
        val dest = destDir.canonicalFile
        dest.mkdirs()
        val extracted = mutableListOf<File>()
        org.apache.commons.compress.archivers.sevenz.SevenZFile(archive).use { seven ->
            while (true) {
                val entry = seven.nextEntry ?: break
                if (entry.isDirectory || entry.name == null) continue
                val target = resolveSafely(dest, entry.name)
                target.parentFile?.mkdirs()
                target.outputStream().use { seven.getInputStream(entry).copyTo(it, 64 * 1024) }
                extracted.add(target)
            }
        }
        return extracted
    }

    /** RAR (formats 1.5–4) extraction, pure JVM via junrar. Zip-slip safe, UTF-8 names. */
    fun extractRar(archive: File, destDir: File): List<File> {
        val dest = destDir.canonicalFile
        dest.mkdirs()
        val extracted = mutableListOf<File>()
        com.github.junrar.Archive(archive).use { rar ->
            if (rar.isEncrypted) throw IOException("RAR is password protected; extraction refused.")
            for (header in rar.fileHeaders) {
                if (header.isDirectory) continue
                val target = resolveSafely(dest, header.fileNameString)
                target.parentFile?.mkdirs()
                rar.extractFile(header, target.outputStream())
                extracted.add(target)
            }
        }
        return extracted
    }

    fun resolveSafely(dest: File, entryName: String): File {
        val segments = entryName.replace('\\', '/').split('/')
        if (segments.any { it == ".." }) {
            throw IOException("Blocked archive path escape: $entryName")
        }
        val normalized = segments.filter { it.isNotBlank() && it != "." }.joinToString("/")
        val target = File(dest, normalized)
        if (!target.canonicalPath.startsWith(dest.canonicalPath + File.separator)) {
            throw IOException("Blocked archive path escape: $entryName")
        }
        return target
    }
}

/** Minimal POSIX ustar writer/reader with UTF-8 names (sufficient for text/code/media archives). */
private class TarWriter(private val out: FileOutputStream) : java.io.Closeable {

    val dataStream: FileOutputStream get() = out

    fun writeHeader(name: String, size: Long, type: Char) {
        val header = ByteArray(512)
        val nameBytes = name.toByteArray(Charsets.UTF_8).copyOfRange(0, minOf(100, name.toByteArray(Charsets.UTF_8).size))
        nameBytes.copyInto(header)
        octal(header, 100, 8, "644")
        octal(header, 108, 8, "0")
        octal(header, 116, 8, "0")
        octal(header, 124, 12, size)
        octal(header, 136, 12, System.currentTimeMillis() / 1000)
        header[156] = type.code.toByte()
        "ustar".toByteArray().copyInto(header, 257)
        "00".toByteArray().copyInto(header, 263)
        var sum = 0L
        header.forEachIndexed { i, b -> sum += if (i in 148..155) 32 else b.toLong() and 0xFF }
        octal(header, 148, 8, sum)
        out.write(header)
    }

    fun padData(size: Long) {
        val rem = (512 - (size % 512)).toInt() % 512
        if (rem > 0) out.write(ByteArray(rem))
    }

    fun finish() {
        out.write(ByteArray(1024))
    }

    private fun octal(header: ByteArray, offset: Int, length: Int, value: String) {
        val text = value.padStart(length - 1, '0') + "\u0000"
        text.toByteArray(Charsets.US_ASCII).copyInto(header, offset, 0, length)
    }

    private fun octal(header: ByteArray, offset: Int, length: Int, value: Long) =
        octal(header, offset, length, java.lang.Long.toOctalString(value))

    override fun close() = out.close()
}

private class TarReader(private val file: File) : java.io.Closeable {

    private val stream = file.inputStream().buffered()

    data class Header(val name: String, val size: Long, val type: Char)

    fun nextHeader(): Header? {
        val header = ByteArray(512)
        var read = 0
        while (read < 512) {
            val n = stream.read(header, read, 512 - read)
            if (n == -1) return null
            read += n
        }
        if (header.all { it.toInt() == 0 }) return null
        var size = 0L
        for (i in 124 until 136) {
            val b = header[i].toInt() and 0xFF
            if (b == 0 || b == ' '.code) break
            size = size * 8 + (b - '0'.code)
        }
        var nameEnd = 100
        while (nameEnd > 0 && header[nameEnd - 1].toInt() == 0) nameEnd--
        val name = String(header, 0, nameEnd, Charsets.UTF_8)
        return Header(name, size, header[156].toInt().toChar())
    }

    fun skipData(size: Long) {
        val rem = ((512 - (size % 512)) % 512).toInt()
        val total = size + rem
        var left = total
        val buf = ByteArray(64 * 1024)
        while (left > 0) {
            val n = stream.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
            if (n == -1) break
            left -= n
        }
    }

    fun readData(size: Long, target: File) {
        target.outputStream().use { out ->
            var left = size
            val buf = ByteArray(64 * 1024)
            while (left > 0) {
                val n = stream.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                if (n == -1) break
                out.write(buf, 0, n)
                left -= n
            }
        }
        val padding = ((512 - (size % 512)) % 512).toInt()
        if (padding > 0) {
            val skip = ByteArray(padding)
            stream.read(skip)
        }
    }

    override fun close() = stream.close()
}

/**
 * WP-9 tool module: `convert_file` (documents/images/media) and `archive_tool`
 * (create/extract zip, tar, gz; 7z/rar extraction pure JVM).
 */
class ConversionToolModule(
    private val workspaceRoot: File,
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
    private val runtime: OnDeviceRuntime? = null,
    /** Called with every produced file (MediaStore/MediaScanner publication on device). */
    private val mediaScanner: ((File) -> Unit)? = null,
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_CONVERT,
            description = "Convert a file between formats: documents (txt/md/html/pdf/docx/xlsx/csv/epub), " +
                "images (png/jpg/webp with optional resize/crop/target-KB compression) and media via on-demand ffmpeg.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "path" to ToolSchema.str("Absolute path or workspace-relative path of the source file."),
                    "to" to ToolSchema.str("Target format extension, e.g. html, pdf, docx, xlsx, epub, jpg, webp, mp3."),
                    "width" to ToolSchema.number("Optional image width in px."),
                    "height" to ToolSchema.number("Optional image height in px."),
                    "quality_kb" to ToolSchema.number("Optional target size in KB for lossy image compression."),
                    "center_crop" to ToolSchema.str("Optional 'true' to crop-to-fill when resizing images."),
                ),
                required = listOf("path", "to"),
            ),
        ),
        ToolSpec(
            name = TOOL_ARCHIVE,
            description = "Create or extract archives: zip/tar/gz natively, 7z and rar extraction fully on-device (pure JVM, no runtime binaries).",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "action" to ToolSchema.str("'create' or 'extract'."),
                    "paths" to ToolSchema.str("For create: one path, or a JSON array of paths to pack."),
                    "archive" to ToolSchema.str("For extract: path of the archive. For create: output archive path."),
                    "dest_dir" to ToolSchema.str("For extract: output directory (default '<archive>_extracted')."),
                ),
                required = listOf("action"),
            ),
        ),
    )

    override val offered: Set<String>
        get() = if (gate.isEnabled(ExtendedCapability.DOCUMENT_FORMATS)) {
            setOf(TOOL_CONVERT, TOOL_ARCHIVE)
        } else {
            emptySet()
        }

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val check = gate.check(ExtendedCapability.DOCUMENT_FORMATS)
        if (check is CapabilityGateResult.Denied) {
            return ToolResult("ERROR: ${check.reason}", null, null, null)
        }
        return runCatching {
            when (name) {
                TOOL_CONVERT -> convertFile(args)
                TOOL_ARCHIVE -> archiveTool(args)
                else -> ToolResult("ERROR: Unknown conversion tool '$name'.", null, null, null)
            }
        }.getOrElse { err ->
            ToolResult("ERROR: ${err.message ?: err.javaClass.simpleName}", null, null, null)
        }
    }

    private fun convertFile(args: JsonObject): ToolResult {
        val rawPath = args["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val to = args["to"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (rawPath.isEmpty() || to.isEmpty()) {
            return ToolResult("ERROR: path and to are required.", null, null, null)
        }
        val source = resolve(rawPath)
        if (!source.isFile) {
            return ToolResult("ERROR: File not found: ${source.absolutePath}", null, null, null)
        }
        val width = args["width"]?.jsonPrimitive?.intOrNull
        val height = args["height"]?.jsonPrimitive?.intOrNull
        val qualityKb = args["quality_kb"]?.jsonPrimitive?.intOrNull
        val centerCrop = args["center_crop"]?.jsonPrimitive?.booleanOrNull ?: false

        val target: File = when (source.extension.lowercase().removePrefix(".")) {
            in ImageConverter.FORMATS -> ImageConverter.convert(source, to, qualityKb, width, height, centerCrop)
            in setOf("mp4", "mkv", "webm", "mp3", "wav", "aac", "m4a", "gif", "flac", "ogg") -> mediaConvert(source, to)
            else -> DocumentConverter.convert(source, to)
        }
        mediaScanner?.invoke(target)
        return ToolResult(
            "OK: Converted '${source.name}' to ${target.name} (${target.length()} bytes) at ${target.absolutePath}",
            null,
            null,
            null,
        )
    }

    /** Media conversion chains through the WP-8 on-demand ffmpeg (never re-installs). */
    private fun mediaConvert(source: File, to: String): File {
        val ffmpeg = findBinary("ffmpeg")
            ?: throw IOException("ffmpeg is not available: enable the hidden runtime (WP-8) or install it, then retry.")
        val target = File(source.parentFile, source.nameWithoutExtension + "." + to.trim().lowercase().removePrefix("."))
        val pb = ProcessBuilder(ffmpeg.absolutePath, "-y", "-i", source.absolutePath, target.absolutePath)
            .redirectErrorStream(true)
        OnDeviceRuntime.prependPath(pb.environment(), runtime?.binDir ?: File("/nonexistent"))
        val process = pb.start()
        val finished = process.waitFor(120, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            throw IOException("ffmpeg conversion timed out after 120s")
        }
        if (process.exitValue() != 0 || !target.isFile) {
            val log = process.inputStream.bufferedReader().readText().take(400)
            throw IOException("ffmpeg failed (exit ${process.exitValue()}): $log")
        }
        return target
    }

    private fun findBinary(name: String): File? {
        runtime?.let { r ->
            val candidate = File(r.binDir, name)
            if (candidate.isFile) return candidate
        }
        listOf("/system/bin", "/system/xbin", "/usr/bin", "/usr/local/bin").forEach { dir ->
            val candidate = File(dir, name)
            if (candidate.isFile) return candidate
        }
        return null
    }

    private fun archiveTool(args: JsonObject): ToolResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        return when (action) {
            "create" -> archiveCreate(args)
            "extract" -> archiveExtract(args)
            else -> ToolResult("ERROR: action must be 'create' or 'extract'.", null, null, null)
        }
    }

    private fun archiveCreate(args: JsonObject): ToolResult {
        val pathsNode = args["paths"]
        val pathsRaw = if (pathsNode is kotlinx.serialization.json.JsonPrimitive) pathsNode.contentOrNull?.trim().orEmpty() else ""
        val arrayPaths = (pathsNode as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.trim() }
            .orEmpty()
        val inputs = (if (arrayPaths.isNotEmpty()) arrayPaths else pathsRaw.split(',', ':').map { it.trim() })
            .filter { it.isNotEmpty() }
            .map { resolve(it) }
        if (inputs.isEmpty() || inputs.any { !it.exists() }) {
            return ToolResult("ERROR: every input path must exist.", null, null, null)
        }
        val archivePath = args["archive"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val format = args["format"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
            .ifBlank { ArchiveEngine.formatOf(File(archivePath.ifBlank { "out.zip" })) }
        val outFile = resolve(archivePath.ifBlank { "lamsa_archive.$format" })
        val produced: File = when (format) {
            "zip" -> ArchiveEngine.createZip(inputs, outFile)
            "tar" -> ArchiveEngine.createTar(inputs, outFile)
            "gz" -> ArchiveEngine.gzipFile(inputs.first(), outFile)
            "7z", "rar" -> return ToolResult("ERROR: 7z/rar creation needs the 7z binary; use zip or tar instead.", null, null, null)
            else -> return ToolResult("ERROR: Unsupported archive format '$format'.", null, null, null)
        }
        mediaScanner?.invoke(produced)
        return ToolResult("OK: Created ${produced.name} (${produced.length()} bytes) with ${inputs.size} input(s).", null, null, null)
    }

    private fun archiveExtract(args: JsonObject): ToolResult {
        val archiveRaw = args["archive"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (archiveRaw.isEmpty()) return ToolResult("ERROR: archive path is required for extract.", null, null, null)
        val archive = resolve(archiveRaw)
        if (!archive.isFile) return ToolResult("ERROR: Archive not found: ${archive.absolutePath}", null, null, null)
        val format = args["format"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
            .ifBlank { ArchiveEngine.formatOf(archive) }
        val destRel = args["dest_dir"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { archive.nameWithoutExtension + "_extracted" }
        val dest = resolve(destRel)
        val extracted: List<File> = when (format) {
            "zip" -> ArchiveEngine.extractZip(archive, dest)
            "tar" -> ArchiveEngine.extractTar(archive, dest)
            "gz" -> listOf(ArchiveEngine.gunzipFile(archive, dest))
            "7z" -> ArchiveEngine.extract7z(archive, dest)
            "rar" -> ArchiveEngine.extractRar(archive, dest)
            else -> return ToolResult("ERROR: Unsupported archive format '$format'.", null, null, null)
        }
        extracted.forEach { mediaScanner?.invoke(it) }
        return ToolResult(
            "OK: Extracted ${extracted.size} file(s) from ${archive.name} into ${dest.absolutePath}:\n" +
                extracted.take(30).joinToString("\n") { "- ${it.relativeToOrSelf(dest)}" },
            null,
            null,
            null,
        )
    }


    /** Absolute device paths (e.g. /storage/emulated/0/Download) pass through; relative paths live in the workspace. */
    private fun resolve(raw: String): File {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("/")) File(trimmed) else File(workspaceRoot, trimmed)
    }

    companion object {
        const val TOOL_CONVERT = "convert_file"
        const val TOOL_ARCHIVE = "archive_tool"
    }
}
