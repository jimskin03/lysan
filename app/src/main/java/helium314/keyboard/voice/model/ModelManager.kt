// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

data class KnownModelHash(
    val fileName: String,
    val uncompressedSha256: String,
    val gzipSha256: String,
)

data class InstalledPack(
    val file: File,
    val fileName: String,
    val displayName: String,
    val languages: List<String>,
    val sizeBytes: Long,
    val sha256: String?,
    val isBundled: Boolean,
    val verified: Boolean,
)

/**
 * Pure file/hash utilities kept Context-free so they can be thoroughly unit-tested on the JVM.
 */
object ModelVerification {
    fun parseKnownHashes(text: String): Map<String, KnownModelHash> {
        val result = linkedMapOf<String, KnownModelHash>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith('#')) continue
            val parts = line.split('\t')
            if (parts.size >= 2) {
                val fileName = parts[0].trim()
                val uncomp = parts[1].trim().lowercase()
                val gz = parts.getOrNull(2)?.trim()?.lowercase().orEmpty()
                result[fileName] = KnownModelHash(fileName, uncomp, gz)
            }
        }
        return result
    }

    fun hasValidTzfHeader(file: File): Boolean {
        if (!file.isFile || file.length() < 8) return false
        val header = ByteArray(4)
        FileInputStream(file).use { input ->
            if (input.read(header) != 4) return false
        }
        val magic = String(header, Charsets.US_ASCII)
        // TinyASR supports TZF1 through TZF7
        return magic.startsWith("TZF") && header[3] in '1'.code.toByte()..'9'.code.toByte()
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun isGzipStream(input: BufferedInputStream): Boolean {
        input.mark(2)
        val b1 = input.read()
        val b2 = input.read()
        input.reset()
        return b1 == 0x1F && b2 == 0x8B
    }

    /**
     * Streams a raw `.tzf` or gzipped `.tzf.gz` input into `destFile` atomically via a `.tmp` file,
     * validates the `TZF` magic header, verifies SHA-256 against `knownHashes` if listed,
     * and writes `<destFile>.sha256`.
     */
    fun extractAndVerifyPack(
        rawStream: InputStream,
        destFile: File,
        knownHashes: Map<String, KnownModelHash>,
        requireTzfMagic: Boolean = true,
    ): String {
        destFile.parentFile?.mkdirs()
        val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
        val md = MessageDigest.getInstance("SHA-256")
        try {
            val buffered = BufferedInputStream(rawStream, 64 * 1024)
            val dataStream: InputStream = if (isGzipStream(buffered)) GZIPInputStream(buffered) else buffered
            DigestInputStream(dataStream, md).use { digestIn ->
                FileOutputStream(tmpFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = digestIn.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            }

            if (requireTzfMagic && !hasValidTzfHeader(tmpFile)) {
                throw IllegalArgumentException("Invalid TinyASR model file (missing TZF header): ${destFile.name}")
            }

            val actualSha = md.digest().joinToString("") { "%02x".format(it) }
            val expected = knownHashes[destFile.name]
            if (expected != null && expected.uncompressedSha256.isNotEmpty() &&
                !expected.uncompressedSha256.equals(actualSha, ignoreCase = true)
            ) {
                throw SecurityException(
                    "SHA-256 mismatch for ${destFile.name}: expected ${expected.uncompressedSha256}, got $actualSha"
                )
            }

            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            File(destFile.parentFile, "${destFile.name}.sha256").writeText(actualSha)
            return actualSha
        } catch (t: Throwable) {
            tmpFile.delete()
            throw t
        }
    }

    fun verifyFileBeforeLoad(file: File, knownHashes: Map<String, KnownModelHash>, requireTzfMagic: Boolean = true): Boolean {
        if (!file.isFile || file.length() == 0L) return false
        if (requireTzfMagic && !hasValidTzfHeader(file)) return false
        val actualSha = sha256Hex(file)
        val expected = knownHashes[file.name]
        if (expected != null && expected.uncompressedSha256.isNotEmpty()) {
            return expected.uncompressedSha256.equals(actualSha, ignoreCase = true)
        }
        val sidecar = File(file.parentFile, "${file.name}.sha256")
        if (sidecar.isFile) {
            val recorded = sidecar.readText().trim().lowercase()
            if (recorded.isNotEmpty()) {
                return recorded == actualSha
            }
        }
        return true
    }
}

/**
 * Manages bundled and user-imported TinyASR model packs under `filesDir/tinyasr/`.
 */
class ModelManager(private val context: Context) {
    val rootDir: File = File(context.filesDir, "tinyasr")
    val modelsDir: File = File(rootDir, "models")
    val vadFile: File = File(rootDir, ModelCatalog.VAD_FILE)
    val tinyparFile: File = File(rootDir, ModelCatalog.TINYPAR_FILE)
    val tinylidFile: File = File(rootDir, ModelCatalog.TINYLID_FILE)
    val defaultPackFile: File = File(modelsDir, ModelCatalog.DEFAULT_PACK_FILE)

    val knownHashes: Map<String, KnownModelHash> by lazy {
        runCatching {
            context.assets.open("tinyasr/known_model_hashes.txt").bufferedReader().use {
                ModelVerification.parseKnownHashes(it.readText())
            }
        }.getOrDefault(emptyMap())
    }

    @Synchronized
    fun ensureBundledAssetsExtracted(): Result<Unit> = runCatching {
        rootDir.mkdirs()
        modelsDir.mkdirs()
        extractBundledIfNeeded("tinyasr/${ModelCatalog.VAD_FILE}", vadFile, requireTzfMagic = false)
        extractBundledIfNeeded("tinyasr/${ModelCatalog.TINYPAR_FILE}", tinyparFile, requireTzfMagic = false)
        extractBundledIfNeeded("tinyasr/${ModelCatalog.TINYLID_FILE}", tinylidFile, requireTzfMagic = false)
        extractBundledIfNeeded("tinyasr/${ModelCatalog.DEFAULT_PACK_FILE}", defaultPackFile, requireTzfMagic = true)
    }

    private fun openBundledAsset(baseAssetPath: String) =
        // AGP strips `.gz` from asset files during packaging; support both stripped and `.gz` names.
        runCatching { context.assets.open(baseAssetPath) }
            .getOrElse { context.assets.open("$baseAssetPath.gz") }

    private fun extractBundledIfNeeded(assetPath: String, destFile: File, requireTzfMagic: Boolean) {
        if (ModelVerification.verifyFileBeforeLoad(destFile, knownHashes, requireTzfMagic)) {
            return
        }
        openBundledAsset(assetPath).use { input ->
            ModelVerification.extractAndVerifyPack(input, destFile, knownHashes, requireTzfMagic)
        }
    }

    fun verifyPackBeforeLoad(file: File): Boolean =
        ModelVerification.verifyFileBeforeLoad(file, knownHashes, requireTzfMagic = file.name.endsWith(".tzf"))

    fun listInstalledPacks(): List<InstalledPack> {
        modelsDir.mkdirs()
        val files = modelsDir.listFiles { f -> f.isFile && f.name.endsWith(".tzf") }.orEmpty()
        return files.sortedBy { it.name }.map { file ->
            val info = ModelCatalog.findPackInfoByFile(file.name)
            val sidecar = File(modelsDir, "${file.name}.sha256")
            val recordedSha = sidecar.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
            val expected = knownHashes[file.name]
            val verified = when {
                expected != null && recordedSha != null -> expected.uncompressedSha256.equals(recordedSha, ignoreCase = true)
                recordedSha != null -> ModelVerification.hasValidTzfHeader(file)
                else -> ModelVerification.hasValidTzfHeader(file)
            }
            InstalledPack(
                file = file,
                fileName = file.name,
                displayName = info?.name ?: file.name.removeSuffix(".tzf"),
                languages = info?.languages ?: listOf(file.name.removeSuffix(".tzf")),
                sizeBytes = file.length(),
                sha256 = recordedSha,
                isBundled = info?.isBundled == true,
                verified = verified,
            )
        }
    }

    fun listInstalledLanguages(): List<String> =
        listInstalledPacks().flatMap { it.languages }.distinct()

    fun resolvePackForLanguage(langCode: String): Pair<InstalledPack, String>? {
        val clean = langCode.trim()
        val packs = listInstalledPacks()
        // 1. Exact case-insensitive match
        for (pack in packs) {
            pack.languages.firstOrNull { it.equals(clean, ignoreCase = true) }?.let { return pack to it }
        }
        // 2. Base language match (e.g., en-US -> en, zh -> zh-Hans)
        val base = clean.substringBefore('-').substringBefore('_')
        for (pack in packs) {
            pack.languages.firstOrNull {
                it.substringBefore('-').substringBefore('_').equals(base, ignoreCase = true)
            }?.let { return pack to it }
        }
        return null
    }

    @Synchronized
    fun importPack(uri: Uri): Result<InstalledPack> = runCatching {
        ensureBundledAssetsExtracted().getOrThrow()
        val rawName = resolveDisplayName(uri) ?: "imported.tzf"
        val cleanName = sanitizePackName(rawName)
        val destFile = File(modelsDir, cleanName)
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open selected file")
        stream.use { input ->
            ModelVerification.extractAndVerifyPack(input, destFile, knownHashes, requireTzfMagic = true)
        }
        listInstalledPacks().first { it.fileName == cleanName }
    }

    @Synchronized
    fun deletePack(fileName: String): Boolean {
        val target = File(modelsDir, fileName)
        File(modelsDir, "$fileName.sha256").delete()
        return target.delete()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizePackName(raw: String): String {
        val stripped = raw.removeSuffix(".gz").substringAfterLast('/')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return if (stripped.endsWith(".tzf", ignoreCase = true)) stripped else "$stripped.tzf"
    }
}
