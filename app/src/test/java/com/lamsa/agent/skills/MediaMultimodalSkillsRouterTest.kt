package com.lamsa.agent.skills

import com.lamsa.agent.chat.Attachment
import com.lamsa.agent.control.InteractionLevel
import com.lamsa.agent.control.InteractionNodeCandidate
import com.lamsa.agent.control.InteractionRequest
import com.lamsa.agent.control.NormalizedBounds
import com.lamsa.agent.control.SixLevelInteractionRouter
import com.lamsa.agent.files.ModelMediaCapabilities
import com.lamsa.agent.files.MultimodalAndPathAccessEngine
import com.lamsa.agent.files.PathAccessTier
import com.lamsa.agent.files.RestrictedPathAccessResolver
import com.lamsa.agent.policy.CapabilityAccessGate
import com.lamsa.agent.policy.ExtendedCapability
import com.lamsa.agent.policy.ToolCapability
import com.lamsa.agent.tools.MediaDownloadTool
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MediaMultimodalSkillsRouterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun mediaDownloadToolEnforcesGateSanitizationAndSizeCap() = runBlocking {
        val outDir = tmp.newFolder("downloads")
        val deniedTool = MediaDownloadTool(outputDirProvider = { outDir }, gateProvider = { CapabilityAccessGate.DENY_ALL })
        assertTrue(deniedTool.offered.isEmpty())
        assertTrue(deniedTool.downloadDirectUrl("https://example.com/a.mp4").message.startsWith("BLOCKED:"))

        // Filename sanitization against traversal & unsafe chars
        val clean = MediaDownloadTool.sanitizeFilename("../../etc/passwd?bad*name|.mp4")
        assertFalse(clean.contains(".."))
        assertFalse(clean.contains("/"))
        assertTrue(clean.endsWith(".mp4"))
        assertTrue(MediaDownloadTool.isStreamingPlatformHost("www.youtube.com"))
        assertFalse(MediaDownloadTool.isStreamingPlatformHost("example.com"))

        val server = MockWebServer()
        server.start()
        try {
            val gate = CapabilityAccessGate.fromSets(enabledExtended = setOf(ExtendedCapability.MEDIA_DOWNLOAD))
            val tool = MediaDownloadTool(
                outputDirProvider = { outDir },
                gateProvider = { gate },
                maxSizeBytes = 100L,
            )
            server.enqueue(MockResponse().setHeader("Content-Type", "text/plain").setBody("hello lamsa"))
            val ok = tool.downloadDirectUrl(server.url("/notes.txt").toString(), preferredFileName = "../safe_note.txt")
            assertTrue(ok.ok)
            assertEquals("safe_note.txt", ok.fileName)
            assertEquals("hello lamsa", ok.file?.readText())

            // Exceeding safety cap must be refused/aborted
            server.enqueue(MockResponse().setBody("x".repeat(250)))
            val tooBig = tool.downloadDirectUrl(server.url("/big.bin").toString())
            assertFalse(tooBig.ok)
            assertTrue(tooBig.message.contains("cap"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun multimodalBatcherSupports20Docs20Images20MediaAndAdaptsToModel() {
        val batch = buildList {
            repeat(21) { add(Attachment.document("doc$it.pdf", "text $it")) }
            repeat(21) { add(Attachment.image("img$it.jpg", "img$it.jpg")) }
            repeat(21) { add(Attachment.audio("clip$it.mp3", transcript = "speech $it")) }
        }
        val validated = MultimodalAndPathAccessEngine.validateBatch(batch)
        assertEquals(60, validated.accepted.size)
        assertEquals(3, validated.rejected.size)
        assertEquals(20, validated.documentCount)
        assertEquals(20, validated.imageCount)
        assertEquals(20, validated.mediaCount)

        // Adapt for text-only model (vision=false, audio=false)
        val adapted = MultimodalAndPathAccessEngine.adaptForModel(
            listOf(
                Attachment.image("photo.jpg", "photo.jpg"),
                Attachment.audio("voice.mp3", transcript = "Marhaba"),
                Attachment.document("spec.md", "Lamsa Spec"),
            ),
            ModelMediaCapabilities(supportsVision = false, supportsAudio = false, supportsVideo = false),
        )
        assertTrue(adapted.inlineImages.isEmpty())
        assertTrue(adapted.inlineAudio.isEmpty())
        assertTrue(adapted.textContextBlock.contains("[image: photo.jpg]"))
        assertTrue(adapted.textContextBlock.contains("Marhaba"))
        assertTrue(adapted.textContextBlock.contains("Lamsa Spec"))
    }

    @Test
    fun restrictedPathAccessResolverEscalatesPosixSafMediaStoreShizuku() = runBlocking {
        val localFile = tmp.newFile("direct.txt").apply { writeText("direct posix content") }
        val fullGate = CapabilityAccessGate.fromSets(
            enabledCore = setOf(ToolCapability.FILE_WORKBENCH, ToolCapability.SHIZUKU_POWER),
        )
        val resolver = RestrictedPathAccessResolver(
            gateProvider = { fullGate },
            safReader = { p -> if (p.contains("/saf/")) "saf content" else null },
            mediaStoreReader = { p -> if (p.contains("/media/")) "mediastore content" else null },
            shizukuReader = { p -> if (p.contains("/Android/data/")) "shizuku content" else null },
        )

        // Tier 1: DIRECT_POSIX
        val t1 = resolver.resolveAndRead(localFile.absolutePath)
        assertTrue(t1.ok)
        assertEquals(PathAccessTier.DIRECT_POSIX, t1.resolvedTier)
        assertEquals("direct posix content", t1.contentPreview)

        // Tier 2: SAF_DOCUMENT_TREE
        val t2 = resolver.resolveAndRead("/storage/emulated/0/saf/doc.txt")
        assertTrue(t2.ok)
        assertEquals(PathAccessTier.SAF_DOCUMENT_TREE, t2.resolvedTier)

        // Tier 3: MEDIA_STORE
        val t3 = resolver.resolveAndRead("/storage/emulated/0/media/pic.jpg")
        assertTrue(t3.ok)
        assertEquals(PathAccessTier.MEDIA_STORE, t3.resolvedTier)

        // Tier 4: SHIZUKU_BRIDGE
        val t4 = resolver.resolveAndRead("/storage/emulated/0/Android/data/com.example/files/a.txt")
        assertTrue(t4.ok)
        assertEquals(PathAccessTier.SHIZUKU_BRIDGE, t4.resolvedTier)

        // Negative: Shizuku disabled must NOT reach shizukuReader
        val noShizukuResolver = RestrictedPathAccessResolver(
            gateProvider = { CapabilityAccessGate.fromSets(enabledCore = setOf(ToolCapability.FILE_WORKBENCH)) },
            shizukuReader = { "should not run" },
        )
        val blocked = noShizukuResolver.resolveAndRead("/storage/emulated/0/Android/data/com.example/files/a.txt")
        assertFalse(blocked.ok)
    }

    @Test
    fun gitHubSkillRegistryHas100SourcesVaultStorageAndDynamicSlashCommands() = runBlocking {
        assertTrue(GitHubSkillSourceRegistry.SOURCES.size >= 100)
        assertTrue(GitHubSkillSourceRegistry.SOURCES.any { it.repo == "mattpocock/skills" })
        assertTrue(GitHubSkillSourceRegistry.SOURCES.any { it.repo == "anthropics/skills" })

        // Bilingual suggestion test (Arabic + English)
        val arabicSuggestions = GitHubSkillSourceRegistry.suggestForPrompt("أريد تحويل ملف pdf وتلخيصه")
        assertTrue(arabicSuggestions.any { it.slug == "anthropic-pdf" })

        val appRoot = tmp.newFolder("app_files")
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setBody("# PDF Skill\nAlways verify pages before exporting."))
            val pdfSource = GitHubSkillSourceRegistry.SOURCES.first { it.slug == "anthropic-pdf" }
            val install = GitHubSkillSourceRegistry.installSkill(
                source = pdfSource,
                appFilesRoot = appRoot,
                rawBaseUrl = server.url("").toString(),
            )
            assertTrue(install.ok)
            assertTrue(File(appRoot, ".lamsa_internal/skills_vault/anthropic-pdf/SKILL.md").isFile)

            // Custom skill creation
            val custom = GitHubSkillSourceRegistry.createCustomSkill(
                slug = "dz-helper",
                title = "Algerian Assistant",
                description = "Helps with Algerian Arabic and MSA",
                instructions = "Respond clearly in Arabic or English.",
                appFilesRoot = appRoot,
            )
            assertEquals("dz-helper", custom.slug)

            // DynamicSlashCommandRegistry merges built-ins + installed skills
            val registry = DynamicSlashCommandRegistry { appRoot }
            val suggestions = registry.suggestionsFor("/an")
            assertTrue(suggestions.any { it.command == "/anthropic-pdf" && it.isInstalledSkill })

            val parsed = registry.parse("/anthropic-pdf extract table from report.pdf")
            assertNotNull(parsed)
            assertEquals("/anthropic-pdf", parsed?.command)
            assertEquals("extract table from report.pdf", parsed?.arguments)
            val injected = registry.buildInjectedPrompt(parsed!!)
            assertTrue(injected.contains("Always verify pages before exporting."))
            assertTrue(injected.contains("extract table from report.pdf"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun sixLevelInteractionRouterEscalatesHandlesStaleNodesAndVerifies() = runBlocking {
        // 1. Stale node at Level 2 must be dropped and escalate cleanly to Level 3 GestureDescription
        var screenHash = 200
        var clickedNodeId: String? = null
        var tappedCoords: Pair<Int, Int>? = null
        val staleRouter = SixLevelInteractionRouter(
            currentScreenHashProvider = { screenHash },
            level2AccessibilityClick = { id, _ ->
                clickedNodeId = id
                true to "clicked $id"
            },
            level3GestureTap = { x, y, _ ->
                tappedCoords = x to y
                screenHash = 201
                true to "gestured ($x,$y)"
            },
        )
        val bounds = NormalizedBounds(100, 200, 300, 400, 1000, 2000)
        assertEquals(200, bounds.somCenterX)
        assertEquals(150, bounds.somCenterY)
        assertEquals(4, bounds.autoZoom2xRegion().size)

        val staleRes = staleRouter.execute(
            InteractionRequest(
                goal = "Tap submit",
                nodeCandidate = InteractionNodeCandidate(
                    nodeId = "n1",
                    label = "Submit",
                    clickable = false,
                    clickableAncestorId = "parent_btn",
                    bounds = bounds,
                    capturedScreenHash = 100, // stale vs live 200
                ),
            ),
        )
        assertTrue(staleRes.ok)
        assertEquals(null, clickedNodeId)
        assertEquals(InteractionLevel.GESTURE_DISPATCH, staleRes.winningLevel)
        assertEquals(200 to 300, tappedCoords)
        assertTrue(staleRes.verifiedAfterAction)

        // 2. Non-clickable node with clickable ancestor climbs at Level 2 when screen hash matches
        var climbedTo: String? = null
        var hash2 = 500
        val climbRouter = SixLevelInteractionRouter(
            currentScreenHashProvider = { hash2 },
            level2AccessibilityClick = { id, _ ->
                climbedTo = id
                hash2 = 501
                true to "climbed to $id"
            },
        )
        val climbRes = climbRouter.execute(
            InteractionRequest(
                goal = "Tap label inside button",
                nodeCandidate = InteractionNodeCandidate(
                    nodeId = "text_child",
                    label = "Send",
                    clickable = false,
                    clickableAncestorId = "btn_parent",
                    bounds = bounds,
                    capturedScreenHash = 500,
                ),
            ),
        )
        assertTrue(climbRes.ok)
        assertEquals("btn_parent", climbedTo)
        assertEquals(InteractionLevel.ACCESSIBILITY_NODE_ACTION, climbRes.winningLevel)
        assertTrue(climbRes.verifiedAfterAction)

        // 3. Level 5 Shizuku must be blocked when SHIZUKU_POWER is OFF, escalating to Level 6 Web Automation
        var shizukuCalled = false
        val webRouter = SixLevelInteractionRouter(
            gateProvider = { CapabilityAccessGate.DENY_ALL },
            level5Shizuku = {
                shizukuCalled = true
                true to "shizuku"
            },
            level6WebAutomation = { true to "js clicked #buy" },
            postActionVerifier = { _, _, _ -> true },
        )
        val webRes = webRouter.execute(InteractionRequest(goal = "Click web button", webUrlOrJs = "document.querySelector('#buy').click()"))
        assertFalse(shizukuCalled)
        assertTrue(webRes.ok)
        assertEquals(InteractionLevel.WEB_AUTOMATION_BRIDGE, webRes.winningLevel)
    }
}
