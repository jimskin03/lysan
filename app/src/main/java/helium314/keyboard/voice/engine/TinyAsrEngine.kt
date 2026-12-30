// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.engine

import android.content.Context
import android.os.Build
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.voice.VoicePrefs
import helium314.keyboard.voice.model.ModelManager
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

data class EngineStatus(
    val apiVersion: Int,
    val abi: String,
    val bigCoreCount: Int,
    val activePackName: String?,
    val activeLanguages: List<String>,
    val isModelLoaded: Boolean,
    val isSafeMode: Boolean,
    val lastError: String?,
)

data class ClipTranscriptionResult(
    val text: String,
    val words: List<TinyAsrWord>,
    val loadTimeMs: Long,
    val inferTimeMs: Long,
    val audioDurationSec: Float,
    val realtimeFactor: Float,
    val packFileName: String,
    val language: String,
)

/**
 * Pure JVM helper for crash-recovery sentinel tracking (unit-testable without Android Context).
 */
class CrashSentinel(private val sentinelFile: File) {
    fun isTriggered(): Boolean = sentinelFile.exists()

    fun beginLoad(packName: String) {
        sentinelFile.parentFile?.mkdirs()
        sentinelFile.writeText(packName)
    }

    fun endLoad() {
        sentinelFile.delete()
    }

    fun lastAttemptedPack(): String? =
        sentinelFile.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    fun reset() {
        sentinelFile.delete()
    }
}

/**
 * Singleton owner of the TinyASR native model and sessions.
 *
 * Guarantees:
 * - All JNI calls run on one dedicated thread (`tinyasr-engine`) because TinyASR objects are not thread-safe.
 * - Only one `.tzf` model pack is held in RAM at any time.
 * - Crash sentinel activates Safe Mode if a prior native load crashed the process.
 * - Automatic idle unload frees ~100–170 MB RAM after 5 minutes of inactivity.
 */
class TinyAsrEngine private constructor(context: Context) {
    private val appContext = context.applicationContext
    val modelManager = ModelManager(appContext)
    private val sentinel = CrashSentinel(File(modelManager.rootDir, ".crash_sentinel"))

    private val engineExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tinyasr-engine").apply {
            priority = Thread.MAX_PRIORITY - 1
            isDaemon = true
        }
    }
    private val idleScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "tinyasr-idle").apply { isDaemon = true }
    }
    private var idleUnloadFuture: ScheduledFuture<*>? = null

    private var modelsPtr: Long = 0L
    private var lidPtr: Long = 0L
    private var loadedPackFile: File? = null
    private var loadedWithTinypar: Boolean = false
    private var loadedLanguages: List<String> = emptyList()
    private var bigCoreCount: Int = 0
    private var pinnedOnEngineThread: Boolean = false
    private var activeSessionPtr: Long = 0L

    @Volatile
    private var lastError: String? = null

    @Volatile
    var isSafeMode: Boolean = sentinel.isTriggered()
        private set

    fun getStatus(): EngineStatus {
        val apiVer = if (TinyAsrNative.isLoaded()) runCatching { TinyAsrNative.nativeVersion() }.getOrDefault(0) else 0
        return EngineStatus(
            apiVersion = apiVer,
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            bigCoreCount = bigCoreCount,
            activePackName = loadedPackFile?.name,
            activeLanguages = loadedLanguages,
            isModelLoaded = modelsPtr != 0L,
            isSafeMode = sentinel.isTriggered() || isSafeMode,
            lastError = lastError,
        )
    }

    fun resetSafeMode() {
        sentinel.reset()
        isSafeMode = false
        lastError = null
    }

    fun ensureModelForLanguage(requestedLang: String): Result<String> {
        cancelIdleUnload()
        return runOnEngineThread {
            ensureModelOnThread(requestedLang).getOrThrow()
        }
    }

    fun startSession(
        requestedLang: String,
        beam: Int = VoicePrefs.getBeamWidth(appContext.prefs()),
        contextTitle: String? = null,
    ): Result<String> {
        cancelIdleUnload()
        return runOnEngineThread {
            closeSessionOnThread()
            val resolvedLang = ensureModelOnThread(requestedLang).getOrThrow()
            val errOut = arrayOfNulls<String>(1)
            val ptr = TinyAsrNative.nativeSessionNew(modelsPtr, resolvedLang, beam, false, errOut)
            if (ptr == 0L) {
                val msg = errOut[0] ?: "Failed to start TinyASR session for '$resolvedLang'"
                lastError = msg
                throw IllegalStateException(msg)
            }
            if (!contextTitle.isNullOrBlank()) {
                TinyAsrNative.nativeSessionSetContext(ptr, contextTitle, null, null, 1.5f)
            }
            activeSessionPtr = ptr
            resolvedLang
        }
    }

    fun pushAudio(pcm: FloatArray, offset: Int = 0, length: Int = pcm.size): String {
        if (length <= 0) return "[]"
        return runOnEngineThread {
            val s = activeSessionPtr
            if (s == 0L) return@runOnEngineThread "[]"
            TinyAsrNative.nativeSessionPush(s, pcm, offset, length)
        }.getOrDefault("[]")
    }

    fun finishSession(): String {
        return runOnEngineThread {
            val s = activeSessionPtr
            if (s == 0L) return@runOnEngineThread "[]"
            val json = TinyAsrNative.nativeSessionFinish(s)
            TinyAsrNative.nativeSessionFree(s)
            activeSessionPtr = 0L
            scheduleIdleUnload()
            json
        }.getOrDefault("[]")
    }

    fun cancelSession() {
        runOnEngineThread {
            closeSessionOnThread()
            scheduleIdleUnload()
        }
    }

    /**
     * Runs `tinylid` (with Silero VAD filtering) over up to 30 s of 16 kHz mono float audio
     * to pick the best language among `candidates`. Returns `(langCode, probability)` or `null`.
     */
    fun detectLanguage(pcm: FloatArray, candidates: List<String>): Pair<String, Float>? {
        if (pcm.isEmpty() || candidates.isEmpty()) return null
        return runOnEngineThread {
            ensureLidOnThread()
            val ptr = lidPtr
            if (ptr == 0L) return@runOnEngineThread null
            val probOut = FloatArray(1)
            val candCsv = candidates.joinToString(",")
            val detected = TinyAsrNative.nativeLidDetect(ptr, pcm, pcm.size, candCsv, probOut)
            if (detected.isNullOrBlank()) null else detected to probOut[0]
        }.getOrNull()
    }

    /**
     * Drops the active session, switches to `requestedLang` (loading its `.tzf` pack if needed),
     * creates a new session, and replays all buffered audio chunks.
     * Returns `(resolvedLang, allEventsJsonList)`.
     */
    fun replaySession(
        requestedLang: String,
        chunks: List<FloatArray>,
        beam: Int = VoicePrefs.getBeamWidth(appContext.prefs()),
    ): Result<Pair<String, List<String>>> {
        cancelIdleUnload()
        return runOnEngineThread {
            closeSessionOnThread()
            val resolvedLang = ensureModelOnThread(requestedLang).getOrThrow()
            val errOut = arrayOfNulls<String>(1)
            val ptr = TinyAsrNative.nativeSessionNew(modelsPtr, resolvedLang, beam, false, errOut)
            if (ptr == 0L) {
                val msg = errOut[0] ?: "Failed to start TinyASR replay session for '$resolvedLang'"
                lastError = msg
                throw IllegalStateException(msg)
            }
            activeSessionPtr = ptr
            val events = ArrayList<String>(chunks.size)
            for (chunk in chunks) {
                if (chunk.isNotEmpty()) {
                    events.add(TinyAsrNative.nativeSessionPush(ptr, chunk, 0, chunk.size))
                }
            }
            resolvedLang to events
        }
    }

    fun transcribeClip(
        requestedLang: String,
        pcm: FloatArray,
        beam: Int = VoicePrefs.getBeamWidth(appContext.prefs()),
    ): Result<ClipTranscriptionResult> {
        cancelIdleUnload()
        return runOnEngineThread {
            val tLoadStart = System.nanoTime()
            val resolvedLang = ensureModelOnThread(requestedLang).getOrThrow()
            val loadMs = (System.nanoTime() - tLoadStart) / 1_000_000L

            val errOut = arrayOfNulls<String>(1)
            val tInferStart = System.nanoTime()
            val rawJson = TinyAsrNative.nativeTranscribeFile(modelsPtr, resolvedLang, pcm, beam, errOut)
            val inferMs = (System.nanoTime() - tInferStart) / 1_000_000L

            errOut[0]?.let { err ->
                lastError = err
                throw IllegalStateException(err)
            }
            val words = TinyAsrEventParser.parseWords(rawJson)
            val text = TinyAsrEventParser.joinWords(words)
            val audioSec = pcm.size / 16000f
            val rt = if (inferMs > 0) audioSec / (inferMs / 1000f) else 0f
            scheduleIdleUnload()
            ClipTranscriptionResult(
                text = text,
                words = words,
                loadTimeMs = loadMs,
                inferTimeMs = inferMs,
                audioDurationSec = audioSec,
                realtimeFactor = rt,
                packFileName = loadedPackFile?.name.orEmpty(),
                language = resolvedLang,
            )
        }
    }

    fun unloadIfIdle() {
        engineExecutor.execute {
            if (activeSessionPtr == 0L) {
                unloadAllModelsOnThread()
            }
        }
    }

    private fun ensureModelOnThread(requestedLang: String): Result<String> = runCatching {
        if (sentinel.isTriggered()) {
            isSafeMode = true
            val crashedPack = sentinel.lastAttemptedPack() ?: "unknown"
            val msg = "Safe mode active after previous crash loading $crashedPack. Reset Safe Mode in Voice Settings."
            lastError = msg
            throw IllegalStateException(msg)
        }

        val prefs = appContext.prefs()
        val useTinypar = VoicePrefs.isTinyparEnabled(prefs)

        modelManager.ensureBundledAssetsExtracted().getOrThrow()

        val (pack, resolvedLang) = modelManager.resolvePackForLanguage(requestedLang)
            ?: modelManager.resolvePackForLanguage("en")
            ?: throw IllegalStateException("No TinyASR language pack is installed for '$requestedLang'")

        if (modelsPtr != 0L && loadedPackFile == pack.file && loadedWithTinypar == useTinypar) {
            return@runCatching resolvedLang
        }

        if (!modelManager.verifyPackBeforeLoad(pack.file)) {
            val msg = "Model integrity check (SHA-256) failed for ${pack.fileName}"
            lastError = msg
            throw SecurityException(msg)
        }
        if (!modelManager.verifyPackBeforeLoad(modelManager.vadFile)) {
            val msg = "Silero VAD integrity check (SHA-256) failed"
            lastError = msg
            throw SecurityException(msg)
        }

        if (!TinyAsrNative.ensureLoaded()) {
            val msg = "Failed to load libtinyasr_jni.so: ${TinyAsrNative.loadError}"
            lastError = msg
            throw UnsatisfiedLinkError(msg)
        }

        if (VoicePrefs.isPinBigCores(prefs) && !pinnedOnEngineThread) {
            bigCoreCount = runCatching { TinyAsrNative.nativePinToBigCores() }.getOrDefault(0)
            pinnedOnEngineThread = true
        }
        val threads = when {
            bigCoreCount > 0 -> bigCoreCount.coerceIn(1, 4)
            else -> 2
        }

        // Enforce single ASR model in RAM at any time; keep tinylid hot across pack switches
        unloadAsrModelOnThread()

        val paraPath = if (useTinypar && modelManager.tinyparFile.isFile) {
            modelManager.tinyparFile.absolutePath
        } else {
            null
        }

        val errOut = arrayOfNulls<String>(1)
        sentinel.beginLoad(pack.fileName)
        val ptr = try {
            TinyAsrNative.nativeLoadModels(
                pack.file.absolutePath,
                modelManager.vadFile.absolutePath,
                paraPath,
                threads,
                errOut,
            )
        } finally {
            sentinel.endLoad()
        }

        if (ptr == 0L) {
            val msg = errOut[0] ?: "TinyASR failed to load ${pack.fileName}"
            lastError = msg
            throw IllegalStateException(msg)
        }

        modelsPtr = ptr
        loadedPackFile = pack.file
        loadedWithTinypar = useTinypar
        loadedLanguages = TinyAsrNative.nativeGetLanguages(ptr).toList()
        lastError = null
        Log.i(TAG, "Loaded ${pack.fileName} (langs=$loadedLanguages, threads=$threads, bigCores=$bigCoreCount)")
        resolvedLang
    }

    private fun closeSessionOnThread() {
        if (activeSessionPtr != 0L) {
            TinyAsrNative.nativeSessionFree(activeSessionPtr)
            activeSessionPtr = 0L
        }
    }

    private fun ensureLidOnThread() {
        if (lidPtr != 0L) return
        if (!modelManager.tinylidFile.isFile) {
            modelManager.ensureBundledAssetsExtracted()
        }
        if (!modelManager.tinylidFile.isFile || !modelManager.verifyPackBeforeLoad(modelManager.tinylidFile)) {
            return
        }
        if (!TinyAsrNative.ensureLoaded()) return
        val vadPath = modelManager.vadFile.takeIf { it.isFile }?.absolutePath
        val threads = if (bigCoreCount > 0) bigCoreCount.coerceIn(1, 4) else 2
        lidPtr = TinyAsrNative.nativeLidLoad(modelManager.tinylidFile.absolutePath, vadPath, threads)
    }

    private fun unloadAsrModelOnThread() {
        closeSessionOnThread()
        if (modelsPtr != 0L) {
            TinyAsrNative.nativeFreeModels(modelsPtr)
            modelsPtr = 0L
            loadedPackFile = null
            loadedLanguages = emptyList()
            Log.i(TAG, "Unloaded TinyASR model from memory")
        }
    }

    private fun unloadAllModelsOnThread() {
        unloadAsrModelOnThread()
        if (lidPtr != 0L) {
            TinyAsrNative.nativeLidFree(lidPtr)
            lidPtr = 0L
        }
    }

    private fun scheduleIdleUnload() {
        cancelIdleUnload()
        idleUnloadFuture = idleScheduler.schedule({
            unloadIfIdle()
        }, IDLE_UNLOAD_MINUTES, TimeUnit.MINUTES)
    }

    private fun cancelIdleUnload() {
        idleUnloadFuture?.cancel(false)
        idleUnloadFuture = null
    }

    private fun <T> runOnEngineThread(block: () -> T): Result<T> = runCatching {
        engineExecutor.submit(Callable { block() }).get()
    }

    companion object {
        private const val TAG = "TinyAsrEngine"
        private const val IDLE_UNLOAD_MINUTES = 5L

        @Volatile
        private var instance: TinyAsrEngine? = null

        fun getInstance(context: Context): TinyAsrEngine =
            instance ?: synchronized(this) {
                instance ?: TinyAsrEngine(context).also { instance = it }
            }
    }
}
