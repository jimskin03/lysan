# TinyASR Language Packs

Lysan bundles **English, Russian, and Ukrainian** (`en-ru-uk.tzf.gz`) plus **Silero VAD** and **`tinypar`** so offline voice typing works immediately after install.

Because Lysan declares **zero `INTERNET` permission**, additional packs are downloaded in your browser and imported locally:

1. Open **Lysan Settings → Voice typing**.
2. Search for a language (e.g. `Malay`, `Spanish`, `Chinese`, `Arabic`).
3. Tap **Download** — this opens the official `.tzf.gz` file on `dkaraush/tinyasr` in your browser.
4. Once downloaded, return to **Voice typing** and tap **Import .tzf / .tzf.gz pack** (or tap the file directly in your Android Files app).
5. Lysan streams and decompresses the file atomically, validates its `TZF` magic header (`TZF1`–`TZF7`), checks/records its SHA-256 checksum, and makes the new languages available immediately in the Voice Panel.

> **Note:** Malay (`ms`) **is** published upstream in `id-ms.tzf.gz` (Indonesian + Malay).

## Bundled Core Files

| File | Purpose | Download Size | Uncompressed SHA-256 |
| :--- | :--- | ---: | :--- |
| `en-ru-uk.tzf.gz` | English, Russian, Ukrainian ASR model | 31.9 MiB | `78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69` |
| `silero_vad.onnx.gz` | Silero VAD voice activity detector | 1.9 MiB | `f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31` |
| `tinypar.tpar.gz` | Automatic paragraph / line-break model | 0.7 MiB | `0a1d94dd4580a67ba3a38946ff66681e2640bf02e411604410a12b6103896ac9` |

## All 38 Official Language Packs (75+ Languages)

| Pack File | Languages | Codes | Size (MB) | Download |
| :--- | :--- | :--- | ---: | :--- |
| `en-ru-uk.tzf` | English, Russian, Ukrainian *(bundled)* | `en`, `ru`, `uk` | 33.4 | [en-ru-uk.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/en-ru-uk.tzf.gz) |
| `en-es-it-pt.tzf` | English, Spanish, Italian, Portuguese | `es`, `it`, `pt` | 32.2 | [en-es-it-pt.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/en-es-it-pt.tzf.gz) |
| `id-ms.tzf` | Indonesian, Malay | `id`, `ms` | 31.3 | [id-ms.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/id-ms.tzf.gz) |
| `fr-de.tzf` | French, German | `fr`, `de` | 32.3 | [fr-de.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/fr-de.tzf.gz) |
| `zh.tzf` | Chinese (Simplified, Traditional) | `zh-Hans`, `zh-Hant` | 37.2 | [zh.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/zh.tzf.gz) |
| `yue.tzf` | Cantonese | `yue` | 37.9 | [yue.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/yue.tzf.gz) |
| `ja.tzf` | Japanese (Standard, Hiragana, Katakana) | `ja`, `ja-Hira`, `ja-Kana` | 37.0 | [ja.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/ja.tzf.gz) |
| `ko.tzf` | Korean | `ko` | 36.0 | [ko.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/ko.tzf.gz) |
| `ar.tzf` | Arabic (Standard + 11 dialects) | `ar`, `ar-EG`, `ar-Levantine`, `ar-Gulf`, `ar-IQ`, `ar-MA`, `ar-DZ`, `ar-TN`, `ar-LY`, `ar-SD`, `ar-YE`, `ar-MR` | 31.3 | [ar.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/ar.tzf.gz) |
| `hi-mr-ur.tzf` | Hindi, Marathi, Urdu | `hi`, `hi-Deva`, `mr`, `mr-Deva`, `ur` | 31.8 | [hi-mr-ur.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/hi-mr-ur.tzf.gz) |
| `pl-cs-sk.tzf` | Polish, Czech, Slovak | `pl`, `cs`, `sk` | 31.8 | [pl-cs-sk.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/pl-cs-sk.tzf.gz) |
| `nl-sv-no-da-is-af.tzf` | Dutch, Swedish, Norwegian, Danish, Icelandic, Afrikaans | `nl`, `sv`, `no-Bokmål`, `no-Nynorsk`, `da`, `is`, `af` | 36.5 | [nl-sv-no-da-is-af.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/nl-sv-no-da-is-af.tzf.gz) |
| `tr-az.tzf` | Turkish, Azerbaijani | `tr`, `az` | 31.3 | [tr-az.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/tr-az.tzf.gz) |
| `vi.tzf` | Vietnamese | `vi` | 35.1 | [vi.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/vi.tzf.gz) |
| `th-lo.tzf` | Thai, Lao | `th`, `lo` | 35.1 | [th-lo.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/th-lo.tzf.gz) |
| `fa.tzf` | Persian | `fa` | 35.8 | [fa.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/fa.tzf.gz) |
| `en-fa.tzf` | English, Persian | `en`, `fa` | 30.1 | [en-fa.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/en-fa.tzf.gz) |
| `he.tzf` | Hebrew | `he` | 36.1 | [he.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/he.tzf.gz) |
| `uz.tzf` | Uzbek | `uz-Latn`, `uz-Latin-Russian`, `uz-Cyrl` | 34.2 | [uz.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/uz.tzf.gz) |
| `en-km.tzf` | Khmer | `km` | 30.1 | [en-km.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/en-km.tzf.gz) |
| `bg-sr-hr-bs-sl-mk.tzf` | Bulgarian, Serbian, Croatian, Bosnian, Slovenian, Macedonian | `bg`, `sr`, `sr_latn`, `hr`, `bs`, `sl`, `mk` | 35.8 | [bg-sr-hr-bs-sl-mk.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/bg-sr-hr-bs-sl-mk.tzf.gz) |
| `kk-ky.tzf` | Kazakh, Kyrgyz | `kk`, `ky` | 36.0 | [kk-ky.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/kk-ky.tzf.gz) |
| `my.tzf` | Burmese | `my` | 34.2 | [my.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/my.tzf.gz) |
| `gu-bn-pa-si-or-as.tzf` | Gujarati, Bengali, Punjabi, Sinhala, Odia, Assamese | `gu`, `bn`, `pa`, `si`, `or`, `as` | 36.5 | [gu-bn-pa-si-or-as.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/gu-bn-pa-si-or-as.tzf.gz) |
| `ta-te-kn-ml.tzf` | Tamil, Telugu, Kannada, Malayalam | `ta`, `te`, `kn`, `ml` | 37.0 | [ta-te-kn-ml.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/ta-te-kn-ml.tzf.gz) |
| `hu-fi-et.tzf` | Hungarian, Finnish, Estonian | `hu`, `fi`, `et` | 36.2 | [hu-fi-et.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/hu-fi-et.tzf.gz) |
| `ro-sq.tzf` | Romanian, Albanian | `ro`, `sq` | 35.1 | [ro-sq.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/ro-sq.tzf.gz) |
| `el.tzf` | Greek | `el` | 34.2 | [el.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/el.tzf.gz) |
| `ka-hy.tzf` | Georgian, Armenian | `ka`, `hy` | 35.1 | [ka-hy.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/ka-hy.tzf.gz) |
| `lt-lv.tzf` | Lithuanian, Latvian | `lt`, `lv` | 35.1 | [lt-lv.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/lt-lv.tzf.gz) |
| `ku.tzf` | Kurdish (Kurmanji, Sorani) | `ku-Kurmanji`, `ku-Sorani` | 35.1 | [ku.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/ku.tzf.gz) |
| `tt-ba.tzf` | Tatar, Bashkir | `tt`, `ba` | 36.0 | [tt-ba.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/tt-ba.tzf.gz) |
| `mn.tzf` | Mongolian | `mn` | 35.0 | [mn.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/mn.tzf.gz) |
| `tg.tzf` | Tajik | `tg` | 35.0 | [tg.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/tg.tzf.gz) |
| `tk.tzf` | Turkmen | `tk` | 35.0 | [tk.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/tk.tzf.gz) |
| `am.tzf` | Amharic | `am` | 35.0 | [am.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/am.tzf.gz) |
| `be.tzf` | Belarusian | `be` | 35.1 | [be.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/be.tzf.gz) |
| `bn.tzf` | Bengali | `bn` | 34.2 | [bn.tzf.gz](https://github.com/dkaraush/tinyasr/raw/main/models/bn.tzf.gz) |

## Integrity Verification

Every pack is verified by `ModelVerification` before `TinyAsrEngine` loads it:
- Raw `.tzf` and gzip-compressed `.tzf.gz` streams are auto-detected via gzip magic (`0x1F 0x8B`).
- Files without a valid `TZF1`–`TZF9` header are rejected before renaming into `filesDir/tinyasr/models/`.
- Files listed in `assets/tinyasr/known_model_hashes.txt` must match their SHA-256 digest strictly; user-imported packs store a `.sha256` sidecar re-checked before every load.
