// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.service

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.voice.VoicePrefs
import helium314.keyboard.voice.activity.VoicePermissionActivity
import helium314.keyboard.voice.audio.VoiceAudioRecorder
import helium314.keyboard.voice.commands.UtteranceRewriter
import helium314.keyboard.voice.engine.TinyAsrEngine
import helium314.keyboard.voice.engine.TranscriptAccumulator
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Standard Android `RecognitionService` backed by the offline TinyASR engine so any app's
 * built-in microphone button can dictate through Lysan without internet access.
 */
class TinyAsrRecognitionService : RecognitionService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "tinyasr-rec-service").apply { isDaemon = true }
    }
    private val recorder = VoiceAudioRecorder()
    private val accumulator = TranscriptAccumulator()
    private val active = AtomicBoolean(false)
    private val finishing = AtomicBoolean(false)

    @Volatile
    private var currentCallback: Callback? = null

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback) {
        if (!VoicePermissionActivity.hasMicPermission(this)) {
            runCatching { listener.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
            return
        }

        if (active.get()) {
            cancelInternal()
        }
        currentCallback = listener
        active.set(true)
        accumulator.reset()

        val requestedLang = recognizerIntent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
            ?.takeIf { it.isNotBlank() }?.take(32)
            ?: VoicePrefs.getLanguage(prefs())
        val wantPartials = recognizerIntent?.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false) ?: false
        val autoStop = VoicePrefs.isAutoStopOnPause(prefs())

        workerExecutor.execute {
            val engine = TinyAsrEngine.getInstance(this)
            val startResult = engine.startSession(requestedLang)
            if (startResult.isFailure) {
                active.set(false)
                mainHandler.post {
                    runCatching { listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
                }
                return@execute
            }

            mainHandler.post {
                runCatching { listener.readyForSpeech(Bundle()) }
            }

            val speechStarted = AtomicBoolean(false)
            var lastRmsDb = -1f
            val started = recorder.start(
                onChunk = { pcm, count, rms ->
                    if (!active.get()) return@start
                    val rmsDb = (rms * 100f).coerceIn(0f, 10f)
                    if (kotlin.math.abs(rmsDb - lastRmsDb) >= 0.05f) {
                        lastRmsDb = rmsDb
                        mainHandler.post { runCatching { listener.rmsChanged(rmsDb) } }
                    }

                    val rawJson = engine.pushAudio(pcm, 0, count)
                    val changed = accumulator.applyRaw(rawJson)
                    if (changed) {
                        val combined = accumulator.combinedText
                        if (combined.isNotBlank() && speechStarted.compareAndSet(false, true)) {
                            mainHandler.post { runCatching { listener.beginningOfSpeech() } }
                        }
                        if (wantPartials && combined.isNotBlank()) {
                            mainHandler.post {
                                val b = Bundle().apply {
                                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(combined))
                                }
                                runCatching { listener.partialResults(b) }
                            }
                        }
                        if (autoStop && accumulator.eouTriggered && combined.isNotBlank()) {
                            finishInternal(listener)
                        }
                    }
                },
                onError = {
                    active.set(false)
                    mainHandler.post { runCatching { listener.error(SpeechRecognizer.ERROR_AUDIO) } }
                },
            )
            if (!started) {
                active.set(false)
                engine.cancelSession()
                mainHandler.post { runCatching { listener.error(SpeechRecognizer.ERROR_AUDIO) } }
            }
        }
    }

    override fun onStopListening(listener: Callback) {
        if (currentCallback == listener && active.get()) {
            finishInternal(listener)
        }
    }

    override fun onCancel(listener: Callback) {
        if (currentCallback == listener) {
            cancelInternal()
        }
    }

    private fun finishInternal(listener: Callback) {
        if (!finishing.compareAndSet(false, true)) return
        active.set(false)
        workerExecutor.execute {
            try {
                recorder.stop()
                mainHandler.post { runCatching { listener.endOfSpeech() } }
                val finishJson = TinyAsrEngine.getInstance(this).finishSession()
                accumulator.applyRaw(finishJson)
                val rewriter = UtteranceRewriter.fromTsv(VoicePrefs.getRewriteTsv(prefs()))
                val text = rewriter.rewrite(accumulator.combinedText.trim()).trim()
                mainHandler.post {
                    if (text.isEmpty()) {
                        runCatching { listener.error(SpeechRecognizer.ERROR_NO_MATCH) }
                    } else {
                        val bundle = Bundle().apply {
                            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                            putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, floatArrayOf(0.9f))
                        }
                        runCatching { listener.results(bundle) }
                    }
                }
            } finally {
                if (currentCallback == listener) currentCallback = null
                finishing.set(false)
            }
        }
    }

    private fun cancelInternal() {
        active.set(false)
        currentCallback = null
        workerExecutor.execute {
            recorder.stop()
            TinyAsrEngine.getInstance(this).cancelSession()
        }
    }

    override fun onDestroy() {
        cancelInternal()
        workerExecutor.shutdown()
        super.onDestroy()
    }
}
