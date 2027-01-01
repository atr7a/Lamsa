package com.lamsa.agent.sync

import com.lamsa.agent.connectors.GoogleDriveBackupAndMcp
import com.lamsa.agent.mcp.MassiveMcpCatalog
import com.lamsa.agent.mcp.McpClient
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.security.PortableApiKeyVault
import com.lamsa.agent.security.PortableBackupCrypto
import com.lamsa.agent.security.PortableBackupCryptoException
import com.lamsa.agent.tools.DocumentFormatTool
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class McpDriveDocsCryptoSyncTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun curatedMcpCatalogContainsNativeToolsRemoteEndpointsAndRealOpenSourceRecipes() {
        assertEquals(MassiveMcpCatalog.TARGET_CATALOG_SIZE, MassiveMcpCatalog.totalCount())
        assertTrue("Catalog should contain a useful set of curated entries", MassiveMcpCatalog.totalCount() >= 20)
        assertTrue(MassiveMcpCatalog.entries.none { it.id.contains("youtube", ignoreCase = true) || it.id.contains("social", ignoreCase = true) })
        assertEquals(
            "Catalogue IDs must be unique",
            MassiveMcpCatalog.totalCount(),
            MassiveMcpCatalog.entries.map { it.id }.distinct().size,
        )

        val native = MassiveMcpCatalog.entries.filter { it.transport == com.lamsa.agent.mcp.McpTransportKind.LOCAL_KOTLIN }
        assertTrue(native.isNotEmpty())
        assertTrue(native.all { it.verifiedLive && it.endpointUrl == null })

        val remote = MassiveMcpCatalog.entries.filter { it.canConnectFromApp }
        assertTrue(remote.isNotEmpty())
        assertTrue(remote.all { it.endpointUrl?.startsWith("https://") == true && !it.autoEnabled })

        // Official public MCP endpoints: listed as connectable candidates, never pre-marked as live.
        val claudeAcademy = MassiveMcpCatalog.entries.single { it.id == "remote_claude_academy" }
        assertEquals("https://academy.claude.com/mcp", claudeAcademy.endpointUrl)
        assertTrue(claudeAcademy.canConnectFromApp)
        assertFalse(claudeAcademy.requiresAuth)
        assertFalse(claudeAcademy.verifiedLive)

        val openAiDocs = MassiveMcpCatalog.entries.single { it.id == "remote_openai_docs" }
        assertEquals("https://developers.openai.com/mcp", openAiDocs.endpointUrl)
        assertTrue(openAiDocs.canConnectFromApp)
        assertFalse(openAiDocs.requiresAuth)
        assertFalse(openAiDocs.verifiedLive)

        val recipes = MassiveMcpCatalog.entries.filter { it.selfHostedOnly }
        assertTrue("Expected open-source self-host recipes", recipes.size >= 8)
        assertTrue(recipes.all { it.sourceRepository?.startsWith("https://github.com/") == true })
        assertTrue(recipes.all { it.toMcpServer() == null })

        val matches = MassiveMcpCatalog.recommendForPrompt("weather forecast open-meteo")
        assertTrue(matches.isNotEmpty())
        val badge = matches.first().toLiveBadge(
            toolName = "get_weather",
            status = com.lamsa.agent.app.ToolBadgeStatus.RUNNING,
        )
        assertTrue(badge.source.startsWith("MCP"))
    }

    @Test
    fun streamableHttpClientSupportsStatelessPostOnlyServers() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(
                MockResponse().setBody(
                    """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-06-18","capabilities":{"tools":{}},"serverInfo":{"name":"stateless-test","version":"1"}}}""",
                ),
            )
            // Stateless Streamable HTTP servers acknowledge notifications without a JSON-RPC body.
            server.enqueue(MockResponse().setResponseCode(202))
            server.enqueue(
                MockResponse().setBody(
                    """{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"search_docs","description":"Search public docs","inputSchema":{"type":"object","properties":{"query":{"type":"string"}}},"annotations":{"readOnlyHint":true}}]}}""",
                ),
            )

            val client = McpClient(OkHttpClient(), server.url("/mcp").toString())
            val tools = client.listTools()
            assertEquals(listOf("search_docs"), tools.map { it.name })
            assertEquals(true, tools.single().readOnly)

            val initialize = server.takeRequest()
            val initialized = server.takeRequest()
            val list = server.takeRequest()
            assertTrue(initialize.body.readUtf8().contains("\"method\":\"initialize\""))
            assertTrue(initialized.body.readUtf8().contains("\"method\":\"notifications/initialized\""))
            assertTrue(list.body.readUtf8().contains("\"method\":\"tools/list\""))
            assertEquals(null, list.getHeader("Mcp-Session-Id"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun googleDriveBackupAndMcpIsDenyByDefaultAndWorksAgainstDriveV3() = runBlocking {
        val deniedDrive = GoogleDriveBackupAndMcp(
            accessTokenProvider = { "fake-token" },
            gate = CapabilityAccessGate.DENY_ALL,
        )
        assertTrue(deniedDrive.offered.isEmpty())

        val server = MockWebServer()
        server.start()
        try {
            val gate = CapabilityAccessGate.fromSets(enabledExtended = setOf(ExtendedCapability.GOOGLE_DRIVE_MCP))
            val drive = GoogleDriveBackupAndMcp(
                accessTokenProvider = { "oauth-token" },
                gate = gate,
                apiBaseUrl = server.url("/drive/v3").toString(),
                uploadBaseUrl = server.url("/upload/drive/v3").toString(),
            )
            assertEquals(4, drive.offered.size)

            // ensureBackupsFolder: list empty -> create Lamsa Backups
            server.enqueue(MockResponse().setBody("""{"files":[]}"""))
            server.enqueue(MockResponse().setBody("""{"id":"folder_123","name":"Lamsa Backups","mimeType":"application/vnd.google-apps.folder"}"""))
            val folder = drive.ensureBackupsFolder()
            assertEquals("folder_123", folder.id)
            assertEquals("Lamsa Backups", folder.name)
            assertTrue(folder.isFolder)

            // uploadFile multipart
            server.enqueue(MockResponse().setBody("""{"id":"file_999","name":"backup.json","mimeType":"application/json","size":"42"}"""))
            val uploaded = drive.uploadFile("folder_123", "backup.json", """{"ok":true}""".toByteArray(), "application/json")
            assertEquals("file_999", uploaded.id)

            // readFileText
            server.enqueue(MockResponse().setBody("encrypted-content-here"))
            assertEquals("encrypted-content-here", drive.readFileText("file_999"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun documentFormatToolCreatesAndReadsAllSupportedFormats() {
        val ws = tmp.newFolder("docs_ws")
        val deniedTool = DocumentFormatTool(ws, CapabilityAccessGate.DENY_ALL)
        assertTrue(deniedTool.offered.isEmpty())

        val enabledGate = CapabilityAccessGate.fromSets(enabledExtended = setOf(ExtendedCapability.DOCUMENT_FORMATS))
        val tool = DocumentFormatTool(ws, enabledGate)
        assertEquals(2, tool.offered.size)

        // PDF
        val pdf = tool.createDocument(File(ws, "report.pdf"), "Algiers budget summary", "Lamsa Report")
        assertTrue(pdf.readBytes().copyOfRange(0, 5).toString(Charsets.ISO_8859_1) == "%PDF-")
        assertTrue(tool.readDocument(pdf).contains("Algiers budget summary"))

        // DOCX
        val docx = tool.createDocument(File(ws, "memo.docx"), "Quarterly engineering update", "Memo")
        assertTrue(tool.readDocument(docx).contains("Quarterly engineering update"))

        // XLSX
        val xlsx = tool.createDocument(File(ws, "data.xlsx"), "Item,Qty\nApples,12\nOranges,8")
        val xlsxText = tool.readDocument(xlsx)
        assertTrue(xlsxText.contains("Apples") && xlsxText.contains("12"))

        // CSV, JSON, MD, HTML, TXT, ZIP
        val csv = tool.createDocument(File(ws, "t.csv"), "a,b\n1,2")
        assertTrue(tool.readDocument(csv).contains("1,2"))
        val json = tool.createDocument(File(ws, "t.json"), """{"app":"Lamsa"}""")
        assertTrue(tool.readDocument(json).contains("Lamsa"))
        val md = tool.createDocument(File(ws, "t.md"), "# Lamsa\nNotes")
        assertTrue(tool.readDocument(md).contains("# Lamsa"))
        val html = tool.createDocument(File(ws, "t.html"), "Hello HTML Body", "Title")
        assertTrue(tool.readDocument(html).contains("Hello HTML Body"))
        val txt = tool.createDocument(File(ws, "t.txt"), "Plain text")
        assertEquals("Plain text", tool.readDocument(txt))
        val zip = tool.createDocument(File(ws, "bundle.zip"), "Inside archive")
        assertTrue(tool.readDocument(zip).contains("bundle.txt"))
    }

    @Test
    fun portableBackupCryptoEncryptsDecryptsAndRejectsWrongPinOrTampering() {
        val vault = PortableApiKeyVault(
            providerKeys = mapOf("nvidia" to "nvapi-secret-123", "openrouter" to "sk-or-999"),
            customEndpoints = mapOf("compatible" to "https://integrate.api.nvidia.com/v1"),
        )
        // Use 10_000 iterations in test for speed while verifying full AES-256-GCM + PBKDF2-SHA256 path
        val sealed = PortableBackupCrypto.encryptApiKeyVault(vault, "my-pin-2026", iterations = 10_000)
        assertFalse("Plaintext API key must never appear in sealed envelope", sealed.contains("nvapi-secret-123"))

        val restored = PortableBackupCrypto.decryptApiKeyVault(sealed, "my-pin-2026")
        assertEquals("nvapi-secret-123", restored.providerKeys["nvidia"])
        assertEquals("https://integrate.api.nvidia.com/v1", restored.customEndpoints["compatible"])

        // Wrong PIN must throw
        try {
            PortableBackupCrypto.decryptApiKeyVault(sealed, "wrong-pin")
            fail("Expected PortableBackupCryptoException for wrong PIN")
        } catch (_: PortableBackupCryptoException) {
            // expected
        }

        // Tampered envelope must throw
        val tampered = sealed.replace("lamsa-portable-backup-v1", "lamsa-tampered-v1")
        try {
            PortableBackupCrypto.decryptApiKeyVault(tampered, "my-pin-2026")
            fail("Expected PortableBackupCryptoException for tampered format")
        } catch (_: PortableBackupCryptoException) {
            // expected
        }

        // Too-short PIN must be rejected
        try {
            PortableBackupCrypto.encryptText("hello", "123", iterations = 10_000)
            fail("Expected rejection for PIN shorter than 4 chars")
        } catch (_: PortableBackupCryptoException) {
            // expected
        }
    }

    @Test
    fun autoSyncManagerSyncsAndRestoresViaGitHubGistAndSafStream() = runBlocking {
        val bundle = LamsaBackupBundle(
            settings = mapOf("theme" to "DARK"),
            skills = mapOf("anthropic-pdf" to "# PDF Skill"),
            workspaceDocs = mapOf("LAMSA.md" to "# Workspace rules"),
        )
        val vault = PortableApiKeyVault(providerKeys = mapOf("compatible" to "nvapi-demo"))

        // Deny-by-default check
        val deniedSync = AutoSyncManager(gateProvider = { CapabilityAccessGate.DENY_ALL })
        val blocked = deniedSync.syncToGitHubPrivateGist("ghp_tok", bundle, "pin1234", vault)
        assertFalse(blocked.ok)
        assertTrue(blocked.message.startsWith("BLOCKED:"))

        // SAF stream export/import round-trip
        val baos = ByteArrayOutputStream()
        deniedSync.exportEncryptedToStream(baos, bundle, "pin1234", vault)
        val restoredSaf = deniedSync.importEncryptedFromStream(ByteArrayInputStream(baos.toByteArray()), "pin1234")
        assertTrue(restoredSaf.ok)
        assertEquals("DARK", restoredSaf.bundle?.settings?.get("theme"))
        assertEquals("nvapi-demo", restoredSaf.apiKeyVault?.providerKeys?.get("compatible"))

        // GitHub Private Gist upload + restore
        val server = MockWebServer()
        server.start()
        try {
            val gate = CapabilityAccessGate.fromSets(enabledExtended = setOf(ExtendedCapability.AUTO_SYNC))
            val sync = AutoSyncManager(
                githubApiBaseUrl = server.url("").toString(),
                gateProvider = { gate },
            )
            server.enqueue(MockResponse().setBody("""{"id":"gist_abc123"}"""))
            val res = sync.syncToGitHubPrivateGist("ghp_valid", bundle, "pin1234", vault)
            assertTrue(res.ok)
            assertEquals("gist_abc123", res.remoteId)

            val req = server.takeRequest()
            val reqBody = req.body.readUtf8()
            assertTrue("Gist must always be private", reqBody.contains("\"public\":false"))
            assertFalse("Plaintext API key must never be sent to Gist", reqBody.contains("nvapi-demo"))

            // Extract uploaded encrypted content to serve back for restore test
            val encrypted = sync.buildEncryptedPayload(bundle, "pin1234", vault, kdfIterations = 10_000)
            val escaped = encrypted.replace("\\", "\\\\").replace("\"", "\\\"")
            server.enqueue(
                MockResponse().setBody(
                    """{"id":"gist_abc123","files":{"${AutoSyncManager.DEFAULT_BACKUP_FILENAME}":{"content":"$escaped"}}}""",
                ),
            )
            val restoredGist = sync.restoreFromGitHubPrivateGist("ghp_valid", "gist_abc123", "pin1234")
            assertTrue(restoredGist.ok)
            assertNotNull(restoredGist.apiKeyVault)
            assertEquals("nvapi-demo", restoredGist.apiKeyVault?.providerKeys?.get("compatible"))
        } finally {
            server.shutdown()
        }
    }
}
