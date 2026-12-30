// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.voice

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs

/**
 * Shared preference keys and typed helpers for Lysan offline voice typing.
 */
object VoicePrefs {
    const val PREF_VOICE_BUILTIN_ENABLED = "voice_builtin_enabled"
    const val PREF_VOICE_ONLY_MODE = "voice_only_mode"
    const val PREF_VOICE_USE_EXTERNAL_IME = "voice_use_external_ime"
    const val PREF_VOICE_LANGUAGE = "voice_language"
    const val PREF_VOICE_AUTO_DETECT_LANGUAGE = "voice_auto_detect_language"
    const val PREF_VOICE_AUTO_STOP_ON_PAUSE = "voice_auto_stop_on_pause"
    const val PREF_VOICE_ENABLE_TINYPAR = "voice_enable_tinypar"
    const val PREF_VOICE_HIGH_ACCURACY_BEAM = "voice_high_accuracy_beam"
    const val PREF_VOICE_PIN_BIG_CORES = "voice_pin_big_cores"
    const val PREF_VOICE_AUTO_RETURN_TO_KEYBOARD = "voice_auto_return_to_keyboard"
    const val PREF_VOICE_COMMANDS_ENABLED = "voice_commands_enabled"
    const val PREF_VOICE_REWRITE_TSV = "voice_rewrite_tsv"
    const val PREF_VOICE_SETUP_MIC_SKIPPED = "voice_setup_mic_skipped"

    const val DEFAULT_VOICE_BUILTIN_ENABLED = true
    const val DEFAULT_VOICE_ONLY_MODE = false
    const val DEFAULT_VOICE_USE_EXTERNAL_IME = false
    const val DEFAULT_VOICE_LANGUAGE = "en"
    const val DEFAULT_VOICE_AUTO_DETECT_LANGUAGE = true
    const val DEFAULT_VOICE_AUTO_STOP_ON_PAUSE = true
    const val DEFAULT_VOICE_ENABLE_TINYPAR = true
    const val DEFAULT_VOICE_HIGH_ACCURACY_BEAM = true
    const val DEFAULT_VOICE_PIN_BIG_CORES = true
    const val DEFAULT_VOICE_AUTO_RETURN_TO_KEYBOARD = false
    const val DEFAULT_VOICE_COMMANDS_ENABLED = true

    const val DEFAULT_REWRITE_TSV =
        "# Kõnele-compatible TSV rewrite rules (Utterance\\tReplacement)\n" +
        "# Prefix a pattern with re: for regex with \$1, \$2 capture groups.\n" +
        "# Example:\n" +
        "# smiley face\t:)\n" +
        "# re:hashtag\\s+(\\w+)\t#\$1\n"

    fun isBuiltinEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_BUILTIN_ENABLED, DEFAULT_VOICE_BUILTIN_ENABLED) &&
            !prefs.getBoolean(PREF_VOICE_USE_EXTERNAL_IME, DEFAULT_VOICE_USE_EXTERNAL_IME)

    fun isBuiltinEnabled(context: Context): Boolean = isBuiltinEnabled(context.prefs())

    fun isVoiceOnlyMode(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_ONLY_MODE, DEFAULT_VOICE_ONLY_MODE)

    fun isVoiceOnlyMode(context: Context): Boolean = isVoiceOnlyMode(context.prefs())

    fun getLanguage(prefs: SharedPreferences): String =
        prefs.getString(PREF_VOICE_LANGUAGE, DEFAULT_VOICE_LANGUAGE)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_VOICE_LANGUAGE

    fun setLanguage(prefs: SharedPreferences, lang: String) {
        prefs.edit { putString(PREF_VOICE_LANGUAGE, lang.trim()) }
    }

    fun isAutoDetectLanguage(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_AUTO_DETECT_LANGUAGE, DEFAULT_VOICE_AUTO_DETECT_LANGUAGE)

    fun isAutoStopOnPause(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_AUTO_STOP_ON_PAUSE, DEFAULT_VOICE_AUTO_STOP_ON_PAUSE)

    fun isTinyparEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_ENABLE_TINYPAR, DEFAULT_VOICE_ENABLE_TINYPAR)

    fun getBeamWidth(prefs: SharedPreferences): Int =
        if (prefs.getBoolean(PREF_VOICE_HIGH_ACCURACY_BEAM, DEFAULT_VOICE_HIGH_ACCURACY_BEAM)) 4 else 1

    fun isPinBigCores(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_PIN_BIG_CORES, DEFAULT_VOICE_PIN_BIG_CORES)

    fun isAutoReturnToKeyboard(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_AUTO_RETURN_TO_KEYBOARD, DEFAULT_VOICE_AUTO_RETURN_TO_KEYBOARD)

    fun isCommandsEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_COMMANDS_ENABLED, DEFAULT_VOICE_COMMANDS_ENABLED)

    fun getRewriteTsv(prefs: SharedPreferences): String =
        prefs.getString(PREF_VOICE_REWRITE_TSV, DEFAULT_REWRITE_TSV) ?: DEFAULT_REWRITE_TSV

    fun setRewriteTsv(prefs: SharedPreferences, tsv: String) {
        prefs.edit { putString(PREF_VOICE_REWRITE_TSV, tsv) }
    }

    fun isSetupMicSkipped(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(PREF_VOICE_SETUP_MIC_SKIPPED, false)

    fun setSetupMicSkipped(prefs: SharedPreferences, skipped: Boolean) {
        prefs.edit { putBoolean(PREF_VOICE_SETUP_MIC_SKIPPED, skipped) }
    }
}
