// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice

import helium314.keyboard.voice.engine.TinyAsrEventParser
import helium314.keyboard.voice.engine.TinyAsrNative
import helium314.keyboard.voice.engine.TranscriptAccumulator
import helium314.keyboard.voice.engine.WavDecoder
import helium314.keyboard.voice.model.ModelVerification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TinyAsrHostJniTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun assetsDir(): File {
        System.getProperty("tinyasr.assets.dir")?.let { p ->
            val f = File(p)
            if (f.isDirectory) return f
        }
        val candidates = listOf(File("src/main/assets/tinyasr"), File("app/src/main/assets/tinyasr"))
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate assets/tinyasr")
    }

    @Test
    fun hostJniTranscribesBundledEnglishClipInFileAndStreamingModes() {
        assertTrue("libtinyasr_jni.so failed to load: ${TinyAsrNative.loadError}", TinyAsrNative.ensureLoaded())
        assertEquals(10, TinyAsrNative.nativeVersion())

        val assets = assetsDir()
        val hashes = ModelVerification.parseKnownHashes(File(assets, "known_model_hashes.txt").readText())

        val asrFile = File(tempFolder.root, "en-ru-uk.tzf")
        val vadFile = File(tempFolder.root, "silero_vad.onnx")
        val paraFile = File(tempFolder.root, "tinypar.tpar")

        File(assets, "en-ru-uk.tzf.gz").inputStream().use {
            ModelVerification.extractAndVerifyPack(it, asrFile, hashes, requireTzfMagic = true)
        }
        File(assets, "silero_vad.onnx.gz").inputStream().use {
            ModelVerification.extractAndVerifyPack(it, vadFile, hashes, requireTzfMagic = false)
        }
        File(assets, "tinypar.tpar.gz").inputStream().use {
            ModelVerification.extractAndVerifyPack(it, paraFile, hashes, requireTzfMagic = false)
        }

        val errOut = arrayOfNulls<String>(1)
        val modelsPtr = TinyAsrNative.nativeLoadModels(
            asrFile.absolutePath,
            vadFile.absolutePath,
            paraFile.absolutePath,
            2,
            errOut,
        )
        assertTrue("nativeLoadModels failed: ${errOut[0]}", modelsPtr != 0L)

        try {
            val langs = TinyAsrNative.nativeGetLanguages(modelsPtr).toList()
            assertTrue("Expected 'en' in $langs", "en" in langs)

            val wav = File(assets, "sample_en.wav").inputStream().use { WavDecoder.decode(it) }
            assertEquals(16000, wav.sampleRate)

            // File mode transcription
            val fileErr = arrayOfNulls<String>(1)
            val fileJson = TinyAsrNative.nativeTranscribeFile(modelsPtr, "en", wav.pcm, 4, fileErr)
            assertEquals(null, fileErr[0])
            val fileText = TinyAsrEventParser.joinWords(TinyAsrEventParser.parseWords(fileJson)).lowercase()
            assertTrue("Unexpected file transcription: '$fileText'", fileText.contains("hello") && fileText.contains("offline"))

            // Streaming mode transcription
            val sErr = arrayOfNulls<String>(1)
            val sessionPtr = TinyAsrNative.nativeSessionNew(modelsPtr, "en", 4, false, sErr)
            assertTrue("nativeSessionNew failed: ${sErr[0]}", sessionPtr != 0L)
            try {
                val acc = TranscriptAccumulator()
                var off = 0
                while (off < wav.pcm.size) {
                    val len = minOf(1600, wav.pcm.size - off)
                    acc.applyRaw(TinyAsrNative.nativeSessionPush(sessionPtr, wav.pcm, off, len))
                    off += len
                }
                acc.applyRaw(TinyAsrNative.nativeSessionFinish(sessionPtr))
                val streamText = acc.combinedText.lowercase()
                assertTrue("Unexpected stream transcription: '$streamText'", streamText.contains("hello") && streamText.contains("voice"))
            } finally {
                TinyAsrNative.nativeSessionFree(sessionPtr)
            }
        } finally {
            TinyAsrNative.nativeFreeModels(modelsPtr)
        }

        // Spoken language ID (tinylid) test
        val lidFile = File(tempFolder.root, "tinylid.bin")
        File(assets, "tinylid.bin.gz").inputStream().use {
            ModelVerification.extractAndVerifyPack(it, lidFile, hashes, requireTzfMagic = false)
        }
        val lidPtr = TinyAsrNative.nativeLidLoad(lidFile.absolutePath, vadFile.absolutePath, 2)
        assertTrue("nativeLidLoad failed", lidPtr != 0L)
        try {
            val wav = File(assets, "sample_en.wav").inputStream().use { WavDecoder.decode(it) }
            val probOut = FloatArray(1)
            val detected = TinyAsrNative.nativeLidDetect(lidPtr, wav.pcm, wav.pcm.size, "en,ru,uk", probOut)
            assertEquals("en", detected)
            assertTrue("Expected high confidence for 'en', got ${probOut[0]}", probOut[0] > 0.5f)
        } finally {
            TinyAsrNative.nativeLidFree(lidPtr)
        }
    }
}
