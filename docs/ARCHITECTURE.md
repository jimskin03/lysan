# Lysan Architecture & Native Build

**Lysan** (`org.lysan.keyboard`) integrates three open-source projects inside a single Android APK without adding `android.permission.INTERNET`.

```text
┌──────────────────────────────────────────────────────────────────────┐
│                         HeliBoard (fork)                             │
│  helium314.keyboard.*  (package structure preserved for merges)      │
│                                                                      │
│  Toolbar Mic key ──► VoiceInputView (Kõnele-style live panel)        │
│                         │  AudioRecord 16 kHz mono PCM16 → Float[]   │
│                         ▼                                            │
│  TinyAsrRecognitionService ─┐   TinyAsrEngine (single thread)        │
│  RecognizeSpeechActivity   ─┼──►  ├─ big-core sched_setaffinity      │
│  LanguageDetailsReceiver   ─┘     ├─ crash sentinel (.crash_sentinel)│
│                                   ├─ 1 model in RAM + 5m idle unload │
│                                   └─ TinyAsrNative (JNI)             │
│                                          │                           │
│                                          ▼                           │
│  UtteranceRewriter (TSV/regex) ──► VoiceCommandProcessor ──► IC      │
└──────────────────────────────────────────────────────────────────────┘
                                           │
                                           ▼
                      libtinyasr_jni.so (arm64-v8a, 16 KB aligned)
                        ├─ app/src/main/jni/tinyasr_jni.c
                        └─ native/tinyasr/ (Rust INT4 Zipformer + Silero VAD + tinypar)
```

## Package Layout

- **`helium314.keyboard.*`** — upstream HeliBoard keyboard, layouts, themes, dictionaries, clipboard, emoji, Compose settings, and `LatinIME`.
- **`helium314.keyboard.keyboard.voice.VoiceInputView`** — in-keyboard voice panel replacing the letter keys at the same measured height, styled with HeliBoard's active `Colors`.
- **`helium314.keyboard.voice.engine`** — `TinyAsrNative`, `TinyAsrEngine`, `TinyAsrEventParser`, `TranscriptAccumulator`, `WavDecoder`, `CrashSentinel`.
- **`helium314.keyboard.voice.model`** — `ModelCatalog` (38 official packs) and `ModelManager` / `ModelVerification` (gzip extraction, `TZF` magic check, SHA-256 verification).
- **`helium314.keyboard.voice.audio`** — `VoiceAudioRecorder` (16 kHz mono PCM16 → normalized `FloatArray` chunks + RMS amplitude).
- **`helium314.keyboard.voice.commands`** — `UtteranceRewriter` (Kõnele TSV + regex) and `VoiceCommandProcessor`.
- **`helium314.keyboard.voice.service` & `.activity`** — `TinyAsrRecognitionService`, `RecognizeSpeechActivity`, `VoicePermissionActivity`, `LanguageDetailsReceiver`.

## Native Build Pipeline

1. **`cargoBuildTinyAsr` Gradle task** compiles vendored `native/tinyasr/` (`dkaraush/tinyasr` source only, no `.tzf.gz` bloat) using `--release --features c-api --target aarch64-linux-android` with NDK `28.0.13004108`'s LLVM toolchain.
2. **`app/src/main/jni/Android.mk`** links `libtinyasr.a` into `libtinyasr_jni.so` alongside HeliBoard's `libjni_latinime.so` with `-Wl,-z,max-page-size=16384` for Android 15+ 16 KB page-size compatibility.
3. **`buildHostTinyAsrJni` Gradle task** compiles the exact same `tinyasr_jni.c` and `libtinyasr.a` for host Linux (`app/build/host-jni/libtinyasr_jni.so`) so `./gradlew testRunTestsUnitTest` runs real end-to-end audio transcription against `app/src/main/assets/tinyasr/sample_en.wav`.
4. **`noCompress`** keeps `.gz`, `.tzf`, `.onnx`, `.tpar`, `.wav`, and `.dict` assets stored uncompressed inside the APK so `aapt2` does not double-compress them.

## Threading, Performance & Safety

- **Single engine thread:** All JNI calls execute sequentially on `tinyasr-engine` (`Thread.MAX_PRIORITY - 1`), because TinyASR sessions are not thread-safe per instance.
- **Big-core pinning:** `nativePinToBigCores()` reads `/sys/devices/system/cpu/cpu*/cpu_capacity`, pins `tinyasr-engine` to cores ≥ 90% of max capacity via `sched_setaffinity`, and passes that core count (clamped to `1..4`) to `tinyasr_set_threads()`.
- **Memory discipline:** Switching to a language in another `.tzf` pack calls `tinyasr_free()` before loading the new pack. An idle scheduler unloads the model after 5 minutes, and `LatinIME.onTrimMemory()` calls `unloadIfIdle()`.
- **Crash recovery (Safe Mode):** Before calling `nativeLoadModels`, `CrashSentinel` writes `.crash_sentinel` and deletes it once loading returns. If the file still exists on a subsequent run, Lysan enters Safe Mode until the user taps **Reset Safe Mode**.

## CI/CD & Release Signing

- **`.github/workflows/nightly.yml`** runs on every push to `main`, daily at **02:00 UTC**, and on manual dispatch. It executes `testRunTestsUnitTest`, builds signed `arm64-v8a` Release and Debug APKs, writes `SHA256SUMS.txt`, uploads workflow artifacts, and updates the `nightly` GitHub pre-release.
- **Optional signing secrets:** Configure `SIGNING_KEY_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, and `SIGNING_KEY_PASSWORD` in repository secrets for a custom release certificate. When absent, Gradle cleanly signs with the debug keystore so nightly APKs remain installable.
- **`.github/workflows/pages.yml`** assembles `site/` + `docs/screenshots/` + `docs/*.md` into `_site/` and deploys directly to GitHub Pages.
