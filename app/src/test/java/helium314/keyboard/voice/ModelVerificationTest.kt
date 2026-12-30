// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice

import helium314.keyboard.voice.engine.CrashSentinel
import helium314.keyboard.voice.model.ModelCatalog
import helium314.keyboard.voice.model.ModelVerification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

class ModelVerificationTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun extractsGzippedTzfAndVerifiesSha256() {
        val raw = "TZF7dummy-model-payload".toByteArray()
        val expectedSha = sha256(raw)
        val gzBytes = ByteArrayOutputStream().apply {
            GZIPOutputStream(this).use { it.write(raw) }
        }.toByteArray()

        val hashes = ModelVerification.parseKnownHashes("test.tzf\t$expectedSha\t${sha256(gzBytes)}\n")
        val dest = File(tempFolder.root, "test.tzf")
        val actualSha = ModelVerification.extractAndVerifyPack(ByteArrayInputStream(gzBytes), dest, hashes)

        assertEquals(expectedSha, actualSha)
        assertTrue(dest.isFile)
        assertTrue(ModelVerification.verifyFileBeforeLoad(dest, hashes))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsFileWithoutTzfMagicHeader() {
        val bad = "NOT_A_TZF_FILE_12345".toByteArray()
        val dest = File(tempFolder.root, "bad.tzf")
        ModelVerification.extractAndVerifyPack(ByteArrayInputStream(bad), dest, emptyMap(), requireTzfMagic = true)
    }

    @Test(expected = SecurityException::class)
    fun rejectsSha256Mismatch() {
        val raw = "TZF7valid-header-wrong-hash".toByteArray()
        val wrongHashes = ModelVerification.parseKnownHashes("en.tzf\t0000000000000000000000000000000000000000000000000000000000000000\n")
        val dest = File(tempFolder.root, "en.tzf")
        ModelVerification.extractAndVerifyPack(ByteArrayInputStream(raw), dest, wrongHashes)
    }

    @Test
    fun crashSentinelTracksAndResetsSafeMode() {
        val sentinel = CrashSentinel(File(tempFolder.root, ".crash_sentinel"))
        assertFalse(sentinel.isTriggered())
        sentinel.beginLoad("en-ru-uk.tzf")
        assertTrue(sentinel.isTriggered())
        assertEquals("en-ru-uk.tzf", sentinel.lastAttemptedPack())
        sentinel.endLoad()
        assertFalse(sentinel.isTriggered())
    }

    @Test
    fun modelCatalogIncludesMalayAndDefaultEnglishPack() {
        assertNotNull(ModelCatalog.findPackInfoForLanguage("en"))
        val msPack = ModelCatalog.findPackInfoForLanguage("ms")
        assertNotNull(msPack)
        assertEquals("id-ms.tzf", msPack!!.file)
    }
}
