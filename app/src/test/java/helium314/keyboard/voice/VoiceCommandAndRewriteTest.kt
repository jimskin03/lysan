// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice

import helium314.keyboard.voice.commands.UtteranceRewriter
import helium314.keyboard.voice.commands.VoiceAction
import helium314.keyboard.voice.commands.VoiceCommandProcessor
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandAndRewriteTest {
    @Test
    fun tsvRewriteRulesSupportLiteralAndRegexGroups() {
        val tsv = """
            # Comment line
            Utterance	Replacement
            smiley face	:)
            re:hashtag\s+(\w+)	#$1
        """.trimIndent()
        val rewriter = UtteranceRewriter.fromTsv(tsv)
        assertEquals(2, rewriter.rules.size)
        assertEquals("Hello :)", rewriter.rewrite("Hello smiley face"))
        assertEquals("Love #Android", rewriter.rewrite("Love hashtag Android"))
    }

    @Test
    fun voiceCommandsStripTrailingAutoPunctuationAndSupportLiteralEscape() {
        assertEquals(
            VoiceAction.CommitText("\n", suppressLeadingSpace = true),
            VoiceCommandProcessor.process("New line.", commandsEnabled = true),
        )
        assertEquals(
            VoiceAction.UndoLastUtterance,
            VoiceCommandProcessor.process("Delete that!", commandsEnabled = true),
        )
        assertEquals(
            VoiceAction.SelectAll,
            VoiceCommandProcessor.process("Select all.", commandsEnabled = true),
        )
        assertEquals(
            VoiceAction.CommitText("new line"),
            VoiceCommandProcessor.process("literal new line", commandsEnabled = true),
        )
        assertEquals(
            VoiceAction.CommitText("New line."),
            VoiceCommandProcessor.process("New line.", commandsEnabled = false),
        )
    }

    @Test
    fun formatTextForCommitAddsSmartLeadingSpace() {
        assertEquals(" world", VoiceCommandProcessor.formatTextForCommit("world", "Hello"))
        assertEquals("world", VoiceCommandProcessor.formatTextForCommit("world", "Hello "))
        assertEquals("!", VoiceCommandProcessor.formatTextForCommit("!", "Hello"))
        assertEquals("Hello", VoiceCommandProcessor.formatTextForCommit("Hello", ""))
        assertEquals("\n", VoiceCommandProcessor.formatTextForCommit("\n", "Hello", suppressLeadingSpace = true))
    }

    @Test
    fun utteranceRewriterCachesCompiledRulesForIdenticalTsv() {
        val tsv = "re:foo\\s+(\\d+)\tbar-$1\nhello\thi"
        val first = UtteranceRewriter.fromTsv(tsv)
        val second = UtteranceRewriter.fromTsv(tsv)
        val different = UtteranceRewriter.fromTsv("alpha\tbeta")
        org.junit.Assert.assertSame(first, second)
        org.junit.Assert.assertNotSame(first, different)
    }
}
