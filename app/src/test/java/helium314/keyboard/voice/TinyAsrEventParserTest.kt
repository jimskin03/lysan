// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice

import helium314.keyboard.voice.engine.TinyAsrEventParser
import helium314.keyboard.voice.engine.TinyAsrWord
import helium314.keyboard.voice.engine.TranscriptAccumulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyAsrEventParserTest {
    @Test
    fun joinWordsHandlesSpacesJoinFlagAndNewlines() {
        val words = listOf(
            TinyAsrWord("Hello,", 0f, 0.4f),
            TinyAsrWord("world!", 0.4f, 0.8f),
            TinyAsrWord("\n\n", 0.8f, 0.8f, join = true),
            TinyAsrWord("你", 0.9f, 1.0f),
            TinyAsrWord("好", 1.0f, 1.1f, join = true),
        )
        assertEquals("Hello, world!\n\n你好", TinyAsrEventParser.joinWords(words))
    }

    @Test
    fun accumulatorProcessesPartialEouCommitAndReplace() {
        val acc = TranscriptAccumulator()
        acc.applyRaw(
            """[{"type":"partial","open":[{"text":"Hello","start":0.1,"end":0.4}],"tail":[{"text":"wor","start":0.4,"end":0.5}]}]"""
        )
        assertEquals("", acc.committedText)
        assertEquals("Hello wor", acc.partialText)
        assertFalse(acc.eouTriggered)

        acc.applyRaw("""[{"type":"eou","at":1.2,"p":0.85}]""")
        assertTrue(acc.eouTriggered)

        acc.applyRaw(
            """[{"type":"commit","words":[{"text":"Hello","start":0.1,"end":0.4},{"text":"world.","start":0.4,"end":0.8}]},{"type":"partial","open":[],"tail":[]}]"""
        )
        assertEquals("Hello world.", acc.committedText)
        assertEquals("", acc.partialText)

        acc.applyRaw(
            """[{"type":"replace","words":[{"text":"Hello","start":0.1,"end":0.4},{"text":"world!","start":0.4,"end":0.8}]}]"""
        )
        assertEquals("Hello world!", acc.committedText)
        assertEquals("Hello world!", acc.combinedText)
        assertFalse(acc.applyRaw("[]"))
        assertFalse(acc.applyRaw(""))
        assertTrue(
            acc.applyRaw(
                """[{"type":"partial","open":[{"text":"next","start":0.8,"end":1.0}],"tail":[]}]"""
            )
        )
        assertFalse(
            acc.applyRaw(
                """[{"type":"partial","open":[{"text":"next","start":0.8,"end":1.0}],"tail":[]}]"""
            )
        )
    }
}
