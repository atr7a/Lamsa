package com.lamsa.agent.tools

import com.lamsa.agent.core.ToolContext
import com.lamsa.agent.core.ToolModule
import com.lamsa.agent.core.ToolResult
import com.lamsa.agent.core.ToolSchema
import com.lamsa.agent.model.ToolSpec
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.CapabilityGateResult
import com.lamsa.agent.policy.ExtendedCapability
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin universal document creator and reader supporting:
 * `PDF`, `DOCX`, `XLSX`, `CSV`, `JSON`, `Markdown`, `HTML`, `TXT`, and `ZIP`.
 */
class DocumentFormatTool(
    private val workspaceRoot: File,
    private val gate: CapabilityAccessGate = CapabilityAccessGate.DENY_ALL,
) : ToolModule {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            name = TOOL_READ,
            description = "Read and extract readable text from PDF, DOCX, XLSX, CSV, JSON, Markdown, HTML, TXT, or ZIP files inside the workspace or /storage/emulated/0/Download.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "path" to ToolSchema.str("Relative path inside workspace or absolute path under /storage/emulated/0/ (e.g. /storage/emulated/0/Download/report.md)."),
                ),
                required = listOf("path"),
            ),
        ),
        ToolSpec(
            name = TOOL_CREATE,
            description = "Create a real document in PDF, DOCX, XLSX, CSV, JSON, Markdown, HTML, TXT, or ZIP format inside the workspace.",
            parameters = ToolSchema.obj(
                properties = mapOf(
                    "path" to ToolSchema.str("Output relative path including extension (e.g. notes/plan.pdf, sheet.xlsx, doc.docx)."),
                    "content" to ToolSchema.str("Document body text (for XLSX/CSV use comma-separated lines)."),
                    "title" to ToolSchema.str("Optional document title."),
                ),
                required = listOf("path", "content"),
            ),
        ),
    )

    override val offered: Set<String>
        get() = if (gate.isEnabled(ExtendedCapability.DOCUMENT_FORMATS)) setOf(TOOL_READ, TOOL_CREATE) else emptySet()

    override suspend fun run(name: String, args: JsonObject, context: ToolContext): ToolResult {
        val verdict = gate.check(ExtendedCapability.DOCUMENT_FORMATS)
        if (verdict is CapabilityGateResult.Denied) return ToolResult(verdict.reason, null, null, null)
        return try {
            val out = when (name) {
                TOOL_READ -> {
                    val path = (args["path"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (path.isBlank()) return ToolResult("ERROR: path is required.", null, null, null)
                    val file = resolveReadable(path)
                    "OK: Read ${file.name}:\n${readDocument(file)}"
                }
                TOOL_CREATE -> {
                    val path = (args["path"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    val content = (args["content"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                    val title = (args["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    if (path.isBlank()) return ToolResult("ERROR: path is required.", null, null, null)
                    val file = resolveSafe(path)
                    createDocument(file, content, title)
                    "OK: Created ${file.name} (${file.length()} bytes)."
                }
                else -> "ERROR: Unknown document tool '$name'."
            }
            ToolResult(out, null, null, null)
        } catch (e: Exception) {
            ToolResult("ERROR: Document operation failed: ${e.message}", null, null, null)
        }
    }

    fun createDocument(targetFile: File, content: String, title: String = ""): File {
        targetFile.parentFile?.mkdirs()
        when (targetFile.extension.lowercase()) {
            "pdf" -> targetFile.writeBytes(buildSimplePdf(title.ifBlank { targetFile.nameWithoutExtension }, content))
            "docx" -> targetFile.writeBytes(buildDocx(title.ifBlank { targetFile.nameWithoutExtension }, content))
            "xlsx" -> targetFile.writeBytes(buildXlsx(content))
            "html", "htm" -> {
                val safeTitle = escapeXml(title.ifBlank { targetFile.nameWithoutExtension })
                val html = "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>$safeTitle</title></head><body><h1>$safeTitle</h1><pre>${escapeXml(content)}</pre></body></html>"
                targetFile.writeText(html, Charsets.UTF_8)
            }
            "zip" -> {
                ByteArrayOutputStream().use { baos ->
                    ZipOutputStream(baos).use { zos ->
                        zos.putNextEntry(ZipEntry("${targetFile.nameWithoutExtension}.txt"))
                        zos.write(content.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                    targetFile.writeBytes(baos.toByteArray())
                }
            }
            else -> targetFile.writeText(content, Charsets.UTF_8)
        }
        return targetFile
    }

    fun readDocument(file: File): String {
        require(file.exists() && file.isFile) { "File not found: ${file.name}" }
        return when (file.extension.lowercase()) {
            "docx" -> readDocxText(file)
            "xlsx" -> readXlsxText(file)
            "pdf" -> readSimplePdfText(file.readBytes())
            "html", "htm" -> Jsoup.parse(file.readText(Charsets.UTF_8)).text()
            "zip" -> ZipFile(file).use { zf ->
                zf.entries().toList().joinToString("\n") { "• ${it.name} (${it.size} B)" }
            }
            else -> file.readText(Charsets.UTF_8)
        }
    }

    private fun resolveReadable(rawPath: String): File {
        val cleaned = rawPath.trim().removePrefix("file://")
        require(!cleaned.contains("..")) { "Path traversal is not allowed: $rawPath" }
        val direct = File(cleaned)
        if (direct.isAbsolute) {
            val canon = direct.canonicalFile
            val root = workspaceRoot.canonicalFile
            val allowed = canon.path.startsWith(root.path + File.separator) ||
                canon.path == root.path ||
                canon.path.startsWith("/storage/emulated/0/")
            require(allowed) { "Path escapes allowed storage roots: $rawPath" }
            if (canon.exists()) return canon
        }
        val inWorkspace = resolveSafe(cleaned)
        if (inWorkspace.exists()) return inWorkspace
        val inDownload = File("/storage/emulated/0/Download", cleaned.removePrefix("/"))
        if (inDownload.exists()) return inDownload
        return inWorkspace
    }

    private fun resolveSafe(relativePath: String): File {
        val root = workspaceRoot.canonicalFile
        val target = File(root, relativePath).canonicalFile
        require(target.path.startsWith(root.path + File.separator)) {
            "Path escapes workspace root: $relativePath"
        }
        return target
    }

    companion object {
        const val TOOL_READ = "read_document"
        const val TOOL_CREATE = "create_document"
        val SUPPORTED_EXTENSIONS = setOf("pdf", "docx", "xlsx", "csv", "json", "md", "markdown", "html", "htm", "txt", "zip")

        /** Generates a standards-compliant PDF 1.4 file with clean cross-reference offsets. */
        fun buildSimplePdf(title: String, body: String): ByteArray {
            val lines = (listOf(title, "") + body.lines()).take(60)
            val contentStream = buildString {
                append("BT\n/F1 12 Tf\n50 760 Td\n15 TL\n")
                lines.forEachIndexed { idx, line ->
                    val safe = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
                    if (idx == 0) append("($safe) Tj\n") else append("T* ($safe) Tj\n")
                }
                append("ET\n")
            }
            val streamBytes = contentStream.toByteArray(Charsets.ISO_8859_1)
            val objects = listOf(
                "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
                "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
                "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >> endobj\n",
                "4 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n",
                "5 0 obj << /Length ${streamBytes.size} >> stream\n$contentStream\nendstream endobj\n",
            )
            val out = ByteArrayOutputStream()
            val header = "%PDF-1.4\n"
            out.write(header.toByteArray(Charsets.ISO_8859_1))
            val offsets = mutableListOf(0)
            for (obj in objects) {
                offsets += out.size()
                out.write(obj.toByteArray(Charsets.ISO_8859_1))
            }
            val xrefOffset = out.size()
            val xref = buildString {
                append("xref\n0 ${objects.size + 1}\n")
                append("0000000000 65535 f \n")
                for (i in 1 until offsets.size) {
                    append(String.format(java.util.Locale.US, "%010d 00000 n \n", offsets[i]))
                }
                append("trailer << /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
            }
            out.write(xref.toByteArray(Charsets.ISO_8859_1))
            return out.toByteArray()
        }

        fun readSimplePdfText(bytes: ByteArray): String {
            val raw = String(bytes, Charsets.ISO_8859_1)
            val matches = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*Tj").findAll(raw)
                .map { it.groupValues[1].replace("\\(", "(").replace("\\)", ")").replace("\\\\", "\\") }
                .toList()
            return if (matches.isNotEmpty()) matches.joinToString("\n").trim() else raw.take(2000)
        }

        fun buildDocx(title: String, body: String): ByteArray {
            val paragraphs = (listOf(title) + body.lines()).joinToString("") { line ->
                "<w:p><w:r><w:t xml:space=\"preserve\">${escapeXml(line)}</w:t></w:r></w:p>"
            }
            val docXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paragraphs</w:body></w:document>"""
            val contentTypes = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""
            val rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            return zipEntries(
                "[Content_Types].xml" to contentTypes,
                "_rels/.rels" to rels,
                "word/document.xml" to docXml,
            )
        }

        fun readDocxText(file: File): String = ZipFile(file).use { zf ->
            val entry = zf.getEntry("word/document.xml") ?: return ""
            val xml = zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
            Regex("<w:t[^>]*>(.*?)</w:t>").findAll(xml)
                .map { unescapeXml(it.groupValues[1]) }
                .joinToString("\n")
        }

        fun buildXlsx(csvBody: String): ByteArray {
            val rowsXml = csvBody.lines().filter { it.isNotBlank() }.mapIndexed { rIdx, line ->
                val cells = line.split(",").mapIndexed { cIdx, cell ->
                    val col = ('A'.code + (cIdx % 26)).toChar()
                    val ref = "$col${rIdx + 1}"
                    "<c r=\"$ref\" t=\"inlineStr\"><is><t>${escapeXml(cell.trim())}</t></is></c>"
                }.joinToString("")
                "<row r=\"${rIdx + 1}\">$cells</row>"
            }.joinToString("")
            val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$rowsXml</sheetData></worksheet>"""
            val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>"""
            val wbRels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"""
            val contentTypes = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
            val rels = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            return zipEntries(
                "[Content_Types].xml" to contentTypes,
                "_rels/.rels" to rels,
                "xl/workbook.xml" to workbookXml,
                "xl/_rels/workbook.xml.rels" to wbRels,
                "xl/worksheets/sheet1.xml" to sheetXml,
            )
        }

        fun readXlsxText(file: File): String = ZipFile(file).use { zf ->
            val entry = zf.getEntry("xl/worksheets/sheet1.xml") ?: return ""
            val xml = zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
            Regex("<row[^>]*>(.*?)</row>").findAll(xml).map { rowMatch ->
                Regex("<t[^>]*>(.*?)</t>").findAll(rowMatch.groupValues[1])
                    .map { unescapeXml(it.groupValues[1]) }
                    .joinToString(", ")
            }.joinToString("\n")
        }

        private fun zipEntries(vararg entries: Pair<String, String>): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zos ->
                for ((name, content) in entries) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            return out.toByteArray()
        }

        private fun escapeXml(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        private fun unescapeXml(s: String): String = s
            .replace("&quot;", "\"")
            .replace("&gt;", ">")
            .replace("&lt;", "<")
            .replace("&amp;", "&")
    }
}
