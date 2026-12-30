// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Serializable
data class TinyAsrWord(
    val text: String,
    val start: Float = 0f,
    val end: Float = 0f,
    val join: Boolean = false,
)

@Serializable
data class TinyAsrEvent(
    val type: String,
    val words: List<TinyAsrWord> = emptyList(),
    val open: List<TinyAsrWord> = emptyList(),
    val tail: List<TinyAsrWord> = emptyList(),
    val at: Float = 0f,
    val p: Float = 0f,
)

object TinyAsrEventParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseEvents(rawJson: String?): List<TinyAsrEvent> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<TinyAsrEvent>>(rawJson)
        }.getOrDefault(emptyList())
    }

    fun parseWords(rawJson: String?): List<TinyAsrWord> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<TinyAsrWord>>(rawJson)
        }.getOrDefault(emptyList())
    }

    /**
     * Joins TinyASR word tokens into displayable text following the engine's `join` flag rules:
     * no space before the first word, when `word.join` is true (e.g. CJK / Khmer / paragraph breaks),
     * when the previous token ends with a newline, or when the current token starts with a newline.
     */
    fun joinWords(words: List<TinyAsrWord>): String {
        if (words.isEmpty()) return ""
        val sb = StringBuilder()
        var prevEndedWithNewline = true
        for (word in words) {
            val token = word.text
            if (token.isEmpty()) continue
            val startsWithNewline = token.startsWith('\n')
            if (sb.isNotEmpty() && !word.join && !prevEndedWithNewline && !startsWithNewline) {
                sb.append(' ')
            }
            sb.append(token)
            prevEndedWithNewline = token.endsWith('\n')
        }
        return sb.toString()
    }
}

/**
 * Stateful accumulator for live TinyASR session JSON events.
 * Produces stable committed text + transient partial text for two-color captions.
 */
class TranscriptAccumulator {
    private val committedWords = mutableListOf<TinyAsrWord>()
    private var openWords: List<TinyAsrWord> = emptyList()
    private var tailWords: List<TinyAsrWord> = emptyList()

    var eouTriggered: Boolean = false
        private set
    var lastEouProbability: Float = 0f
        private set

    val committedText: String
        get() = TinyAsrEventParser.joinWords(committedWords)

    val partialText: String
        get() = TinyAsrEventParser.joinWords(openWords + tailWords)

    val combinedText: String
        get() {
            val c = committedText
            val p = partialText
            return when {
                c.isEmpty() -> p
                p.isEmpty() -> c
                c.endsWith('\n') || p.startsWith('\n') -> c + p
                else -> "$c $p"
            }
        }

    fun applyRaw(rawJson: String?) {
        apply(TinyAsrEventParser.parseEvents(rawJson))
    }

    fun apply(events: List<TinyAsrEvent>) {
        for (ev in events) {
            when (ev.type) {
                "commit" -> {
                    committedWords.addAll(ev.words)
                    openWords = emptyList()
                    tailWords = emptyList()
                }
                "replace" -> {
                    committedWords.clear()
                    committedWords.addAll(ev.words)
                    openWords = emptyList()
                    tailWords = emptyList()
                }
                "partial" -> {
                    openWords = ev.open
                    tailWords = ev.tail
                }
                "eou" -> {
                    lastEouProbability = ev.p
                    if (ev.p > 0.5f) {
                        eouTriggered = true
                    }
                }
            }
        }
    }

    fun reset() {
        committedWords.clear()
        openWords = emptyList()
        tailWords = emptyList()
        eouTriggered = false
        lastEouProbability = 0f
    }

    fun fullPreview(): Pair<String, String> = committedText to partialText
}

/**
 * Minimal RIFF/WAVE PCM16 mono decoder (handles extra header chunks cleanly).
 */
object WavDecoder {
    data class DecodedWav(
        val sampleRate: Int,
        val channels: Int,
        val pcm: FloatArray,
    )

    fun decode(input: InputStream): DecodedWav {
        val bytes = input.readBytes()
        return decode(bytes)
    }

    fun decode(bytes: ByteArray): DecodedWav {
        require(bytes.size >= 44) { "WAV file too short (${bytes.size} bytes)" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        require(riff == "RIFF" && wave == "WAVE") { "Not a RIFF/WAVE file" }

        var pos = 12
        var sampleRate = 16000
        var channels = 1
        var bitsPerSample = 16
        var audioFormat = 1
        var dataStart = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4)
            pos += 8
            if (chunkSize < 0 || pos + chunkSize > bytes.size) break
            when (chunkId) {
                "fmt " -> {
                    if (chunkSize >= 16) {
                        audioFormat = buf.getShort(pos).toInt() and 0xFFFF
                        channels = buf.getShort(pos + 2).toInt() and 0xFFFF
                        sampleRate = buf.getInt(pos + 4)
                        bitsPerSample = buf.getShort(pos + 14).toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    dataStart = pos
                    dataSize = chunkSize
                    break
                }
            }
            pos += chunkSize + (chunkSize and 1)
        }

        require(dataStart >= 0 && dataSize > 0) { "WAV missing data chunk" }
        require(audioFormat == 1 && bitsPerSample == 16) { "Only PCM16 WAV is supported (fmt=$audioFormat, bits=$bitsPerSample)" }
        require(channels >= 1) { "Invalid channel count: $channels" }

        val totalFrames = dataSize / (2 * channels)
        val pcm = FloatArray(totalFrames)
        var offset = dataStart
        for (i in 0 until totalFrames) {
            var sum = 0f
            for (c in 0 until channels) {
                val sample = buf.getShort(offset).toInt()
                sum += sample / 32768.0f
                offset += 2
            }
            pcm[i] = sum / channels
        }
        return DecodedWav(sampleRate, channels, pcm)
    }
}
