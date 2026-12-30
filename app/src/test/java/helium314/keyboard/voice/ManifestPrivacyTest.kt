// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ManifestPrivacyTest {
    private fun findManifest(): File {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate AndroidManifest.xml from ${File(".").absolutePath}")
    }

    @Test
    fun manifestHasNoInternetPermissionAndDeclaresVoiceComponents() {
        val manifestFile = findManifest()
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile)
        val raw = manifestFile.readText()

        val permissions = mutableSetOf<String>()
        val permNodes = doc.getElementsByTagName("uses-permission")
        for (i in 0 until permNodes.length) {
            val attr = permNodes.item(i).attributes.getNamedItem("android:name")?.nodeValue
            if (attr != null) permissions.add(attr)
        }

        assertFalse("INTERNET permission must NOT be present!", "android.permission.INTERNET" in permissions)
        assertTrue("RECORD_AUDIO permission must be declared", "android.permission.RECORD_AUDIO" in permissions)
        assertTrue("TinyAsrRecognitionService must be declared", raw.contains("TinyAsrRecognitionService"))
        assertTrue("RecognizeSpeechActivity must be declared", raw.contains("RecognizeSpeechActivity"))
        assertTrue("LanguageDetailsReceiver must be declared", raw.contains("LanguageDetailsReceiver"))

        // Play Store compliance & security checks
        val services = doc.getElementsByTagName("service")
        var recServiceProtected = false
        for (i in 0 until services.length) {
            val attrs = services.item(i).attributes
            val name = attrs.getNamedItem("android:name")?.nodeValue.orEmpty()
            if (name.endsWith("TinyAsrRecognitionService")) {
                recServiceProtected =
                    attrs.getNamedItem("android:permission")?.nodeValue == "android.permission.BIND_RECOGNITION_SERVICE"
            }
        }
        assertTrue("TinyAsrRecognitionService must require BIND_RECOGNITION_SERVICE", recServiceProtected)
        assertFalse("Exported manifest must not expose file:// scheme intent filter", raw.contains("""android:scheme="file""""))
        assertFalse("Manifest <queries> must not use wildcard action *", raw.contains("""<action android:name="*" />"""))
    }
}
