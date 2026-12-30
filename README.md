<div align="center">

<img src="docs/screenshots/hero-overview.png" alt="Lysan — Offline Android voice keyboard" width="100%">

# Lysan

**Open-source Android keyboard with 100% offline voice typing built in.**  
Combining **[HeliBoard](https://github.com/Helium314/HeliBoard)** + **[TinyASR](https://github.com/dkaraush/tinyasr)** + **[Kõnele](https://github.com/Kaljurand/K6nele)** in one app.

[![Nightly APK Build](https://github.com/jimskin03/lysan/actions/workflows/nightly.yml/badge.svg)](https://github.com/jimskin03/lysan/actions/workflows/nightly.yml)
[![Deploy GitHub Pages](https://github.com/jimskin03/lysan/actions/workflows/pages.yml/badge.svg)](https://jimskin03.github.io/lysan/)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSES/GPL-3.0.txt)
[![INTERNET Permission: None](https://img.shields.io/badge/INTERNET%20permission-none-10b981.svg)](app/src/main/AndroidManifest.xml)
[![Platform: Android arm64-v8a](https://img.shields.io/badge/Android-5.0%2B%20(arm64--v8a)-4f9cf9.svg)](https://github.com/jimskin03/lysan/releases/tag/nightly)

**[⬇ Download Latest Nightly APK](https://github.com/jimskin03/lysan/releases/tag/nightly)** &nbsp;·&nbsp;
**[🌐 Website & Docs](https://jimskin03.github.io/lysan/)** &nbsp;·&nbsp;
**[🌍 Language Packs](docs/LANGUAGE_PACKS.md)** &nbsp;·&nbsp;
**[🎙 Voice Commands](docs/VOICE_COMMANDS.md)**

</div>

---

> **Download:** Every push to `main` and a **nightly scheduled job (02:00 UTC)** automatically builds signed `arm64-v8a` Release and Debug APKs plus `SHA256SUMS.txt` and publishes them to the **[`nightly` pre-release](https://github.com/jimskin03/lysan/releases/tag/nightly)**.

## Screenshots

| Live Two-Color Voice Panel | Pinned Mic Key & Quick Switch | Offline Language Packs (75+) | Rewrites & System Dialog |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-voice-panel.png" alt="Voice panel with live two-color captions" width="210"> | <img src="docs/screenshots/02-keyboard-mic.png" alt="QWERTY keyboard with pinned mic key and language switcher" width="210"> | <img src="docs/screenshots/03-language-packs.png" alt="Offline TinyASR language pack manager" width="210"> | <img src="docs/screenshots/04-commands-and-dialog.png" alt="Kõnele TSV rewrite rules and system RECOGNIZE_SPEECH dialog" width="210"> |
| *Final words in normal text, partial guesses in accent color — in Airplane Mode.* | *Mic key pinned on the toolbar. Long-press to switch installed languages.* | *Zero INTERNET permission. Browser download + SHA-256 verified import.* | *Regex TSV rewrite rules, editing commands & system speech dialog.* |

## Why Lysan?

- **One app instead of three:** Samsung Keyboard and Gboard lock voice typing to proprietary cloud engines, and chaining HeliBoard + Kõnele + a separate speech app takes multiple installs and fragile settings. Lysan (`org.lysan.keyboard`) builds everything into a single APK.
- **Provably offline:** `android.permission.INTERNET` is **not declared** in `AndroidManifest.xml` (enforced by automated unit test [`ManifestPrivacyTest`](app/src/test/java/helium314/keyboard/voice/ManifestPrivacyTest.kt)). Your microphone audio literally cannot leave your phone.
- **Ready out of the box:** Bundles English, Russian, and Ukrainian (`en-ru-uk.tzf.gz`, ~33.4 MB), Silero VAD (`silero_vad.onnx.gz`, ~1.9 MB), and `tinypar` paragraph formatting (`tinypar.tpar.gz`, ~0.7 MB). No account, no API key, no first-run download required.

## Core Features

- **Full HeliBoard keyboard:** Customizable layouts, themes, gestures, **press-and-hold spacebar 2D cursor control (up/down/left/right)**, clipboard history, emoji palettes, one-handed/split/floating modes, and personal dictionaries.
- **Built-in TinyASR engine:** Quantized INT4 Zipformer compiled from Rust for `arm64-v8a` with 16 KB page-size alignment, streaming partial hypotheses, end-of-turn detection (`eou`), full-context `beam=4` punctuation pass, `tinypar` paragraph breaks, and **`tinylid` auto-language detection + live session replay**.
- **Kõnele-style voice UX:** Two-color live captions inside the keyboard, inline language picker, repeatable quick-edit buttons (`Backspace`, `Undo`, `Space`, `Enter`), spoken editing commands, and regex-capable `.tsv` rewrite rules.
- **System speech interfaces:** Registers `TinyAsrRecognitionService` (`android.speech.RecognitionService`), `RecognizeSpeechActivity` (`RECOGNIZE_SPEECH` & `WEB_SEARCH`), and `LanguageDetailsReceiver` (`GET_LANGUAGE_DETAILS`) so other apps' mic buttons use TinyASR offline too.
- **Performance & crash safety:** Single dedicated engine thread (`tinyasr-engine`), big-core CPU affinity pinning (`sched_setaffinity`), one model held in RAM at a time, 5-minute idle unload + `onTrimMemory` hook, and crash-sentinel Safe Mode recovery.

## Quick Start

1. Download `Lysan_0.1.0-release.apk` from the **[`nightly` release](https://github.com/jimskin03/lysan/releases/tag/nightly)** (verify against `SHA256SUMS.txt` if desired).
2. Install the APK and open **Lysan**.
3. Follow the Welcome Wizard to **enable Lysan**, **select it as your keyboard**, and **grant Microphone permission** (or tap Skip if you only want typing).
4. Tap the pinned **Mic** button on the suggestion/toolbar strip to dictate offline in any app. **Long-press** the Mic button to cycle or pick languages.

See **[docs/GETTING_STARTED.md](docs/GETTING_STARTED.md)** for full setup, system recognizer selection, and troubleshooting.

## Spoken Editing Commands (Quick Reference)

| Say this | Action |
| :--- | :--- |
| `"new line"` / `"next line"` | Insert `\n` |
| `"new paragraph"` / `"next paragraph"` | Insert `\n\n` |
| `"delete that"` / `"scratch that"` / `"undo"` | Remove the last dictated utterance |
| `"delete word"` / `"delete last word"` | Delete the previous word |
| `"backspace"` | Press Backspace |
| `"clear all"` / `"delete everything"` | Clear the entire text field |
| `"select all"` / `"copy"` / `"cut"` / `"paste"` | Run standard Android editor actions |
| `"press enter"` / `"send that"` / `"submit"` | Trigger editor action or Enter |
| `"period"` / `"comma"` / `"question mark"` / `"exclamation mark"` | Insert punctuation without leading space |
| `"literal <phrase>"` | Escape hatch — types `<phrase>` verbatim |

See **[docs/VOICE_COMMANDS.md](docs/VOICE_COMMANDS.md)** for custom `.tsv` literal & regex rewrite rules.

## Language Packs (75+ Languages)

Lysan ships with **English, Russian, and Ukrainian** bundled. All **38 official TinyASR packs** (including **Malay `ms` & Indonesian `id`** in `id-ms.tzf.gz`, Chinese, Cantonese, Japanese, Korean, Spanish, French, German, Arabic, Hindi, Vietnamese, Thai, and more) can be opened in your browser from **Settings → Voice typing** and imported via the file picker or by tapping the `.tzf.gz` file directly — verified by SHA-256 and `TZF` magic header before loading.

Browse the full catalog in **[docs/LANGUAGE_PACKS.md](docs/LANGUAGE_PACKS.md)** or search interactively on **[GitHub Pages](https://jimskin03.github.io/lysan/#languages)**.

## Documentation

- **[Getting Started & Privacy](docs/GETTING_STARTED.md)** — installation, permissions, Welcome Wizard, system speech service, Safe Mode
- **[Language Packs Catalog (38 Packs / 75+ Languages)](docs/LANGUAGE_PACKS.md)** — complete download table & SHA-256 import guide
- **[Voice Commands & TSV Rewrite Rules](docs/VOICE_COMMANDS.md)** — editing commands, regex rules, and example TSV tables
- **[Architecture & Native Build](docs/ARCHITECTURE.md)** — Rust/JNI bridge, threading, big-core pinning, crash recovery, CI/CD signing
- **[Project Plan](docs/PLAN.md)** — original roadmap and completed milestone status

## Build from Source

Prerequisites: **JDK 21**, **Rust stable** with `aarch64-linux-android` target, **Android SDK 37**, and **NDK `28.0.13004108`**.

```bash
# Run all JVM, Robolectric, and real host-JNI audio transcription tests
./gradlew testRunTestsUnitTest

# Run Android Lint and build arm64-v8a Debug + Release APKs
./gradlew lintDebug assembleDebug assembleRelease
```

APKs are output to `app/build/outputs/apk/{debug,release}/Lysan_*.apk` (pass `-Pabis=arm64-v8a,x86_64` to include x86_64).

## License & Credits

Licensed under **GPL-3.0** because Lysan is based on HeliBoard. TinyASR and Kõnele are Apache-2.0 (GPL-3.0 compatible). Full notices are stored in [`LICENSES/`](LICENSES/).

- **[HeliBoard](https://github.com/Helium314/HeliBoard)** — GPL-3.0
- **[TinyASR](https://github.com/dkaraush/tinyasr)** — Apache-2.0
- **[Kõnele](https://github.com/Kaljurand/K6nele)** — Apache-2.0
