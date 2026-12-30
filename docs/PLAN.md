# Plan: TinyASR Keyboard

## Goal

One installable Android app that is a full keyboard and an offline voice keyboard at the same time. Pressing the mic key types what you say through TinyASR, on the device, without switching apps or keyboards. Other apps can also use the same engine for their own mic buttons.

## Why one app is needed

- Samsung Keyboard only allows Samsung or Google voice input, and Gboard only allows Google.
- The existing TinyASR Android app only registers a system speech service. It has no keyboard.
- Kõnele plus HeliBoard can chain to an outside engine, but that takes three apps and several settings, and Kõnele has not been updated since March 2024.

## Architecture

```
HeliBoard keyboard (fork)
  ├─ mic key ──► Voice panel (inside the keyboard, Kõnele-style)
  │                 └─ AudioRecord 16 kHz mono ─► TinyASR engine thread ─► text into the field
  ├─ RecognitionService       (other apps' speech requests use TinyASR)
  ├─ RECOGNIZE_SPEECH activity (apps with a "speak" button open our voice panel)
  └─ Model manager            (download, import and switch language packs)

TinyASR engine: Rust static library (aarch64-linux-android) + small JNI bridge in C
```

- **Base:** fork HeliBoard and keep its package structure, so upstream fixes can be merged later.
- **Engine:** build `dkaraush/tinyasr` for `arm64-v8a` with the Android NDK and call its C API through a thin JNI bridge. All engine calls run on one dedicated thread, because the C API is not thread-safe per model.
- **Voice panel:** replaces the letter keys while listening. It shows live captions as you speak: final words in normal text, words still being guessed in an accent colour. Tapping the mic again or a pause ends the turn. A second full-context pass then fixes punctuation before the text is committed.
- **Voice commands (from Kõnele):** optional spoken editing such as "new line", "delete that", "select all" and user-defined rewrite rules.
- **System hooks:** a `RecognitionService` and a `RECOGNIZE_SPEECH` activity, so any app or keyboard that asks Android for speech input can use TinyASR too.

## Language packs

- Ship the app small, without bundled packs. On first run, download one pack (English by default, about 35 MB) or import `.tzf` files.
- Packs are verified by SHA-256 before loading. Only one pack is held in memory at a time (about 100–170 MB of RAM while running).
- Language switch from a long-press on the mic key.
- Note: Malay is not among the packs published so far.

## Phases

1. **Repo and build pipeline.** Fork HeliBoard into this repo, add the NDK and Rust build for TinyASR, and set up GitHub Actions that build a signed APK and publish it to a `nightly` release on every push to `main`.
2. **Engine in the app.** JNI bridge, model manager, a debug screen that transcribes a recorded clip. Done when an English clip transcribes correctly on an arm64 phone.
3. **Mic key voice typing.** Voice panel inside the keyboard with live captions and the punctuation pass, text committed to the current field. Done when dictating into any app's text box works offline in airplane mode.
4. **System speech hooks.** `RecognitionService` and `RECOGNIZE_SPEECH` activity. Done when an app's own mic button transcribes through TinyASR.
5. **Kõnele features.** Voice editing commands and rewrite rules, settings screen.
6. **Polish.** Battery and speed tuning (pin to big cores), crash recovery (safe mode if the native engine crashes), language switching, first-run setup.

## Testing

- Unit tests for the JNI bridge, model verification and text commit logic.
- CI instrumented tests on an arm64 emulator with recorded audio clips.
- Manual check on a Galaxy S24 Ultra before each release: dictation in messaging, browser and notes apps, with the network off.

## Risks

- **Phone permissions:** Android asks before a keyboard can use the microphone. First-run setup must guide this.
- **Kõnele code age:** parts may need updating for Android 14 and newer; reuse ideas where its code no longer fits.
- **Package and app size:** without bundled packs the APK stays small; packs download separately.
- **Accuracy:** TinyASR is strong in many languages but trails Whisper in some English tests.

## Status (Updated)

All 6 phases are implemented under the confirmed app name **Lysan** (`org.lysan.keyboard`):
- **Phase 1**: HeliBoard merged (`helium314.keyboard.*` package layout preserved), TinyASR source vendored in `native/tinyasr/`, bundled `en-ru-uk.tzf.gz` + `silero_vad.onnx.gz` + `tinypar.tpar.gz` in `app/src/main/assets/tinyasr/`, GitHub Actions nightly workflow added.
- **Phase 2**: C JNI bridge (`tinyasr_jni.c`), dedicated single-thread `TinyAsrEngine`, SHA-256 `ModelManager`, Safe Mode crash sentinel, and `VoiceDebugScreen`.
- **Phase 3**: Pinned mic key, `VoiceInputView` two-color live caption panel, `VoiceAudioRecorder`, punctuation pass, and `LatinIME` commit integration.
- **Phase 4**: `TinyAsrRecognitionService`, `RecognizeSpeechActivity`, and `LanguageDetailsReceiver`.
- **Phase 5**: Kõnele-compatible `UtteranceRewriter` (TSV + regex), `VoiceCommandProcessor`, `VoiceSettingsScreen`, and `VoiceRewritesScreen`.
- **Phase 6**: Big-core pinning, idle memory unload, Safe Mode reset UI, language switching, and microphone permission step in `WelcomeWizard`.

Note: Malay (`ms`) **is** now published upstream in `id-ms.tzf.gz` and included in `ModelCatalog`.

## Decisions confirmed

- App name and package ID: **Lysan**, `org.lysan.keyboard`.
- First release bundles the English pack (`en-ru-uk.tzf.gz`, ~33.4 MB) + Silero VAD + `tinypar` with **zero `INTERNET` permission**; extra packs open in browser and import via SAF / `ACTION_VIEW`.
