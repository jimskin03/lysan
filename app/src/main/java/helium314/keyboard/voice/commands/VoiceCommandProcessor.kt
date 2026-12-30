// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.commands

/**
 * Resolves finalized TinyASR utterances into either text insertion or Kõnele-style
 * editing commands. Supports `"literal <phrase>"` escape to insert command words verbatim.
 */
sealed class VoiceAction {
    data class CommitText(val text: String, val suppressLeadingSpace: Boolean = false) : VoiceAction()
    data object UndoLastUtterance : VoiceAction()
    data object DeletePreviousWord : VoiceAction()
    data object Backspace : VoiceAction()
    data object ClearField : VoiceAction()
    data object SelectAll : VoiceAction()
    data object Copy : VoiceAction()
    data object Cut : VoiceAction()
    data object Paste : VoiceAction()
    data object PerformEnterOrAction : VoiceAction()
}

object VoiceCommandProcessor {
    private val trailingPunctuationRegex = Regex("[.?!,;:。？！，；：]+$")
    private val literalPrefixRegex = Regex("^literal\\s+(.+)$", RegexOption.IGNORE_CASE)

    fun normalizeForCommandMatch(text: String): String =
        text.trim().replace(trailingPunctuationRegex, "").trim().lowercase()

    /**
     * Applies user TSV rewrite rules first, then checks built-in editing commands if enabled.
     */
    fun process(
        rawText: String,
        commandsEnabled: Boolean,
        rewriter: UtteranceRewriter? = null,
    ): VoiceAction {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return VoiceAction.CommitText("")

        val rewritten = rewriter?.rewrite(trimmed)?.trim() ?: trimmed
        if (rewritten.isEmpty()) return VoiceAction.CommitText("")

        if (!commandsEnabled) {
            return VoiceAction.CommitText(rewritten)
        }

        // Escape hatch: "literal new line" -> commits "new line"
        literalPrefixRegex.matchEntire(rewritten)?.let { match ->
            val literalText = match.groupValues[1].trim()
            return VoiceAction.CommitText(literalText)
        }

        return when (normalizeForCommandMatch(rewritten)) {
            "new line", "next line" -> VoiceAction.CommitText("\n", suppressLeadingSpace = true)
            "new paragraph", "next paragraph" -> VoiceAction.CommitText("\n\n", suppressLeadingSpace = true)
            "delete that", "scratch that", "undo that", "undo" -> VoiceAction.UndoLastUtterance
            "delete word", "delete last word" -> VoiceAction.DeletePreviousWord
            "backspace" -> VoiceAction.Backspace
            "clear all", "delete everything" -> VoiceAction.ClearField
            "select all" -> VoiceAction.SelectAll
            "copy", "copy that" -> VoiceAction.Copy
            "cut", "cut that" -> VoiceAction.Cut
            "paste", "paste that" -> VoiceAction.Paste
            "press enter", "send that", "submit" -> VoiceAction.PerformEnterOrAction
            "period", "full stop" -> VoiceAction.CommitText(".", suppressLeadingSpace = true)
            "comma" -> VoiceAction.CommitText(",", suppressLeadingSpace = true)
            "question mark" -> VoiceAction.CommitText("?", suppressLeadingSpace = true)
            "exclamation mark", "exclamation point" -> VoiceAction.CommitText("!", suppressLeadingSpace = true)
            else -> VoiceAction.CommitText(rewritten)
        }
    }

    /**
     * Computes whether a leading space should be prepended before inserting `text`
     * given the text immediately preceding the cursor.
     */
    fun formatTextForCommit(
        text: String,
        textBeforeCursor: CharSequence?,
        suppressLeadingSpace: Boolean = false,
    ): String {
        if (text.isEmpty() || suppressLeadingSpace) return text
        if (text.startsWith('\n') || text.startsWith(' ')) return text
        val firstChar = text[0]
        if (firstChar in ".,!?;:)]}\"’'") return text
        val before = textBeforeCursor ?: return text
        if (before.isEmpty()) return text
        val lastChar = before[before.length - 1]
        return if (lastChar.isWhitespace() || lastChar in "([{\"'“‘") text else " $text"
    }
}
