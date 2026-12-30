// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.engine

/**
 * Low-level JNI binding to `libtinyasr_jni.so`.
 *
 * Threading invariant: TinyASR sessions and models must be called from a single dedicated
 * thread (`TinyAsrEngine`). Do not invoke these methods directly from UI threads.
 */
object TinyAsrNative {
    @Volatile
    private var loaded: Boolean = false

    @Volatile
    var loadError: String? = null
        private set

    fun ensureLoaded(): Boolean {
        if (loaded) return true
        synchronized(this) {
            if (loaded) return true
            return try {
                System.loadLibrary("tinyasr_jni")
                loaded = true
                loadError = null
                true
            } catch (t: Throwable) {
                loadError = t.message ?: t.javaClass.simpleName
                false
            }
        }
    }

    fun isLoaded(): Boolean = loaded

    @JvmStatic
    external fun nativeVersion(): Int

    @JvmStatic
    external fun nativePinToBigCores(): Int

    @JvmStatic
    external fun nativeLoadModels(
        asrPath: String,
        vadPath: String,
        paraPath: String?,
        threads: Int,
        errOut: Array<String?>,
    ): Long

    @JvmStatic
    external fun nativeFreeModels(modelsPtr: Long)

    @JvmStatic
    external fun nativeGetLanguages(modelsPtr: Long): Array<String>

    @JvmStatic
    external fun nativeSessionNew(
        modelsPtr: Long,
        lang: String,
        beam: Int,
        lowCpu: Boolean,
        errOut: Array<String?>,
    ): Long

    @JvmStatic
    external fun nativeSessionSetContext(
        sessionPtr: Long,
        title: String?,
        description: String?,
        caption: String?,
        score: Float,
    )

    @JvmStatic
    external fun nativeSessionPush(
        sessionPtr: Long,
        pcm: FloatArray,
        offset: Int,
        length: Int,
    ): String

    @JvmStatic
    external fun nativeSessionFinish(sessionPtr: Long): String

    @JvmStatic
    external fun nativeSessionFree(sessionPtr: Long)

    @JvmStatic
    external fun nativeTranscribeFile(
        modelsPtr: Long,
        lang: String,
        pcm: FloatArray,
        beam: Int,
        errOut: Array<String?>,
    ): String

    // Spoken language identification (tinylid)
    @JvmStatic
    external fun nativeLidLoad(
        modelPath: String,
        vadPath: String?,
        threads: Int,
    ): Long

    @JvmStatic
    external fun nativeLidFree(lidPtr: Long)

    @JvmStatic
    external fun nativeLidDetect(
        lidPtr: Long,
        pcm: FloatArray,
        length: Int,
        candidates: String?,
        probOut: FloatArray?,
    ): String?
}
