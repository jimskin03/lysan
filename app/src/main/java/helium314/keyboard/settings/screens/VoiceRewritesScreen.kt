// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.net.Uri
import android.widget.Toast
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.voice.VoicePrefs
import helium314.keyboard.voice.commands.UtteranceRewriter

@Composable
fun VoiceRewritesScreen(
    onClickBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.prefs() }
    var tsvText by remember { mutableStateOf(VoicePrefs.getRewriteTsv(prefs)) }
    val ruleCount = remember(tsvText) { UtteranceRewriter.fromTsv(tsvText).rules.size }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            helium314.keyboard.voice.model.ModelVerification.validateExternalUri(ctx, uri)
            ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val buf = CharArray(512 * 1024 + 1)
                val n = reader.read(buf)
                if (n > 512 * 1024) throw SecurityException("TSV file exceeds 512 KB limit")
                if (n > 0) String(buf, 0, n) else ""
            }
        }.onSuccess { imported ->
            if (imported != null) {
                tsvText = imported
                VoicePrefs.setRewriteTsv(prefs, imported)
                Toast.makeText(ctx, "Imported TSV rules", Toast.LENGTH_SHORT).show()
            }
        }.onFailure {
            Toast.makeText(ctx, "Import failed: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    SearchSettingsScreen(
        onClickBack = onClickBack,
        title = stringResource(R.string.settings_screen_voice_rewrites),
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
                Text(
                    "Kõnele-compatible TSV rules (one rule per line: Utterance<TAB>Replacement). " +
                        "Prefix a pattern with re: for regex matching with \$1, \$2 capture groups. " +
                        "Active rules: $ruleCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        VoicePrefs.setRewriteTsv(prefs, tsvText)
                        Toast.makeText(ctx, "Saved $ruleCount rewrite rule(s)", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Save")
                    }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("text/*", "*/*")) }) {
                        Text("Import .tsv")
                    }
                    OutlinedButton(onClick = {
                        tsvText = VoicePrefs.DEFAULT_REWRITE_TSV
                        VoicePrefs.setRewriteTsv(prefs, tsvText)
                    }) {
                        Text("Reset")
                    }
                }
                OutlinedTextField(
                    value = tsvText,
                    onValueChange = { tsvText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 12,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    label = { Text("TSV Rules") },
                )
            }
        }
    }
}
