// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import helium314.keyboard.latin.utils.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Captures 16 kHz mono PCM16 microphone audio and streams normalized FloatArray chunks
 * (~100 ms / 1600 samples) along with RMS amplitude (0..1) for the voice panel meter.
 */
class VoiceAudioRecorder(
    private val sampleRate: Int = 16000,
    private val chunkSamples: Int = 1600,
) {
    private val running = AtomicBoolean(false)
    private var recordThread: Thread? = null

    val isRecording: Boolean get() = running.get()

    @SuppressLint("MissingPermission")
    fun start(
        onChunk: (pcm: FloatArray, count: Int, rms: Float) -> Unit,
        onError: (String) -> Unit,
    ): Boolean {
        if (!running.compareAndSet(false, true)) return true
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) {
            running.set(false)
            onError("AudioRecord unavailable on this device (code $minBuf)")
            return false
        }
        val bufBytes = maxOf(minBuf * 2, chunkSamples * 2 * 4)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufBytes,
            )
        } catch (t: Throwable) {
            running.set(false)
            onError("Failed to initialize microphone: ${t.message}")
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            running.set(false)
            onError("Microphone initialization failed")
            return false
        }

        recordThread = Thread({
            val shortBuf = ShortArray(chunkSamples)
            val floatBuf = FloatArray(chunkSamples)
            try {
                recorder.startRecording()
                while (running.get()) {
                    val read = recorder.read(shortBuf, 0, chunkSamples)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val v = shortBuf[i] / 32768.0f
                            floatBuf[i] = v
                            sumSq += v * v
                        }
                        val rms = sqrt(sumSq / read).toFloat().coerceIn(0f, 1f)
                        onChunk(floatBuf, read, rms)
                    } else if (read < 0) {
                        Log.w(TAG, "AudioRecord.read returned $read")
                        if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_DEAD_OBJECT) {
                            onError("Microphone stream interrupted (code $read)")
                            break
                        }
                    }
                }
            } catch (t: Throwable) {
                if (running.get()) {
                    onError("Recording error: ${t.message}")
                }
            } finally {
                runCatching {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                }
                runCatching { recorder.release() }
                running.set(false)
            }
        }, "tinyasr-audio").apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
        return true
    }

    fun stop() {
        running.set(false)
        val t = recordThread
        recordThread = null
        if (t != null && t != Thread.currentThread()) {
            runCatching { t.join(500) }
        }
    }

    companion object {
        private const val TAG = "VoiceAudioRecorder"
    }
}
