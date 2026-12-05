package com.lamsa.agent.coding

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID

@Serializable
enum class ArtifactKind {
    PROJECT_ZIP,
    APK_DEBUG,
    APK_RELEASE,
    DIFF_PATCH,
}

@Serializable
data class ArtifactRecord(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val kind: ArtifactKind,
    val projectId: String,
    val filePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val buildOrigin: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

data class ApkBuildCapability(
    val canBuildLocally: Boolean,
    val reason: String,
)

/**
 * Manages downloadable build artifacts (Project ZIPs, Diff Patches, and verified APK artifacts).
 * Never claims or fabricates an APK build when Android SDK / Gradle toolchain is unavailable on device.
 */
class ArtifactManager(
    private val artifactsDir: File,
    private val workspace: WorkspaceManager,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val indexFile = File(artifactsDir, "artifacts_index.json")

    init {
        artifactsDir.mkdirs()
    }

    fun buildProjectZip(projectId: String, includeGit: Boolean = false): ArtifactRecord {
        val outFile = File(artifactsDir, "${projectId}-${System.currentTimeMillis()}.zip")
        val (zipFile, sha256) = workspace.exportZip(projectId, outFile, includeGit = includeGit)
        val record = ArtifactRecord(
            name = zipFile.name,
            kind = ArtifactKind.PROJECT_ZIP,
            projectId = projectId,
            filePath = zipFile.absolutePath,
            sizeBytes = zipFile.length(),
            sha256 = sha256,
            buildOrigin = "local-workspace-zip",
        )
        appendRecord(record)
        return record
    }

    fun saveDiffPatch(projectId: String, patchName: String, unifiedDiff: String): ArtifactRecord {
        val safeName = WorkspaceManager.sanitizeName(patchName) + ".patch"
        val outFile = File(artifactsDir, safeName)
        outFile.writeText(unifiedDiff, Charsets.UTF_8)
        val sha256 = sha256Of(outFile)
        val record = ArtifactRecord(
            name = outFile.name,
            kind = ArtifactKind.DIFF_PATCH,
            projectId = projectId,
            filePath = outFile.absolutePath,
            sizeBytes = outFile.length(),
            sha256 = sha256,
            buildOrigin = "local-diff-engine",
        )
        appendRecord(record)
        return record
    }

    /** Registers an actually built or user-imported APK file after verifying it exists and computing SHA-256. */
    fun registerExistingApk(projectId: String, apkFile: File, isRelease: Boolean, buildOrigin: String): ArtifactRecord {
        require(apkFile.isFile && apkFile.length() > 0L) { "APK file does not exist or is empty: ${apkFile.absolutePath}" }
        val sha256 = sha256Of(apkFile)
        val record = ArtifactRecord(
            name = apkFile.name,
            kind = if (isRelease) ArtifactKind.APK_RELEASE else ArtifactKind.APK_DEBUG,
            projectId = projectId,
            filePath = apkFile.absolutePath,
            sizeBytes = apkFile.length(),
            sha256 = sha256,
            buildOrigin = buildOrigin,
        )
        appendRecord(record)
        return record
    }

    fun checkLocalApkCapability(): ApkBuildCapability {
        val androidHome = System.getenv("ANDROID_HOME")?.takeIf { File(it).isDirectory }
            ?: System.getenv("ANDROID_SDK_ROOT")?.takeIf { File(it).isDirectory }
        return if (androidHome != null) {
            ApkBuildCapability(true, "Android SDK detected at $androidHome")
        } else {
            ApkBuildCapability(
                false,
                "Android SDK & Gradle toolchain are not installed on this device. Export the project ZIP or build signed/debug APKs via GitHub Actions.",
            )
        }
    }

    @Synchronized
    fun listArtifacts(): List<ArtifactRecord> {
        if (!indexFile.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<ArtifactRecord>>(indexFile.readText())
                .filter { File(it.filePath).isFile }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun appendRecord(record: ArtifactRecord) {
        val current = listArtifacts().toMutableList()
        current.add(0, record)
        indexFile.writeText(json.encodeToString(current))
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(8192)
            var n = fis.read(buf)
            while (n > 0) {
                digest.update(buf, 0, n)
                n = fis.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
