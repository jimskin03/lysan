# Getting Started with Lysan

This guide walks through installing **Lysan** (`org.lysan.keyboard`), granting microphone access, verifying offline privacy, using system speech hooks, and troubleshooting.

## 1. Download & Verify the APK

1. Open the **[Nightly Releases page](https://github.com/jimskin03/tinyasr-keyboard/releases/tag/nightly)**.
2. Download `Lysan_0.1.0-release.apk` (recommended for daily use) and optionally `SHA256SUMS.txt`.
3. Optionally verify integrity:
   ```bash
   sha256sum -c SHA256SUMS.txt --ignore-missing
   ```
4. Sideload the APK on any **Android 5.0+ (`arm64-v8a`)** device.

> **Debug builds:** `Lysan_0.1.0-debug.apk` uses package ID `org.lysan.keyboard.debug` and label **Lysan Debug**, so it can be installed side-by-side with the release app.

## 2. First-Run Welcome Wizard

Open **Lysan** from your launcher and follow the 3 steps:

1. **Enable Lysan** in Android's *Manage keyboards* settings.
2. **Select Lysan** as your active input method.
3. **Grant Microphone permission** (`RECORD_AUDIO`) for offline voice typing — or tap **Skip** if you only want keyboard typing.

On first dictation, Lysan extracts the bundled models (`en-ru-uk.tzf.gz`, `silero_vad.onnx.gz`, and `tinypar.tpar.gz`) into internal app storage and verifies their SHA-256 checksums. This takes ~1–2 seconds once.

## 3. Dictating Offline

- **Start dictating:** Tap the pinned **Mic** button on the toolbar strip. The letter keys are replaced by the two-color **Voice Panel** (`VoiceInputView`).
- **Two-color live captions:**
  - **Normal key text color** = finalized words committed by the full-context pass.
  - **Accent color** = partial words still being decoded live.
- **Finish a turn:** Pause briefly (when *Auto-stop on pause* is enabled) or tap the red Mic button again. TinyASR runs a second full-context pass (`beam=4` + `tinypar`) to refine punctuation and paragraphs before committing into the text box.
- **Switch language:** Tap the language chip inside the Voice Panel, or **long-press** the Mic button on the keyboard toolbar to cycle through installed languages.
- **Quick edit bar:** Use `Backspace`, `Undo` (removes the last committed utterance), `Space`, `Enter`, or `⚙` (opens Voice Settings) directly from the Voice Panel.

## 4. Privacy Guarantee (Zero `INTERNET` Permission)

Lysan does **not** declare `android.permission.INTERNET` in `AndroidManifest.xml`:

- Android's OS sandbox blocks Lysan from opening network sockets.
- Speech audio is captured at 16 kHz mono directly into RAM, processed on CPU by the vendored Rust TinyASR library, and immediately discarded.
- Automated test `ManifestPrivacyTest` verifies this on every CI build.
- You can verify the compiled APK directly with:
  ```bash
  aapt2 dump permissions Lysan_0.1.0-release.apk
  ```

## 5. Using Lysan as Your System Speech Engine

Other apps that use Android's standard speech APIs can route dictation to Lysan offline:

- **`RecognitionService`:** Open Android **Settings → System → Languages & input → Voice input** (wording varies by manufacturer, e.g. Samsung One UI) and select **Lysan Offline Speech**.
- **`RECOGNIZE_SPEECH` / `WEB_SEARCH`:** When an app launches Android's voice-search dialog, choose **Lysan Voice Input**.

## 6. Troubleshooting

### Safe Mode Activated
If a native model load crashes or is killed mid-load, a `.crash_sentinel` file stays on disk and Lysan pauses auto-loading on the next launch to prevent crash loops.
- Open **Lysan Settings → Voice typing** (or **Voice engine self-test**) and tap **Reset Safe Mode**.

### Self-Test Without a Microphone
Open **Lysan Settings → Voice typing → Voice engine self-test** and tap **Transcribe Sample Clip** to run the bundled `sample_en.wav` clip through TinyASR and inspect API version, pinned big-core count, load time, inference time, and realtime factor (`× RT`).

### High Memory Usage
Only one `.tzf` model is ever held in memory (~100–170 MB while loaded). Lysan automatically unloads the model after **5 minutes of idle time** and responds to Android's `onTrimMemory()` callback.
