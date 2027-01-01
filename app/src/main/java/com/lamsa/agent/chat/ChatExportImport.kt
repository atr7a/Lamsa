package com.lamsa.agent.chat

import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream

/** Local-only import. The caller must pass a file explicitly selected by the user. */
object ChatExportImport {
    data class ParsedExport(val format: String, val conversations: List<RestoredConversation>, val ignoredEntries: Int = 0)
    private data class Line(val role: MessageRole, val text: String, val at: Long)

    private const val MAX_FILE = 96 * 1024 * 1024
    private const val MAX_ZIP_ENTRY = 48 * 1024 * 1024
    private const val MAX_ZIP_TOTAL = 160L * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 600
    private const val MAX_MESSAGES = 100_000
    private const val MESSAGE_STRIDE = 100_000L

    private val waBracket = Regex("""^\[([0-9./-]+),\s*([0-9: ]+(?:AM|PM|am|pm)?)\]\s*[-–]?\s*([^:]+):\s?(.*)$""")
    private val waPlain = Regex("""^([0-9./-]+),\s*([0-9: ]+(?:AM|PM|am|pm)?)\s[-–]\s([^:]+):\s?(.*)$""")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(fileName: String, input: InputStream): ParsedExport {
        val name = fileName.substringAfterLast('/').ifBlank { "chat-export" }
        val buffered = input.buffered()
        buffered.mark(4)
        val signature = ByteArray(4)
        val signatureLength = buffered.read(signature)
        buffered.reset()
        val isZip = name.endsWith(".zip", true) ||
            (signatureLength == 4 && signature.contentEquals(byteArrayOf(0x50, 0x4b, 0x03, 0x04)))
        if (isZip) return parseZip(buffered)
        val bytes = readLimited(buffered, MAX_FILE)
        return parseOne(name, String(bytes, StandardCharsets.UTF_8))
            ?: throw IllegalArgumentException("No supported chat export was found in '$name'.")
    }

    fun parseText(fileName: String, content: String): ParsedExport {
        require(content.toByteArray(StandardCharsets.UTF_8).size <= MAX_FILE) { "This export exceeds the safe import size limit." }
        return parseOne(fileName, content)
            ?: throw IllegalArgumentException("The file does not match a supported conversation export.")
    }

    private fun parseZip(input: InputStream): ParsedExport {
        val conversations = ArrayList<RestoredConversation>()
        val formats = linkedSetOf<String>()
        var ignored = 0
        var entries = 0
        var expanded = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    entries++
                    require(entries <= MAX_ZIP_ENTRIES) { "The archive contains too many files." }
                    val name = entry.name.lowercase(Locale.ROOT)
                    if (name.endsWith(".json") || name.endsWith(".txt")) {
                        val bytes = readLimited(zip, MAX_ZIP_ENTRY)
                        expanded += bytes.size
                        require(expanded <= MAX_ZIP_TOTAL) { "The expanded archive exceeds the safe import limit." }
                        val parsed = runCatching {
                            parseOne(entry.name, String(bytes, StandardCharsets.UTF_8))
                        }.getOrNull()
                        if (parsed == null || parsed.conversations.isEmpty()) ignored++
                        else {
                            formats += parsed.format
                            conversations += parsed.conversations
                            ignored += parsed.ignoredEntries
                        }
                    } else ignored++
                }
                zip.closeEntry()
            }
        }
        val merged = conversations.groupBy { it.id }.values.mapNotNull { group ->
            val first = group.first()
            val combined = group.flatMap { it.messages }
                .distinctBy { listOf(it.role.name, it.createdAt.toString(), it.text).joinToString("\u0000") }
            if (combined.isEmpty()) return@mapNotNull null
            val ordered = if (combined.all { it.createdAt > 0L }) combined.sortedBy { it.createdAt } else combined
            first.copy(
                updatedAt = maxOf(group.maxOfOrNull { it.updatedAt } ?: 0L, ordered.maxOfOrNull { it.createdAt } ?: 0L),
                thirdPartySeen = true,
                messages = ordered.take(MAX_MESSAGES).mapIndexed { i, m -> m.copy(id = first.id * MESSAGE_STRIDE + i) },
            )
        }
        require(merged.isNotEmpty()) {
            "No supported chats were found in this ZIP. Choose ChatGPT, Claude, DeepSeek, Meta, Telegram or WhatsApp data."
        }
        return ParsedExport(if (formats.size == 1) formats.first() else "Mixed ZIP export", merged, ignored)
    }

    private fun parseOne(fileName: String, raw: String): ParsedExport? {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return null
        if (fileName.endsWith(".txt", true) || (!text.startsWith("{") && !text.startsWith("["))) {
            return parseWhatsApp(fileName, text)
        }
        val root = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return null
        if (root is JsonObject && looksDeepSeek(root)) {
            return ParsedExport("DeepSeek JSON", DeepSeekImport.parse(text).map { it.conversation })
        }
        if (root is JsonArray) {
            val parsed = root.mapNotNull { (it as? JsonObject)?.let { obj -> parseConversationObject(obj, fileName) } }
            return parsed.takeIf { it.isNotEmpty() }?.let { ParsedExport(detectFormat(root), it) }
        }
        val obj = root as? JsonObject ?: return null
        val ownConversations = obj["conversations"] as? JsonArray
        if (ownConversations != null) {
            val parsed = ownConversations.mapNotNull { (it as? JsonObject)?.let { item -> parseConversationObject(item, fileName) } }
            return parsed.takeIf { it.isNotEmpty() }?.let {
                ParsedExport(if (obj.string("app") == "Lamsa") "Lamsa JSON" else detectFormat(ownConversations), it)
            }
        }
        val telegram = (obj["chats"] as? JsonObject)?.get("list") as? JsonArray
        if (telegram != null) {
            val parsed = telegram.mapNotNull { (it as? JsonObject)?.let { chat -> parseTelegram(chat, obj, fileName) } }
            return parsed.takeIf { it.isNotEmpty() }?.let { ParsedExport("Telegram Desktop JSON", it) }
        }
        return parseConversationObject(obj, fileName)?.let { item ->
            val format = when {
                obj["mapping"] is JsonObject -> "ChatGPT JSON"
                obj["chat_messages"] is JsonArray -> "Claude JSON"
                obj["participants"] != null -> "Meta Messenger / Instagram JSON"
                else -> "JSON conversation export"
            }
            ParsedExport(format, listOf(item))
        }
    }

    private fun detectFormat(array: JsonArray): String {
        val first = array.firstOrNull() as? JsonObject ?: return "JSON conversation export"
        return when {
            first["mapping"] is JsonObject -> "ChatGPT JSON"
            first["chat_messages"] is JsonArray -> "Claude JSON"
            first["participants"] != null -> "Meta Messenger / Instagram JSON"
            else -> "JSON conversation export"
        }
    }

    private fun parseConversationObject(obj: JsonObject, fileName: String): RestoredConversation? {
        if (obj["mapping"] is JsonObject) return parseChatGpt(obj, fileName)
        if (obj["participants"] != null && obj["messages"] is JsonArray) return parseMeta(obj, fileName)
        if (obj["chat_messages"] is JsonArray) return parseGeneric(obj, fileName, "Claude")
        if (obj["messages"] is JsonArray) return parseGeneric(obj, fileName, obj.string("app") ?: "JSON")
        return null
    }

    private fun looksDeepSeek(obj: JsonObject): Boolean =
        obj["id"] != null && (obj["messages"] as? JsonArray)?.any { (it as? JsonObject)?.get("fragments") != null } == true

    /** ChatGPT conversations.json: follow current_node through the mapping's parent links. */
    private fun parseChatGpt(obj: JsonObject, fileName: String): RestoredConversation? {
        val mapping = obj["mapping"] as? JsonObject ?: return null
        val nodes = mapping.mapNotNull { (key, value) ->
            (value as? JsonObject)?.let { (it.string("id") ?: key) to it }
        }.toMap()
        if (nodes.isEmpty()) return null
        val parentIds = nodes.values.mapNotNull { it.string("parent") ?: it.string("parent_id") }.toSet()
        val leaf = obj.string("current_node")?.takeIf { it in nodes } ?: nodes.keys.lastOrNull { it !in parentIds } ?: return null
        val path = ArrayList<JsonObject>()
        val seen = mutableSetOf<String>()
        var id: String? = leaf
        while (id != null && seen.add(id)) {
            val node = nodes[id] ?: break
            path += node
            id = node.string("parent") ?: node.string("parent_id")
        }
        path.reverse()
        val lines = path.mapNotNull { node ->
            val msg = node["message"] as? JsonObject ?: return@mapNotNull null
            val metadata = msg["metadata"] as? JsonObject
            if (metadata?.boolean("is_visually_hidden_from_conversation") == true) return@mapNotNull null
            val author = msg["author"] as? JsonObject
            val messageRole = role(author?.string("role")) ?: return@mapNotNull null
            val body = textOf(msg["content"]).ifBlank { return@mapNotNull null }
            Line(messageRole, body, timestamp(msg["create_time"] ?: msg["created_at"]))
        }
        val key = obj.string("id") ?: obj.string("conversation_id") ?: "$fileName|${obj.string("title")}"
        return build("chatgpt|$key", obj.string("title") ?: "ChatGPT conversation", lines)
    }

    /** Meta message_1.json / message_N.json files used by both Facebook Messenger and Instagram. */
    private fun parseMeta(obj: JsonObject, fileName: String): RestoredConversation? {
        val messages = (obj["messages"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        if (messages.isEmpty()) return null
        val people = (obj["participants"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonObject)?.string("name") ?: (it as? JsonPrimitive)?.contentOrNull
        }
        val owner = people.firstOrNull { it.equals("you", true) || it.equals("me", true) }
            ?: messages.mapNotNull { it.string("sender_name") }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val lines = messages.mapNotNull { msg ->
            val sender = msg.string("sender_name") ?: return@mapNotNull null
            val content = buildString {
                append(textOf(msg["content"]))
                for (field in listOf("photos", "videos", "audio_files", "files", "gifs")) {
                    val count = (msg[field] as? JsonArray)?.size ?: 0
                    if (count > 0) {
                        if (isNotEmpty()) append("\n")
                        append("[${field.removeSuffix("_files").removeSuffix("s")} attachment")
                        if (count > 1) append(" ×$count")
                        append("]")
                    }
                }
                msg.string("share")?.let { if (it.isNotBlank()) append("\n[Shared link: $it]") }
            }.trim()
            if (content.isBlank()) return@mapNotNull null
            val messageRole = if (owner != null && sender.equals(owner, true)) MessageRole.USER else MessageRole.ASSISTANT
            Line(messageRole, repairMetaUtf8(content), timestamp(msg["timestamp_ms"] ?: msg["timestamp"]))
        }
        val chatKey = obj.string("thread_path") ?: fileName.substringBeforeLast('/', fileName)
        return build(
            "meta|$chatKey",
            obj.string("title") ?: people.firstOrNull() ?: "Social conversation",
            lines,
        )
    }

    /** Telegram Desktop result.json or a single exported chat JSON object. */
    private fun parseTelegram(chat: JsonObject, root: JsonObject, fileName: String): RestoredConversation? {
        val messages = (chat["messages"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        if (messages.isEmpty()) return null
        val profile = root["personal_information"] as? JsonObject
        val ownId = profile?.string("user_id") ?: root.string("user_id")
        val ownName = profile?.string("first_name")
        val lines = messages.mapNotNull { msg ->
            val body = textOf(msg["text"]).ifBlank { return@mapNotNull null }
            val fromId = msg.string("from_id")
            val fromName = msg.string("from")
            val mine = msg.boolean("is_outgoing") == true || msg.boolean("out") == true ||
                (ownId != null && fromId?.removePrefix("user") == ownId.removePrefix("user")) ||
                (ownName != null && fromName.equals(ownName, true))
            Line(if (mine) MessageRole.USER else MessageRole.ASSISTANT, body,
                timestamp(msg["date_unixtime"] ?: msg["date"] ?: msg["timestamp"]))
        }
        val chatId = chat.string("id") ?: chat.string("name") ?: fileName
        return build("telegram|$chatId", chat.string("name") ?: "Telegram chat", lines)
    }

    /** Claude conversations.json and Lamsa/native JSON message arrays. */
    private fun parseGeneric(obj: JsonObject, fileName: String, source: String): RestoredConversation? {
        val messageArray = (obj["chat_messages"] ?: obj["messages"] ?: obj["turns"]) as? JsonArray ?: return null
        val people = (obj["participants"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.string("name") ?: (it as? JsonPrimitive)?.contentOrNull }
        val owner = people.firstOrNull { it.equals("you", true) || it.equals("me", true) }
        val lines = messageArray.mapIndexedNotNull { index, element ->
            val msg = element as? JsonObject ?: return@mapIndexedNotNull null
            val sender = msg.string("sender") ?: msg.string("role") ?: msg.string("author")
            if (sender?.lowercase(Locale.ROOT) in setOf("system", "developer", "tool", "tool_use", "tool_result")) return@mapIndexedNotNull null
            val messageRole = role(sender) ?: if (msg["sender_name"] != null) {
                if (owner != null && msg.string("sender_name").equals(owner, true)) MessageRole.USER else MessageRole.ASSISTANT
            } else if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT
            val body = textOf(msg["text"] ?: msg["content"] ?: msg["message"] ?: msg["parts"])
                .ifBlank { return@mapIndexedNotNull null }
            Line(messageRole, body, timestamp(msg["created_at"] ?: msg["timestamp_ms"] ?: msg["timestamp"] ?: msg["date"]))
        }
        val key = obj.string("uuid") ?: obj.string("conversation_uuid") ?: obj.string("conversation_id")
            ?: obj.string("id") ?: obj.string("thread_path") ?: "$fileName|${obj.string("name") ?: obj.string("title")}"
        val title = obj.string("name") ?: obj.string("title") ?: obj.string("conversation_name") ?: "Imported conversation"
        return build("$source|$key", title, lines)
    }

    /** WhatsApp's text export. Continuation lines are retained and media placeholders are not imported as messages. */
    private fun parseWhatsApp(fileName: String, raw: String): ParsedExport? {
        data class Pending(val sender: String, val text: StringBuilder, val at: Long)
        val pending = ArrayList<Pending>()
        var current: Pending? = null
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trimStart('\u200e', '\u200f', '\uFEFF')
            val match = waBracket.matchEntire(line) ?: waPlain.matchEntire(line)
            if (match != null) {
                current?.let(pending::add)
                current = Pending(match.groupValues[3].trim(), StringBuilder(match.groupValues[4]),
                    parseWhatsAppTime(match.groupValues[1], match.groupValues[2]))
            } else if (current != null) current.text.append('\n').append(rawLine)
        }
        current?.let(pending::add)
        if (pending.isEmpty()) return null
        val firstSender = pending.first().sender
        val lines = pending.mapNotNull { item ->
            val body = item.text.toString().trim()
            if (body.isBlank() || body.contains("<media omitted>", true)) return@mapNotNull null
            Line(if (item.sender.equals(firstSender, true)) MessageRole.USER else MessageRole.ASSISTANT, body, item.at)
        }
        val title = fileName.substringAfterLast('/').substringBeforeLast('.')
        val conversation = build("whatsapp|$fileName", title, lines) ?: return null
        return ParsedExport("WhatsApp TXT", listOf(conversation))
    }

    private fun parseWhatsAppTime(date: String, time: String): Long {
        val patterns = if (Locale.getDefault().country in setOf("US", "CA", "PH")) {
            listOf("M/d/yy, h:mm a", "M/d/yyyy, h:mm a", "M/d/yy, H:mm")
        } else listOf("d/M/yy, H:mm", "d/M/yyyy, H:mm", "d/M/yy, h:mm a", "d/M/yyyy, h:mm a")
        val input = "$date, $time".uppercase(Locale.ROOT).replace("  ", " ")
        return patterns.firstNotNullOfOrNull { pattern ->
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getDefault()
                }.parse(input)?.time
            }.getOrNull()
        } ?: 0L
    }

    private fun build(key: String, title: String, lines: List<Line>): RestoredConversation? {
        if (lines.isEmpty()) return null
        val ordered = (if (lines.all { it.at > 0 }) lines.sortedBy { it.at } else lines).take(MAX_MESSAGES)
        val id = DeepSeekImport.stableId(key)
        return RestoredConversation(
            id = id,
            title = title.ifBlank { "Imported conversation" }.take(180),
            updatedAt = ordered.maxOfOrNull { it.at } ?: 0L,
            thirdPartySeen = true,
            messages = ordered.mapIndexed { index, line ->
                RestoredMessage(id * MESSAGE_STRIDE + index, line.role, line.text, createdAt = line.at)
            },
        )
    }

    private fun textOf(value: JsonElement?): String = when (value) {
        null, JsonNull -> ""
        is JsonPrimitive -> if (value.isString) value.content else ""
        is JsonArray -> value.map { textOf(it) }.filter { it.isNotBlank() }.joinToString("\n")
        is JsonObject -> listOf("text", "content", "parts", "body", "value", "file_name", "filename")
            .firstNotNullOfOrNull { key -> value[key]?.let(::textOf)?.takeIf { it.isNotBlank() } }.orEmpty()
    }

    private fun role(value: String?): MessageRole? = when (value?.lowercase(Locale.ROOT)) {
        "user", "human", "me", "you", "sent" -> MessageRole.USER
        "assistant", "ai", "model", "bot", "claude", "chatgpt", "received" -> MessageRole.ASSISTANT
        else -> null
    }

    private fun timestamp(value: JsonElement?): Long {
        val primitive = value as? JsonPrimitive ?: return 0L
        val numeric = primitive.longOrNull ?: primitive.doubleOrNull?.toLong()
        if (numeric != null) return if (numeric in 1L..99_999_999_999L) numeric * 1000L else numeric
        val raw = primitive.contentOrNull ?: return 0L
        return runCatching { Instant.parse(raw).toEpochMilli() }.getOrElse {
            runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrDefault(0L)
        }
    }

    private fun repairMetaUtf8(text: String): String {
        if (!text.any { it == 'Ã' || it == 'ð' || it == 'Ð' }) return text
        val fixed = runCatching { String(text.toByteArray(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8) }.getOrNull() ?: return text
        return if (fixed.count { it == '�' || it == 'Ã' || it == 'ð' } < text.count { it == '�' || it == 'Ã' || it == 'ð' }) fixed else text
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "This export file is larger than the safe import limit." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.boolean(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
}
