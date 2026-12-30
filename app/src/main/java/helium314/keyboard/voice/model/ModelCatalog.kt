// SPDX-License-Identifier: Apache-2.0
package helium314.keyboard.voice.model

/**
 * Official catalog of TinyASR quantized INT4 Zipformer language packs from `dkaraush/tinyasr`.
 *
 * Lysan has zero INTERNET permission: users can open the official `.tzf.gz` URL in their browser
 * and import the downloaded file via the system file picker or `ACTION_VIEW`.
 */
object ModelCatalog {
    const val BASE_DOWNLOAD_URL = "https://github.com/dkaraush/tinyasr/raw/main/models/"
    const val VAD_FILE = "silero_vad.onnx"
    const val TINYPAR_FILE = "tinypar.tpar"
    const val TINYLID_FILE = "tinylid.bin"
    const val DEFAULT_PACK_FILE = "en-ru-uk.tzf"

    data class PackInfo(
        val file: String,
        val name: String,
        val languages: List<String>,
        val sizeMb: Double,
        val isBundled: Boolean = false,
    ) {
        val gzFile: String get() = "$file.gz"
        val downloadUrl: String get() = "$BASE_DOWNLOAD_URL$file.gz"
    }

    val packs: List<PackInfo> = listOf(
        PackInfo("en-ru-uk.tzf", "English, Russian, Ukrainian", listOf("en", "ru", "uk"), 33.4, isBundled = true),
        PackInfo("en-es-it-pt.tzf", "English, Spanish, Italian, Portuguese", listOf("es", "it", "pt"), 32.2),
        PackInfo("id-ms.tzf", "Indonesian, Malay", listOf("id", "ms"), 31.3),
        PackInfo("fr-de.tzf", "French, German", listOf("fr", "de"), 32.3),
        PackInfo("zh.tzf", "Chinese (Simplified, Traditional)", listOf("zh-Hans", "zh-Hant"), 37.2),
        PackInfo("yue.tzf", "Cantonese", listOf("yue"), 37.9),
        PackInfo("ja.tzf", "Japanese (Standard, Hiragana, Katakana)", listOf("ja", "ja-Hira", "ja-Kana"), 37.0),
        PackInfo("ko.tzf", "Korean", listOf("ko"), 36.0),
        PackInfo("ar.tzf", "Arabic (Standard + 11 dialects)", listOf("ar", "ar-EG", "ar-Levantine", "ar-Gulf", "ar-IQ", "ar-MA", "ar-DZ", "ar-TN", "ar-LY", "ar-SD", "ar-YE", "ar-MR"), 31.3),
        PackInfo("hi-mr-ur.tzf", "Hindi, Marathi, Urdu", listOf("hi", "hi-Deva", "mr", "mr-Deva", "ur"), 31.8),
        PackInfo("pl-cs-sk.tzf", "Polish, Czech, Slovak", listOf("pl", "cs", "sk"), 31.8),
        PackInfo("nl-sv-no-da-is-af.tzf", "Dutch, Swedish, Norwegian, Danish, Icelandic, Afrikaans", listOf("nl", "sv", "no-Bokmål", "no-Nynorsk", "da", "is", "af"), 36.5),
        PackInfo("tr-az.tzf", "Turkish, Azerbaijani", listOf("tr", "az"), 31.3),
        PackInfo("vi.tzf", "Vietnamese", listOf("vi"), 35.1),
        PackInfo("th-lo.tzf", "Thai, Lao", listOf("th", "lo"), 35.1),
        PackInfo("fa.tzf", "Persian", listOf("fa"), 35.8),
        PackInfo("en-fa.tzf", "English, Persian", listOf("en", "fa"), 30.1),
        PackInfo("he.tzf", "Hebrew", listOf("he"), 36.1),
        PackInfo("uz.tzf", "Uzbek", listOf("uz-Latn", "uz-Latin-Russian", "uz-Cyrl"), 34.2),
        PackInfo("en-km.tzf", "Khmer", listOf("km"), 30.1),
        PackInfo("bg-sr-hr-bs-sl-mk.tzf", "Bulgarian, Serbian, Croatian, Bosnian, Slovenian, Macedonian", listOf("bg", "sr", "sr_latn", "hr", "bs", "sl", "mk"), 35.8),
        PackInfo("kk-ky.tzf", "Kazakh, Kyrgyz", listOf("kk", "ky"), 36.0),
        PackInfo("my.tzf", "Burmese", listOf("my"), 34.2),
        PackInfo("gu-bn-pa-si-or-as.tzf", "Gujarati, Bengali, Punjabi, Sinhala, Odia, Assamese", listOf("gu", "bn", "pa", "si", "or", "as"), 36.5),
        PackInfo("ta-te-kn-ml.tzf", "Tamil, Telugu, Kannada, Malayalam", listOf("ta", "te", "kn", "ml"), 37.0),
        PackInfo("hu-fi-et.tzf", "Hungarian, Finnish, Estonian", listOf("hu", "fi", "et"), 36.2),
        PackInfo("ro-sq.tzf", "Romanian, Albanian", listOf("ro", "sq"), 35.1),
        PackInfo("el.tzf", "Greek", listOf("el"), 34.2),
        PackInfo("ka-hy.tzf", "Georgian, Armenian", listOf("ka", "hy"), 35.1),
        PackInfo("lt-lv.tzf", "Lithuanian, Latvian", listOf("lt", "lv"), 35.1),
        PackInfo("ku.tzf", "Kurdish (Kurmanji, Sorani)", listOf("ku-Kurmanji", "ku-Sorani"), 35.1),
        PackInfo("tt-ba.tzf", "Tatar, Bashkir", listOf("tt", "ba"), 36.0),
        PackInfo("mn.tzf", "Mongolian", listOf("mn"), 35.0),
        PackInfo("tg.tzf", "Tajik", listOf("tg"), 35.0),
        PackInfo("tk.tzf", "Turkmen", listOf("tk"), 35.0),
        PackInfo("am.tzf", "Amharic", listOf("am"), 35.0),
        PackInfo("be.tzf", "Belarusian", listOf("be"), 35.1),
        PackInfo("bn.tzf", "Bengali", listOf("bn"), 34.2),
    )

    private val languageNames: Map<String, String> = mapOf(
        "en" to "English",
        "ru" to "Russian",
        "uk" to "Ukrainian",
        "es" to "Spanish",
        "it" to "Italian",
        "pt" to "Portuguese",
        "fr" to "French",
        "de" to "German",
        "id" to "Indonesian",
        "ms" to "Malay",
        "zh-Hans" to "Chinese (Simplified)",
        "zh-Hant" to "Chinese (Traditional)",
        "yue" to "Cantonese",
        "ja" to "Japanese",
        "ja-Hira" to "Japanese (Hiragana)",
        "ja-Kana" to "Japanese (Katakana)",
        "ko" to "Korean",
        "ar" to "Arabic",
        "ar-EG" to "Arabic (Egypt)",
        "ar-Levantine" to "Arabic (Levantine)",
        "ar-Gulf" to "Arabic (Gulf)",
        "ar-IQ" to "Arabic (Iraq)",
        "ar-MA" to "Arabic (Morocco)",
        "ar-DZ" to "Arabic (Algeria)",
        "ar-TN" to "Arabic (Tunisia)",
        "ar-LY" to "Arabic (Libya)",
        "ar-SD" to "Arabic (Sudan)",
        "ar-YE" to "Arabic (Yemen)",
        "ar-MR" to "Arabic (Mauritania)",
        "hi" to "Hindi",
        "hi-Deva" to "Hindi (Devanagari)",
        "mr" to "Marathi",
        "mr-Deva" to "Marathi (Devanagari)",
        "ur" to "Urdu",
        "pl" to "Polish",
        "cs" to "Czech",
        "sk" to "Slovak",
        "nl" to "Dutch",
        "sv" to "Swedish",
        "no-Bokmål" to "Norwegian (Bokmål)",
        "no-Nynorsk" to "Norwegian (Nynorsk)",
        "da" to "Danish",
        "is" to "Icelandic",
        "af" to "Afrikaans",
        "tr" to "Turkish",
        "az" to "Azerbaijani",
        "vi" to "Vietnamese",
        "th" to "Thai",
        "lo" to "Lao",
        "fa" to "Persian",
        "he" to "Hebrew",
        "uz-Latn" to "Uzbek (Latin)",
        "uz-Latin-Russian" to "Uzbek (Latin/Russian)",
        "uz-Cyrl" to "Uzbek (Cyrillic)",
        "km" to "Khmer",
        "bg" to "Bulgarian",
        "sr" to "Serbian",
        "sr_latn" to "Serbian (Latin)",
        "hr" to "Croatian",
        "bs" to "Bosnian",
        "sl" to "Slovenian",
        "mk" to "Macedonian",
        "kk" to "Kazakh",
        "ky" to "Kyrgyz",
        "my" to "Burmese",
        "gu" to "Gujarati",
        "bn" to "Bengali",
        "pa" to "Punjabi",
        "si" to "Sinhala",
        "or" to "Odia",
        "as" to "Assamese",
        "ta" to "Tamil",
        "te" to "Telugu",
        "kn" to "Kannada",
        "ml" to "Malayalam",
        "hu" to "Hungarian",
        "fi" to "Finnish",
        "et" to "Estonian",
        "ro" to "Romanian",
        "sq" to "Albanian",
        "el" to "Greek",
        "ka" to "Georgian",
        "hy" to "Armenian",
        "lt" to "Lithuanian",
        "lv" to "Latvian",
        "ku-Kurmanji" to "Kurdish (Kurmanji)",
        "ku-Sorani" to "Kurdish (Sorani)",
        "tt" to "Tatar",
        "ba" to "Bashkir",
        "mn" to "Mongolian",
        "tg" to "Tajik",
        "tk" to "Turkmen",
        "am" to "Amharic",
        "be" to "Belarusian",
    )

    fun displayNameForLanguage(code: String): String =
        languageNames[code] ?: languageNames[code.substringBefore('-').substringBefore('_')] ?: code

    fun findPackInfoByFile(fileName: String): PackInfo? {
        val normalized = fileName.removeSuffix(".gz")
        return packs.firstOrNull { it.file.equals(normalized, ignoreCase = true) }
    }

    fun findPackInfoForLanguage(langCode: String): PackInfo? {
        val clean = langCode.trim()
        packs.firstOrNull { info -> info.languages.any { it.equals(clean, ignoreCase = true) } }
            ?.let { return it }
        val base = clean.substringBefore('-').substringBefore('_')
        return packs.firstOrNull { info ->
            info.languages.any { it.substringBefore('-').substringBefore('_').equals(base, ignoreCase = true) }
        }
    }
}
