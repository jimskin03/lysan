// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.voice

import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ResourceUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.SettingsDestination
import helium314.keyboard.voice.VoicePrefs
import helium314.keyboard.voice.activity.VoicePermissionActivity
import helium314.keyboard.voice.audio.VoiceAudioRecorder
import helium314.keyboard.voice.commands.UtteranceRewriter
import helium314.keyboard.voice.commands.VoiceAction
import helium314.keyboard.voice.commands.VoiceCommandProcessor
import helium314.keyboard.voice.engine.TinyAsrEngine
import helium314.keyboard.voice.engine.TranscriptAccumulator
import helium314.keyboard.voice.model.ModelCatalog
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Kõnele-style in-keyboard offline voice panel powered by TinyASR.
 *
 * Replaces the letter keys while active (same measured height as secondary panels)
 * and renders two-color live captions: committed final text in normal key text color
 * and open/tail partial guesses in accent color.
 */
class VoiceInputView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    interface HostCallback {
        fun onVoiceAction(action: VoiceAction)
        fun onCloseVoicePanel()
    }

    var keyboardActionListener: KeyboardActionListener? = null
    var hostCallback: HostCallback? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "tinyasr-ui-worker").apply { isDaemon = true }
    }
    private val recorder = VoiceAudioRecorder()
    private val accumulator = TranscriptAccumulator()
    private val sessionActive = AtomicBoolean(false)
    private val finishing = AtomicBoolean(false)

    private lateinit var contentContainer: LinearLayout
    private lateinit var btnKeyboard: TextView
    private lateinit var langChip: TextView
    private lateinit var statusText: TextView
    private lateinit var captionScroll: ScrollView
    private lateinit var captionText: TextView
    private lateinit var langPickerScroll: ScrollView
    private lateinit var langPickerList: LinearLayout
    private lateinit var permissionBtn: Button
    private lateinit var levelBar: ProgressBar
    private lateinit var micBtn: ImageButton
    private lateinit var btnBackspace: ImageButton
    private lateinit var btnUndo: TextView
    private lateinit var btnSpace: TextView
    private lateinit var btnEnter: TextView
    private lateinit var btnSettings: ImageButton

    private var initialized = false
    private var normalTextColor: Int = 0xFFFFFFFF.toInt()
    private var accentColor: Int = 0xFF42A5F5.toInt()
    private var chipBgColor: Int = 0x33FFFFFF
    private var activeLang: String = VoicePrefs.DEFAULT_VOICE_LANGUAGE

    private fun ensureViews() {
        if (initialized) return
        initialized = true
        contentContainer = findViewById(R.id.voice_content_container)
        btnKeyboard = findViewById(R.id.voice_btn_keyboard)
        langChip = findViewById(R.id.voice_lang_chip)
        statusText = findViewById(R.id.voice_status_text)
        captionScroll = findViewById(R.id.voice_caption_scroll)
        captionText = findViewById(R.id.voice_caption_text)
        langPickerScroll = findViewById(R.id.voice_lang_picker_scroll)
        langPickerList = findViewById(R.id.voice_lang_picker_list)
        permissionBtn = findViewById(R.id.voice_permission_btn)
        levelBar = findViewById(R.id.voice_level_bar)
        micBtn = findViewById(R.id.voice_mic_btn)
        btnBackspace = findViewById(R.id.voice_btn_backspace)
        btnUndo = findViewById(R.id.voice_btn_undo)
        btnSpace = findViewById(R.id.voice_btn_space)
        btnEnter = findViewById(R.id.voice_btn_enter)
        btnSettings = findViewById(R.id.voice_btn_settings)

        btnKeyboard.setOnClickListener {
            stopListening(commitPending = false)
            hostCallback?.onCloseVoicePanel() ?: KeyboardSwitcher.getInstance().resetKeyboardStateToAlphabet()
        }

        langChip.setOnClickListener { toggleLanguagePicker() }
        langChip.setOnLongClickListener {
            cycleLanguageAndRestart()
            true
        }

        permissionBtn.setOnClickListener {
            VoicePermissionActivity.launch(context)
        }

        micBtn.setOnClickListener {
            if (sessionActive.get()) {
                finishAndCommitCurrentTurn()
            } else {
                startListening()
            }
        }

        btnBackspace.setOnClickListener {
            keyboardActionListener?.onCodeInput(KeyCode.DELETE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        }
        btnUndo.setOnClickListener {
            hostCallback?.onVoiceAction(VoiceAction.UndoLastUtterance)
        }
        btnSpace.setOnClickListener {
            keyboardActionListener?.onTextInput(" ")
        }
        btnEnter.setOnClickListener {
            keyboardActionListener?.onCodeInput(Constants.CODE_ENTER, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        }
        btnSettings.setOnClickListener {
            stopListening(commitPending = false)
            openVoiceSettings()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        ensureViews()
        val values = Settings.getValues()
        val baseHeight = ResourceUtils.getSecondaryKeyboardHeight(context.resources, values)
        val navInset = ViewCompat.getRootWindowInsets(this)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        val configBottom = (context.resources.getFraction(
            R.fraction.config_keyboard_bottom_padding_holo,
            baseHeight,
            baseHeight,
        ) * values.mBottomPaddingScale).toInt()
        val hPad = dpToPx(10)
        val tPad = dpToPx(8)
        val bPad = maxOf(dpToPx(12), configBottom, navInset)
        if (contentContainer.paddingLeft != hPad ||
            contentContainer.paddingTop != tPad ||
            contentContainer.paddingRight != hPad ||
            contentContainer.paddingBottom != bPad
        ) {
            contentContainer.setPadding(hPad, tPad, hPad, bPad)
        }
        val width = ResourceUtils.getKeyboardWidth(context, values)
        val height = baseHeight + navInset
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics).toInt()

    fun startVoicePanel(autoStart: Boolean = true) {
        ensureViews()
        ViewCompat.requestApplyInsets(this)
        requestLayout()
        applyThemeColors()
        langPickerScroll.isVisible = false
        captionScroll.isVisible = true
        activeLang = VoicePrefs.getLanguage(context.prefs())
        updateLangChip()
        accumulator.reset()
        renderCaptions("", "")
        levelBar.progress = 0

        if (!VoicePermissionActivity.hasMicPermission(context)) {
            permissionBtn.isVisible = true
            statusText.setText(R.string.voice_status_no_permission)
            return
        }
        permissionBtn.isVisible = false
        if (autoStart) {
            startListening()
        } else {
            statusText.setText(R.string.voice_status_ready)
        }
    }

    fun setHardwareAcceleratedDrawingEnabled(enabled: Boolean) {
        if (!enabled) return
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun applyThemeColors() {
        val colors = Settings.getValues().mColors
        val bg = colors.get(ColorType.MAIN_BACKGROUND)
        normalTextColor = colors.get(ColorType.KEY_TEXT)
        val rawAccent = colors.get(ColorType.ACTION_KEY_BACKGROUND)
        accentColor = if (rawAccent != 0 && rawAccent != bg) rawAccent else 0xFF42A5F5.toInt()
        chipBgColor = ColorUtils.setAlphaComponent(colors.get(ColorType.KEY_BACKGROUND), 230)

        setBackgroundColor(bg)
        listOf(btnKeyboard, langChip, btnUndo, btnSpace, btnEnter).forEach { tv ->
            tv.setTextColor(normalTextColor)
            tv.background = roundedBg(chipBgColor, 10f)
        }
        btnBackspace.background = roundedBg(chipBgColor, 10f)
        btnBackspace.setColorFilter(normalTextColor)
        btnSettings.background = roundedBg(chipBgColor, 10f)
        btnSettings.setColorFilter(normalTextColor)
        statusText.setTextColor(ColorUtils.setAlphaComponent(normalTextColor, 190))
        captionScroll.background = roundedBg(ColorUtils.setAlphaComponent(chipBgColor, 150), 12f)
        captionText.setTextColor(normalTextColor)
        langPickerScroll.background = roundedBg(chipBgColor, 12f)
        updateMicButtonAppearance(isListening = sessionActive.get())
    }

    private fun updateMicButtonAppearance(isListening: Boolean) {
        val bgColor = if (isListening) 0xFFE53935.toInt() else accentColor
        micBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(bgColor)
        }
        micBtn.setColorFilter(0xFFFFFFFF.toInt())
    }

    private fun roundedBg(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, radiusDp, resources.displayMetrics)
            setColor(color)
        }

    fun startListening() {
        ensureViews()
        if (!VoicePermissionActivity.hasMicPermission(context)) {
            permissionBtn.isVisible = true
            statusText.setText(R.string.voice_status_no_permission)
            return
        }
        permissionBtn.isVisible = false
        if (sessionActive.get() || finishing.get()) return

        sessionActive.set(true)
        accumulator.reset()
        renderCaptions("", "")
        statusText.setText(R.string.voice_status_initializing)
        updateMicButtonAppearance(isListening = true)

        val engine = TinyAsrEngine.getInstance(context)
        val prefs = context.prefs()
        val requestedLang = VoicePrefs.getLanguage(prefs)
        val autoStop = VoicePrefs.isAutoStopOnPause(prefs)
        val autoDetect = VoicePrefs.isAutoDetectLanguage(prefs)
        val candidateLangs = if (autoDetect) engine.modelManager.listInstalledLanguages() else emptyList()
        val canAutoDetect = autoDetect && candidateLangs.size > 1
        // Matches upstream TinyASR web demo: check at 1s, 2s, 5s, 10s, 20s with decreasing thresholds
        val lidSchedule = listOf(16_000 to 0.85f, 32_000 to 0.75f, 80_000 to 0.60f, 160_000 to 0.60f, 320_000 to 0.60f)
        val maxLidSamples = 480_000 // 30s at 16 kHz
        val bufferedChunks = ArrayList<FloatArray>()
        var totalSamples = 0
        var nextLidIndex = 0
        var lastProgress = -1

        workerExecutor.execute {
            val sessionResult = engine.startSession(requestedLang)
            if (sessionResult.isFailure) {
                val err = sessionResult.exceptionOrNull()?.message ?: "Failed to start TinyASR"
                sessionActive.set(false)
                mainHandler.post {
                    statusText.text = err
                    updateMicButtonAppearance(isListening = false)
                }
                return@execute
            }

            activeLang = sessionResult.getOrDefault(requestedLang)
            mainHandler.post {
                updateLangChip()
                if (sessionActive.get()) {
                    statusText.setText(R.string.voice_status_listening)
                }
            }

            val started = recorder.start(
                onChunk = { pcm, count, rms ->
                    if (!sessionActive.get()) return@start
                    val progress = (rms * 350f).toInt().coerceIn(0, 100)
                    if (progress != lastProgress) {
                        lastProgress = progress
                        mainHandler.post { levelBar.progress = progress }
                    }

                    if (canAutoDetect && totalSamples < maxLidSamples) {
                        val copy = pcm.copyOf(count)
                        bufferedChunks.add(copy)
                        totalSamples += count
                    }

                    val rawJson = engine.pushAudio(pcm, 0, count)
                    var changed = accumulator.applyRaw(rawJson)

                    if (canAutoDetect && nextLidIndex < lidSchedule.size && totalSamples >= lidSchedule[nextLidIndex].first) {
                        val threshold = lidSchedule[nextLidIndex].second
                        nextLidIndex++
                        val flat = FloatArray(totalSamples)
                        var pos = 0
                        for (c in bufferedChunks) {
                            System.arraycopy(c, 0, flat, pos, c.size)
                            pos += c.size
                        }
                        val detected = engine.detectLanguage(flat, candidateLangs)
                        if (detected != null && detected.second >= threshold &&
                            !detected.first.equals(activeLang, ignoreCase = true)
                        ) {
                            val replayResult = engine.replaySession(detected.first, bufferedChunks)
                            if (replayResult.isSuccess) {
                                val (resolvedLang, replayedEvents) = replayResult.getOrThrow()
                                activeLang = resolvedLang
                                accumulator.reset()
                                for (ev in replayedEvents) accumulator.applyRaw(ev)
                                changed = true
                                mainHandler.post { updateLangChip() }
                            }
                        }
                    }

                    if (changed) {
                        val (committed, partial) = accumulator.fullPreview()
                        mainHandler.post {
                            if (sessionActive.get()) {
                                renderCaptions(committed, partial)
                            }
                        }
                    }

                    if (autoStop && accumulator.eouTriggered && accumulator.combinedText.isNotBlank()) {
                        finishAndCommitCurrentTurn()
                    }
                },
                onError = { msg ->
                    sessionActive.set(false)
                    mainHandler.post {
                        statusText.text = msg
                        levelBar.progress = 0
                        updateMicButtonAppearance(isListening = false)
                    }
                },
            )
            if (!started) {
                sessionActive.set(false)
                engine.cancelSession()
                mainHandler.post {
                    updateMicButtonAppearance(isListening = false)
                }
            }
        }
    }

    fun finishAndCommitCurrentTurn() {
        if (!finishing.compareAndSet(false, true)) return
        sessionActive.set(false)
        mainHandler.post {
            statusText.setText(R.string.voice_status_polishing)
            levelBar.progress = 0
            updateMicButtonAppearance(isListening = false)
        }
        workerExecutor.execute {
            try {
                recorder.stop()
                val engine = TinyAsrEngine.getInstance(context)
                val finishJson = engine.finishSession()
                accumulator.applyRaw(finishJson)
                val finalRaw = accumulator.combinedText.trim()
                val prefs = context.prefs()
                val rewriter = UtteranceRewriter.fromTsv(VoicePrefs.getRewriteTsv(prefs))
                val action = VoiceCommandProcessor.process(
                    rawText = finalRaw,
                    commandsEnabled = VoicePrefs.isCommandsEnabled(prefs),
                    rewriter = rewriter,
                )
                mainHandler.post {
                    renderCaptions(finalRaw, "")
                    statusText.setText(R.string.voice_status_ready)
                    val shouldCommit = when (action) {
                        is VoiceAction.CommitText -> action.text.isNotEmpty()
                        else -> true
                    }
                    if (shouldCommit) {
                        hostCallback?.onVoiceAction(action)
                    }
                    if (VoicePrefs.isAutoReturnToKeyboard(prefs)) {
                        hostCallback?.onCloseVoicePanel() ?: KeyboardSwitcher.getInstance().resetKeyboardStateToAlphabet()
                    }
                }
            } finally {
                finishing.set(false)
            }
        }
    }

    fun stopListening(commitPending: Boolean) {
        if (commitPending && sessionActive.get()) {
            finishAndCommitCurrentTurn()
            return
        }
        if (!sessionActive.compareAndSet(true, false) && !recorder.isRecording) {
            return
        }
        workerExecutor.execute {
            recorder.stop()
            TinyAsrEngine.getInstance(context).cancelSession()
            mainHandler.post {
                if (initialized) {
                    levelBar.progress = 0
                    updateMicButtonAppearance(isListening = false)
                    statusText.setText(R.string.voice_status_ready)
                }
            }
        }
    }

    fun cycleLanguageAndRestart() {
        ensureViews()
        val manager = TinyAsrEngine.getInstance(context).modelManager
        val langs = manager.listInstalledLanguages()
        if (langs.isEmpty()) return
        val currentIdx = langs.indexOfFirst { it.equals(activeLang, ignoreCase = true) }
        val nextLang = langs[(currentIdx + 1) % langs.size]
        selectLanguage(nextLang)
    }

    private fun selectLanguage(lang: String) {
        activeLang = lang
        VoicePrefs.setLanguage(context.prefs(), lang)
        updateLangChip()
        langPickerScroll.isVisible = false
        captionScroll.isVisible = true
        val wasListening = sessionActive.get()
        stopListening(commitPending = false)
        if (wasListening || VoicePermissionActivity.hasMicPermission(context)) {
            mainHandler.postDelayed({ startListening() }, 120)
        }
    }

    private fun updateLangChip() {
        val code = activeLang.uppercase(Locale.US)
        val label = ModelCatalog.displayNameForLanguage(activeLang)
        langChip.text = "$label ($code) ▾"
    }

    private fun toggleLanguagePicker() {
        if (langPickerScroll.isVisible) {
            langPickerScroll.isVisible = false
            captionScroll.isVisible = true
            return
        }
        populateLanguagePicker()
        captionScroll.isVisible = false
        langPickerScroll.isVisible = true
    }

    private fun populateLanguagePicker() {
        langPickerList.removeAllViews()
        val manager = TinyAsrEngine.getInstance(context).modelManager
        val langs = manager.listInstalledLanguages()
        val padH = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12f, resources.displayMetrics).toInt()
        val padV = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 9f, resources.displayMetrics).toInt()

        for (code in langs) {
            val tv = TextView(context).apply {
                text = "${ModelCatalog.displayNameForLanguage(code)} ($code)"
                textSize = 14f
                setPadding(padH, padV, padH, padV)
                setTextColor(if (code.equals(activeLang, ignoreCase = true)) accentColor else normalTextColor)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { selectLanguage(code) }
            }
            langPickerList.addView(tv)
        }
        val manageRow = TextView(context).apply {
            text = context.getString(R.string.voice_manage_packs)
            textSize = 13f
            setPadding(padH, padV, padH, padV)
            setTextColor(accentColor)
            setOnClickListener {
                langPickerScroll.isVisible = false
                captionScroll.isVisible = true
                stopListening(commitPending = false)
                openVoiceSettings()
            }
        }
        langPickerList.addView(manageRow)
    }

    private fun renderCaptions(committed: String, partial: String) {
        if (committed.isEmpty() && partial.isEmpty()) {
            captionText.text = ""
            return
        }
        val ssb = SpannableStringBuilder()
        if (committed.isNotEmpty()) {
            ssb.append(committed)
            ssb.setSpan(
                ForegroundColorSpan(normalTextColor),
                0,
                ssb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (partial.isNotEmpty()) {
            if (ssb.isNotEmpty() && !committed.endsWith('\n') && !partial.startsWith('\n')) {
                ssb.append(' ')
            }
            val start = ssb.length
            ssb.append(partial)
            ssb.setSpan(
                ForegroundColorSpan(accentColor),
                start,
                ssb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        captionText.text = ssb
        captionScroll.post { captionScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun openVoiceSettings() {
        val intent = Intent(context, SettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(SettingsActivity.EXTRA_START_DESTINATION, SettingsDestination.VoiceTyping)
        }
        runCatching { context.startActivity(intent) }
    }
}
