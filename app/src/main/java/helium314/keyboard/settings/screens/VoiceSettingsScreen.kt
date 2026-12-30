// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.DeleteButton
import helium314.keyboard.latin.utils.NextScreenIcon
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.Preference
import helium314.keyboard.voice.VoicePrefs
import helium314.keyboard.voice.activity.VoicePermissionActivity
import helium314.keyboard.voice.engine.TinyAsrEngine
import helium314.keyboard.voice.model.InstalledPack
import helium314.keyboard.voice.model.ModelCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun VoiceSettingsScreen(
    onClickRewrites: () -> Unit,
    onClickDebug: () -> Unit,
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.prefs() }
    val engine = remember { TinyAsrEngine.getInstance(ctx) }
    val modelManager = engine.modelManager
    val scope = rememberCoroutineScope()

    var hasMicPermission by remember { mutableStateOf(VoicePermissionActivity.hasMicPermission(ctx)) }
    var isSafeMode by remember { mutableStateOf(engine.getStatus().isSafeMode) }
    var activeLang by remember { mutableStateOf(VoicePrefs.getLanguage(prefs)) }
    var installedPacks by remember { mutableStateOf<List<InstalledPack>>(modelManager.listInstalledPacks()) }
    var packSearch by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }

    var builtinEnabled by remember { mutableStateOf(prefs.getBoolean(VoicePrefs.PREF_VOICE_BUILTIN_ENABLED, VoicePrefs.DEFAULT_VOICE_BUILTIN_ENABLED)) }
    var voiceOnlyMode by remember { mutableStateOf(VoicePrefs.isVoiceOnlyMode(prefs)) }
    var autoStop by remember { mutableStateOf(VoicePrefs.isAutoStopOnPause(prefs)) }
    var autoDetectLang by remember { mutableStateOf(VoicePrefs.isAutoDetectLanguage(prefs)) }
    var enableTinypar by remember { mutableStateOf(VoicePrefs.isTinyparEnabled(prefs)) }
    var highAccuracyBeam by remember { mutableStateOf(prefs.getBoolean(VoicePrefs.PREF_VOICE_HIGH_ACCURACY_BEAM, VoicePrefs.DEFAULT_VOICE_HIGH_ACCURACY_BEAM)) }
    var pinBigCores by remember { mutableStateOf(VoicePrefs.isPinBigCores(prefs)) }
    var autoReturn by remember { mutableStateOf(VoicePrefs.isAutoReturnToKeyboard(prefs)) }
    var commandsEnabled by remember { mutableStateOf(VoicePrefs.isCommandsEnabled(prefs)) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPermission = granted
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { modelManager.importPack(uri) }
            importing = false
            if (result.isSuccess) {
                installedPacks = modelManager.listInstalledPacks()
                Toast.makeText(ctx, "Imported ${result.getOrNull()?.fileName}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(ctx, "Import failed: ${result.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_voice),
        settings = emptyList(),
    ) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) { innerPadding ->
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isSafeMode) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.voice_safe_mode_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                stringResource(R.string.voice_safe_mode_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Button(onClick = {
                                engine.resetSafeMode()
                                isSafeMode = false
                            }) {
                                Text(stringResource(R.string.voice_safe_mode_reset))
                            }
                        }
                    }
                }

                // Microphone permission status
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.voice_mic_permission_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (hasMicPermission) stringResource(R.string.voice_mic_permission_granted)
                            else stringResource(R.string.voice_mic_permission_body),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (!hasMicPermission) {
                            Button(onClick = { permLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                                Text(stringResource(R.string.voice_mic_permission_grant))
                            }
                        }
                    }
                }

                // Engine toggles
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_builtin_enabled),
                    summary = stringResource(R.string.voice_builtin_enabled_summary),
                    checked = builtinEnabled,
                    onCheckedChange = {
                        builtinEnabled = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_BUILTIN_ENABLED, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_only_mode),
                    summary = stringResource(R.string.voice_only_mode_summary),
                    checked = voiceOnlyMode,
                    onCheckedChange = {
                        voiceOnlyMode = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_ONLY_MODE, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_auto_stop_on_pause),
                    summary = stringResource(R.string.voice_auto_stop_on_pause_summary),
                    checked = autoStop,
                    onCheckedChange = {
                        autoStop = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_AUTO_STOP_ON_PAUSE, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_auto_detect_language),
                    summary = stringResource(R.string.voice_auto_detect_language_summary),
                    checked = autoDetectLang,
                    onCheckedChange = {
                        autoDetectLang = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_AUTO_DETECT_LANGUAGE, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_enable_tinypar),
                    summary = stringResource(R.string.voice_enable_tinypar_summary),
                    checked = enableTinypar,
                    onCheckedChange = {
                        enableTinypar = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_ENABLE_TINYPAR, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_high_accuracy_beam),
                    summary = stringResource(R.string.voice_high_accuracy_beam_summary),
                    checked = highAccuracyBeam,
                    onCheckedChange = {
                        highAccuracyBeam = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_HIGH_ACCURACY_BEAM, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_pin_big_cores),
                    summary = stringResource(R.string.voice_pin_big_cores_summary),
                    checked = pinBigCores,
                    onCheckedChange = {
                        pinBigCores = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_PIN_BIG_CORES, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_auto_return_to_keyboard),
                    summary = stringResource(R.string.voice_auto_return_to_keyboard_summary),
                    checked = autoReturn,
                    onCheckedChange = {
                        autoReturn = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_AUTO_RETURN_TO_KEYBOARD, it) }
                    },
                )
                VoiceSwitchRow(
                    title = stringResource(R.string.voice_commands_enabled),
                    summary = stringResource(R.string.voice_commands_enabled_summary),
                    checked = commandsEnabled,
                    onCheckedChange = {
                        commandsEnabled = it
                        prefs.edit { putBoolean(VoicePrefs.PREF_VOICE_COMMANDS_ENABLED, it) }
                    },
                )

                HorizontalDivider()

                Preference(
                    name = stringResource(R.string.settings_screen_voice_rewrites),
                    description = stringResource(R.string.voice_rewrites_summary),
                    onClick = onClickRewrites,
                ) { NextScreenIcon() }

                Preference(
                    name = stringResource(R.string.settings_screen_voice_debug),
                    description = stringResource(R.string.voice_debug_summary),
                    onClick = onClickDebug,
                ) { NextScreenIcon() }

                HorizontalDivider()

                // Active language selector across installed packs
                val installedLangs = remember(installedPacks) {
                    installedPacks.flatMap { it.languages }.distinct().ifEmpty { listOf("en") }
                }
                Text(stringResource(R.string.voice_active_language), style = MaterialTheme.typography.titleMedium)
                installedLangs.forEach { code ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                activeLang = code
                                VoicePrefs.setLanguage(prefs, code)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = activeLang.equals(code, ignoreCase = true),
                            onClick = {
                                activeLang = code
                                VoicePrefs.setLanguage(prefs, code)
                            },
                        )
                        Text("${ModelCatalog.displayNameForLanguage(code)} ($code)")
                    }
                }

                HorizontalDivider()

                // Installed packs & SAF import
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.voice_installed_packs), style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(
                        enabled = !importing,
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                    ) {
                        Text(if (importing) "Importing…" else stringResource(R.string.voice_import_pack))
                    }
                }
                installedPacks.forEach { pack ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(pack.displayName, style = MaterialTheme.typography.bodyLarge)
                                val sizeMb = String.format(Locale.US, "%.1f MB", pack.sizeBytes / (1024.0 * 1024.0))
                                val shaState = if (pack.verified) "SHA-256 verified" else "Unverified"
                                val bundledTag = if (pack.isBundled) " • Bundled" else ""
                                Text(
                                    "${pack.fileName} • $sizeMb • $shaState$bundledTag",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!pack.isBundled) {
                                DeleteButton {
                                    modelManager.deletePack(pack.fileName)
                                    installedPacks = modelManager.listInstalledPacks()
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Official downloadable catalog (opens in browser — zero INTERNET permission)
                Text(stringResource(R.string.voice_available_packs), style = MaterialTheme.typography.titleMedium)
                Text(
                    "Lysan has no internet permission. Tapping Download opens the official .tzf.gz file in your browser; then tap Import above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = packSearch,
                    onValueChange = { packSearch = it },
                    label = { Text("Search languages (e.g. Malay, Spanish, Chinese)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val installedNames = installedPacks.map { it.fileName.lowercase(Locale.US) }.toSet()
                val filtered = ModelCatalog.packs.filter { info ->
                    val q = packSearch.trim()
                    q.isEmpty() ||
                        info.name.contains(q, ignoreCase = true) ||
                        info.file.contains(q, ignoreCase = true) ||
                        info.languages.any {
                            it.contains(q, ignoreCase = true) ||
                                ModelCatalog.displayNameForLanguage(it).contains(q, ignoreCase = true)
                        }
                }
                filtered.forEach { info ->
                    val isInstalled = info.file.lowercase(Locale.US) in installedNames
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(info.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${info.languages.joinToString(", ")} • ${info.sizeMb} MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (isInstalled) {
                            Text("Installed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        } else {
                            TextButton(onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl))
                                runCatching { ctx.startActivity(intent) }.onFailure {
                                    Toast.makeText(ctx, "No browser app found", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Text("Download")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun VoiceSwitchRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
