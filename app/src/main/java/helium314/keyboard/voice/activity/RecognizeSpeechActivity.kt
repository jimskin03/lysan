// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.activity

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.ComposeView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.voice.VoicePrefs
import helium314.keyboard.voice.audio.VoiceAudioRecorder
import helium314.keyboard.voice.commands.UtteranceRewriter
import helium314.keyboard.voice.engine.TinyAsrEngine
import helium314.keyboard.voice.engine.TranscriptAccumulator
import helium314.keyboard.voice.model.ModelCatalog
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dialog-themed Activity handling `android.speech.action.RECOGNIZE_SPEECH` and `WEB_SEARCH`
 * intents using the offline TinyASR engine.
 */
class RecognizeSpeechActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "tinyasr-dialog").apply { isDaemon = true }
    }
    private val recorder = VoiceAudioRecorder()
    private val accumulator = TranscriptAccumulator()
    private val listening = AtomicBoolean(false)
    private val finishing = AtomicBoolean(false)

    private var promptText by mutableStateOf<String?>(null)
    private var activeLang by mutableStateOf(VoicePrefs.DEFAULT_VOICE_LANGUAGE)
    private var committedText by mutableStateOf("")
    private var partialText by mutableStateOf("")
    private var statusText by mutableStateOf("")
    private var rmsLevel by mutableFloatStateOf(0f)
    private var isRecordingUi by mutableStateOf(false)
    private var needsPermission by mutableStateOf(false)

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        needsPermission = !granted
        if (granted) startListening()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        promptText = intent?.getStringExtra(RecognizerIntent.EXTRA_PROMPT)?.take(200)
        activeLang = intent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
            ?.takeIf { it.isNotBlank() }?.take(32)
            ?: VoicePrefs.getLanguage(prefs())
        statusText = getString(R.string.voice_status_ready)
        needsPermission = !VoicePermissionActivity.hasMicPermission(this)

        setContentView(ComposeView(this).apply {
            setContent {
                Theme {
                    RecognizeSpeechDialog(
                        prompt = promptText,
                        langLabel = "${ModelCatalog.displayNameForLanguage(activeLang)} (${activeLang.uppercase()})",
                        committed = committedText,
                        partial = partialText,
                        status = statusText,
                        rms = rmsLevel,
                        isRecording = isRecordingUi,
                        needsPermission = needsPermission,
                        onGrantPermission = { permLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onMicClick = { if (listening.get()) finishAndReturnResult() else startListening() },
                        onCancel = { cancelAndFinish() },
                        onDone = { finishAndReturnResult() },
                    )
                }
            }
        })

        if (!needsPermission) {
            startListening()
        }
    }

    private fun startListening() {
        if (listening.get() || finishing.get()) return
        listening.set(true)
        isRecordingUi = true
        accumulator.reset()
        committedText = ""
        partialText = ""
        statusText = getString(R.string.voice_status_initializing)

        val autoStop = VoicePrefs.isAutoStopOnPause(prefs())
        worker.execute {
            val engine = TinyAsrEngine.getInstance(this)
            val result = engine.startSession(activeLang)
            if (result.isFailure) {
                listening.set(false)
                runOnUiThread {
                    isRecordingUi = false
                    statusText = result.exceptionOrNull()?.message ?: "Failed to load TinyASR"
                }
                return@execute
            }
            activeLang = result.getOrDefault(activeLang)
            runOnUiThread { statusText = getString(R.string.voice_status_listening) }

            var lastRms = -1f
            val ok = recorder.start(
                onChunk = { pcm, count, rms ->
                    if (!listening.get()) return@start
                    val level = (rms * 4f).coerceIn(0f, 1f)
                    if (kotlin.math.abs(level - lastRms) >= 0.005f) {
                        lastRms = level
                        runOnUiThread { rmsLevel = level }
                    }
                    val json = engine.pushAudio(pcm, 0, count)
                    val changed = accumulator.applyRaw(json)
                    if (changed) {
                        val (c, p) = accumulator.fullPreview()
                        runOnUiThread {
                            committedText = c
                            partialText = p
                        }
                        if (autoStop && accumulator.eouTriggered && accumulator.combinedText.isNotBlank()) {
                            finishAndReturnResult()
                        }
                    }
                },
                onError = { err ->
                    listening.set(false)
                    runOnUiThread {
                        isRecordingUi = false
                        statusText = err
                    }
                },
            )
            if (!ok) {
                listening.set(false)
                engine.cancelSession()
                runOnUiThread { isRecordingUi = false }
            }
        }
    }

    private fun finishAndReturnResult() {
        if (!finishing.compareAndSet(false, true)) return
        listening.set(false)
        runOnUiThread {
            isRecordingUi = false
            rmsLevel = 0f
            statusText = getString(R.string.voice_status_polishing)
        }
        worker.execute {
            recorder.stop()
            val finishJson = TinyAsrEngine.getInstance(this).finishSession()
            accumulator.applyRaw(finishJson)
            val rewriter = UtteranceRewriter.fromTsv(VoicePrefs.getRewriteTsv(prefs()))
            val finalText = rewriter.rewrite(accumulator.combinedText.trim()).trim()
            runOnUiThread {
                deliverResult(finalText)
            }
        }
    }

    private fun deliverResult(text: String) {
        if (text.isEmpty()) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val resultIntent = Intent().apply {
            putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(text))
            putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, floatArrayOf(0.9f))
        }
        val pendingIntent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT, PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT)
        }
        val pendingBundle = intent?.getBundleExtra(RecognizerIntent.EXTRA_RESULTS_PENDINGINTENT_BUNDLE)
        if (pendingIntent != null) {
            val piIntent = Intent().apply {
                if (pendingBundle != null) putExtras(pendingBundle)
                putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(text))
                putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, floatArrayOf(0.9f))
            }
            runCatching { pendingIntent.send(this, RESULT_OK, piIntent) }
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun cancelAndFinish() {
        listening.set(false)
        worker.execute {
            recorder.stop()
            TinyAsrEngine.getInstance(this).cancelSession()
        }
        setResult(RESULT_CANCELED)
        finish()
    }

    override fun onDestroy() {
        listening.set(false)
        recorder.stop()
        worker.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun RecognizeSpeechDialog(
    prompt: String?,
    langLabel: String,
    committed: String,
    partial: String,
    status: String,
    rms: Float,
    isRecording: Boolean,
    needsPermission: Boolean,
    onGrantPermission: () -> Unit,
    onMicClick: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onCancel),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = prompt?.takeIf { it.isNotBlank() } ?: stringResource(R.string.voice_recognize_activity_label),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$langLabel • $status",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))

                if (needsPermission) {
                    Text(
                        text = stringResource(R.string.voice_mic_permission_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onGrantPermission) {
                        Text(stringResource(R.string.voice_mic_permission_grant))
                    }
                } else {
                    val accent = MaterialTheme.colorScheme.primary
                    val caption = buildAnnotatedString {
                        append(committed)
                        if (partial.isNotEmpty()) {
                            if (committed.isNotEmpty()) append(' ')
                            withStyle(SpanStyle(color = accent)) { append(partial) }
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp, max = 180.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = caption,
                            modifier = Modifier
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { rms },
                        modifier = Modifier.fillMaxWidth(0.7f),
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(if (isRecording) Color(0xFFE53935) else MaterialTheme.colorScheme.primary)
                            .clickable(onClick = onMicClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.sym_keyboard_voice_rounded),
                            contentDescription = stringResource(R.string.settings_screen_voice),
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.voice_cancel)) }
                    TextButton(onClick = onDone) { Text(stringResource(R.string.voice_done)) }
                }
            }
        }
    }
}
