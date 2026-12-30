// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.commands

/**
 * Kõnele-compatible TSV utterance rewrite engine.
 *
 * Format (tab-separated, lines starting with `#` are comments):
 *   Utterance<TAB>Replacement
 *
 * If `Utterance` starts with `re:`, it is compiled as a case-insensitive regular expression
 * and `Replacement` supports `$1`, `$2`, ... capture group references.
 * Otherwise `Utterance` is matched case-insensitively on word boundaries.
 */
class UtteranceRewriter(val rules: List<RewriteRule>) {
    data class RewriteRule(
        val rawPattern: String,
        val replacement: String,
        val isRegex: Boolean,
        private val regex: Regex?,
    ) {
        fun apply(input: String): String {
            val r = regex ?: return input
            return runCatching {
                r.replace(input, replacement)
            }.getOrDefault(input)
        }
    }

    fun rewrite(input: String): String {
        if (input.isEmpty() || rules.isEmpty()) return input
        var current = input
        for (rule in rules) {
            current = rule.apply(current)
        }
        return current
    }

    fun toTsv(): String = buildString {
        append("# Utterance\tReplacement\n")
        for (rule in rules) {
            val escapedRepl = rule.replacement
                .replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\t", "\\t")
            append(rule.rawPattern).append('\t').append(escapedRepl).append('\n')
        }
    }

    companion object {
        @Volatile
        private var cached: Pair<String, UtteranceRewriter>? = null

        fun fromTsv(tsv: String): UtteranceRewriter {
            cached?.let { (cachedTsv, cachedRewriter) ->
                if (cachedTsv == tsv) return cachedRewriter
            }
            val parsed = mutableListOf<RewriteRule>()
            for (rawLine in tsv.lineSequence()) {
                val line = rawLine.trimEnd('\r')
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith('#')) continue
                val parts = line.split('\t')
                if (parts.size < 2) continue
                val rawPattern = parts[0].trim()
                if (rawPattern.isEmpty()) continue
                // Skip header rows like "Utterance\tReplacement"
                if (rawPattern.equals("Utterance", ignoreCase = true) &&
                    parts[1].trim().equals("Replacement", ignoreCase = true)
                ) {
                    continue
                }
                val replacement = unescapeReplacement(parts[1])
                val isRegex = rawPattern.startsWith("re:")
                val patternBody = if (isRegex) rawPattern.removePrefix("re:") else rawPattern
                val compiled = runCatching {
                    if (isRegex) {
                        Regex(patternBody, RegexOption.IGNORE_CASE)
                    } else {
                        Regex("\\b${Regex.escape(patternBody)}\\b", RegexOption.IGNORE_CASE)
                    }
                }.getOrNull()
                if (compiled != null) {
                    parsed.add(RewriteRule(rawPattern, replacement, isRegex, compiled))
                }
            }
            return UtteranceRewriter(parsed).also { cached = tsv to it }
        }

        private fun unescapeReplacement(raw: String): String {
            val sb = StringBuilder(raw.length)
            var i = 0
            while (i < raw.length) {
                val ch = raw[i]
                if (ch == '\\' && i + 1 < raw.length) {
                    when (raw[i + 1]) {
                        'n' -> { sb.append('\n'); i += 2; continue }
                        't' -> { sb.append('\t'); i += 2; continue }
                        '\\' -> { sb.append('\\'); i += 2; continue }
                    }
                }
                sb.append(ch)
                i++
            }
            return sb.toString()
        }
    }
}
