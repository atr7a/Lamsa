package com.lamsa.agent.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ChatExportImportTest {
    @Test
    fun importsChatGptMappingPath() {
        val raw = """[{"id":"gpt-one","title":"ChatGPT test","current_node":"b","mapping":{"a":{"id":"a","parent":null,"message":{"author":{"role":"user"},"create_time":1700000000,"content":{"parts":["question"]}}},"b":{"id":"b","parent":"a","message":{"author":{"role":"assistant"},"create_time":1700000001,"content":{"parts":["answer"]}}}}}]"""
        val chat = ChatExportImport.parseText("conversations.json", raw).conversations.single()
        assertEquals("ChatGPT test", chat.title)
        assertEquals(listOf("question", "answer"), chat.messages.map { it.text })
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), chat.messages.map { it.role })
        assertTrue(chat.thirdPartySeen)
    }

    @Test
    fun importsClaudeChatMessages() {
        val raw = """[{"uuid":"claude-one","name":"Claude test","chat_messages":[{"sender":"human","text":"question","created_at":"2026-01-01T00:00:00Z"},{"sender":"assistant","content":[{"type":"text","text":"answer"}],"created_at":"2026-01-01T00:00:01Z"}]}]"""
        val parsed = ChatExportImport.parseText("conversations.json", raw)
        assertEquals("Claude JSON", parsed.format)
        assertEquals(listOf("question", "answer"), parsed.conversations.single().messages.map { it.text })
    }

    @Test
    fun importsMetaInstagramMessagesAndMapsYouToUser() {
        val raw = """{"title":"Social test","participants":[{"name":"You"},{"name":"Alex"}],"messages":[{"sender_name":"Alex","timestamp_ms":1700000002000,"content":"hello"},{"sender_name":"You","timestamp_ms":1700000001000,"content":"hi"}]}"""
        val chat = ChatExportImport.parseText("message_1.json", raw).conversations.single()
        assertEquals(listOf("hi", "hello"), chat.messages.map { it.text })
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), chat.messages.map { it.role })
    }

    @Test
    fun importsTelegramDesktopResult() {
        val raw = """{"personal_information":{"user_id":"77","first_name":"Me"},"chats":{"list":[{"id":1,"name":"Telegram test","messages":[{"id":1,"from":"Me","from_id":"user77","date_unixtime":"1700000000","text":"sent"},{"id":2,"from":"Alex","from_id":"user88","date_unixtime":"1700000001","text":"received"}]}]}}"""
        val chat = ChatExportImport.parseText("result.json", raw).conversations.single()
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), chat.messages.map { it.role })
    }

    @Test
    fun importsWhatsappTextWithContinuationLines() {
        val raw = "12/23/25, 8:15 PM - Me: first line\ncontinuation\n12/23/25, 8:16 PM - Sam: second line"
        val chat = ChatExportImport.parseText("WhatsApp Chat.txt", raw).conversations.single()
        assertEquals(2, chat.messages.size)
        assertEquals("first line\ncontinuation", chat.messages[0].text)
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), chat.messages.map { it.role })
    }

    @Test
    fun importsLamsaNativeExport() {
        val raw = """{"app":"Lamsa","conversations":[{"id":99,"title":"Lamsa test","messages":[{"role":"user","text":"hello","created_at":"2026-01-01T00:00:00Z"},{"role":"assistant","text":"hi","created_at":"2026-01-01T00:00:01Z"}]}]}"""
        val chat = ChatExportImport.parseText("lamsa.json", raw).conversations.single()
        assertEquals(listOf("hello", "hi"), chat.messages.map { it.text })
    }

    @Test
    fun mergesMetaZipMessagePartsFromTheSameFolder() {
        val first = """{"title":"Social archive","thread_path":"inbox/test_42","participants":[{"name":"You"}],"messages":[{"sender_name":"You","timestamp_ms":1700000000000,"content":"one"}]}"""
        val second = """{"title":"Social archive","thread_path":"inbox/test_42","participants":[{"name":"You"}],"messages":[{"sender_name":"Alex","timestamp_ms":1700000001000,"content":"two"}]}"""
        val bytes = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("messages/inbox/test_42/message_1.json"))
                zip.write(first.toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("messages/inbox/test_42/message_2.json"))
                zip.write(second.toByteArray())
                zip.closeEntry()
            }
        }.toByteArray()
        val parsed = ChatExportImport.parse("instagram-export.zip", ByteArrayInputStream(bytes))
        assertEquals(1, parsed.conversations.size)
        assertEquals(listOf("one", "two"), parsed.conversations.single().messages.map { it.text })
    }

    @Test
    fun detectsZipContentWhenTheDocumentProviderOmitsTheFileName() {
        val entry = """[{"id":"gpt-one","title":"ChatGPT test","current_node":"b","mapping":{"a":{"id":"a","parent":null,"message":{"author":{"role":"user"},"create_time":1700000000,"content":{"parts":["question"]}}},"b":{"id":"b","parent":"a","message":{"author":{"role":"assistant"},"create_time":1700000001,"content":{"parts":["answer"]}}}}}]"""
        val bytes = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("conversations.json"))
                zip.write(entry.toByteArray())
                zip.closeEntry()
            }
        }.toByteArray()

        val parsed = ChatExportImport.parse("chat-export", ByteArrayInputStream(bytes))

        assertEquals("ChatGPT test", parsed.conversations.single().title)
    }

    @Test
    fun rejectsUnknownJsonInsteadOfImportingGarbage() {
        val error = runCatching { ChatExportImport.parseText("unknown.json", """{"not":"a chat"}""") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
