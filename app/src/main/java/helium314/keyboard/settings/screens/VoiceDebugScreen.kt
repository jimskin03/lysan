// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.voice.activity.VoicePermissionActivity
import helium314.keyboard.voice.audio.VoiceAudioRecorder
import helium314.keyboard.voice.engine.TinyAsrEngine
import helium314.keyboard.voice.engine.WavDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun VoiceDebugScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val engine = remember { TinyAsrEngine.getInstance(ctx) }
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf(engine.getStatus()) }
    var running by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("Tap a test button below to verify offline TinyASR transcription.") }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_voice_debug),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Engine Status", style = MaterialTheme.typography.titleMedium)
                        Text("ABI: ${status.abi}")
                        Text("TinyASR C API version: ${status.apiVersion}")
                        Text("Pinned big cores: ${status.bigCoreCount}")
                        Text("Model loaded: ${status.isModelLoaded} (${status.activePackName ?: "none"})")
                        Text("Languages: ${status.activeLanguages.joinToString(", ").ifEmpty { "—" }}")
                        Text("Safe Mode: ${status.isSafeMode}")
                        status.lastError?.let {
                            Text("Last error: $it", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !running,
                        onClick = {
                            running = true
                            output = "Extracting & transcribing bundled English WAV clip…"
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val wav = ctx.assets.open("tinyasr/sample_en.wav").use { WavDecoder.decode(it) }
                                        engine.transcribeClip("en", wav.pcm).getOrThrow()
                                    }
                                }
                                status = engine.getStatus()
                                running = false
                                output = res.fold(
                                    onSuccess = { r ->
                                        buildString {
                                            appendLine("Result: \"${r.text}\"")
                                            appendLine("Pack: ${r.packFileName} (lang=${r.language})")
                                            appendLine("Load time: ${r.loadTimeMs} ms")
                                            appendLine("Inference time: ${r.inferTimeMs} ms")
                                            appendLine(String.format(Locale.US, "Audio: %.2f s (%.1f× realtime)", r.audioDurationSec, r.realtimeFactor))
                                        }
                                    },
                                    onFailure = { e -> "Error: ${e.message}" },
                                )
                            }
                        },
                    ) {
                        Text("Transcribe Sample Clip")
                    }
                    OutlinedButton(
                        enabled = !running,
                        onClick = {
                            if (!VoicePermissionActivity.hasMicPermission(ctx)) {
                                permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@OutlinedButton
                            }
                            running = true
                            output = "Recording 5 seconds from microphone…"
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    val samples = ArrayList<Float>(16000 * 5)
                                    val recorder = VoiceAudioRecorder()
                                    var recErr: String? = null
                                    val started = recorder.start(
                                        onChunk = { pcm, count, _ ->
                                            synchronized(samples) {
                                                for (i in 0 until count) samples.add(pcm[i])
                                            }
                                        },
                                        onError = { recErr = it },
                                    )
                                    if (!started) return@withContext Result.failure(IllegalStateException(recErr ?: "Mic failed"))
                                    delay(5000)
                                    recorder.stop()
                                    val arr = synchronized(samples) { samples.toFloatArray() }
                                    engine.transcribeClip("en", arr)
                                }
                                status = engine.getStatus()
                                running = false
                                output = res.fold(
                                    onSuccess = { r ->
                                        "Mic result: \"${r.text}\"\n" +
                                            String.format(Locale.US, "Infer: %d ms for %.2f s (%.1f× RT)", r.inferTimeMs, r.audioDurationSec, r.realtimeFactor)
                                    },
                                    onFailure = { e -> "Error: ${e.message}" },
                                )
                            }
                        },
                    ) {
                        Text("Record 5s Clip")
                    }
                }

                Card(Modifier.fillMaxWidth()) {
                    Text(output, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                }

                if (status.isSafeMode) {
                    Button(onClick = {
                        engine.resetSafeMode()
                        status = engine.getStatus()
                    }) {
                        Text(stringResource(R.string.voice_safe_mode_reset))
                    }
                }
            }
        }
    }
}
