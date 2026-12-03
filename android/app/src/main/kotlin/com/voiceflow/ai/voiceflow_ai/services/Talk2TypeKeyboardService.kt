package com.voiceflow.ai.voiceflow_ai.services

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.voiceflow.ai.voiceflow_ai.MainActivity
import com.voiceflow.ai.voiceflow_ai.R
import java.util.concurrent.Executors

class Talk2TypeKeyboardService : InputMethodService(), VoicePipeline.Callback {

    companion object {
        private const val TAG = "Talk2TypeKeyboard"
        private const val PERF_TAG = "Talk2TypePerf"
        private const val PREFS_NAME = "FlutterSharedPreferences"
        private const val LONG_PRESS_DELAY_MS = 450L

        @Volatile
        var instance: Talk2TypeKeyboardService? = null
    }

    private var keyboardContext: Context? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgExecutor = Executors.newSingleThreadExecutor()
    private var voicePipeline: VoicePipeline? = null
    private var toneGenerator: ToneGenerator? = null

    // Theme state
    private var currentTheme: ResolvedKeyboardTheme? = null
    private var cachedPhotoPath: String? = null
    private var cachedPhotoVersion: Long = -1L
    private var cachedPhotoDrawable: Drawable? = null
    private var neonCoordinator: NeonAnimationCoordinator? = null
    private var lastBuiltLang: String? = null
    private var lastBuiltLayer: Int = -1
    private var lastBuiltShift: Int = -1
    private var lastBuiltThemeSig: String? = null

    // Root & background
    private var rootFrame: FrameLayout? = null
    private var bgImageView: ImageView? = null
    private var neonBackdropView: NeonBackdropView? = null
    private var mainColumn: LinearLayout? = null
    private var keyboardBodyContainer: LinearLayout? = null
    private var trialExpiredLockView: LinearLayout? = null
    private var wasTrialLockedUi: Boolean = false

    // Top Toolbar (44dp)
    private var toolbarContainer: FrameLayout? = null
    private var toolbarIconsGroup: LinearLayout? = null
    private var gridMenuBtn: FrameLayout? = null
    private var settingsBtn: FrameLayout? = null
    private var clipboardBtn: FrameLayout? = null
    private var aiModeChipBtn: TextView? = null
    private var gridIconView: ImageView? = null
    private var settingsIconView: ImageView? = null
    private var clipboardIconView: ImageView? = null

    // Status / Undo overlay inside toolbar
    private var statusOverlayGroup: FrameLayout? = null
    private var statusTextView: TextView? = null
    private var undoButton: TextView? = null

    // Mic in top toolbar right
    private var micContainer: FrameLayout? = null
    private var micButton: FrameLayout? = null
    private var micIconView: ImageView? = null
    private var micBgDrawable: GradientDrawable? = null
    private var pulseRingView: View? = null
    private var pulseAnimator: ValueAnimator? = null
    private var currentVoiceState: String = "idle"

    // Expandable Mode & Rewrite drawers
    private var modeDrawerScroll: HorizontalScrollView? = null
    private var rewriteContainer: HorizontalScrollView? = null
    private val modePillViews = mutableMapOf<String, TextView>()
    private val rewriteChipViews = mutableListOf<TextView>()
    private var themeShortcutChip: TextView? = null

    // Keyboard rows
    private var numberRowLayout: LinearLayout? = null
    private var keysAreaLayout: LinearLayout? = null
    private var bottomRowLayout: LinearLayout? = null
    private var shiftKeyView: FrameLayout? = null
    private var shiftIconView: ImageView? = null
    private var layerKeyView: TextView? = null
    private var langKeyView: TextView? = null
    private var commaKeyContainer: FrameLayout? = null
    private var commaTextView: TextView? = null
    private var hasantHintView: TextView? = null
    private var emojiKeyBtn: FrameLayout? = null
    private var emojiKeyIconView: ImageView? = null
    private var periodKeyView: TextView? = null
    private var spaceBarView: TextView? = null
    private var actionButton: FrameLayout? = null
    private var actionButtonText: TextView? = null
    private var actionButtonIcon: ImageView? = null

    // Emoji Panel & Inline Emoji Search
    private var emojiPanelView: EmojiPanelView? = null
    private var isEmojiPanelOpen: Boolean = false
    private var isEmojiSearchMode: Boolean = false
    private val emojiSearchBuffer = StringBuilder()
    private var emojiSearchHeader: LinearLayout? = null
    private var emojiSearchQueryTv: TextView? = null
    private var emojiSearchStrip: View? = null

    // Popup preview
    private var keyPopup: PopupWindow? = null
    private var keyPopupTextView: TextView? = null

    // Layer, Shift & Language State
    private var currentLayer: Int = 0 // 0: QWERTY, 1: SYMBOLS_1 (?123), 2: SYMBOLS_2 (=<)
    private var shiftState: Int = 0   // 0: OFF, 1: ON (next char), 2: LOCKED
    private var lastShiftTapTime: Long = 0L
    private var typingLang: String = "bn" // "bn" or "en"
    private var vibrateEnabled: Boolean = true
    private var soundEnabled: Boolean = false
    private var aiPolishEnabled: Boolean = true

    // General State
    private var selectedMode: String = "sundor"
    private var isPasswordInput: Boolean = false
    // Email / URL / number / phone fields: always type Latin, never phonetic Bangla.
    private var forceLatinInput: Boolean = false
    private var lastOriginalTextForUndo: String? = null
    private var undoTimerRunnable: Runnable? = null
    private var currentImeAction: Int = EditorInfo.IME_ACTION_UNSPECIFIED

    // Phonetic Bangla Buffer
    private val phoneticBuffer = StringBuilder()

    // Backspace continuous repeat
    private val backspaceHandler = Handler(Looper.getMainLooper())
    private var backspaceRunnable: Runnable? = null

    // Track pending long-press callbacks to cancel cleanly on detach/finish
    private val activeLongPressRunnables = mutableSetOf<Runnable>()

    // Character sets
    private val englishDigits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    private val banglaDigits = listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")

    private val qwertyRow1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    private val qwertyRow2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    private val qwertyRow3 = listOf("z", "x", "c", "v", "b", "n", "m")

    private val sym1Row1 = listOf("@", "#", "৳", "_", "&", "-", "+", "(", ")", "/")
    private val sym1Row2 = listOf("*", "\"", "'", ":", ";", "!", "?", "।")
    private val sym1Row3 = listOf("~", "\\", "<", ">", "{", "}", "[", "]", "%")

    private val sym2Row1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ")
    private val sym2Row2 = listOf("£", "€", "¥", "¢", "^", "°", "=", "{", "}", "\\")
    private val sym2Row3 = listOf("[", "]", "<", ">", "©", "®", "™")

    private val modeLabels = mapOf(
        "sundor" to "বাংলা",
        "formal" to "অফিস",
        "support" to "সাপোর্ট",
        "casual" to "আড্ডা",
        "english" to "EN"
    )

    // Debug test receiver for automated validation of partial/final injection
    private val debugReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val mode = intent?.getStringExtra("mode")
            if (mode != null) {
                selectedMode = mode
                updateModePillsUi()
            }
            val partial = intent?.getStringExtra("partial")
            if (partial != null) {
                onPartial(partial)
            }
            val final = intent?.getStringExtra("final")
            if (final != null) {
                val delayMs = intent.getLongExtra("delay", 0L)
                if (delayMs > 0) {
                    mainHandler.postDelayed({
                        onFinal(final, selectedMode)
                    }, delayMs)
                } else {
                    onFinal(final, selectedMode)
                }
            }
        }
    }

    override fun attachBaseContext(newBase: Context?) {
        if (newBase != null) {
            val config = newBase.resources.configuration
            if (config.fontScale > 1.15f) {
                val newConfig = android.content.res.Configuration(config).apply {
                    fontScale = 1.15f
                }
                val wrapped = newBase.createConfigurationContext(newConfig)
                super.attachBaseContext(wrapped)
                keyboardContext = wrapped
                return
            }
        }
        super.attachBaseContext(newBase)
        keyboardContext = newBase
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        voicePipeline = VoicePipeline(applicationContext, this)
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 75)
        } catch (_: Exception) {}
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) try {
            val filter = IntentFilter("com.voiceflow.ai.DEBUG_TEST_KEYBOARD")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(debugReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(debugReceiver, filter)
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        instance = null
        neonCoordinator?.stop()
        neonCoordinator?.clearDrawables()
        cancelAllLongPressCallbacks()
        stopContinuousBackspace()
        stopPulsingAnimation()
        dismissKeyPopup()
        voicePipeline?.destroy()
        voicePipeline = null
        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (_: Exception) {}
        try {
            unregisterReceiver(debugReceiver)
        } catch (_: Exception) {}
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val tStart = SystemClock.elapsedRealtime()
        val ctx = keyboardContext ?: this
        val isCompact = ctx.resources.configuration.screenWidthDp <= 375
        val sidePadDp = if (isCompact) 4 else 5

        val theme = KeyboardThemeConfig.load(ctx)
        currentTheme = theme
        if (neonCoordinator == null) {
            neonCoordinator = NeonAnimationCoordinator(applicationContext)
        }
        neonCoordinator?.clearDrawables()

        initKeyPopup(ctx)

        val root = FrameLayout(ctx).apply {
            setBackgroundColor(theme.spec.backgroundColor)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val bgImg = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0
            )
        }
        bgImageView = bgImg
        root.addView(bgImg)

        val backdrop = NeonBackdropView(ctx).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0
            )
        }
        neonBackdropView = backdrop
        neonCoordinator?.attachBackdrop(backdrop)
        root.addView(backdrop)

        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(dpToPx(sidePadDp), dpToPx(4), dpToPx(sidePadDp), dpToPx(6))
        }
        column.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val h = bottom - top
            if (h > 0) {
                if (backdrop.layoutParams.height != h) {
                    backdrop.layoutParams = backdrop.layoutParams.apply { height = h }
                }
                if (bgImg.layoutParams.height != h) {
                    bgImg.layoutParams = bgImg.layoutParams.apply { height = h }
                }
            }
        }

        // Apply navigation-bar insets to bottom padding
        ViewCompat.setOnApplyWindowInsetsListener(column) { view, windowInsets ->
            val navBars = windowInsets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val baseBottom = dpToPx(6)
            view.setPadding(
                dpToPx(sidePadDp),
                dpToPx(4),
                dpToPx(sidePadDp),
                baseBottom + navBars.bottom
            )
            windowInsets
        }

        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                ViewCompat.requestApplyInsets(column)
                applyNavBarTheme()
                currentTheme?.let { neonCoordinator?.syncForTheme(it, isVisible = true) }
            }
            override fun onViewDetachedFromWindow(v: View) {
                neonCoordinator?.stop()
                cancelAllLongPressCallbacks()
                stopContinuousBackspace()
                dismissKeyPopup()
            }
        })

        // 1. Top Toolbar (44dp): left [grid] [settings] [clipboard] [AI mode chip], right [MIC circular]
        val toolbar = createTopToolbarView(ctx)
        toolbarContainer = toolbar
        column.addView(toolbar)

        // 2. Expandable AI Mode Strip (hidden by default)
        val modeDrawer = createModeDrawerView(ctx).apply { visibility = View.GONE }
        modeDrawerScroll = modeDrawer
        column.addView(modeDrawer)

        // 3. Expandable Rewrite & Tools Bar (hidden by default)
        val rewriteBar = createRewriteBarView(ctx).apply { visibility = View.GONE }
        rewriteContainer = rewriteBar
        column.addView(rewriteBar)

        // 4. Emoji Search Header + Results Strip (hidden unless searching emojis)
        val searchHeader = createEmojiSearchHeader(ctx).apply { visibility = View.GONE }
        emojiSearchHeader = searchHeader
        column.addView(searchHeader)

        // 5. Keyboard Keys Wrapper (Number row + 3 QWERTY rows + Bottom row)
        val keysBody = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        keyboardBodyContainer = keysBody

        val numRow = createNumberRowView(ctx, isCompact)
        numberRowLayout = numRow
        keysBody.addView(numRow)

        val keysArea = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        keysAreaLayout = keysArea
        rebuildKeysArea(ctx, isCompact)
        keysBody.addView(keysArea)

        val bRow = createBottomRowView(ctx, isCompact)
        bottomRowLayout = bRow
        keysBody.addView(bRow)

        column.addView(keysBody)

        // 6. Lazy-loaded Emoji Panel container (hidden by default, created on demand)
        root.addView(column)
        mainColumn = column

        val lockPanel = createTrialExpiredLockView(ctx).apply {
            visibility = View.GONE
        }
        trialExpiredLockView = lockPanel
        root.addView(lockPanel)

        rootFrame = root

        applyThemeStyling(theme)
        updateModePillsUi()
        loadCustomPhotoAsyncIfNeeded(theme)
        lastBuiltLang = typingLang
        lastBuiltLayer = currentLayer
        lastBuiltShift = shiftState
        lastBuiltThemeSig = theme.signature
        neonCoordinator?.syncForTheme(theme, isVisible = true)

        val createMs = SystemClock.elapsedRealtime() - tStart
        Log.d(PERF_TAG, "onCreateInputView took ${createMs}ms")
        root.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                root.viewTreeObserver.removeOnPreDrawListener(this)
                val drawMs = SystemClock.elapsedRealtime() - tStart
                Log.i(PERF_TAG, "First keyboard draw ready in ${drawMs}ms")
                return true
            }
        })

        return root
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val tStart = SystemClock.elapsedRealtime()
        commitPhoneticBuffer()
        cancelAllLongPressCallbacks()

        // Close emoji panel / search on new input focus
        if (isEmojiPanelOpen || isEmojiSearchMode) {
            exitEmojiModes()
        }

        // Read preferences
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        typingLang = prefs.getString("flutter.vf_kb_typing_lang", "bn") ?: "bn"
        vibrateEnabled = prefs.getBoolean("flutter.vf_kb_vibrate", true)
        soundEnabled = prefs.getBoolean("flutter.vf_kb_sound", false)
        aiPolishEnabled = prefs.getBoolean("flutter.vf_kb_ai_polish", true)

        // Check theme changes (applies without restarting phone)
        val ctx = keyboardContext ?: this
        val freshTheme = KeyboardThemeConfig.load(ctx)
        val themeChanged = currentTheme?.signature != freshTheme.signature
        currentTheme = freshTheme

        // Remote free-trial schedule enforcement + background Hub refresh (6h throttle)
        FreeTrialManager.refreshAsyncIfStale(applicationContext, bgExecutor)
        val trialLocked = FreeTrialManager.isTrialLocked(applicationContext)
        val insideOwnApp = info.packageName == packageName
        if (trialLocked && !insideOwnApp) {
            neonCoordinator?.stop()
            bgImageView?.visibility = View.GONE
            neonBackdropView?.visibility = View.GONE
            mainColumn?.visibility = View.GONE
            trialExpiredLockView?.visibility = View.VISIBLE
            wasTrialLockedUi = true
            Log.d(PERF_TAG, "onStartInputView (trial locked) took ${SystemClock.elapsedRealtime() - tStart}ms")
            return
        } else {
            trialExpiredLockView?.visibility = View.GONE
            mainColumn?.visibility = View.VISIBLE
            if (wasTrialLockedUi && !themeChanged) {
                wasTrialLockedUi = false
                applyThemeStyling(freshTheme)
                loadCustomPhotoAsyncIfNeeded(freshTheme)
            } else {
                wasTrialLockedUi = false
            }
        }

        // Password / Latin field detection
        val inputClass = info.inputType and EditorInfo.TYPE_MASK_CLASS
        val variation = info.inputType and EditorInfo.TYPE_MASK_VARIATION
        isPasswordInput = (inputClass == EditorInfo.TYPE_CLASS_TEXT &&
                (variation == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD ||
                        variation == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                        variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                (inputClass == EditorInfo.TYPE_CLASS_NUMBER &&
                        variation == EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD)
        forceLatinInput = isPasswordInput ||
                inputClass == EditorInfo.TYPE_CLASS_NUMBER ||
                inputClass == EditorInfo.TYPE_CLASS_PHONE ||
                inputClass == EditorInfo.TYPE_CLASS_DATETIME ||
                (inputClass == EditorInfo.TYPE_CLASS_TEXT && (
                        variation == EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                        variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                        variation == EditorInfo.TYPE_TEXT_VARIATION_URI))

        if (isPasswordInput) {
            typingLang = "en"
        }

        // Auto-capitalization for English
        if (typingLang == "en" && !isPasswordInput) {
            checkAutoCapitalization()
        } else {
            shiftState = 0
        }

        currentLayer = 0
        currentImeAction = info.imeOptions and EditorInfo.IME_MASK_ACTION
        updateActionButtonUi()

        val isCompact = ctx.resources.configuration.screenWidthDp <= 375
        val layoutChanged = (lastBuiltLang != typingLang || lastBuiltLayer != currentLayer || lastBuiltShift != shiftState)

        if (layoutChanged || themeChanged) {
            neonCoordinator?.clearDrawables()
            updateNumberRow(ctx, isCompact)
            rebuildKeysArea(ctx, isCompact)
            lastBuiltLang = typingLang
            lastBuiltLayer = currentLayer
            lastBuiltShift = shiftState
            if (!themeChanged) {
                reregisterBottomRowDrawables()
            }
        }

        updateBottomRowUi()
        updateStatusUi()
        updateModePillsUi()

        if (themeChanged) {
            applyThemeStyling(freshTheme)
            loadCustomPhotoAsyncIfNeeded(freshTheme)
            applyNavBarTheme()
            lastBuiltThemeSig = freshTheme.signature
        }
        neonCoordinator?.syncForTheme(freshTheme, isVisible = true)

        if (!isPasswordInput) voicePipeline?.prewarm()
        Log.d(PERF_TAG, "onStartInputView took ${SystemClock.elapsedRealtime() - tStart}ms")
    }

    override fun onWindowShown() {
        super.onWindowShown()
        currentTheme?.let { neonCoordinator?.syncForTheme(it, isVisible = true) }
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        neonCoordinator?.stop()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        neonCoordinator?.stop()
        cancelAllLongPressCallbacks()
        stopContinuousBackspace()
        commitPhoneticBuffer()
        dismissKeyPopup()
        if (voicePipeline?.isListening == true) {
            voicePipeline?.stopVoiceInput()
        }
        stopPulsingAnimation()
    }

    private fun applyNavBarTheme() {
        val theme = currentTheme ?: return
        window?.window?.let { win ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                win.navigationBarColor = theme.spec.backgroundColor
                WindowCompat.getInsetsController(win, win.decorView).isAppearanceLightNavigationBars = theme.spec.isLight
            }
        }
    }

    // =========================================================================
    // THEME APPLICATION & ASYNC PHOTO LOADING
    // =========================================================================

    private fun applyThemeStyling(theme: ResolvedKeyboardTheme) {
        val spec = theme.spec
        val hasPhoto = theme.customPhotoPath != null

        rootFrame?.setBackgroundColor(spec.backgroundColor)
        if (!hasPhoto) {
            bgImageView?.setImageDrawable(null)
            bgImageView?.visibility = View.GONE
        }

        // Neon backdrop (Cyber Blue gradient, Glossy Jelly starry bg, or ঝিকিমিকি sparkles)
        val showBackdrop = theme.isNeon &&
                (spec.neonStyle == NeonStyle.CYBER_BLUE ||
                        spec.neonStyle == NeonStyle.GLOSSY_JELLY ||
                        theme.neonSparkleEnabled)
        neonBackdropView?.let { bd ->
            val colH = mainColumn?.height ?: 0
            if (colH > 0 && bd.layoutParams.height != colH) {
                bd.layoutParams = bd.layoutParams.apply { height = colH }
            }
            bd.style = if (spec.neonStyle == NeonStyle.RGB_GLOW_PHOTO) NeonStyle.NONE else spec.neonStyle
            bd.sparkleEnabled = theme.neonSparkleEnabled
            bd.visibility = if (showBackdrop) View.VISIBLE else View.GONE
        }

        // Toolbar icons
        gridIconView?.setColorFilter(spec.toolbarIconColor)
        settingsIconView?.setColorFilter(spec.toolbarIconColor)
        clipboardIconView?.setColorFilter(spec.toolbarIconColor)

        val btnPress = if (spec.isLight) Color.parseColor("#1A000000") else Color.parseColor("#24FFFFFF")
        gridMenuBtn?.background = KeyboardThemeConfig.createPillDrawable(Color.TRANSPARENT, btnPress, dpToPx(18).toFloat())
        settingsBtn?.background = KeyboardThemeConfig.createPillDrawable(Color.TRANSPARENT, btnPress, dpToPx(18).toFloat())
        clipboardBtn?.background = KeyboardThemeConfig.createPillDrawable(Color.TRANSPARENT, btnPress, dpToPx(18).toFloat())

        aiModeChipBtn?.let { chip ->
            val chipBg = if (theme.keyBorders) spec.specialKeyColor else Color.TRANSPARENT
            chip.background = KeyboardThemeConfig.createPillDrawable(
                chipBg,
                spec.specialKeyPressedColor,
                dpToPx(16).toFloat(),
                strokeColor = if (theme.keyBorders) spec.keyBorderColor else spec.accentColor,
                strokePx = dpToPx(1)
            )
            chip.setTextColor(spec.accentColor)
        }

        statusTextView?.setTextColor(spec.keyTextColor)
        undoButton?.let { btn ->
            btn.setTextColor(spec.accentColor)
            btn.background = GradientDrawable().apply {
                setColor(spec.specialKeyColor)
                cornerRadius = dpToPx(14).toFloat()
                setStroke(dpToPx(1), spec.accentColor)
            }
        }

        // Rewrite & theme shortcut chips
        for (chip in rewriteChipViews) {
            chip.setTextColor(spec.keyTextColor)
            chip.background = KeyboardThemeConfig.createPillDrawable(
                spec.specialKeyColor,
                spec.specialKeyPressedColor,
                dpToPx(14).toFloat(),
                strokeColor = spec.keyBorderColor,
                strokePx = dpToPx(1)
            )
        }
        themeShortcutChip?.let { chip ->
            chip.setTextColor(spec.accentColor)
            chip.background = KeyboardThemeConfig.createPillDrawable(
                spec.specialKeyColor,
                spec.specialKeyPressedColor,
                dpToPx(14).toFloat(),
                strokeColor = spec.accentColor,
                strokePx = dpToPx(1)
            )
        }

        // Mic circle
        updateMicDrawableForState(currentVoiceState)

        // Key popup
        keyPopupTextView?.let { tv ->
            tv.setTextColor(spec.popupTextColor)
            tv.background = GradientDrawable().apply {
                setColor(spec.popupBgColor)
                cornerRadius = dpToPx(10).toFloat()
                setStroke(dpToPx(1), spec.keyBorderColor)
            }
        }

        // Bottom row keys
        val radius = dpToPx(8).toFloat()
        val shadowPx = dpToPx(2)
        val borderPx = dpToPx(1)

        layerKeyView?.let { v ->
            v.background = createThemedKeyDrawable(theme, colFraction = 0.05f, rowIndex = 4, isSpecial = true, isAccent = false, isSpaceBar = false, radiusPx = radius, shadowPx = shadowPx, borderPx = borderPx, boundText = v)
            if (!theme.isNeon) { v.setTextColor(spec.specialKeyTextColor); v.setShadowLayer(0f, 0f, 0f, 0) }
        }
        langKeyView?.let { v ->
            v.background = createThemedKeyDrawable(theme, colFraction = 0.16f, rowIndex = 4, isSpecial = true, isAccent = false, isSpaceBar = false, radiusPx = radius, shadowPx = shadowPx, borderPx = borderPx, boundText = v)
            if (!theme.isNeon) { v.setTextColor(spec.specialKeyTextColor); v.setShadowLayer(0f, 0f, 0f, 0) }
        }
        commaKeyContainer?.background = createThemedKeyDrawable(theme, colFraction = 0.25f, rowIndex = 4, isSpecial = true, isAccent = false, isSpaceBar = false, radiusPx = radius, shadowPx = shadowPx, borderPx = borderPx, boundText = commaTextView, boundHint = hasantHintView)
        if (!theme.isNeon) {
            commaTextView?.setTextColor(spec.specialKeyTextColor)
            commaTextView?.setShadowLayer(0f, 0f, 0f, 0)
            hasantHintView?.setTextColor(spec.hintTextColor)
        }

        emojiKeyBtn?.background = createThemedKeyDrawable(theme, colFraction = 0.34f, rowIndex = 4, isSpecial = true, isAccent = false, isSpaceBar = false, radiusPx = radius, shadowPx = shadowPx, borderPx = borderPx, boundIcon = emojiKeyIconView)
        if (!theme.isNeon) { emojiKeyIconView?.setColorFilter(spec.specialKeyTextColor) }

        spaceBarView?.let { v ->
            v.background = createThemedKeyDrawable(theme, colFraction = 0.54f, rowIndex = 4, isSpecial = false, isAccent = false, isSpaceBar = true, radiusPx = radius, shadowPx = shadowPx, borderPx = borderPx, boundText = v)
            if (!theme.isNeon) {
                v.setShadowLayer(0f, 0f, 0f, 0)
                if (currentVoiceState != "recording") {
                    v.setTextColor(adjustAlpha(spec.keyTextColor, 0.72f))
                }
            }
        }

        periodKeyView?.let { v ->
            v.background = createThemedKeyDrawable(theme, colFraction = 0.78f, rowIndex = 4, isSpecial = true, isAccent = false, isSpaceBar = false, radiusPx = radius, shadowPx = shadowPx, borderPx = borderPx, boundText = v)
            if (!theme.isNeon) { v.setTextColor(spec.specialKeyTextColor); v.setShadowLayer(0f, 0f, 0f, 0) }
        }

        actionButton?.background = createThemedKeyDrawable(theme, colFraction = 0.94f, rowIndex = 4, isSpecial = false, isAccent = true, isSpaceBar = false, radiusPx = dpToPx(22).toFloat(), shadowPx = 0, borderPx = 0, boundText = actionButtonText, boundIcon = actionButtonIcon)
        if (!theme.isNeon) {
            actionButtonText?.setTextColor(Color.WHITE)
            actionButtonText?.setShadowLayer(0f, 0f, 0f, 0)
            actionButtonIcon?.setColorFilter(Color.WHITE)
        }

        updateModePillsUi()
        emojiPanelView?.applyTheme(theme)
    }

    private fun createThemedKeyDrawable(
        theme: ResolvedKeyboardTheme,
        colFraction: Float,
        rowIndex: Int,
        isSpecial: Boolean,
        isAccent: Boolean,
        isSpaceBar: Boolean,
        radiusPx: Float,
        shadowPx: Int,
        borderPx: Int,
        boundText: TextView? = null,
        boundHint: TextView? = null,
        boundIcon: ImageView? = null
    ): Drawable {
        if (!theme.isNeon) {
            return KeyboardThemeConfig.createKeyDrawable(
                theme = theme,
                isSpecial = isSpecial,
                isAccent = isAccent,
                isSpaceBar = isSpaceBar,
                radiusPx = radiusPx,
                shadowPx = shadowPx,
                borderPx = borderPx
            )
        }
        val neonDrawable = NeonKeyDrawable(
            style = theme.spec.neonStyle,
            colFraction = colFraction,
            rowIndex = rowIndex,
            isSpecial = isSpecial,
            isAccent = isAccent,
            radiusPx = radiusPx,
            borderWidthPx = dpToPx(2).toFloat(),
            glowMaxPx = dpToPx(6).toFloat(),
            glowIntensity = theme.neonGlowIntensity,
            textGlowRadiusPx = dpToPx(4).toFloat()
        ).apply {
            this.boundTextView = boundText
            this.boundHintView = boundHint
            this.boundIconView = boundIcon
            syncBoundViewsNow()
        }
        neonCoordinator?.registerDrawable(neonDrawable)
        return neonDrawable
    }

    private fun triggerTapGlowIfNeon(view: View) {
        val bg = view.background as? NeonKeyDrawable ?: return
        neonCoordinator?.triggerTapGlow(bg, currentTheme?.neonTapGlowEnabled == true)
    }

    private fun reregisterBottomRowDrawables() {
        val views = listOf(
            layerKeyView,
            langKeyView,
            commaKeyContainer,
            emojiKeyBtn,
            spaceBarView,
            periodKeyView,
            actionButton
        )
        for (v in views) {
            (v?.background as? NeonKeyDrawable)?.let { neonCoordinator?.registerDrawable(it) }
        }
    }

    private fun loadCustomPhotoAsyncIfNeeded(theme: ResolvedKeyboardTheme) {
        val path = theme.customPhotoPath
        if (path == null) {
            cachedPhotoPath = null
            cachedPhotoVersion = -1L
            cachedPhotoDrawable = null
            bgImageView?.setImageDrawable(null)
            bgImageView?.visibility = View.GONE
            return
        }

        if (cachedPhotoPath == path && cachedPhotoVersion == theme.customPhotoVersion && cachedPhotoDrawable != null) {
            bgImageView?.setImageDrawable(cachedPhotoDrawable)
            bgImageView?.visibility = View.VISIBLE
            return
        }

        val targetVersion = theme.customPhotoVersion
        bgExecutor.execute {
            val drawable = KeyboardThemeConfig.decodePhotoBackground(applicationContext, path)
            mainHandler.post {
                if (currentTheme?.customPhotoPath == path && currentTheme?.customPhotoVersion == targetVersion) {
                    cachedPhotoPath = path
                    cachedPhotoVersion = targetVersion
                    cachedPhotoDrawable = drawable
                    if (drawable != null) {
                        bgImageView?.setImageDrawable(drawable)
                        bgImageView?.visibility = View.VISIBLE
                    } else {
                        bgImageView?.visibility = View.GONE
                    }
                }
            }
        }
    }

    // =========================================================================
    // POPUP PREVIEW
    // =========================================================================

    private fun initKeyPopup(ctx: Context) {
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        keyPopupTextView = TextView(ctx).apply {
            setTextColor(theme.spec.popupTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(theme.spec.popupBgColor)
                cornerRadius = dpToPx(10).toFloat()
                setStroke(dpToPx(1), theme.spec.keyBorderColor)
            }
            val pad = dpToPx(6)
            setPadding(pad, pad, pad, pad)
        }
        keyPopup = PopupWindow(
            keyPopupTextView,
            dpToPx(48),
            dpToPx(56)
        ).apply {
            isClippingEnabled = false
            elevation = dpToPx(8).toFloat()
        }
    }

    private fun showKeyPopup(anchor: View, text: String, isHintPreview: Boolean = false) {
        if (isPasswordInput) return
        val theme = currentTheme
        try {
            keyPopupTextView?.let { tv ->
                tv.text = text
                if (theme != null) {
                    if (isHintPreview) {
                        tv.setTextColor(Color.WHITE)
                        tv.background = GradientDrawable().apply {
                            setColor(theme.spec.accentColor)
                            cornerRadius = dpToPx(10).toFloat()
                        }
                    } else {
                        tv.setTextColor(theme.spec.popupTextColor)
                        tv.background = GradientDrawable().apply {
                            setColor(theme.spec.popupBgColor)
                            cornerRadius = dpToPx(10).toFloat()
                            setStroke(dpToPx(1), theme.spec.keyBorderColor)
                        }
                    }
                }
            }
            val loc = IntArray(2)
            anchor.getLocationOnScreen(loc)
            val screenW = (keyboardContext ?: this).resources.displayMetrics.widthPixels
            val popW = dpToPx(48)
            val popH = dpToPx(56)
            val popupX = (loc[0] + (anchor.width - popW) / 2).coerceIn(dpToPx(4), screenW - popW - dpToPx(4))
            val popupY = loc[1] - popH - dpToPx(4)
            if (keyPopup?.isShowing == true) {
                keyPopup?.update(popupX, popupY, popW, popH)
            } else {
                keyPopup?.showAtLocation(anchor, Gravity.NO_GRAVITY, popupX, popupY)
            }
        } catch (_: Exception) {}
    }

    private fun dismissKeyPopup() {
        try {
            if (keyPopup?.isShowing == true) {
                keyPopup?.dismiss()
            }
        } catch (_: Exception) {}
    }

    // =========================================================================
    // TOP TOOLBAR & DRAWERS (GBOARD-STYLE)
    // =========================================================================

    private fun createTopToolbarView(ctx: Context): FrameLayout {
        val toolbar = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(44)
            ).apply {
                bottomMargin = dpToPx(2)
            }
        }

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Left area holds either [iconsGroup] or [statusOverlayGroup]
        val leftContainer = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = dpToPx(6)
            }
        }

        // 1. Default Toolbar Icons: [menu grid] [settings] [clipboard] [AI mode chip]
        val iconsGroup = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val gBtn = createToolbarIconButton(ctx, R.drawable.ic_apps_grid, "কুইক মেনু") {
            toggleRewriteMenu()
        }
        gridMenuBtn = gBtn.first
        gridIconView = gBtn.second
        iconsGroup.addView(gBtn.first)

        val sBtn = createToolbarIconButton(ctx, R.drawable.ic_settings, "Talk2Type সেটিংস খুলুন") {
            openAppHome()
        }
        settingsBtn = sBtn.first
        settingsIconView = sBtn.second
        iconsGroup.addView(sBtn.first)

        val cBtn = createToolbarIconButton(ctx, R.drawable.ic_content_paste, "ক্লিপবোর্ড থেকে পেস্ট করুন") {
            pasteFromClipboard()
        }
        clipboardBtn = cBtn.first
        clipboardIconView = cBtn.second
        iconsGroup.addView(cBtn.first)

        val modeChip = TextView(ctx).apply {
            text = "✨ ${modeLabels[selectedMode] ?: "বাংলা"}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dpToPx(10), 0, dpToPx(10), 0)
            contentDescription = "AI মোড নির্বাচন করুন"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dpToPx(30)
            ).apply {
                marginStart = dpToPx(4)
            }
            setOnClickListener {
                playKeyFeedback()
                toggleModeDrawer()
            }
        }
        aiModeChipBtn = modeChip
        iconsGroup.addView(modeChip)

        toolbarIconsGroup = iconsGroup
        leftContainer.addView(iconsGroup)

        // 2. Active Status / Phonetic / Undo Overlay
        val statusOverlay = FrameLayout(ctx).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        statusTextView = TextView(ctx).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.START
            setPadding(dpToPx(10), 0, dpToPx(8), 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        statusOverlay.addView(statusTextView)

        undoButton = TextView(ctx).apply {
            text = "ফেরত আনুন (৫ সে)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dpToPx(12), 0, dpToPx(12), 0)
            val undoIcon = ContextCompat.getDrawable(ctx, R.drawable.ic_undo)?.mutate()
            undoIcon?.setBounds(0, 0, dpToPx(14), dpToPx(14))
            setCompoundDrawables(undoIcon, null, null, null)
            compoundDrawablePadding = dpToPx(4)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dpToPx(32),
                Gravity.CENTER_VERTICAL or Gravity.START
            ).apply {
                marginStart = dpToPx(6)
            }
            setOnClickListener {
                playKeyFeedback()
                performUndo()
            }
        }
        statusOverlay.addView(undoButton)

        statusOverlayGroup = statusOverlay
        leftContainer.addView(statusOverlay)
        row.addView(leftContainer)

        // Right: Circular MIC button (38dp inside 42dp pulse ring container)
        val mContainer = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dpToPx(42), dpToPx(42)).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginEnd = dpToPx(2)
            }
        }
        micContainer = mContainer

        pulseRingView = View(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(dpToPx(42), dpToPx(42), Gravity.CENTER)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dpToPx(2), Color.parseColor("#FF0A7A"))
            }
            alpha = 0f
        }
        mContainer.addView(pulseRingView)

        micBgDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#FF0A7A"))
        }

        val mBtn = FrameLayout(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(dpToPx(36), dpToPx(36), Gravity.CENTER)
            background = micBgDrawable
            contentDescription = "কথা বলতে চাপুন"

            val icon = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_mic_white)
                layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
            }
            micIconView = icon
            addView(icon)

            setOnClickListener {
                playKeyFeedback()
                onMicButtonClicked()
            }
        }
        micButton = mBtn
        mContainer.addView(mBtn)
        row.addView(mContainer)

        toolbar.addView(row)
        return toolbar
    }

    private fun createToolbarIconButton(
        ctx: Context,
        iconRes: Int,
        desc: String,
        onClick: () -> Unit
    ): Pair<FrameLayout, ImageView> {
        val btn = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dpToPx(36), dpToPx(36)).apply {
                marginEnd = dpToPx(2)
            }
            contentDescription = desc
            setOnClickListener {
                playKeyFeedback()
                onClick()
            }
        }
        val iv = ImageView(ctx).apply {
            setImageResource(iconRes)
            layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
        }
        btn.addView(iv)
        return btn to iv
    }

    private fun createModeDrawerView(ctx: Context): HorizontalScrollView {
        val scroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(38)
            ).apply {
                bottomMargin = dpToPx(3)
            }
        }

        val pillsLayout = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val modes = listOf(
            Triple("sundor", "বাংলা", false),
            Triple("formal", "অফিস", true),
            Triple("support", "সাপোর্ট", true),
            Triple("casual", "আড্ডা", true),
            Triple("english", "EN", true)
        )

        for ((key, label, isProOnly) in modes) {
            val pill = TextView(ctx).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                contentDescription = "$label মোড"
                setPadding(dpToPx(12), 0, dpToPx(12), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpToPx(30)
                ).apply {
                    marginEnd = dpToPx(6)
                }
                setOnClickListener {
                    playKeyFeedback()
                    onModePillClicked(key, isProOnly)
                    modeDrawerScroll?.visibility = View.GONE
                }
            }
            modePillViews[key] = pill
            pillsLayout.addView(pill)
        }

        scroll.addView(pillsLayout)
        return scroll
    }

    private fun createRewriteBarView(ctx: Context): HorizontalScrollView {
        rewriteChipViews.clear()
        val scroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(38)
            ).apply {
                bottomMargin = dpToPx(3)
            }
        }

        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Theme shortcut chip
        val themeBtn = TextView(ctx).apply {
            text = "🎨 থিম"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dpToPx(11), 0, dpToPx(11), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(30)
            ).apply {
                marginEnd = dpToPx(6)
            }
            setOnClickListener {
                playKeyFeedback()
                rewriteContainer?.visibility = View.GONE
                openThemeScreen()
            }
        }
        themeShortcutChip = themeBtn
        bar.addView(themeBtn)

        val options = listOf(
            Pair("✨ সুন্দর করো", "sundor"),
            Pair("ইংরেজি করো", "english"),
            Pair("ছোট করো", "shorten"),
            Pair("অফিসিয়াল করো", "formal"),
            Pair("কাস্টমার রিপ্লাই", "support")
        )

        for ((name, optMode) in options) {
            val btn = TextView(ctx).apply {
                text = name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dpToPx(10), 0, dpToPx(10), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpToPx(30)
                ).apply {
                    marginEnd = dpToPx(6)
                }
                setOnClickListener {
                    playKeyFeedback()
                    applyTextRewrite(optMode)
                }
            }
            rewriteChipViews.add(btn)
            bar.addView(btn)
        }

        scroll.addView(bar)
        return scroll
    }

    // =========================================================================
    // EMOJI SEARCH HEADER (INLINE SEARCH USING QWERTY KEYS)
    // =========================================================================

    private fun createEmojiSearchHeader(ctx: Context): LinearLayout {
        val wrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(40)
            ).apply {
                bottomMargin = dpToPx(4)
            }
        }

        val backBtn = TextView(ctx).apply {
            text = "←"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(dpToPx(36), dpToPx(34)).apply {
                marginEnd = dpToPx(6)
            }
            setOnClickListener {
                playKeyFeedback()
                exitEmojiSearchToPanel()
            }
        }
        bar.addView(backBtn)

        val queryTv = TextView(ctx).apply {
            text = "ইমোজি খুঁজুন (হাসি, love...)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(dpToPx(10), 0, dpToPx(10), 0)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FFFFFF"))
                cornerRadius = dpToPx(18).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(34), 1f)
        }
        emojiSearchQueryTv = queryTv
        bar.addView(queryTv)

        val clearBtn = TextView(ctx).apply {
            text = "✕"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(dpToPx(32), dpToPx(34))
            setOnClickListener {
                playKeyFeedback()
                emojiSearchBuffer.clear()
                updateEmojiSearchResults()
            }
        }
        bar.addView(clearBtn)

        wrapper.addView(bar)
        return wrapper
    }

    // =========================================================================
    // ROW BUILDERS
    // =========================================================================

    private fun createNumberRowView(ctx: Context, isCompact: Boolean): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val rowHeight = if (isCompact) 38 else 42
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(rowHeight)
            ).apply {
                bottomMargin = dpToPx(if (isCompact) 4 else 5)
            }
        }
        populateNumberRow(row, ctx, isCompact)
        return row
    }

    private fun updateNumberRow(ctx: Context, isCompact: Boolean) {
        numberRowLayout?.let { row ->
            row.removeAllViews()
            populateNumberRow(row, ctx, isCompact)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun populateNumberRow(row: LinearLayout, ctx: Context, isCompact: Boolean) {
        val isBangla = (typingLang == "bn")
        val displayDigits = if (isBangla) banglaDigits else englishDigits
        val altDigits = if (isBangla) englishDigits else banglaDigits
        val gapDp = if (isCompact) 4 else 5
        val keyHeight = if (isCompact) 36 else 40
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)

        for (i in displayDigits.indices) {
            val mainChar = displayDigits[i]
            val altChar = altDigits[i]

            val root = FrameLayout(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyHeight), 1f).apply {
                    if (i < displayDigits.size - 1) marginEnd = dpToPx(gapDp)
                }
            }

            val mainTv = TextView(ctx).apply {
                text = mainChar
                setTextColor(theme.spec.keyTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                typeface = Typeface.DEFAULT
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            root.addView(mainTv)

            val hintTv = TextView(ctx).apply {
                text = altChar
                setTextColor(theme.spec.hintTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.TOP or Gravity.END
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = dpToPx(2)
                    rightMargin = dpToPx(3)
                }
            }
            root.addView(hintTv)

            root.background = createThemedKeyDrawable(
                theme = theme,
                colFraction = i / 9f,
                rowIndex = 0,
                isSpecial = false,
                isAccent = false,
                isSpaceBar = false,
                radiusPx = dpToPx(8).toFloat(),
                shadowPx = dpToPx(2),
                borderPx = dpToPx(1),
                boundText = mainTv,
                boundHint = hintTv
            )

            attachKeyTouchListener(
                target = root,
                primaryChar = mainChar,
                longPressChar = altChar,
                commitPrimaryImmediately = false
            )

            row.addView(root)
        }
    }

    private fun rebuildKeysArea(ctx: Context, isCompact: Boolean) {
        val area = keysAreaLayout ?: return
        area.removeAllViews()

        val keyH = if (isCompact) 44 else 48
        val gapDp = if (isCompact) 4 else 5

        when (currentLayer) {
            0 -> buildQwertyLayer(area, ctx, keyH, gapDp)
            1 -> buildSymbolsLayer1(area, ctx, keyH, gapDp)
            2 -> buildSymbolsLayer2(area, ctx, keyH, gapDp)
        }
    }

    private fun buildQwertyLayer(
        area: LinearLayout,
        ctx: Context,
        keyH: Int,
        gapDp: Int
    ) {
        val isUpper = (shiftState > 0)
        val isBangla = (typingLang == "bn")
        val row1Hints = if (isBangla) banglaDigits else englishDigits
        val row2Hints = listOf("@", "#", "&", "*", "+", "!", "?", "(", ")")
        val row3Hints = listOf("\"", "'", ":", ";", "/", ",", ".")

        // Row 1: q w e r t y u i o p (10 keys)
        val r1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }
        for (i in qwertyRow1.indices) {
            val raw = qwertyRow1[i]
            val charStr = if (isUpper) raw.uppercase() else raw
            val hint = row1Hints.getOrNull(i)
            r1.addView(createLetterKeyWithHint(ctx, charStr, hint, 1f, keyH, i < qwertyRow1.size - 1, gapDp, colFraction = i / 9f, rowIndex = 1))
        }
        area.addView(r1)

        // Row 2: a s d f g h j k l (9 keys, Gboard 0.5f side spacers)
        val r2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }
        r2.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyH), 0.5f)
        })
        for (i in qwertyRow2.indices) {
            val raw = qwertyRow2[i]
            val charStr = if (isUpper) raw.uppercase() else raw
            val hint = row2Hints.getOrNull(i)
            r2.addView(createLetterKeyWithHint(ctx, charStr, hint, 1f, keyH, i < qwertyRow2.size - 1, gapDp, colFraction = (i + 0.5f) / 9f, rowIndex = 2))
        }
        r2.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyH), 0.5f).apply {
                marginStart = dpToPx(gapDp)
            }
        })
        area.addView(r2)

        // Row 3: Shift (1.5) | z x c v b n m (7 keys) | Backspace (1.5)
        val r3 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }

        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        val shiftContainer = FrameLayout(ctx).apply {
            contentDescription = "শিফট"
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyH), 1.5f).apply {
                marginEnd = dpToPx(gapDp)
            }
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                handleShiftClick()
            }
        }
        val shiftIv = ImageView(ctx).apply {
            val iconRes = when (shiftState) {
                2 -> R.drawable.ic_caps_lock
                1 -> R.drawable.ic_shift_filled
                else -> R.drawable.ic_shift
            }
            setImageResource(iconRes)
            setColorFilter(if (shiftState > 0) Color.WHITE else theme.spec.specialKeyTextColor)
            layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
        }
        shiftContainer.addView(shiftIv)
        shiftContainer.background = createThemedKeyDrawable(
            theme = theme,
            colFraction = 0.05f,
            rowIndex = 3,
            isSpecial = shiftState == 0,
            isAccent = shiftState > 0,
            isSpaceBar = false,
            radiusPx = dpToPx(8).toFloat(),
            shadowPx = dpToPx(2),
            borderPx = dpToPx(1),
            boundIcon = shiftIv
        )
        shiftKeyView = shiftContainer
        shiftIconView = shiftIv
        r3.addView(shiftContainer)

        for (i in qwertyRow3.indices) {
            val raw = qwertyRow3[i]
            val charStr = if (isUpper) raw.uppercase() else raw
            val hint = row3Hints.getOrNull(i)
            r3.addView(createLetterKeyWithHint(ctx, charStr, hint, 1f, keyH, true, gapDp, colFraction = (i + 1.5f) / 9f, rowIndex = 3))
        }

        r3.addView(createBackspaceKey(ctx, keyH, 1.5f, rowIndex = 3))
        area.addView(r3)
    }

    private fun buildSymbolsLayer1(
        area: LinearLayout,
        ctx: Context,
        keyH: Int,
        gapDp: Int
    ) {
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        val r1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }
        for (i in sym1Row1.indices) {
            r1.addView(createSymbolKey(ctx, sym1Row1[i], 1f, keyH, i < sym1Row1.size - 1, gapDp, colFraction = i / 9f, rowIndex = 1))
        }
        area.addView(r1)

        val r2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }
        r2.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyH), 1.0f)
        })
        for (i in sym1Row2.indices) {
            r2.addView(createSymbolKey(ctx, sym1Row2[i], 1f, keyH, i < sym1Row2.size - 1, gapDp, colFraction = (i + 1f) / 9f, rowIndex = 2))
        }
        r2.addView(View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyH), 1.0f).apply {
                marginStart = dpToPx(gapDp)
            }
        })
        area.addView(r2)

        val r3 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }

        val toLayer2Key = TextView(ctx).apply {
            text = "=\\<"
            setTextColor(theme.spec.specialKeyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = "আরও চিহ্ন"
            background = createThemedKeyDrawable(theme, colFraction = 0.05f, rowIndex = 3, isSpecial = true, isAccent = false, isSpaceBar = false, radiusPx = dpToPx(8).toFloat(), shadowPx = dpToPx(2), borderPx = dpToPx(1), boundText = this)
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyH), 1.5f).apply {
                marginEnd = dpToPx(gapDp)
            }
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                switchLayer(2)
            }
        }
        r3.addView(toLayer2Key)

        val symList = listOf("~", "\\", "<", ">", "{", "}", "%")
        for (i in symList.indices) {
            r3.addView(createSymbolKey(ctx, symList[i], 1f, keyH, true, gapDp, colFraction = (i + 1.5f) / 9f, rowIndex = 3))
        }

        r3.addView(createBackspaceKey(ctx, keyH, 1.5f, rowIndex = 3))
        area.addView(r3)
    }

    private fun buildSymbolsLayer2(
        area: LinearLayout,
        ctx: Context,
        keyH: Int,
        gapDp: Int
    ) {
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        val r1 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }
        for (i in sym2Row1.indices) {
            r1.addView(createSymbolKey(ctx, sym2Row1[i], 1f, keyH, i < sym2Row1.size - 1, gapDp, colFraction = i / 9f, rowIndex = 1))
        }
        area.addView(r1)

        val r2 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }
        for (i in sym2Row2.indices) {
            r2.addView(createSymbolKey(ctx, sym2Row2[i], 1f, keyH, i < sym2Row2.size - 1, gapDp, colFraction = i / 9f, rowIndex = 2))
        }
        area.addView(r2)

        val r3 = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(keyH)
            ).apply { bottomMargin = dpToPx(gapDp + 2) }
        }

        val toLayer1Key = TextView(ctx).apply {
            text = "?123"
            setTextColor(theme.spec.specialKeyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = "আগের চিহ্ন"
            background = createThemedKeyDrawable(theme, colFraction = 0.05f, rowIndex = 3, isSpecial = true, isAccent = false, isSpaceBar = false, radiusPx = dpToPx(8).toFloat(), shadowPx = dpToPx(2), borderPx = dpToPx(1), boundText = this)
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(keyH), 1.5f).apply {
                marginEnd = dpToPx(gapDp)
            }
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                switchLayer(1)
            }
        }
        r3.addView(toLayer1Key)

        for (i in sym2Row3.indices) {
            r3.addView(createSymbolKey(ctx, sym2Row3[i], 1f, keyH, true, gapDp, colFraction = (i + 1.5f) / 9f, rowIndex = 3))
        }

        r3.addView(createBackspaceKey(ctx, keyH, 1.5f, rowIndex = 3))
        area.addView(r3)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createLetterKeyWithHint(
        ctx: Context,
        charStr: String,
        hintStr: String?,
        weight: Float,
        heightDp: Int,
        hasMarginEnd: Boolean,
        gapDp: Int,
        colFraction: Float = 0.5f,
        rowIndex: Int = 1
    ): View {
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        val root = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(heightDp), weight).apply {
                if (hasMarginEnd) marginEnd = dpToPx(gapDp)
            }
        }

        val mainTv = TextView(ctx).apply {
            text = charStr
            setTextColor(theme.spec.keyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = Typeface.DEFAULT
            gravity = Gravity.CENTER
            setPadding(0, dpToPx(2), 0, 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(mainTv)

        var hintTv: TextView? = null
        if (!hintStr.isNullOrEmpty()) {
            val hTv = TextView(ctx).apply {
                text = hintStr
                setTextColor(theme.spec.hintTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.TOP or Gravity.END
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = dpToPx(2)
                    rightMargin = dpToPx(3)
                }
            }
            hintTv = hTv
            root.addView(hTv)
        }

        root.background = createThemedKeyDrawable(
            theme = theme,
            colFraction = colFraction,
            rowIndex = rowIndex,
            isSpecial = false,
            isAccent = false,
            isSpaceBar = false,
            radiusPx = dpToPx(8).toFloat(),
            shadowPx = dpToPx(2),
            borderPx = dpToPx(1),
            boundText = mainTv,
            boundHint = hintTv
        )

        attachKeyTouchListener(
            target = root,
            primaryChar = charStr,
            longPressChar = hintStr,
            commitPrimaryImmediately = false
        )

        return root
    }

    /**
     * Unified touch handler with touch-token guard and 450ms long-press threshold
     * so rapid or lingering taps never trigger stray hint digits.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun attachKeyTouchListener(
        target: View,
        primaryChar: String,
        longPressChar: String?,
        commitPrimaryImmediately: Boolean,
        commitPrimaryOverride: String? = null
    ) {
        var touchToken = 0
        var isLongPressFired = false
        var downX = 0f
        var downY = 0f
        var currentRunnable: Runnable? = null

        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchToken++
                    val expectedToken = touchToken
                    isLongPressFired = false
                    downX = event.rawX
                    downY = event.rawY
                    showKeyPopup(v, primaryChar, isHintPreview = false)
                    v.isPressed = true
                    triggerTapGlowIfNeon(v)

                    if (!longPressChar.isNullOrEmpty()) {
                        val lpDelay = maxOf(LONG_PRESS_DELAY_MS, ViewConfiguration.getLongPressTimeout().toLong())
                        val r = object : Runnable {
                            override fun run() {
                                activeLongPressRunnables.remove(this)
                                if (touchToken != expectedToken || !v.isPressed) return
                                isLongPressFired = true
                                vibrate(12)
                                showKeyPopup(v, longPressChar, isHintPreview = true)
                            }
                        }
                        currentRunnable = r
                        activeLongPressRunnables.add(r)
                        mainHandler.postDelayed(r, lpDelay)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = kotlin.math.abs(event.rawX - downX)
                    val dy = kotlin.math.abs(event.rawY - downY)
                    if (dx > dpToPx(12) || dy > dpToPx(12)) {
                        touchToken++
                        currentRunnable?.let {
                            mainHandler.removeCallbacks(it)
                            activeLongPressRunnables.remove(it)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    touchToken++
                    currentRunnable?.let {
                        mainHandler.removeCallbacks(it)
                        activeLongPressRunnables.remove(it)
                    }
                    dismissKeyPopup()
                    v.isPressed = false
                    if (isLongPressFired && !longPressChar.isNullOrEmpty()) {
                        handleCharacterInput(longPressChar)
                    } else if (!commitPrimaryImmediately) {
                        playKeyFeedback()
                        handleCharacterInput(commitPrimaryOverride ?: primaryChar)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    touchToken++
                    currentRunnable?.let {
                        mainHandler.removeCallbacks(it)
                        activeLongPressRunnables.remove(it)
                    }
                    dismissKeyPopup()
                    v.isPressed = false
                }
            }
            true
        }
    }

    private fun cancelAllLongPressCallbacks() {
        for (r in activeLongPressRunnables.toList()) {
            mainHandler.removeCallbacks(r)
        }
        activeLongPressRunnables.clear()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createSymbolKey(
        ctx: Context,
        charStr: String,
        weight: Float,
        heightDp: Int,
        hasMarginEnd: Boolean,
        gapDp: Int,
        colFraction: Float = 0.5f,
        rowIndex: Int = 1
    ): View {
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        return TextView(ctx).apply {
            text = charStr
            setTextColor(theme.spec.keyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT
            gravity = Gravity.CENTER
            background = createThemedKeyDrawable(
                theme = theme,
                colFraction = colFraction,
                rowIndex = rowIndex,
                isSpecial = false,
                isAccent = false,
                isSpaceBar = false,
                radiusPx = dpToPx(8).toFloat(),
                shadowPx = dpToPx(2),
                borderPx = dpToPx(1),
                boundText = this
            )
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(heightDp), weight).apply {
                if (hasMarginEnd) marginEnd = dpToPx(gapDp)
            }

            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        showKeyPopup(v, charStr, isHintPreview = false)
                        v.isPressed = true
                        triggerTapGlowIfNeon(v)
                    }
                    MotionEvent.ACTION_UP -> {
                        dismissKeyPopup()
                        playKeyFeedback()
                        handleCharacterInput(charStr)
                        v.isPressed = false
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        dismissKeyPopup()
                        v.isPressed = false
                    }
                }
                true
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createBackspaceKey(ctx: Context, heightDp: Int, weight: Float, rowIndex: Int = 3): View {
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        return FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(heightDp), weight)
            contentDescription = "মুছুন"

            val icon = ImageView(ctx).apply {
                setImageResource(R.drawable.ic_backspace)
                setColorFilter(theme.spec.specialKeyTextColor)
                layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
            }
            addView(icon)

            background = createThemedKeyDrawable(
                theme = theme,
                colFraction = 0.94f,
                rowIndex = rowIndex,
                isSpecial = true,
                isAccent = false,
                isSpaceBar = false,
                radiusPx = dpToPx(8).toFloat(),
                shadowPx = dpToPx(2),
                borderPx = dpToPx(1),
                boundIcon = icon
            )

            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        triggerTapGlowIfNeon(this)
                        playKeyFeedback()
                        handleBackspace()
                        startContinuousBackspace()
                        isPressed = true
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        stopContinuousBackspace()
                        isPressed = false
                        true
                    }
                    else -> false
                }
            }
        }
    }

    /**
     * Bottom row: [?123] [বাং/EN] [,] [emoji] [SPACE wide] [.] [ENTER accent pill]
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun createBottomRowView(ctx: Context, isCompact: Boolean): LinearLayout {
        val rowH = if (isCompact) 44 else 48
        val gapDp = if (isCompact) 4 else 5
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        val radius = dpToPx(8).toFloat()

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(rowH)
            )
        }

        // 1. ?123 / ABC Layer Key
        val layerKey = TextView(ctx).apply {
            text = if (currentLayer == 0) "?123" else "ABC"
            setTextColor(theme.spec.specialKeyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, dpToPx(2), dpToPx(1))
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(rowH - 2), 1.15f).apply {
                marginEnd = dpToPx(gapDp)
            }
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                if (currentLayer == 0) switchLayer(1) else switchLayer(0)
            }
        }
        layerKeyView = layerKey
        row.addView(layerKey)

        // 2. বাং/EN Language Key (long press = IME picker)
        val langKey = TextView(ctx).apply {
            text = if (typingLang == "bn") "বাং" else "EN"
            setTextColor(theme.spec.specialKeyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = "টাইপিং ভাষা পরিবর্তন করুন"
            background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, dpToPx(2), dpToPx(1))
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(rowH - 2), 1.0f).apply {
                marginEnd = dpToPx(gapDp)
            }
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                toggleTypingLanguage()
            }
            setOnLongClickListener {
                playKeyFeedback()
                showImePicker()
                true
            }
        }
        langKeyView = langKey
        row.addView(langKey)

        // 3. Comma Key (,) with Hasant (্) hint & long-press '+'
        val commaContainer = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(rowH - 2), 0.85f).apply {
                marginEnd = dpToPx(gapDp)
            }
            background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, dpToPx(2), dpToPx(1))
            contentDescription = "কমা ও হসন্ত"
        }
        val commaTv = TextView(ctx).apply {
            text = ","
            setTextColor(theme.spec.specialKeyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        commaTextView = commaTv
        commaContainer.addView(commaTv)

        val hasantHintTv = TextView(ctx).apply {
            text = "্"
            setTextColor(theme.spec.hintTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.TOP or Gravity.END
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dpToPx(2)
                rightMargin = dpToPx(3)
            }
        }
        hasantHintView = hasantHintTv
        commaContainer.addView(hasantHintTv)

        attachKeyTouchListener(
            target = commaContainer,
            primaryChar = ",",
            longPressChar = "+",
            commitPrimaryImmediately = false,
            commitPrimaryOverride = ", "
        )
        commaKeyContainer = commaContainer
        row.addView(commaContainer)

        // 4. Emoji Key (opens Emoji / Fun / Emoticon panel)
        val eBtn = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(rowH - 2), 0.95f).apply {
                marginEnd = dpToPx(gapDp)
            }
            background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, dpToPx(2), dpToPx(1))
            contentDescription = "ইমোজি প্যানেল খুলুন"
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                openEmojiPanel()
            }
        }
        val eIv = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_emoji)
            setColorFilter(theme.spec.specialKeyTextColor)
            layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
        }
        eBtn.addView(eIv)
        emojiKeyBtn = eBtn
        emojiKeyIconView = eIv
        row.addView(eBtn)

        // 5. Space Bar ("Ayyzan" idle, "● শুনছি…" listening, swipe or long-press switches EN/BN)
        val spaceBtn = TextView(ctx).apply {
            text = "Ayyzan"
            setTextColor(adjustAlpha(theme.spec.keyTextColor, 0.72f))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            contentDescription = "স্পেস"
            background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = false, isAccent = false, isSpaceBar = true, radius, dpToPx(2), dpToPx(1))
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(rowH - 2), 3.6f).apply {
                marginEnd = dpToPx(gapDp)
            }

            var startX = 0f
            var isSwipe = false
            var isLongPress = false
            var spaceToken = 0
            var spaceLpRunnable: Runnable? = null

            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        spaceToken++
                        val expectedToken = spaceToken
                        startX = event.rawX
                        isSwipe = false
                        isLongPress = false
                        v.isPressed = true
                        triggerTapGlowIfNeon(v)

                        val r = object : Runnable {
                            override fun run() {
                                activeLongPressRunnables.remove(this)
                                if (spaceToken != expectedToken || !v.isPressed || isSwipe) return
                                isLongPress = true
                                playKeyFeedback()
                                toggleTypingLanguage()
                            }
                        }
                        spaceLpRunnable = r
                        activeLongPressRunnables.add(r)
                        mainHandler.postDelayed(r, 500L)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - startX
                        if (kotlin.math.abs(dx) > dpToPx(35)) {
                            isSwipe = true
                            spaceToken++
                            spaceLpRunnable?.let {
                                mainHandler.removeCallbacks(it)
                                activeLongPressRunnables.remove(it)
                            }
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        spaceToken++
                        spaceLpRunnable?.let {
                            mainHandler.removeCallbacks(it)
                            activeLongPressRunnables.remove(it)
                        }
                        v.isPressed = false
                        val dx = event.rawX - startX
                        if (isLongPress) {
                            // Already toggled language
                        } else if (isSwipe || kotlin.math.abs(dx) > dpToPx(35)) {
                            playKeyFeedback()
                            toggleTypingLanguage()
                        } else {
                            playKeyFeedback()
                            handleSpace()
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        spaceToken++
                        spaceLpRunnable?.let {
                            mainHandler.removeCallbacks(it)
                            activeLongPressRunnables.remove(it)
                        }
                        v.isPressed = false
                    }
                }
                true
            }
        }
        spaceBarView = spaceBtn
        row.addView(spaceBtn)

        // 6. Period / Dari Key (. in EN, । in বাং)
        val periodKey = TextView(ctx).apply {
            text = if (typingLang == "bn") "।" else "."
            setTextColor(theme.spec.specialKeyTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = "পূর্ণচ্ছেদ"
            background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = true, isAccent = false, isSpaceBar = false, radius, dpToPx(2), dpToPx(1))
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(rowH - 2), 0.9f).apply {
                marginEnd = dpToPx(gapDp)
            }
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                val punc = if (typingLang == "bn") "। " else ". "
                handleCharacterInput(punc)
            }
        }
        periodKeyView = periodKey
        row.addView(periodKey)

        // 7. ENTER as filled pill in accent color
        val enterContainer = FrameLayout(ctx).apply {
            contentDescription = "সম্পাদন করুন"
            background = KeyboardThemeConfig.createKeyDrawable(theme, isSpecial = false, isAccent = true, isSpaceBar = false, dpToPx(22).toFloat(), 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(rowH - 2), 1.55f)
            setOnClickListener { v ->
                triggerTapGlowIfNeon(v)
                playKeyFeedback()
                performEditorAction()
            }
        }
        val enterIcon = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_return)
            setColorFilter(Color.WHITE)
            layoutParams = FrameLayout.LayoutParams(dpToPx(20), dpToPx(20), Gravity.CENTER)
        }
        val enterText = TextView(ctx).apply {
            text = ""
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        enterContainer.addView(enterIcon)
        enterContainer.addView(enterText)
        actionButton = enterContainer
        actionButtonIcon = enterIcon
        actionButtonText = enterText
        row.addView(enterContainer)

        return row
    }

    private fun updateActionButtonUi() {
        val icon = actionButtonIcon ?: return
        val txt = actionButtonText ?: return
        if (isEmojiSearchMode) {
            icon.setImageResource(R.drawable.ic_search)
            icon.visibility = View.VISIBLE
            txt.visibility = View.GONE
            return
        }
        when (currentImeAction) {
            EditorInfo.IME_ACTION_SEND -> {
                icon.visibility = View.GONE
                txt.visibility = View.VISIBLE
                txt.text = "পাঠান"
                txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            }
            EditorInfo.IME_ACTION_SEARCH -> {
                icon.setImageResource(R.drawable.ic_search)
                icon.visibility = View.VISIBLE
                txt.visibility = View.GONE
            }
            EditorInfo.IME_ACTION_GO -> {
                icon.visibility = View.GONE
                txt.visibility = View.VISIBLE
                txt.text = "যান"
                txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }
            EditorInfo.IME_ACTION_DONE -> {
                icon.visibility = View.GONE
                txt.visibility = View.VISIBLE
                txt.text = "✓"
                txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            }
            EditorInfo.IME_ACTION_NEXT -> {
                icon.visibility = View.GONE
                txt.visibility = View.VISIBLE
                txt.text = "পরের"
                txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            else -> {
                icon.setImageResource(R.drawable.ic_return)
                icon.visibility = View.VISIBLE
                txt.visibility = View.GONE
            }
        }
    }

    // =========================================================================
    // EMOJI PANEL & INLINE SEARCH CONTROL
    // =========================================================================

    private fun openEmojiPanel() {
        val ctx = keyboardContext ?: this
        val root = mainColumn ?: return
        commitPhoneticBuffer()
        cancelAllLongPressCallbacks()
        modeDrawerScroll?.visibility = View.GONE
        rewriteContainer?.visibility = View.GONE

        if (emojiPanelView == null) {
            val panel = EmojiPanelView(
                ctx = ctx,
                listener = object : EmojiPanelView.Listener {
                    override fun onEmojiSelected(text: String) {
                        playKeyFeedback()
                        currentInputConnection?.commitText(text, 1)
                    }
                    override fun onCloseEmojiPanel() {
                        playKeyFeedback()
                        closeEmojiPanel()
                    }
                    override fun onBackspaceDown() {
                        playKeyFeedback()
                        handleBackspace()
                        startContinuousBackspace()
                    }
                    override fun onBackspaceUp() {
                        stopContinuousBackspace()
                    }
                    override fun onSearchRequested() {
                        playKeyFeedback()
                        enterEmojiSearchMode()
                    }
                }
            )
            currentTheme?.let { panel.applyTheme(it) }
            emojiPanelView = panel
            root.addView(panel)
        }

        // Match keyboard height so host layout does not jump
        val bodyH = (toolbarContainer?.height ?: dpToPx(44)) +
                (keyboardBodyContainer?.height ?: dpToPx(240))
        emojiPanelView?.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            maxOf(bodyH, dpToPx(268))
        )

        toolbarContainer?.visibility = View.GONE
        emojiSearchHeader?.visibility = View.GONE
        keyboardBodyContainer?.visibility = View.GONE
        emojiPanelView?.visibility = View.VISIBLE
        emojiPanelView?.onPanelOpened()
        isEmojiPanelOpen = true
        isEmojiSearchMode = false
    }

    private fun closeEmojiPanel() {
        isEmojiPanelOpen = false
        isEmojiSearchMode = false
        emojiSearchBuffer.clear()
        emojiPanelView?.visibility = View.GONE
        emojiSearchHeader?.visibility = View.GONE
        toolbarContainer?.visibility = View.VISIBLE
        keyboardBodyContainer?.visibility = View.VISIBLE
        updateActionButtonUi()
    }

    private fun enterEmojiSearchMode() {
        val ctx = keyboardContext ?: this
        isEmojiPanelOpen = false
        isEmojiSearchMode = true
        emojiSearchBuffer.clear()
        emojiPanelView?.visibility = View.GONE
        toolbarContainer?.visibility = View.GONE

        // Ensure search results strip is attached to emojiSearchHeader
        if (emojiSearchStrip == null && emojiPanelView != null) {
            val strip = emojiPanelView!!.createSearchResultsStrip(ctx) { emoji ->
                playKeyFeedback()
                currentInputConnection?.commitText(emoji, 1)
                emojiPanelView?.recordRecentEmoji(emoji)
                exitEmojiSearchToPanel()
            }
            emojiSearchStrip = strip
            emojiSearchHeader?.addView(strip)
        }

        emojiSearchHeader?.visibility = View.VISIBLE
        keyboardBodyContainer?.visibility = View.VISIBLE
        currentLayer = 0
        val isCompact = ctx.resources.configuration.screenWidthDp <= 375
        rebuildKeysArea(ctx, isCompact)
        updateActionButtonUi()
        updateEmojiSearchResults()
    }

    private fun exitEmojiSearchToPanel() {
        isEmojiSearchMode = false
        emojiSearchBuffer.clear()
        emojiSearchHeader?.visibility = View.GONE
        updateActionButtonUi()
        openEmojiPanel()
    }

    private fun exitEmojiModes() {
        isEmojiPanelOpen = false
        isEmojiSearchMode = false
        emojiSearchBuffer.clear()
        emojiPanelView?.visibility = View.GONE
        emojiSearchHeader?.visibility = View.GONE
        toolbarContainer?.visibility = View.VISIBLE
        keyboardBodyContainer?.visibility = View.VISIBLE
        updateActionButtonUi()
    }

    private fun updateEmojiSearchResults() {
        val raw = emojiSearchBuffer.toString()
        val bangla = if (typingLang == "bn" && raw.isNotEmpty()) PhoneticBangla.convert(raw) else ""
        if (raw.isEmpty()) {
            emojiSearchQueryTv?.text = "ইমোজি খুঁজুন (হাসি, love...)"
        } else if (bangla.isNotEmpty() && bangla != raw) {
            emojiSearchQueryTv?.text = "$raw ($bangla)"
        } else {
            emojiSearchQueryTv?.text = raw
        }
        emojiPanelView?.filterSearchResults(raw, bangla)
    }

    // =========================================================================
    // LAYER, SHIFT & LANGUAGE MANAGEMENT
    // =========================================================================

    private fun switchLayer(layer: Int) {
        commitPhoneticBuffer()
        currentLayer = layer
        layerKeyView?.text = if (layer == 0) "?123" else "ABC"
        val ctx = keyboardContext ?: this
        val isCompact = ctx.resources.configuration.screenWidthDp <= 375
        neonCoordinator?.clearDrawables()
        updateNumberRow(ctx, isCompact)
        rebuildKeysArea(ctx, isCompact)
        lastBuiltLayer = currentLayer
        reregisterBottomRowDrawables()
        currentTheme?.let { neonCoordinator?.syncForTheme(it, isVisible = true) }
    }

    private fun handleShiftClick() {
        val now = System.currentTimeMillis()
        if (shiftState == 1 && (now - lastShiftTapTime) < 400L) {
            shiftState = 2 // Double-tap -> Caps lock
        } else if (shiftState == 2) {
            shiftState = 0
        } else {
            shiftState = if (shiftState == 0) 1 else 0
        }
        lastShiftTapTime = now

        val ctx = keyboardContext ?: this
        val isCompact = ctx.resources.configuration.screenWidthDp <= 375
        neonCoordinator?.clearDrawables()
        updateNumberRow(ctx, isCompact)
        rebuildKeysArea(ctx, isCompact)
        lastBuiltShift = shiftState
        reregisterBottomRowDrawables()
        currentTheme?.let { neonCoordinator?.syncForTheme(it, isVisible = true) }
    }

    private fun toggleTypingLanguage() {
        if (isPasswordInput) return
        commitPhoneticBuffer()
        typingLang = if (typingLang == "bn") "en" else "bn"

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("flutter.vf_kb_typing_lang", typingLang).apply()

        updateBottomRowUi()
        val ctx = keyboardContext ?: this
        val isCompact = ctx.resources.configuration.screenWidthDp <= 375
        neonCoordinator?.clearDrawables()
        updateNumberRow(ctx, isCompact)
        rebuildKeysArea(ctx, isCompact)
        lastBuiltLang = typingLang
        reregisterBottomRowDrawables()
        currentTheme?.let { neonCoordinator?.syncForTheme(it, isVisible = true) }
    }

    private fun updateBottomRowUi() {
        langKeyView?.text = if (typingLang == "bn") "বাং" else "EN"
        periodKeyView?.text = if (typingLang == "bn") "।" else "."
        if (currentVoiceState != "recording" && currentVoiceState != "preparing") {
            spaceBarView?.text = "Ayyzan"
        }
        layerKeyView?.text = if (currentLayer == 0) "?123" else "ABC"
    }

    private fun checkAutoCapitalization() {
        if (shiftState == 2) return // Locked
        val ic = currentInputConnection
        if (ic != null) {
            val textBefore = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
            if (textBefore.isEmpty() || textBefore.endsWith("\n") || textBefore.endsWith(". ") ||
                textBefore.endsWith("? ") || textBefore.endsWith("! ")) {
                shiftState = 1
                return
            }
        }
        shiftState = 0
    }

    // =========================================================================
    // INPUT HANDLING
    // =========================================================================

    private fun commitPhoneticBuffer() {
        if (phoneticBuffer.isNotEmpty()) {
            currentInputConnection?.finishComposingText()
            phoneticBuffer.clear()
            updateToolbarOverlayVisibility()
        }
    }

    private fun handleCharacterInput(charStr: String) {
        if (isEmojiSearchMode) {
            emojiSearchBuffer.append(charStr)
            updateEmojiSearchResults()
            if (shiftState == 1) {
                shiftState = 0
                val ctx = keyboardContext ?: this
                rebuildKeysArea(ctx, ctx.resources.configuration.screenWidthDp <= 375)
            }
            return
        }

        if (typingLang == "bn" && !forceLatinInput) {
            val isPhonetic = charStr.length == 1 && (
                (charStr[0] in 'a'..'z') ||
                (charStr[0] in 'A'..'Z') ||
                charStr == "+" ||
                charStr == "্" ||
                charStr == "^" ||
                charStr == ":" ||
                charStr == "`"
            )
            if (isPhonetic) {
                phoneticBuffer.append(if (charStr == "্") "+" else charStr)
                val converted = PhoneticBangla.convert(phoneticBuffer.toString())
                currentInputConnection?.setComposingText(converted, 1)
                statusTextView?.text = "${phoneticBuffer} → $converted"
                currentTheme?.let { statusTextView?.setTextColor(it.spec.keyTextColor) }
                updateToolbarOverlayVisibility()
            } else {
                commitPhoneticBuffer()
                currentInputConnection?.commitText(charStr, 1)
            }
        } else {
            commitPhoneticBuffer()
            currentInputConnection?.commitText(charStr, 1)
        }

        if (shiftState == 1) {
            shiftState = 0
            lastBuiltShift = 0
            val ctx = keyboardContext ?: this
            val isCompact = ctx.resources.configuration.screenWidthDp <= 375
            neonCoordinator?.clearDrawables()
            updateNumberRow(ctx, isCompact)
            rebuildKeysArea(ctx, isCompact)
            reregisterBottomRowDrawables()
            currentTheme?.let { neonCoordinator?.syncForTheme(it, isVisible = true) }
        }
    }

    private fun handleSpace() {
        if (isEmojiSearchMode) {
            emojiSearchBuffer.append(" ")
            updateEmojiSearchResults()
            return
        }
        commitPhoneticBuffer()
        currentInputConnection?.commitText(" ", 1)
        if (typingLang == "en" && !isPasswordInput) {
            checkAutoCapitalization()
            val ctx = keyboardContext ?: this
            val isCompact = ctx.resources.configuration.screenWidthDp <= 375
            rebuildKeysArea(ctx, isCompact)
        }
    }

    private fun handleBackspace() {
        if (isEmojiSearchMode) {
            if (emojiSearchBuffer.isNotEmpty()) {
                emojiSearchBuffer.deleteCharAt(emojiSearchBuffer.length - 1)
                updateEmojiSearchResults()
            } else {
                exitEmojiSearchToPanel()
            }
            return
        }
        if (typingLang == "bn" && !forceLatinInput && phoneticBuffer.isNotEmpty()) {
            phoneticBuffer.deleteCharAt(phoneticBuffer.length - 1)
            if (phoneticBuffer.isNotEmpty()) {
                val converted = PhoneticBangla.convert(phoneticBuffer.toString())
                currentInputConnection?.setComposingText(converted, 1)
                statusTextView?.text = "${phoneticBuffer} → $converted"
                updateToolbarOverlayVisibility()
            } else {
                currentInputConnection?.commitText("", 1)
                updateStatusUi()
            }
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (phoneticBuffer.isNotEmpty() && (candidatesStart == -1 || newSelEnd != candidatesEnd)) {
            phoneticBuffer.clear()
            currentInputConnection?.finishComposingText()
            updateStatusUi()
        }
    }

    private fun playKeyFeedback() {
        if (vibrateEnabled) vibrate(10)
        if (soundEnabled) {
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.playSoundEffect(AudioManager.FX_KEY_CLICK)
            } catch (_: Exception) {}
        }
    }

    // =========================================================================
    // TOOLBAR STATUS OVERLAY & MIC ANIMATION
    // =========================================================================

    private fun updateToolbarOverlayVisibility() {
        val showOverlay = phoneticBuffer.isNotEmpty() ||
                currentVoiceState != "idle" ||
                undoButton?.visibility == View.VISIBLE

        toolbarIconsGroup?.visibility = if (showOverlay) View.GONE else View.VISIBLE
        statusOverlayGroup?.visibility = if (showOverlay) View.VISIBLE else View.GONE
    }

    private fun updateMicDrawableForState(state: String) {
        val accent = currentTheme?.spec?.accentColor ?: Color.parseColor("#FF0A7A")
        when (state) {
            "idle" -> {
                micBgDrawable?.colors = null
                micBgDrawable?.setColor(accent)
                micBgDrawable?.setStroke(0, Color.TRANSPARENT)
            }
            "preparing" -> {
                micBgDrawable?.colors = null
                micBgDrawable?.setColor(accent)
                micBgDrawable?.setStroke(dpToPx(2), Color.WHITE)
            }
            "recording" -> {
                micBgDrawable?.setStroke(dpToPx(2), Color.WHITE)
            }
            "processing" -> {
                micBgDrawable?.colors = null
                micBgDrawable?.setColor(Color.parseColor("#D97706"))
                micBgDrawable?.setStroke(dpToPx(2), Color.parseColor("#FDE68A"))
            }
            "success" -> {
                micBgDrawable?.colors = null
                micBgDrawable?.setColor(Color.parseColor("#059669"))
                micBgDrawable?.setStroke(dpToPx(2), Color.parseColor("#A7F3D0"))
            }
            "error" -> {
                micBgDrawable?.colors = null
                micBgDrawable?.setColor(Color.parseColor("#DC2626"))
                micBgDrawable?.setStroke(dpToPx(2), Color.parseColor("#FCA5A5"))
            }
        }
    }

    /**
     * Listening animation: circular toolbar mic breathes in accent/pink,
     * status text pulses, and the space bar shows "● শুনছি…".
     */
    private fun startPulsingAnimation() {
        stopPulsingAnimation()
        val accent = currentTheme?.spec?.accentColor ?: Color.parseColor("#FF0A7A")
        val brightAccent = Color.parseColor("#FF4D9D")
        val argb = android.animation.ArgbEvaluator()
        spaceBarView?.text = "● শুনছি…"
        spaceBarView?.setTextColor(Color.WHITE)
        pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val p = anim.animatedFraction
                val wave = kotlin.math.sin(p * Math.PI).toFloat()
                val scale = 1.0f - 0.1f * wave
                micButton?.scaleX = scale
                micButton?.scaleY = scale
                pulseRingView?.alpha = 0.25f + 0.65f * wave
                pulseRingView?.scaleX = 0.95f + 0.14f * wave
                pulseRingView?.scaleY = 0.95f + 0.14f * wave
                val c = argb.evaluate(wave, accent, brightAccent) as Int
                micBgDrawable?.setColor(c)
                micBgDrawable?.setStroke(dpToPx(2), Color.WHITE)
                statusTextView?.alpha = 0.55f + 0.45f * (1f - wave)
                spaceBarView?.alpha = 0.65f + 0.35f * wave
            }
            start()
        }
    }

    private fun stopPulsingAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        pulseRingView?.alpha = 0f
        pulseRingView?.scaleX = 1f
        pulseRingView?.scaleY = 1f
        micButton?.scaleX = 1f
        micButton?.scaleY = 1f
        statusTextView?.alpha = 1f
        spaceBarView?.alpha = 1f
        spaceBarView?.text = "Ayyzan"
        val keyText = currentTheme?.spec?.keyTextColor ?: Color.WHITE
        spaceBarView?.setTextColor(adjustAlpha(keyText, 0.72f))
    }

    // =========================================================================
    // ACTIONS & BUSINESS LOGIC
    // =========================================================================

    private fun onModePillClicked(key: String, isProOnly: Boolean) {
        val isPro = voicePipeline?.isProUser() == true
        if (isProOnly && !isPro) {
            openUpgradeScreen()
            return
        }
        selectedMode = key
        updateModePillsUi()
    }

    private fun openUpgradeScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra("route", "/upgrade")
        }
        startActivity(intent)
    }

    private fun createTrialExpiredLockView(ctx: Context): LinearLayout {
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0B0F1A"))
            setPadding(dpToPx(24), dpToPx(28), dpToPx(24), dpToPx(28))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                height = dpToPx(248)
            }
        }

        val titleTv = TextView(ctx).apply {
            text = "🔒 ফ্রি ট্রায়ালের মেয়াদ শেষ"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        panel.addView(titleTv)

        val msgTv = TextView(ctx).apply {
            text = "Talk2Type-এর সব ফিচার পুনরায় চালু করতে Pro লাইসেন্স কী দিয়ে অ্যাক্টিভেট করুন।"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(0, dpToPx(8), 0, dpToPx(18))
        }
        panel.addView(msgTv)

        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val activateBtn = TextView(ctx).apply {
            text = "🔓 Pro অ্যাক্টিভেট করুন"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dpToPx(18), dpToPx(12), dpToPx(18), dpToPx(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E11D48"))
                cornerRadius = dpToPx(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1.4f
            ).apply {
                marginEnd = dpToPx(10)
            }
            setOnClickListener {
                playKeyFeedback()
                openUpgradeScreen()
            }
        }
        btnRow.addView(activateBtn)

        val switchImeBtn = TextView(ctx).apply {
            text = "🌐 কিবোর্ড বদলান"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dpToPx(12).toFloat()
                setStroke(dpToPx(1), Color.parseColor("#475569"))
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1.0f
            )
            setOnClickListener {
                playKeyFeedback()
                showImePicker()
            }
        }
        btnRow.addView(switchImeBtn)

        panel.addView(btnRow)
        return panel
    }

    private fun openThemeScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra("route", "/theme")
        }
        startActivity(intent)
    }

    private fun openAppHome() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
    }

    private fun toggleModeDrawer() {
        rewriteContainer?.visibility = View.GONE
        modeDrawerScroll?.let {
            it.visibility = if (it.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }

    private fun toggleRewriteMenu() {
        modeDrawerScroll?.visibility = View.GONE
        rewriteContainer?.let {
            it.visibility = if (it.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }

    private fun updateModePillsUi() {
        val ctx = keyboardContext ?: this
        val theme = currentTheme ?: KeyboardThemeConfig.load(ctx)
        val isPro = voicePipeline?.isProUser() == true
        val lockIcon = ContextCompat.getDrawable(ctx, R.drawable.ic_lock)?.mutate()?.apply {
            setBounds(0, 0, dpToPx(11), dpToPx(11))
            setTint(theme.spec.specialKeyTextColor)
        }

        aiModeChipBtn?.text = "✨ ${modeLabels[selectedMode] ?: "বাংলা"}"

        for ((key, pill) in modePillViews) {
            val isSelected = (key == selectedMode)
            val isProOnly = (key != "sundor")
            val isLocked = isProOnly && !isPro

            if (isSelected) {
                pill.background = KeyboardThemeConfig.createPillDrawable(
                    theme.spec.accentColor,
                    theme.spec.accentPressedColor,
                    dpToPx(15).toFloat()
                )
                pill.setTextColor(Color.WHITE)
                pill.alpha = 1.0f
                pill.setCompoundDrawables(null, null, null, null)
            } else {
                pill.background = KeyboardThemeConfig.createPillDrawable(
                    theme.spec.specialKeyColor,
                    theme.spec.specialKeyPressedColor,
                    dpToPx(15).toFloat(),
                    strokeColor = theme.spec.keyBorderColor,
                    strokePx = dpToPx(1)
                )
                pill.setTextColor(theme.spec.keyTextColor)

                if (isLocked) {
                    pill.alpha = 0.65f
                    pill.setCompoundDrawables(null, null, lockIcon, null)
                    pill.compoundDrawablePadding = dpToPx(4)
                } else {
                    pill.alpha = 1.0f
                    pill.setCompoundDrawables(null, null, null, null)
                }
            }
        }
    }

    private fun onMicButtonClicked() {
        commitPhoneticBuffer()
        if (FreeTrialManager.isTrialLocked(applicationContext)) {
            Toast.makeText(this, "ফ্রি ট্রায়ালের মেয়াদ শেষ — Pro অ্যাক্টিভেট করুন", Toast.LENGTH_LONG).show()
            openUpgradeScreen()
            return
        }
        if (isPasswordInput) {
            Toast.makeText(this, "পাসওয়ার্ডের ঘরে ভয়েস টাইপিং বন্ধ 🔒", Toast.LENGTH_SHORT).show()
            return
        }

        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasMic) {
            Toast.makeText(this, "মাইক্রোফোন অনুমতি দিতে অ্যাপ খুলুন", Toast.LENGTH_LONG).show()
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra("route", "/permission-dashboard")
            }
            startActivity(intent)
            return
        }

        val pipeline = voicePipeline ?: return
        if (pipeline.isListening) {
            pipeline.stopVoiceInput()
        } else {
            pipeline.startVoiceInput(selectedMode)
        }
    }

    private fun applyTextRewrite(mode: String) {
        val isPro = voicePipeline?.isProUser() == true
        if (!isPro) {
            openUpgradeScreen()
            return
        }
        val ic = currentInputConnection ?: return
        var targetText = ic.getSelectedText(0)?.toString() ?: ""
        var isSelection = true

        if (targetText.isBlank()) {
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString() ?: ""
            if (extracted.isNotBlank()) {
                targetText = extracted
                isSelection = false
            } else {
                val before = ic.getTextBeforeCursor(2000, 0)?.toString() ?: ""
                val after = ic.getTextAfterCursor(2000, 0)?.toString() ?: ""
                targetText = before + after
                isSelection = false
            }
        }

        if (targetText.isBlank()) {
            Toast.makeText(this, "সাজানোর মতো কোনো লেখা পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
            return
        }

        rewriteContainer?.visibility = View.GONE
        statusTextView?.text = "লেখা গুছিয়ে দিচ্ছি… (✨)"
        onStateChanged("processing")

        lastOriginalTextForUndo = targetText

        Thread {
            val rewritten = voicePipeline?.rewriteText(targetText, mode) ?: targetText
            mainHandler.post {
                if (isSelection) {
                    ic.commitText(rewritten, 1)
                } else {
                    ic.performContextMenuAction(android.R.id.selectAll)
                    ic.commitText(rewritten, 1)
                }
                onStateChanged("success")
                showUndoButton()
            }
        }.start()
    }

    private fun showUndoButton() {
        statusTextView?.visibility = View.GONE
        undoButton?.visibility = View.VISIBLE
        updateToolbarOverlayVisibility()
        undoTimerRunnable?.let { mainHandler.removeCallbacks(it) }
        undoTimerRunnable = Runnable {
            undoButton?.visibility = View.GONE
            statusTextView?.visibility = View.VISIBLE
            lastOriginalTextForUndo = null
            updateToolbarOverlayVisibility()
        }
        mainHandler.postDelayed(undoTimerRunnable!!, 5000)
    }

    private fun performUndo() {
        val original = lastOriginalTextForUndo
        if (!original.isNullOrBlank()) {
            currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
            currentInputConnection?.commitText(original, 1)
            Toast.makeText(this, "আগের লেখা ফিরিয়ে আনা হয়েছে ↩", Toast.LENGTH_SHORT).show()
        }
        undoButton?.visibility = View.GONE
        statusTextView?.visibility = View.VISIBLE
        undoTimerRunnable?.let { mainHandler.removeCallbacks(it) }
        lastOriginalTextForUndo = null
        updateToolbarOverlayVisibility()
    }

    private fun performEditorAction() {
        if (isEmojiSearchMode) {
            exitEmojiSearchToPanel()
            return
        }
        commitPhoneticBuffer()
        val info = currentInputEditorInfo ?: return
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            currentInputConnection?.performEditorAction(action)
        } else {
            currentInputConnection?.commitText("\n", 1)
        }
    }

    private fun pasteFromClipboard() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString()
            if (!clip.isNullOrEmpty()) {
                commitPhoneticBuffer()
                currentInputConnection?.commitText(clip, 1)
                playKeyFeedback()
            } else {
                Toast.makeText(this, "ক্লিপবোর্ডে কোনো লেখা নেই", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {}
    }

    private fun showImePicker() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun startContinuousBackspace() {
        stopContinuousBackspace()
        backspaceRunnable = object : Runnable {
            override fun run() {
                handleBackspace()
                playKeyFeedback()
                backspaceHandler.postDelayed(this, 50)
            }
        }
        backspaceHandler.postDelayed(backspaceRunnable!!, 350)
    }

    private fun stopContinuousBackspace() {
        backspaceRunnable?.let { backspaceHandler.removeCallbacks(it) }
        backspaceRunnable = null
    }

    private fun updateStatusUi() {
        if (isPasswordInput) {
            micButton?.alpha = 0.45f
            statusTextView?.text = "পাসওয়ার্ডের ঘরে ভয়েস বন্ধ 🔒"
        } else {
            micButton?.alpha = 1.0f
            if (phoneticBuffer.isEmpty() && currentVoiceState == "idle") {
                statusTextView?.text = ""
            }
        }
        updateToolbarOverlayVisibility()
    }

    fun commitTranscribedText(text: String) {
        mainHandler.post {
            currentInputConnection?.commitText(text, 1)
            onStateChanged("success")
        }
    }

    // =========================================================================
    // VOICE PIPELINE CALLBACK IMPLEMENTATION
    // =========================================================================

    override fun onStateChanged(state: String) {
        mainHandler.post {
            currentVoiceState = state
            when (state) {
                "idle" -> {
                    stopPulsingAnimation()
                    updateMicDrawableForState("idle")
                    updateStatusUi()
                }
                "preparing" -> {
                    stopPulsingAnimation()
                    updateMicDrawableForState("preparing")
                    statusTextView?.text = "এক মুহূর্ত…"
                    currentTheme?.let { statusTextView?.setTextColor(it.spec.keyTextColor) }
                    spaceBarView?.text = "এক মুহূর্ত…"
                }
                "recording" -> {
                    startPulsingAnimation()
                    updateMicDrawableForState("recording")
                    statusTextView?.text = "বলুন… শুনছি"
                    currentTheme?.let { statusTextView?.setTextColor(it.spec.keyTextColor) }
                }
                "processing" -> {
                    stopPulsingAnimation()
                    updateMicDrawableForState("processing")
                    statusTextView?.text = "গুছিয়ে দিচ্ছি…"
                    currentTheme?.let { statusTextView?.setTextColor(it.spec.keyTextColor) }
                }
                "success" -> {
                    stopPulsingAnimation()
                    updateMicDrawableForState("success")
                    statusTextView?.text = "✓ সম্পন্ন"
                    mainHandler.postDelayed({ onStateChanged("idle") }, 1200)
                }
                "error" -> {
                    stopPulsingAnimation()
                    updateMicDrawableForState("error")
                    mainHandler.postDelayed({ onStateChanged("idle") }, 1500)
                }
            }
            updateToolbarOverlayVisibility()
            micButton?.invalidate()
        }
    }

    override fun onPartial(text: String) {
        mainHandler.post {
            statusTextView?.text = text
            currentTheme?.let { statusTextView?.setTextColor(it.spec.keyTextColor) }
            updateToolbarOverlayVisibility()
            currentInputConnection?.setComposingText(text, 1)
        }
    }

    /** Text of the most recent dictation, so "সব মুছো" can remove exactly that (never the whole field). */
    private var lastDictationText: String = ""

    override fun onFinal(text: String, mode: String) {
        mainHandler.post {
            currentInputConnection?.commitText(text, 1)
            lastDictationText = text
            vibrate(30)
        }
    }

    override fun onReplaceLastCommit(oldText: String, newText: String) {
        mainHandler.post {
            val ic = currentInputConnection ?: return@post
            val before = ic.getTextBeforeCursor(oldText.length + 2, 0)?.toString() ?: ""
            if (before.endsWith(oldText)) {
                ic.deleteSurroundingText(oldText.length, 0)
                ic.commitText(newText, 1)
                if (lastDictationText == oldText) lastDictationText = newText
            }
        }
    }

    override fun onError(message: String) {
        mainHandler.post {
            statusTextView?.text = message
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            onStateChanged("error")
        }
    }

    override fun onVoiceCommand(action: VoicePipeline.VoiceCommandAction) {
        mainHandler.post {
            val ic = currentInputConnection ?: return@post
            when (action) {
                is VoicePipeline.VoiceCommandAction.DeleteLastSentence -> {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                    val before = ic.getTextBeforeCursor(500, 0)?.toString() ?: ""
                    val trimmed = before.trimEnd()
                    val body = trimmed.trimEnd { it in "।?!.\n" }
                    val delimiters = listOf('।', '?', '!', '\n')
                    var lastIdx = -1
                    for (i in body.length - 1 downTo 0) {
                        if (body[i] in delimiters) {
                            lastIdx = i
                            break
                        }
                    }
                    val deleteChars = if (lastIdx >= 0) before.length - (lastIdx + 1) else before.length
                    if (deleteChars > 0) {
                        ic.deleteSurroundingText(deleteChars, 0)
                        Toast.makeText(this, "শেষ বাক্য মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
                    }
                }
                is VoicePipeline.VoiceCommandAction.RequestClearConfirmation -> {
                    ic.setComposingText("", 1)
                    ic.finishComposingText()
                    val last = lastDictationText
                    val before = if (last.isNotEmpty()) ic.getTextBeforeCursor(last.length + 2, 0)?.toString() ?: "" else ""
                    if (last.isNotEmpty() && before.trimEnd().endsWith(last.trimEnd())) {
                        val trailing = before.length - before.trimEnd().length
                        ic.deleteSurroundingText(last.trimEnd().length + trailing, 0)
                        lastDictationText = ""
                        Toast.makeText(this, "শেষ বলা লেখা মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "মোছার মতো শেষ বলা লেখা পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
                    }
                }
                is VoicePipeline.VoiceCommandAction.AppendText -> {
                    ic.commitText(action.text, 1)
                }
            }
        }
    }

    override fun onAudioCue(isStart: Boolean) {
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 75)
            }
            val tone = if (isStart) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_ACK
            toneGenerator?.startTone(tone, 100)
        } catch (_: Exception) {}
    }

    override fun onVibrate(durationMs: Long) {
        vibrate(durationMs)
    }

    private fun vibrate(durationMs: Long) {
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(durationMs)
            }
        } catch (_: Exception) {}
    }

    private fun adjustAlpha(color: Int, factor: Float): Int {
        val a = (Color.alpha(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun dpToPx(dp: Int): Int {
        val ctx = keyboardContext ?: this
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            ctx.resources.displayMetrics
        ).toInt()
    }
}
