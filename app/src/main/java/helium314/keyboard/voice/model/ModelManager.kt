// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.system.Os
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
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
    const val MAX_MODEL_UNCOMPRESSED_BYTES: Long = 256L * 1024L * 1024L
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    private data class FileStamp(
        val length: Long,
        val lastModified: Long,
        val sha256: String,
    )

    private val stampCache = ConcurrentHashMap<String, FileStamp>()

    fun invalidateCache(file: File) {
        val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        stampCache.remove(key)
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = HEX_CHARS[v ushr 4]
            chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(chars)
    }

    private fun isValidTzfMagic(header: ByteArray, length: Int): Boolean {
        if (length < 4) return false
        return header[0] == 'T'.code.toByte() &&
            header[1] == 'Z'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] in '1'.code.toByte()..'9'.code.toByte()
    }

    private fun isInsidePrivateDataDir(context: Context, candidatePath: String): Boolean {
        val normalized = runCatching { File(candidatePath).canonicalPath }.getOrNull() ?: return false
        val privateDirs = buildList {
            context.applicationInfo?.dataDir?.takeIf { it.isNotBlank() }?.let { add(it) }
            runCatching {
                context.createDeviceProtectedStorageContext().applicationInfo?.dataDir
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        return privateDirs.any { dir ->
            val dirCanon = runCatching { File(dir).canonicalPath }.getOrDefault(dir)
            normalized == dirCanon || normalized.startsWith("$dirCanon${File.separator}")
        }
    }

    /**
     * Validates that an external URI cannot target the app's private data directory via
     * `file://` paths or `content://` symlinks.
     */
    fun validateExternalUri(context: Context, uri: Uri) {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") {
            throw SecurityException("Unsupported URI scheme: ${uri.scheme}")
        }
        if (scheme == "file") {
            val path = uri.path ?: throw SecurityException("Missing path in file URI")
            if (isInsidePrivateDataDir(context, path)) {
                throw SecurityException("Access to app private storage is not allowed")
            }
            return
        }
        // For content:// URIs, inspect the resolved FD target if accessible to block symlink attacks.
        val resolvedTarget = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                runCatching { Os.readlink("/proc/self/fd/${pfd.fd}") }.getOrNull()
            }
        }.getOrNull()
        if (resolvedTarget != null && resolvedTarget.startsWith("/") && isInsidePrivateDataDir(context, resolvedTarget)) {
            throw SecurityException("Content URI resolves inside app private storage")
        }
    }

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
        // TinyASR supports TZF1 through TZF9
        return isValidTzfMagic(header, 4)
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
        return bytesToHex(md.digest())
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
     * enforces `maxBytes` against gzip bombs, validates the `TZF` magic header early,
     * verifies SHA-256 against `knownHashes` if listed, and writes `<destFile>.sha256`.
     */
    fun extractAndVerifyPack(
        rawStream: InputStream,
        destFile: File,
        knownHashes: Map<String, KnownModelHash>,
        requireTzfMagic: Boolean = true,
        maxBytes: Long = MAX_MODEL_UNCOMPRESSED_BYTES,
    ): String {
        destFile.parentFile?.mkdirs()
        val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
        val md = MessageDigest.getInstance("SHA-256")
        try {
            val buffered = BufferedInputStream(rawStream, 64 * 1024)
            val dataStream: InputStream = if (isGzipStream(buffered)) GZIPInputStream(buffered) else buffered
            val magicBuf = ByteArray(4)
            var magicRead = 0
            var totalWritten = 0L
            DigestInputStream(dataStream, md).use { digestIn ->
                FileOutputStream(tmpFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = digestIn.read(buf)
                        if (n <= 0) break
                        totalWritten += n
                        if (totalWritten > maxBytes) {
                            throw SecurityException("Model file exceeds maximum allowed size ($maxBytes bytes)")
                        }
                        if (requireTzfMagic && magicRead < 4) {
                            val toCopy = minOf(4 - magicRead, n)
                            System.arraycopy(buf, 0, magicBuf, magicRead, toCopy)
                            magicRead += toCopy
                            if (magicRead == 4 && !isValidTzfMagic(magicBuf, 4)) {
                                throw IllegalArgumentException("Invalid TinyASR model file (missing TZF header): ${destFile.name}")
                            }
                        }
                        out.write(buf, 0, n)
                    }
                    out.flush()
                }
            }

            if (requireTzfMagic && (magicRead < 4 || !isValidTzfMagic(magicBuf, magicRead) || !hasValidTzfHeader(tmpFile))) {
                throw IllegalArgumentException("Invalid TinyASR model file (missing TZF header): ${destFile.name}")
            }

            val actualSha = bytesToHex(md.digest())
            val expected = knownHashes[destFile.name]
            if (expected != null && expected.uncompressedSha256.isNotEmpty() &&
                !expected.uncompressedSha256.equals(actualSha, ignoreCase = true)
            ) {
                throw SecurityException(
                    "SHA-256 mismatch for ${destFile.name}: expected ${expected.uncompressedSha256}, got $actualSha"
                )
            }

            invalidateCache(destFile)
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            File(destFile.parentFile, "${destFile.name}.sha256").writeText(actualSha)
            val key = runCatching { destFile.canonicalPath }.getOrDefault(destFile.absolutePath)
            stampCache[key] = FileStamp(destFile.length(), destFile.lastModified(), actualSha)
            return actualSha
        } catch (t: Throwable) {
            tmpFile.delete()
            throw t
        }
    }

    fun verifyFileBeforeLoad(file: File, knownHashes: Map<String, KnownModelHash>, requireTzfMagic: Boolean = true): Boolean {
        if (!file.isFile) return false
        val len = file.length()
        if (len == 0L) return false
        if (requireTzfMagic && !hasValidTzfHeader(file)) return false
        val mtime = file.lastModified()
        val key = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        val cached = stampCache[key]
        val actualSha = if (cached != null && cached.length == len && cached.lastModified == mtime) {
            cached.sha256
        } else {
            sha256Hex(file).also { computed ->
                stampCache[key] = FileStamp(len, mtime, computed)
            }
        }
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

    fun sanitizePackName(raw: String): String {
        val base = raw.removeSuffix(".gz").substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .replace(Regex("\\.{2,}"), ".")
            .trimStart('.', '_')
        val safe = base.ifEmpty { "imported.tzf" }
        return if (safe.endsWith(".tzf", ignoreCase = true)) safe else "$safe.tzf"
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
        ModelVerification.validateExternalUri(context, uri)
        ensureBundledAssetsExtracted().getOrThrow()
        val rawName = resolveDisplayName(uri) ?: "imported.tzf"
        val cleanName = ModelVerification.sanitizePackName(rawName)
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
        val modelsCanon = modelsDir.canonicalFile
        val target = File(modelsDir, fileName)
        if (target.canonicalFile.parentFile != modelsCanon) {
            return false
        }
        ModelVerification.invalidateCache(target)
        val sidecar = File(modelsDir, "$fileName.sha256")
        if (sidecar.canonicalFile.parentFile == modelsCanon) {
            sidecar.delete()
        }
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
}
