// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.voice.VoicePrefs
import helium314.keyboard.voice.model.ModelManager

/**
 * Responds to `android.speech.action.GET_LANGUAGE_DETAILS` with the languages available
 * across installed offline TinyASR packs.
 */
class LanguageDetailsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RecognizerIntent.ACTION_GET_LANGUAGE_DETAILS) return
        val manager = ModelManager(context)
        val languages = ArrayList(manager.listInstalledLanguages().ifEmpty { listOf("en") })
        val preferred = VoicePrefs.getLanguage(context.prefs())
        val extras = getResultExtras(true) ?: Bundle()
        extras.putString(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, preferred)
        extras.putStringArrayList(RecognizerIntent.EXTRA_SUPPORTED_LANGUAGES, languages)
        setResultExtras(extras)
    }
}
