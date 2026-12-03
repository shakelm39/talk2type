package com.voiceflow.ai.voiceflow_ai.services

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.voiceflow.ai.voiceflow_ai.MainActivity

class FloatingOverlayService : Service() {

    companion object {
        private const val TAG = "FloatingOverlayService"
        private const val NOTIFICATION_ID = 9114
        private const val CHANNEL_ID = "talk2type_overlay_channel"

        var instance: FloatingOverlayService? = null
            private set

        val isRunning: Boolean
            get() = instance != null

        fun updateMode(mode: String) {
            instance?.setToneMode(mode)
        }

        fun updateState(state: String) {
            instance?.setOrbState(state)
        }

        fun updateAppearance(sizeDp: Int, opacity: Float) {
            instance?.setAppearance(sizeDp, opacity)
        }

        fun setLastTranscribed(text: String) {
            instance?.lastTranscribedText = text
        }

        fun updateEngineStatus(engine: String) {
            instance?.setEngineStatus(engine)
        }

        fun showError(message: String) {
            instance?.showErrorToast(message)
        }

        fun setOverlayVisible(visible: Boolean) {
            instance?.updateOverlayVisibility(visible)
        }

        fun collapseStrip() {
            instance?.collapseAllStrips()
        }

        fun updateProStatus(isPro: Boolean) {
            instance?.updateProStatus(isPro)
        }
    }

    private var windowManager: WindowManager? = null
    private var overlayRoot: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private lateinit var audioRecorderHelper: AudioRecorderHelper
    private val mainHandler = Handler(Looper.getMainLooper())
    private var toneGenerator: ToneGenerator? = null
    private var voicePipeline: VoicePipeline? = null

    // UI Components
    private lateinit var contentRow: LinearLayout
    private lateinit var orbContainer: FrameLayout
    private lateinit var micGlowHalo: View
    private lateinit var micPulseRing: View
    private lateinit var orbInnerButton: FrameLayout
    private lateinit var orbBg: GradientDrawable
    private lateinit var orbMicView: SleekMicIconView
    private lateinit var modeBadgeDot: View

    // 5-Mode Horizontal Pill Strip (Shown on tap / expanded)
    private lateinit var modeStripContainer: View
    private val pillViews = mutableMapOf<String, TextView>()
    private var isModeStripVisible: Boolean = false
    private var hideStripRunnable: Runnable? = null
    private var hasShownNoKeyWarningThisSession: Boolean = false

    // Pro Rewrite Action Strip ("লেখা ঠিক করো")
    private lateinit var rewriteMenuContainer: View
    private lateinit var undoContainer: View
    private var isRewriteMenuVisible: Boolean = false
    private var hideRewriteRunnable: Runnable? = null
    private var undoOriginalText: String = ""
    private var undoIsSelection: Boolean = false
    private var hideUndoRunnable: Runnable? = null

    // Animation & State
    private var pulseAnimator: AnimatorSet? = null
    private var snapAnimator: ValueAnimator? = null
    private var currentMode: String = "bangla" // bangla, formal, support, casual, english
    private var currentState: String = "idle" // idle, recording, processing, success, error
    private var lastTranscribedText: String = ""

    // Auto-timeout watchdog for processing state (max 14s)
    private val processingTimeoutRunnable = Runnable {
        if (currentState == "processing") {
            Log.w(TAG, "Processing timed out after 14s. Resetting to idle.")
            Toast.makeText(this, "⚠️ এআই রেসপন্স টাইমআউট হয়েছে। আবার চেষ্টা করুন।", Toast.LENGTH_SHORT).show()
            setOrbState("idle")
        }
    }

    // Default opacity & size matching the AI glowing sphere design
    private var defaultIdleOpacity: Float = 0.95f
    private var customOrbSizeDp: Int = 54

    // Drag & Long-press tracking
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false
    private var hasMovedPastThreshold = false
    private var longPressTriggered = false
    private var longPressRunnable: Runnable? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                collapseAllStrips()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        audioRecorderHelper = AudioRecorderHelper(applicationContext)

        val screenFilter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenOffReceiver, screenFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenOffReceiver, screenFilter)
            }
        } catch (_: Exception) {
            try {
                registerReceiver(screenOffReceiver, screenFilter)
            } catch (_: Exception) {}
        }

        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 75)
        } catch (e: Exception) {
            Log.w(TAG, "ToneGenerator init failed: ${e.message}")
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    buildForegroundNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    buildForegroundNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE
                )
            } else {
                startForeground(NOTIFICATION_ID, buildForegroundNotification())
            }
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed: ${e.message}", e)
        }

        if (Settings.canDrawOverlays(this)) {
            val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            val savedMode = prefs.getString("flutter.vf_active_mode", "bangla") ?: "bangla"
            setToneMode(savedMode, persist = false)
            initFloatingViews()
        } else {
            Log.e(TAG, "Cannot draw overlay: SYSTEM_ALERT_WINDOW not granted")
            stopSelf()
            return
        }

        voicePipeline = VoicePipeline(applicationContext, object : VoicePipeline.Callback {
            override fun onStateChanged(state: String) {
                mainHandler.post {
                    setOrbState(state)
                    when (state) {
                        "recording" -> {
                            updateForegroundServiceType(true)
                            startPulseAnimation()
                        }
                        "idle", "success", "error" -> {
                            updateForegroundServiceType(false)
                            stopPulseAnimation()
                            if (state != "recording") {
                                mainHandler.postDelayed({
                                    if (currentState != "recording") {
                                        toggleModeStrip(false)
                                    }
                                }, 1500)
                            }
                        }
                    }
                }
            }

            override fun onPartial(text: String) {
                mainHandler.post {
                    val ime = Talk2TypeKeyboardService.instance
                    if (ime != null && ime.isInputViewShown) {
                        ime.onPartial(text)
                    }
                }
            }

            override fun onFinal(text: String, mode: String) {
                mainHandler.post {
                    lastTranscribedText = text
                    injectOrCopyFinalText(text)
                }
            }

            override fun onReplaceLastCommit(oldText: String, newText: String) {
                mainHandler.post {
                    val ime = Talk2TypeKeyboardService.instance
                    if (ime != null && ime.isInputViewShown) {
                        ime.onReplaceLastCommit(oldText, newText)
                    } else {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString()
                        if (clip == oldText) {
                            val newClip = ClipData.newPlainText("Talk2Type", newText)
                            cm.setPrimaryClip(newClip)
                        }
                    }
                }
            }

            override fun onError(message: String) {
                mainHandler.post {
                    Toast.makeText(this@FloatingOverlayService, message, Toast.LENGTH_SHORT).show()
                    setOrbState("error")
                }
            }

            override fun onVoiceCommand(action: VoicePipeline.VoiceCommandAction) {
                mainHandler.post {
                    val ime = Talk2TypeKeyboardService.instance
                    if (ime != null && ime.isInputViewShown) {
                        ime.onVoiceCommand(action)
                    } else {
                        when (action) {
                            is VoicePipeline.VoiceCommandAction.AppendText -> {
                                injectOrCopyFinalText(action.text)
                            }
                            is VoicePipeline.VoiceCommandAction.DeleteLastSentence -> {
                                Toast.makeText(this@FloatingOverlayService, "ক্লিপবোর্ডে শেষ বাক্য মোছা সমর্থিত নয়", Toast.LENGTH_SHORT).show()
                            }
                            is VoicePipeline.VoiceCommandAction.RequestClearConfirmation -> {
                                Toast.makeText(this@FloatingOverlayService, "সব লেখা মুছতে আবার বলুন", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }

            override fun onAudioCue(isStart: Boolean) {
                playAudioCue(isStart)
            }

            override fun onVibrate(durationMs: Long) {
                vibrate(durationMs)
            }
        })
        voicePipeline?.prewarm()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra("mode")?.let { mode ->
            setToneMode(mode)
        }
        voicePipeline?.prewarm()
        updateOverlayVisibility(true)
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        voicePipeline?.destroy()
        voicePipeline = null
        stopPulseAnimation()
        stopSilenceDetection()
        cancelGhostModeSchedule()
        snapAnimator?.cancel()
        hideStripRunnable?.let { mainHandler.removeCallbacks(it) }
        hideRewriteRunnable?.let { mainHandler.removeCallbacks(it) }
        hideUndoRunnable?.let { mainHandler.removeCallbacks(it) }
        longPressRunnable?.let { mainHandler.removeCallbacks(it) }

        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: Exception) {}

        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (_: Exception) {}

        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {}

        if (overlayRoot != null) {
            try {
                windowManager?.removeView(overlayRoot)
            } catch (_: Exception) {}
            overlayRoot = null
        }

        Log.i(TAG, "FloatingOverlayService destroyed")
    }

    private fun buildForegroundNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Talk2Type Floating Assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the compact floating voice typing button active."
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Talk2Type • ভয়েস টাইপিং সক্রিয়")
            .setContentText("ভাসমান বোতাম চালু আছে। কথা বলতে বোতামটিতে চাপ দিন।")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateForegroundServiceType(recording: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                    this, android.Manifest.permission.RECORD_AUDIO
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val fgsType = if (recording && hasMic) {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                startForeground(NOTIFICATION_ID, buildForegroundNotification(), fgsType)
            } catch (e: Exception) {
                Log.w(TAG, "updateForegroundServiceType failed: ${e.message}")
            }
        }
    }

    private fun getRealScreenWidth(): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val bounds = wm.currentWindowMetrics.bounds
                minOf(bounds.width(), bounds.height())
            } else {
                val display = (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
                val size = android.graphics.Point()
                display.getRealSize(size)
                minOf(size.x, size.y)
            }
        } catch (_: Exception) {
            val dm = resources.displayMetrics
            minOf(dm.widthPixels, dm.heightPixels)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initFloatingViews() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val screenWidth = getRealScreenWidth()
        val orbPx = dpToPx(customOrbSizeDp)
        val outerContainerSize = orbPx + dpToPx(24) // 78dp compact orb

        // FLAG_NOT_FOCUSABLE is critical so tapping NEVER closes the soft keyboard
        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = maxOf(dpToPx(8), screenWidth - outerContainerSize - dpToPx(8))
            y = dpToPx(260)
        }

        overlayRoot = FrameLayout(this)

        // Horizontal Row containing [Mode Pill Strip] and [48dp Mic Orb]
        contentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // 1. Build the 5-Mode Horizontal Pill Strip (Hidden by default, shown on tap!)
        modeStripContainer = buildModeStrip()
        modeStripContainer.visibility = View.GONE
        isModeStripVisible = false
        contentRow.addView(modeStripContainer)

        // 2. Build the Rewrite Action Strip (Hidden by default)
        rewriteMenuContainer = buildRewriteMenu()
        rewriteMenuContainer.visibility = View.GONE
        isRewriteMenuVisible = false
        contentRow.addView(rewriteMenuContainer)

        // 3. Build the Undo Pill (Hidden by default)
        undoContainer = buildUndoPill()
        undoContainer.visibility = View.GONE
        contentRow.addView(undoContainer)

        // 4. Build the Floating Mic Orb (Only this is visible by default)
        orbContainer = buildFloatingOrb()
        contentRow.addView(orbContainer)

        overlayRoot?.addView(contentRow)

        // Floating mic button is immediately visible upon start
        overlayRoot?.visibility = View.VISIBLE
        isOverlayVisibleOnScreen = true

        // Setup touch handling with Drag, Tap
        setupOrbTouchListener()

        try {
            windowManager?.addView(overlayRoot, layoutParams)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to add window overlay: ${e.message}", e)
        }
        scheduleGhostMode(3000L)
    }

    /**
     * Builds the vibrant AI gradient floating microphone orb matching the modern glowing assistant aesthetic.
     */
    private fun buildFloatingOrb(): FrameLayout {
        val orbPx = dpToPx(customOrbSizeDp)
        val outerContainerSize = orbPx + dpToPx(24) // Extra room for soft ambient glow aura and pulse

        val outer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(outerContainerSize, outerContainerSize)
            alpha = defaultIdleOpacity
        }

        // Soft Glowing Ambient Halo (Bloom aura matching user screenshot)
        micGlowHalo = View(this).apply {
            val haloSize = orbPx + dpToPx(20)
            layoutParams = FrameLayout.LayoutParams(haloSize, haloSize).apply {
                gravity = Gravity.CENTER
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = (haloSize / 2f)
                colors = intArrayOf(
                    Color.parseColor("#66C81E2E"), // Luminous crimson aura
                    Color.parseColor("#25DC2626"), // Ambient red glow
                    Color.TRANSPARENT              // Smooth fade out
                )
            }
        }
        outer.addView(micGlowHalo)

        // Ripple pulse ring (active only when recording)
        micPulseRing = View(this).apply {
            val ringSize = orbPx + dpToPx(22)
            layoutParams = FrameLayout.LayoutParams(ringSize, ringSize).apply {
                gravity = Gravity.CENTER
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#25DC2626"))
                setStroke(dpToPx(2), Color.parseColor("#99EF4444"))
            }
            alpha = 0f
            visibility = View.GONE
        }
        outer.addView(micPulseRing)

        // Circular Orb Button (54dp x 54dp)
        orbInnerButton = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(orbPx, orbPx).apply {
                gravity = Gravity.CENTER
            }
        }

        // Vibrant Crimson Red Orb matching user screenshot
        orbBg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#C81E2E"), // Crimson Red (screenshot theme)
                Color.parseColor("#DC2626"),
                Color.parseColor("#991B1B")
            )
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(dpToPx(1), Color.parseColor("#4DFFFFFF"))
        }
        orbInnerButton.background = orbBg

        // Sleek Vector Microphone Icon View (Pure white vector icon matching screenshot)
        orbMicView = SleekMicIconView(this).apply {
            val iconSize = dpToPx(30)
            layoutParams = FrameLayout.LayoutParams(iconSize, iconSize).apply {
                gravity = Gravity.CENTER
            }
        }
        orbInnerButton.addView(orbMicView)

        // Small Mode Color Badge Dot at top-right
        modeBadgeDot = View(this).apply {
            val dotSize = dpToPx(11)
            layoutParams = FrameLayout.LayoutParams(dotSize, dotSize).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = dpToPx(3)
                rightMargin = dpToPx(3)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(getModeColor(currentMode))
                setStroke(dpToPx(1), Color.WHITE)
            }
            val modeOrder = listOf("bangla", "formal", "support", "casual", "english")
            val modeTitles = mapOf(
                "bangla" to "বাংলা",
                "formal" to "অফিসিয়াল",
                "support" to "কাস্টমার সার্ভিস",
                "casual" to "বন্ধুসুলভ",
                "english" to "English"
            )
            setOnClickListener {
                if (!isProUser()) {
                    vibrate(30)
                    Toast.makeText(this@FloatingOverlayService, "অন্যান্য মোড ব্যবহারের জন্য Pro নিন", Toast.LENGTH_SHORT).show()
                    collapseAllStrips()
                    openUpgradeScreen()
                    return@setOnClickListener
                }
                val currentIndex = modeOrder.indexOf(currentMode).let { if (it >= 0) it else 0 }
                val nextIndex = (currentIndex + 1) % modeOrder.size
                val newMode = modeOrder[nextIndex]
                setToneMode(newMode)
                vibrate(25)
                val title = modeTitles[newMode] ?: newMode
                Toast.makeText(this@FloatingOverlayService, "মোড: $title", Toast.LENGTH_SHORT).show()
            }
        }
        orbInnerButton.addView(modeBadgeDot)

        outer.addView(orbInnerButton)
        return outer
    }

    private fun isProUser(): Boolean {
        return try {
            val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            prefs.getBoolean("flutter.vf_is_pro", false)
        } catch (_: Exception) {
            false
        }
    }

    private fun getDailyUsageCount(): Long {
        return try {
            val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val savedDate = prefs.getString("flutter.vf_daily_date", "") ?: ""
            if (savedDate == todayStr) {
                prefs.getLong("flutter.vf_daily_count", 0L)
            } else {
                0L
            }
        } catch (_: Exception) {
            0L
        }
    }

    private fun incrementNativeDailyCount(): Long {
        return try {
            val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val savedDate = prefs.getString("flutter.vf_daily_date", "") ?: ""
            var count = if (savedDate == todayStr) prefs.getLong("flutter.vf_daily_count", 0L) else 0L
            count += 1
            prefs.edit()
                .putString("flutter.vf_daily_date", todayStr)
                .putLong("flutter.vf_daily_count", count)
                .apply()
            count
        } catch (_: Exception) {
            1L
        }
    }

    private fun openUpgradeScreen() {
        try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                putExtra("route", "upgrade")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (intent != null) {
                startActivity(intent)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open upgrade screen: ${e.message}")
        }
    }

    private fun openPermissionsScreen() {
        try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                putExtra("route", "permissions")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (intent != null) {
                startActivity(intent)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open permissions screen: ${e.message}")
        }
    }

    private fun injectOrCopyFinalText(text: String) {
        val ime = Talk2TypeKeyboardService.instance
        if (ime != null && ime.isInputViewShown) {
            ime.commitTranscribedText(text)
            Toast.makeText(this, "✓ কিবোর্ডে লেখা বসানো হয়েছে", Toast.LENGTH_SHORT).show()
        } else {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = ClipData.newPlainText("Talk2Type", text)
            cm?.setPrimaryClip(clip)
            Toast.makeText(this, "কপি হয়েছে — লেখার ঘরে চেপে ধরে পেস্ট করুন", Toast.LENGTH_LONG).show()
        }
    }

    private fun injectStreamingTextToActiveTarget(text: String, isComposing: Boolean) {
        val ime = Talk2TypeKeyboardService.instance
        if (ime != null && ime.isInputViewShown) {
            if (isComposing) {
                ime.onPartial(text)
            } else {
                ime.commitTranscribedText(text)
            }
        }
    }

    private fun getOrbContainerWidthPx(): Int = dpToPx(customOrbSizeDp) + dpToPx(24)

    private fun expandedStripWidthPx(): Int {
        val screenWidth = getRealScreenWidth()
        val orbWidth = getOrbContainerWidthPx()
        val edgeMargins = dpToPx(16) // 8dp margin on each side
        val maxAvailable = screenWidth - orbWidth - edgeMargins
        val targetPx = dpToPx(270)
        return minOf(targetPx, maxOf(dpToPx(160), maxAvailable))
    }

    private fun totalExpandedWidthPx(): Int = expandedStripWidthPx() + getOrbContainerWidthPx()

    fun collapseAllStrips() {
        mainHandler.post {
            hideStripRunnable?.let { mainHandler.removeCallbacks(it) }
            hideRewriteRunnable?.let { mainHandler.removeCallbacks(it) }
            hideUndoRunnable?.let { mainHandler.removeCallbacks(it) }
            if (isModeStripVisible) {
                toggleModeStrip(false)
            }
            if (isRewriteMenuVisible) {
                toggleRewriteMenu(false)
            }
            hideUndoPill()
        }
    }

    private fun scheduleStripAutoCollapse() {
        hideStripRunnable?.let { mainHandler.removeCallbacks(it) }
        hideStripRunnable = Runnable {
            if (currentState != "recording") {
                toggleModeStrip(false)
            }
        }
        mainHandler.postDelayed(hideStripRunnable!!, 5000)
    }

    /**
     * Builds the clean 5-mode pill strip: বাংলা, অফিস, সাপোর্ট, আড্ডা, EN
     * Wrapped in a HorizontalScrollView so it never overflows even on 360dp screens.
     */
    private fun buildModeStrip(): View {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                expandedStripWidthPx(),
                dpToPx(40)
            ).apply {
                setMargins(dpToPx(2), 0, dpToPx(2), 0)
            }
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(4), dpToPx(2), dpToPx(4), dpToPx(2))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(38)
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(19).toFloat()
                setColor(Color.parseColor("#F218181B")) // 95% opacity Zinc-900
                setStroke(dpToPx(1), Color.parseColor("#3F3F46"))
            }
        }

        val modes = listOf(
            Triple("bangla", "বাংলা", "বাংলা"),
            Triple("formal", "অফিস", "অফিসিয়াল"),
            Triple("support", "সাপোর্ট", "কাস্টমার সার্ভিস"),
            Triple("casual", "আড্ডা", "বন্ধুসুলভ"),
            Triple("english", "EN", "English")
        )

        for ((key, shortLabel, title) in modes) {
            val pill = TextView(this).apply {
                text = shortLabel
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
                isClickable = true
                isFocusable = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpToPx(30)
                ).apply {
                    setMargins(dpToPx(2), 0, dpToPx(2), 0)
                }
                var pDownX = 0f
                var pDownY = 0f
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            pDownX = event.rawX
                            pDownY = event.rawY
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val dist = Math.hypot((event.rawX - pDownX).toDouble(), (event.rawY - pDownY).toDouble())
                            if (dist < dpToPx(14)) {
                                if (key != "bangla" && !isProUser()) {
                                    vibrate(35)
                                    Toast.makeText(
                                        this@FloatingOverlayService,
                                        "এটি Pro ফিচার — আনলক করতে Pro নিন",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    collapseAllStrips()
                                    openUpgradeScreen()
                                    return@setOnTouchListener true
                                }
                                vibrate(25)
                                setToneMode(key)
                                scheduleStripAutoCollapse()
                                Toast.makeText(
                                    this@FloatingOverlayService,
                                    "মোড: $title",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            true
                        }
                        else -> true
                    }
                }
            }
            pillViews[key] = pill
            strip.addView(pill)
        }

        // Pro Action Pill: "✨" (Rewrite existing text)
        val rewritePill = TextView(this).apply {
            text = if (isProUser()) "✨" else "✨ 🔒"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
            isClickable = true
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(30)
            ).apply {
                setMargins(dpToPx(2), 0, dpToPx(2), 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(15).toFloat()
                setColor(Color.parseColor("#33F59E0B"))
                setStroke(dpToPx(1), Color.parseColor("#F59E0B"))
            }
            setTextColor(Color.parseColor("#FDE68A"))
            var pDownX = 0f
            var pDownY = 0f
            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        pDownX = event.rawX
                        pDownY = event.rawY
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dist = Math.hypot((event.rawX - pDownX).toDouble(), (event.rawY - pDownY).toDouble())
                        if (dist < dpToPx(14)) {
                            vibrate(25)
                            handleRewriteTrigger()
                        }
                        true
                    }
                    else -> true
                }
            }
        }
        pillViews["rewrite"] = rewritePill
        strip.addView(rewritePill)

        scroll.addView(strip)
        updatePillsUi()
        return scroll
    }

    /**
     * Builds the Rewrite Action Menu: সুন্দর করো · ইংরেজি করো · ছোট করো · অফিসিয়াল করো · কাস্টমার রিপ্লাই
     */
    private fun buildRewriteMenu(): View {
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                expandedStripWidthPx(),
                dpToPx(40)
            ).apply {
                setMargins(dpToPx(2), 0, dpToPx(2), 0)
            }
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(4), dpToPx(2), dpToPx(4), dpToPx(2))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(38)
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(19).toFloat()
                setColor(Color.parseColor("#F218181B"))
                setStroke(dpToPx(1), Color.parseColor("#6366F1"))
            }
        }

        // Close button
        val closeBtn = TextView(this).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#A1A1AA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dpToPx(8), dpToPx(4), dpToPx(8), dpToPx(4))
            isClickable = true
            isFocusable = false
            setOnClickListener {
                vibrate(20)
                toggleRewriteMenu(false)
            }
        }
        strip.addView(closeBtn)

        val rewriteOptions = listOf(
            Triple("fix", "✨ সুন্দর করো", "সুন্দর করো"),
            Triple("english", "🌐 ইংরেজি করো", "ইংরেজি করো"),
            Triple("shorten", "✂️ ছোট করো", "ছোট করো"),
            Triple("formal", "👔 অফিসিয়াল করো", "অফিসিয়াল"),
            Triple("support", "💬 কাস্টমার রিপ্লাই", "কাস্টমার রিপ্লাই")
        )

        for ((actionKey, label, shortName) in rewriteOptions) {
            val optView = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
                isClickable = true
                isFocusable = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dpToPx(30)
                ).apply {
                    setMargins(dpToPx(2), 0, dpToPx(2), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpToPx(15).toFloat()
                    setColor(Color.parseColor("#27272A"))
                    setStroke(dpToPx(1), Color.parseColor("#3F3F46"))
                }
                var pDownX = 0f
                var pDownY = 0f
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            pDownX = event.rawX
                            pDownY = event.rawY
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val dist = Math.hypot((event.rawX - pDownX).toDouble(), (event.rawY - pDownY).toDouble())
                            if (dist < dpToPx(14)) {
                                vibrate(25)
                                executeRewriteAction(actionKey, shortName)
                            }
                            true
                        }
                        else -> true
                    }
                }
            }
            strip.addView(optView)
        }

        scroll.addView(strip)
        return scroll
    }

    /**
     * Builds the 5s Undo ("ফেরত আনুন") floating button
     */
    private fun buildUndoPill(): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpToPx(32)
            ).apply {
                setMargins(dpToPx(4), 0, dpToPx(4), 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(16).toFloat()
                setColor(Color.parseColor("#DC2626"))
                setStroke(dpToPx(1), Color.parseColor("#FCA5A5"))
            }
            val icon = TextView(this@FloatingOverlayService).apply {
                text = "↩ "
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
            val label = TextView(this@FloatingOverlayService).apply {
                text = "ফেরত আনুন"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, Typeface.BOLD)
            }
            addView(icon)
            addView(label)

            isClickable = true
            isFocusable = false

            setOnClickListener {
                vibrate(30)
                if (undoOriginalText.isNotEmpty()) {
                    injectOrCopyFinalText(undoOriginalText)
                    Toast.makeText(this@FloatingOverlayService, "আগের লেখা ফেরত আনা হয়েছে", Toast.LENGTH_SHORT).show()
                    undoOriginalText = ""
                }
                hideUndoPill()
            }
        }
    }

    private fun showUndoPill() {
        hideUndoRunnable?.let { mainHandler.removeCallbacks(it) }
        undoContainer.visibility = View.VISIBLE
        updateLayout()
        hideUndoRunnable = Runnable {
            hideUndoPill()
        }
        mainHandler.postDelayed(hideUndoRunnable!!, 5000)
    }

    private fun hideUndoPill() {
        hideUndoRunnable?.let { mainHandler.removeCallbacks(it) }
        undoContainer.visibility = View.GONE
        updateLayout()
    }

    private fun toggleRewriteMenu(show: Boolean) {
        isRewriteMenuVisible = show
        hideRewriteRunnable?.let { mainHandler.removeCallbacks(it) }

        val screenWidth = getRealScreenWidth()
        val curX = layoutParams?.x ?: 0
        val isNearRight = (curX + (getOrbContainerWidthPx() / 2) > screenWidth / 2)
        val stripWidth = expandedStripWidthPx()
        val totalExpandedPx = totalExpandedWidthPx()

        if (show) {
            wakeFromGhostMode()
            if (isModeStripVisible) {
                modeStripContainer.visibility = View.GONE
                isModeStripVisible = false
            }
            undoContainer.visibility = View.GONE

            rewriteMenuContainer.layoutParams = LinearLayout.LayoutParams(
                stripWidth,
                dpToPx(40)
            ).apply {
                setMargins(dpToPx(2), 0, dpToPx(2), 0)
            }
            rewriteMenuContainer.visibility = View.VISIBLE
            if (isNearRight) {
                layoutParams?.x = maxOf(dpToPx(8), screenWidth - totalExpandedPx - dpToPx(8))
            } else {
                layoutParams?.x = dpToPx(8)
            }
            updateLayout()

            hideRewriteRunnable = Runnable {
                toggleRewriteMenu(false)
            }
            mainHandler.postDelayed(hideRewriteRunnable!!, 8000)
        } else {
            rewriteMenuContainer.visibility = View.GONE
            if (isNearRight) {
                layoutParams?.x = maxOf(dpToPx(8), screenWidth - getOrbContainerWidthPx() - dpToPx(8))
            } else {
                layoutParams?.x = dpToPx(8)
            }
            updateLayout()
            scheduleGhostMode(2000L)
        }
    }

    private fun handleRewriteTrigger() {
        if (!isProUser()) {
            vibrate(35)
            Toast.makeText(this, "লেখা ঠিক করার ফিচারটি Pro — আনলক করতে Pro নিন", Toast.LENGTH_SHORT).show()
            collapseAllStrips()
            openUpgradeScreen()
            return
        }

        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
        if (clip.isBlank()) {
            Toast.makeText(this, "ক্লিপবোর্ডে কোনো লেখা নেই (লেখা কপি করে ট্রাই করুন)", Toast.LENGTH_SHORT).show()
            return
        }

        toggleRewriteMenu(true)
    }

    private fun executeRewriteAction(actionKey: String, actionLabel: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
        val isSelection = false
        if (text.isBlank()) {
            Toast.makeText(this, "ক্লিপবোর্ডে কোনো লেখা নেই", Toast.LENGTH_SHORT).show()
            toggleRewriteMenu(false)
            return
        }

        val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val primaryKey = prefs.getString("flutter.vf_primary_gemini_api_key", null)
            ?: prefs.getString("flutter.vf_gemini_api_key", null)
        val backupKey = prefs.getString("flutter.vf_backup_gemini_api_key", null)

        val validPrimaryKey = if (!primaryKey.isNullOrBlank() && primaryKey != "YOUR_TEST_GEMINI_KEY") primaryKey.trim() else null
        val validBackupKey = if (!backupKey.isNullOrBlank() && backupKey != "YOUR_TEST_GEMINI_KEY" && backupKey != validPrimaryKey) backupKey.trim() else null

        if (validPrimaryKey == null && validBackupKey == null) {
            Toast.makeText(this, "এই ফিচারের জন্য Gemini API key দরকার — সেটিংসে key দিন", Toast.LENGTH_LONG).show()
            toggleRewriteMenu(false)
            return
        }

        toggleRewriteMenu(false)
        setOrbState("processing")
        Toast.makeText(this, "$actionLabel করা হচ্ছে...", Toast.LENGTH_SHORT).show()

        Thread {
            var result = ""
            if (validPrimaryKey != null) {
                try {
                    result = callGeminiRewrite(text, actionKey, validPrimaryKey)
                } catch (e: Exception) {
                    Log.w(TAG, "Primary Gemini rewrite failed: ${e.message}")
                }
            }
            if (result.isBlank() && validBackupKey != null) {
                try {
                    result = callGeminiRewrite(text, actionKey, validBackupKey)
                } catch (e: Exception) {
                    Log.w(TAG, "Backup Gemini rewrite failed: ${e.message}")
                }
            }

            mainHandler.post {
                if (result.isNotBlank() && !result.equals(text, ignoreCase = true)) {
                    undoOriginalText = text
                    undoIsSelection = isSelection

                    injectOrCopyFinalText(result)
                    val success = true
                    if (success) {
                        setOrbState("success")
                        playAudioCue(false)
                        showUndoPill()
                        Toast.makeText(this@FloatingOverlayService, "লেখা পরিবর্তন করা হয়েছে — ফেরত আনতে '↩ ফেরত আনুন' চাপুন", Toast.LENGTH_LONG).show()
                    } else {
                        setOrbState("error")
                        Toast.makeText(this@FloatingOverlayService, "লেখা পরিবর্তন করা যায়নি", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    setOrbState("error")
                    Toast.makeText(this@FloatingOverlayService, "কোনো পরিবর্তন পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun callGeminiRewrite(text: String, actionKey: String, apiKey: String): String {
        val systemPrompt = when (actionKey) {
            "fix" -> "You are an expert editor. Fix any spelling, punctuation, grammar, and wording errors in the following text. Preserve the original language and core meaning. Return ONLY the improved text with no explanations, greetings, or quotes."
            "english" -> "You are an expert translator. Translate the following text into natural, fluent, grammatically correct English. Return ONLY the English translation with no explanations, greetings, or quotes."
            "shorten" -> "You are a concise writing assistant. Shorten and summarize the following text to be brief, clear, and direct while retaining essential information. Preserve the original language. Return ONLY the concise text with no explanations, greetings, or quotes."
            "formal" -> "You are a professional communications assistant. Rewrite the following text into polished, polite, official/corporate formal business Bengali. Return ONLY the formal Bengali text with no explanations, greetings, or quotes."
            "support" -> "You are a professional customer support representative. Transform the following text into a polite, warm, helpful, and solution-oriented Bengali customer service message. Return ONLY the customer service response with no explanations, greetings, or quotes."
            else -> "Improve the following text. Output ONLY the improved text."
        }

        val models = getActiveGeminiModels()
        for (model in models) {
            try {
                val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("x-goog-api-key", apiKey.trim())
                conn.connectTimeout = 3500
                conn.readTimeout = 5000
                conn.doOutput = true

                val jsonBody = org.json.JSONObject().apply {
                    put("systemInstruction", org.json.JSONObject().apply {
                        put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", systemPrompt)))
                    })
                    put("contents", org.json.JSONArray().put(org.json.JSONObject().apply {
                        put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", text)))
                    }))
                    put("generationConfig", org.json.JSONObject().apply {
                        put("temperature", 0.2)
                        put("maxOutputTokens", 1024)
                    })
                }

                conn.outputStream.use { os ->
                    os.write(jsonBody.toString().toByteArray(Charsets.UTF_8))
                }

                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().use { it.readText() }
                    val root = org.json.JSONObject(response)
                    val candidates = root.optJSONArray("candidates")
                    val firstCandidate = candidates?.optJSONObject(0)
                    val content = firstCandidate?.optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    val resultPart = parts?.optJSONObject(0)
                    val resText = resultPart?.optString("text")?.trim()
                    if (!resText.isNullOrBlank()) {
                        return resText
                    }
                } else {
                    if (conn.responseCode == 404) {
                        markModelUnavailable(model)
                    }
                    Log.w(TAG, "Gemini rewrite ($model) HTTP: ${conn.responseCode}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini rewrite ($model) error: ${e.message}")
            }
        }
        return ""
    }

    private fun getModeColor(mode: String): Int {
        return Color.parseColor(when (mode.lowercase().trim()) {
            "english", "en", "bangla_to_english", "english_translate" -> "#3B82F6"
            "formal", "office_formal" -> "#8B5CF6"
            "support", "customer_support" -> "#10B981"
            "casual", "friend_casual" -> "#F59E0B"
            else -> "#C81E2E"
        })
    }

    /**
     * Touch listener handling Dragging and Tapping (Start/Stop Recording).
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun setupOrbTouchListener() {
        val dragSlopPx = dpToPx(12)

        orbContainer.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    wakeFromGhostMode()
                    snapAnimator?.cancel()
                    initialX = layoutParams?.x ?: 0
                    initialY = layoutParams?.y ?: 0
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    longPressTriggered = false

                    longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                    longPressRunnable = Runnable {
                        if (!isDragging) {
                            longPressTriggered = true
                            vibrate(50)
                            handleRewriteTrigger()
                        }
                    }
                    mainHandler.postDelayed(longPressRunnable!!, 500)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    val dist = Math.hypot(dx.toDouble(), dy.toDouble())

                    if (dist > dragSlopPx) {
                        longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                        isDragging = true
                        layoutParams?.x = initialX + dx
                        layoutParams?.y = initialY + dy
                        updateLayout()
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressRunnable?.let { mainHandler.removeCallbacks(it) }

                    if (longPressTriggered) {
                        isDragging = false
                        return@setOnTouchListener true
                    }

                    if (isDragging) {
                        snapToNearestEdge()
                    } else {
                        // Quick Tap: Toggle Voice Input
                        Log.i(TAG, "Mic Orb clicked! currentState: $currentState")
                        vibrate(35)
                        handleOrbClick()
                    }

                    isDragging = false
                    true
                }

                else -> false
            }
        }
    }

    private fun handleOrbClick() {
        if (isAwaitingClearConfirmation) {
            isAwaitingClearConfirmation = false
            clearConfirmationTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            committedText = ""
            currentPartialText = ""
            val combined = buildLiveText(baseText, "", "")
            injectStreamingTextToActiveTarget(combined, false)
            vibrate(50)
            Toast.makeText(this, "টাইপ করা সব লেখা মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
            updateOrbIcon()
            return
        }

        if (isRewriteMenuVisible) {
            toggleRewriteMenu(false)
            return
        }

        when (currentState) {
            "recording" -> {
                stopVoiceInput()
            }
            "idle" -> {
                FreeTrialManager.refreshAsyncIfStale(this)
                if (!isProUser()) {
                    if (FreeTrialManager.isTrialLocked(this)) {
                        vibrate(50)
                        Toast.makeText(this, "ফ্রি ট্রায়ালের মেয়াদ শেষ — Pro অ্যাক্টিভেট করুন", Toast.LENGTH_LONG).show()
                        openUpgradeScreen()
                        return
                    }
                    val count = getDailyUsageCount()
                    val limit = FreeTrialManager.getEffectiveDailyLimit(this)
                    if (count >= limit) {
                        vibrate(50)
                        Toast.makeText(this, "আজকের ফ্রি সীমা শেষ — Pro নিন", Toast.LENGTH_LONG).show()
                        openUpgradeScreen()
                        return
                    }
                }
                // Tapping the floating orb expands the mode strip and starts voice input!
                toggleModeStrip(true)
                startVoiceInput()
            }
            "processing" -> {
                // If user clicks while processing, cancel and reset immediately
                setOrbState("idle")
                toggleModeStrip(false)
            }
            "success", "error" -> {
                FreeTrialManager.refreshAsyncIfStale(this)
                if (!isProUser()) {
                    if (FreeTrialManager.isTrialLocked(this)) {
                        vibrate(50)
                        Toast.makeText(this, "ফ্রি ট্রায়ালের মেয়াদ শেষ — Pro অ্যাক্টিভেট করুন", Toast.LENGTH_LONG).show()
                        openUpgradeScreen()
                        return
                    }
                    val count = getDailyUsageCount()
                    val limit = FreeTrialManager.getEffectiveDailyLimit(this)
                    if (count >= limit) {
                        vibrate(50)
                        Toast.makeText(this, "আজকের ফ্রি সীমা শেষ — Pro নিন", Toast.LENGTH_LONG).show()
                        openUpgradeScreen()
                        return
                    }
                }
                toggleModeStrip(true)
                startVoiceInput()
            }
        }
    }

    private fun toggleModeStrip(show: Boolean? = null) {
        val targetShow = show ?: !isModeStripVisible
        isModeStripVisible = targetShow

        hideStripRunnable?.let { mainHandler.removeCallbacks(it) }

        val screenWidth = getRealScreenWidth()
        val curX = layoutParams?.x ?: 0
        val isNearRight = (curX + (getOrbContainerWidthPx() / 2) > screenWidth / 2)
        val stripWidth = expandedStripWidthPx()
        val totalExpandedPx = totalExpandedWidthPx()

        if (targetShow) {
            wakeFromGhostMode()
            if (isRewriteMenuVisible) {
                toggleRewriteMenu(false)
            }
            undoContainer.visibility = View.GONE
            modeStripContainer.layoutParams = LinearLayout.LayoutParams(
                stripWidth,
                dpToPx(40)
            ).apply {
                setMargins(dpToPx(2), 0, dpToPx(2), 0)
            }
            modeStripContainer.visibility = View.VISIBLE
            updatePillsUi()
            if (isNearRight) {
                layoutParams?.x = maxOf(dpToPx(8), screenWidth - totalExpandedPx - dpToPx(8))
            } else {
                layoutParams?.x = dpToPx(8)
            }
            updateLayout()

            // If not recording, auto-collapse after 5 seconds of inactivity
            scheduleStripAutoCollapse()
        } else {
            modeStripContainer.visibility = View.GONE
            if (isNearRight) {
                layoutParams?.x = maxOf(dpToPx(8), screenWidth - getOrbContainerWidthPx() - dpToPx(8))
            } else {
                layoutParams?.x = dpToPx(8)
            }
            updateLayout()
            scheduleGhostMode(2000L)
        }
    }

    private fun snapToNearestEdge() {
        val currentX = layoutParams?.x ?: 0
        val screenWidth = getRealScreenWidth()
        val isAnyExpanded = isModeStripVisible || isRewriteMenuVisible || (undoContainer.visibility == View.VISIBLE)
        val totalWidth = if (isAnyExpanded) totalExpandedWidthPx() else getOrbContainerWidthPx()
        val edgeMargin = dpToPx(8)

        val targetX = if (currentX + (totalWidth / 2) < (screenWidth / 2)) {
            edgeMargin
        } else {
            maxOf(edgeMargin, screenWidth - totalWidth - edgeMargin)
        }

        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(currentX, targetX).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                layoutParams?.x = animator.animatedValue as Int
                updateLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isAnyExpanded && currentState == "idle") {
                        scheduleGhostMode(2000L)
                    }
                }
            })
            start()
        }
    }

    // --- Option B: Edge Docking & Ghost Mode (Universal for all keyboards) ---
    private var ghostDockRunnable: Runnable? = null
    private var isGhostDocked = false
    private val GHOST_ALPHA = 0.35f
    private val ACTIVE_ALPHA = 1.0f

    private fun scheduleGhostMode(delayMs: Long = 2500L) {
        cancelGhostModeSchedule()
        if (currentState != "idle" || isDragging || isModeStripVisible || isRewriteMenuVisible || (undoContainer.visibility == View.VISIBLE)) {
            return
        }
        ghostDockRunnable = Runnable {
            dockToEdgeGhost()
        }
        mainHandler.postDelayed(ghostDockRunnable!!, delayMs)
    }

    private fun cancelGhostModeSchedule() {
        ghostDockRunnable?.let { mainHandler.removeCallbacks(it) }
        ghostDockRunnable = null
    }

    private fun wakeFromGhostMode() {
        cancelGhostModeSchedule()
        if (isGhostDocked) {
            isGhostDocked = false
            orbContainer.animate().alpha(ACTIVE_ALPHA).setDuration(150).start()
            untuckFromEdge()
        } else {
            orbContainer.animate().alpha(ACTIVE_ALPHA).setDuration(150).start()
        }
    }

    private fun dockToEdgeGhost() {
        if (currentState != "idle" || isDragging || isModeStripVisible || isRewriteMenuVisible || (undoContainer.visibility == View.VISIBLE)) {
            return
        }
        val currentX = layoutParams?.x ?: 0
        val screenWidth = getRealScreenWidth()
        val totalWidth = getOrbContainerWidthPx()
        val isLeft = (currentX + totalWidth / 2) < (screenWidth / 2)

        // Tuck partially into edge so only a compact rim/tab remains on the screen bezel
        val tuckPx = dpToPx(20)
        val targetX = if (isLeft) {
            -tuckPx
        } else {
            screenWidth - totalWidth + tuckPx
        }

        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(currentX, targetX).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                layoutParams?.x = animator.animatedValue as Int
                updateLayout()
            }
            start()
        }

        orbContainer.animate().alpha(GHOST_ALPHA).setDuration(250).start()
        isGhostDocked = true
    }

    private fun untuckFromEdge() {
        val currentX = layoutParams?.x ?: 0
        val screenWidth = getRealScreenWidth()
        val totalWidth = getOrbContainerWidthPx()
        val isLeft = (currentX + totalWidth / 2) < (screenWidth / 2)
        val edgeMargin = dpToPx(4)

        val targetX = if (isLeft) {
            edgeMargin
        } else {
            maxOf(edgeMargin, screenWidth - totalWidth - edgeMargin)
        }

        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(currentX, targetX).apply {
            duration = 160
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                layoutParams?.x = animator.animatedValue as Int
                updateLayout()
            }
            start()
        }
    }

    private fun updateLayout() {
        try {
            windowManager?.updateViewLayout(overlayRoot, layoutParams)
        } catch (_: Exception) {}
    }

    private var isOverlayVisibleOnScreen = false

    fun updateOverlayVisibility(visible: Boolean) {
        mainHandler.post {
            // Never hide while recording so user can finish speaking and paste text!
            if (!visible && currentState == "recording") {
                return@post
            }
            if (isOverlayVisibleOnScreen == visible) return@post
            isOverlayVisibleOnScreen = visible

            if (visible) {
                overlayRoot?.visibility = View.VISIBLE
                updateLayout()
            } else {
                collapseAllStrips()
                overlayRoot?.visibility = View.GONE
                updateLayout()
            }
        }
    }

    fun setEngineStatus(engine: String) {
        mainHandler.post {
            if (engine.contains("Auto-Switched", ignoreCase = true)) {
                Toast.makeText(this, "⚡ $engine", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun updateProStatus(isPro: Boolean) {
        mainHandler.post {
            try {
                val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
                prefs.edit().putBoolean("flutter.vf_is_pro", isPro).apply()
            } catch (_: Exception) {}
            updatePillsUi()
        }
    }

    private fun updatePillsUi() {
        mainHandler.post {
            val isPro = isProUser()
            for ((key, pill) in pillViews) {
                if (key == "rewrite") {
                    pill.text = if (isPro) "✨" else "✨ 🔒"
                    val bg = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dpToPx(15).toFloat()
                        setColor(Color.parseColor("#33F59E0B"))
                        setStroke(dpToPx(1), Color.parseColor("#F59E0B"))
                    }
                    pill.background = bg
                    pill.setTextColor(Color.parseColor("#FDE68A"))
                    continue
                }
                val isSelected = (key == currentMode)
                val isLocked = (!isPro && key != "bangla")
                val shortLabel = when (key) {
                    "bangla" -> "বাংলা"
                    "formal" -> if (isLocked) "অফিস 🔒" else "অফিস"
                    "support" -> if (isLocked) "সাপোর্ট 🔒" else "সাপোর্ট"
                    "casual" -> if (isLocked) "আড্ডা 🔒" else "আড্ডা"
                    "english" -> if (isLocked) "EN 🔒" else "EN"
                    else -> key
                }
                pill.text = shortLabel

                val bg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpToPx(15).toFloat()
                    if (isSelected) {
                        setColor(getModeColor(key))
                    } else {
                        setColor(Color.parseColor("#27272A"))
                    }
                }
                pill.background = bg
                pill.setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#A1A1AA"))
                pill.paint.isFakeBoldText = isSelected
            }

            // Update badge dot on the orb
            (modeBadgeDot.background as? GradientDrawable)?.setColor(getModeColor(currentMode))
        }
    }

    fun setToneMode(mode: String, persist: Boolean = true) {
        currentMode = when (mode.lowercase().trim()) {
            "formal", "office_formal" -> "formal"
            "support", "customer_support" -> "support"
            "casual", "friend_casual" -> "casual"
            "english", "en", "bangla_to_english", "english_translate" -> "english"
            "bangla", "guchiye", "sundor", "clean_bangla", "hubohu" -> "bangla"
            else -> "bangla"
        }

        if (persist) {
            try {
                val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
                prefs.edit().putString("flutter.vf_active_mode", currentMode).apply()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to persist active mode: ${e.message}")
            }
        }

        if (voicePipeline?.isListening == true) {
            voicePipeline?.stopVoiceInput()
            val modeToUse = if (currentMode == "bangla") "sundor" else currentMode
            voicePipeline?.startVoiceInput(modeToUse)
        }

        updatePillsUi()
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private var isUsingSpeechRecognizer = false
    private var isContinuousRecording = false
    private var baseText = ""
    private var committedText = ""
    private var currentPartialText = ""

    private fun createSpeechRecognizerSafe(): SpeechRecognizer? {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            try {
                val r = SpeechRecognizer.createSpeechRecognizer(this)
                if (r != null) return r
            } catch (e: Exception) {
                Log.w(TAG, "Default createSpeechRecognizer failed: ${e.message}")
            }
        }

        val candidates = listOf(
            android.content.ComponentName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"),
            android.content.ComponentName("com.google.android.tts", "com.google.android.apps.speech.tts.googletts.service.GoogleTTSService")
        )
        for (comp in candidates) {
            try {
                val r = SpeechRecognizer.createSpeechRecognizer(this, comp)
                if (r != null) {
                    Log.i(TAG, "Created SpeechRecognizer with candidate: $comp")
                    return r
                }
            } catch (_: Exception) {}
        }

        return try {
            SpeechRecognizer.createSpeechRecognizer(this)
        } catch (_: Exception) {
            null
        }
    }

    private var hasShownMissingGeminiKeyToast = false

    private fun getVoiceEngine(): String {
        val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        return prefs.getString("flutter.vf_voice_engine", "live") ?: "live"
    }

    private fun isAiEngineMode(): Boolean {
        val engine = getVoiceEngine()
        if (engine != "ai" && engine != "accurate") {
            return false
        }
        // Pro only
        if (!isProUser()) {
            return false
        }
        // Requires a Gemini key
        val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val primaryKey = prefs.getString("flutter.vf_primary_gemini_api_key", null)
            ?: prefs.getString("flutter.vf_gemini_api_key", null)
        val backupKey = prefs.getString("flutter.vf_backup_gemini_api_key", null)
        val hasGemini = (!primaryKey.isNullOrBlank() && primaryKey.trim().length > 10) ||
                        (!backupKey.isNullOrBlank() && backupKey.trim().length > 10)
        if (!hasGemini) {
            if (!hasShownMissingGeminiKeyToast) {
                hasShownMissingGeminiKeyToast = true
                mainHandler.post {
                    Toast.makeText(
                        this,
                        "AI ইঞ্জিনের জন্য Gemini API key দিন — দ্রুত মোডে চলছে",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            return false
        }
        return true
    }

    private fun startVoiceInput() {
        val modeToUse = if (currentMode == "bangla") "sundor" else currentMode
        Log.i(TAG, "startVoiceInput called. mode=$modeToUse")
        voicePipeline?.startVoiceInput(modeToUse)
    }

    private fun stopVoiceInput() {
        Log.i(TAG, "stopVoiceInput called")
        voicePipeline?.stopVoiceInput()
    }

    // Voice Command Definitions (Pro-only table)
    enum class VoiceCommandType {
        NEW_LINE,
        DARI,
        COMMA,
        QUESTION_MARK,
        DELETE_LAST_SENTENCE,
        CLEAR_SESSION
    }

    data class VoiceCommandEntry(
        val triggers: List<String>,
        val type: VoiceCommandType,
        val replacement: String? = null
    )

    sealed class VoiceCommandAction {
        data class AppendText(val text: String) : VoiceCommandAction()
        object DeleteLastSentence : VoiceCommandAction()
        object RequestClearConfirmation : VoiceCommandAction()
    }

    private val voiceCommandTable = listOf(
        VoiceCommandEntry(
            triggers = listOf("নতুন লাইন", "নতুন প্যারা", "new line", "newline"),
            type = VoiceCommandType.NEW_LINE,
            replacement = "\n"
        ),
        VoiceCommandEntry(
            triggers = listOf("দাঁড়ি", "দাড়ি", "পূর্ণচ্ছেদ", "ফুলস্টপ", "full stop", "period"),
            type = VoiceCommandType.DARI,
            replacement = "। "
        ),
        VoiceCommandEntry(
            triggers = listOf("কমা", "comma"),
            type = VoiceCommandType.COMMA,
            replacement = ", "
        ),
        VoiceCommandEntry(
            triggers = listOf("প্রশ্নবোধক", "প্রশ্নচিহ্ন", "question mark"),
            type = VoiceCommandType.QUESTION_MARK,
            replacement = "? "
        ),
        VoiceCommandEntry(
            triggers = listOf("শেষ বাক্য মুছো", "শেষ বাক্য ডিলিট", "আগের বাক্য মুছো", "delete last sentence"),
            type = VoiceCommandType.DELETE_LAST_SENTENCE
        ),
        VoiceCommandEntry(
            triggers = listOf("সব মুছো", "সব ডিলিট", "সব মুছুন", "clear all", "delete all"),
            type = VoiceCommandType.CLEAR_SESSION
        )
    )

    private var isAwaitingClearConfirmation: Boolean = false
    private var clearConfirmationTimeoutRunnable: Runnable? = null

    private fun evaluateVoiceCommand(rawSegment: String): VoiceCommandAction {
        // Voice commands are Pro-only
        if (!isProUser()) {
            return VoiceCommandAction.AppendText(rawSegment)
        }

        val cleaned = rawSegment.trim().replace(Regex("[.。?!\n]+$"), "").trim()
        val lower = cleaned.lowercase()

        // 1. Standalone command check
        for (cmd in voiceCommandTable) {
            for (trigger in cmd.triggers) {
                if (lower == trigger.lowercase() || cleaned == trigger) {
                    return when (cmd.type) {
                        VoiceCommandType.DELETE_LAST_SENTENCE -> VoiceCommandAction.DeleteLastSentence
                        VoiceCommandType.CLEAR_SESSION -> VoiceCommandAction.RequestClearConfirmation
                        else -> VoiceCommandAction.AppendText(cmd.replacement ?: "")
                    }
                }
            }
        }

        // 2. Utterance suffix check (e.g. "আমি ভালো আছি দাঁড়ি" or "কাল যাব নতুন লাইন")
        for (cmd in voiceCommandTable) {
            for (trigger in cmd.triggers) {
                val tLower = trigger.lowercase()
                if (lower.endsWith(" $tLower") || cleaned.endsWith(" $trigger")) {
                    val prefix = cleaned.substring(0, cleaned.length - trigger.length).trimEnd()
                    return when (cmd.type) {
                        VoiceCommandType.DELETE_LAST_SENTENCE -> VoiceCommandAction.DeleteLastSentence
                        VoiceCommandType.CLEAR_SESSION -> VoiceCommandAction.RequestClearConfirmation
                        VoiceCommandType.NEW_LINE -> VoiceCommandAction.AppendText("$prefix\n")
                        VoiceCommandType.DARI -> VoiceCommandAction.AppendText("$prefix। ")
                        VoiceCommandType.COMMA -> VoiceCommandAction.AppendText("$prefix, ")
                        VoiceCommandType.QUESTION_MARK -> VoiceCommandAction.AppendText("$prefix? ")
                    }
                }
            }
        }

        return VoiceCommandAction.AppendText(rawSegment)
    }

    private fun deleteLastCommittedSentence() {
        val text = committedText.trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "মুছার মতো কোনো বাক্য নেই", Toast.LENGTH_SHORT).show()
            return
        }

        val delimiters = listOf('।', '?', '!', '\n')
        var lastDelimiterIdx = -1
        val searchLimit = text.length - 1
        for (i in searchLimit - 1 downTo 0) {
            if (text[i] in delimiters) {
                lastDelimiterIdx = i
                break
            }
        }

        committedText = if (lastDelimiterIdx >= 0) {
            text.substring(0, lastDelimiterIdx + 1).trim()
        } else {
            ""
        }
        currentPartialText = ""
        val combined = buildLiveText(baseText, committedText, "")
        injectStreamingTextToActiveTarget(combined, false)
        Toast.makeText(this, "শেষ বাক্য মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
    }

    private fun requestClearSessionConfirmation() {
        isAwaitingClearConfirmation = true
        clearConfirmationTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        clearConfirmationTimeoutRunnable = Runnable {
            if (isAwaitingClearConfirmation) {
                isAwaitingClearConfirmation = false
                updateOrbIcon()
            }
        }
        mainHandler.postDelayed(clearConfirmationTimeoutRunnable!!, 3000)
        updateOrbIcon()
        Toast.makeText(this, "সব মুছতে ৩ সেকেন্ডের মধ্যে মাইকে চাপ দিন (✓)", Toast.LENGTH_LONG).show()
    }

    private fun updateOrbIcon() {
        mainHandler.post {
            if (isAwaitingClearConfirmation) {
                orbMicView.state = "confirm_clear"
                orbBg.colors = intArrayOf(
                    Color.parseColor("#059669"),
                    Color.parseColor("#10B981"),
                    Color.parseColor("#047857")
                )
            } else {
                orbMicView.state = currentState
                orbBg.colors = intArrayOf(
                    Color.parseColor("#C81E2E"),
                    Color.parseColor("#DC2626"),
                    Color.parseColor("#991B1B")
                )
            }
        }
    }

    private fun startContinuousVoiceTyping() {
        updateForegroundServiceType(true)
        isContinuousRecording = true
        isUsingSpeechRecognizer = true
        baseText = ""
        committedText = ""
        currentPartialText = ""

        playAudioCue(true)
        setOrbState("recording")
        when (currentMode) {
            "english" -> Toast.makeText(this, "বাংলায় বলুন... ইংরেজিতে অনুবাদ হবে 🌐", Toast.LENGTH_SHORT).show()
            "formal" -> Toast.makeText(this, "বাংলায় বলুন... অফিসিয়াল ভাষায় লেখা হবে 💼", Toast.LENGTH_SHORT).show()
            "support" -> Toast.makeText(this, "বাংলায় বলুন... কাস্টমার রিপ্লাই তৈরি হবে 🤝", Toast.LENGTH_SHORT).show()
            "casual" -> Toast.makeText(this, "বাংলায় বলুন... বন্ধুসুলভ ভাষায় লেখা হবে ☕", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(this, "বাংলায় বলুন... গুছিয়ে লেখা হবে ✍️", Toast.LENGTH_SHORT).show()
        }

        startListeningLoop()
    }

    private fun startListeningLoop() {
        if (!isContinuousRecording) return

        try {
            speechRecognizer?.let {
                try {
                    it.cancel()
                    it.destroy()
                } catch (_: Exception) {}
            }
            speechRecognizer = createSpeechRecognizerSafe()
            if (speechRecognizer == null) {
                Log.w(TAG, "SpeechRecognizer is null! Falling back to standard voice recording.")
                isUsingSpeechRecognizer = false
                startVoiceRecording()
                return
            }

            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    Log.d(TAG, "SpeechRecognizer onReadyForSpeech")
                }

                override fun onBeginningOfSpeech() {
                    Log.d(TAG, "SpeechRecognizer onBeginningOfSpeech")
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    Log.d(TAG, "SpeechRecognizer onEndOfSpeech")
                }

                override fun onError(error: Int) {
                    Log.w(TAG, "SpeechRecognizer onError: $error")
                    // CRUCIAL: Preserve current partial words so speech before brief pause is NEVER lost!
                    if (currentPartialText.isNotBlank()) {
                        val trimmed = currentPartialText.trim()
                        if (trimmed.isNotEmpty()) {
                            when (val cmdAction = evaluateVoiceCommand(trimmed)) {
                                is VoiceCommandAction.DeleteLastSentence -> deleteLastCommittedSentence()
                                is VoiceCommandAction.RequestClearConfirmation -> requestClearSessionConfirmation()
                                is VoiceCommandAction.AppendText -> {
                                    val textToAppend = cmdAction.text
                                    if (textToAppend.isNotEmpty()) {
                                        committedText = if (committedText.isEmpty()) textToAppend else "$committedText $textToAppend"
                                    }
                                }
                            }
                        }
                        currentPartialText = ""
                    }

                    if (isContinuousRecording) {
                        // Silently and quickly restart listening loop on pauses/timeouts
                        mainHandler.postDelayed({
                            if (isContinuousRecording) {
                                startListeningLoop()
                            }
                        }, 100)
                    } else {
                        setOrbState("idle")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim() ?: ""
                    if (partial.isNotEmpty() && isContinuousRecording) {
                        currentPartialText = partial
                        val combined = buildLiveText(baseText, committedText, currentPartialText)
                        injectStreamingTextToActiveTarget(combined, true)
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val segment = matches?.firstOrNull()?.trim() ?: ""
                    Log.i(TAG, "SpeechRecognizer segment onResults: '$segment'")
                    if (segment.isNotEmpty()) {
                        when (val cmdAction = evaluateVoiceCommand(segment)) {
                            is VoiceCommandAction.DeleteLastSentence -> {
                                vibrate(35)
                                deleteLastCommittedSentence()
                            }
                            is VoiceCommandAction.RequestClearConfirmation -> {
                                vibrate(40)
                                requestClearSessionConfirmation()
                            }
                            is VoiceCommandAction.AppendText -> {
                                val textToAppend = cmdAction.text
                                if (textToAppend.isNotEmpty()) {
                                    committedText = if (committedText.isEmpty()) {
                                        textToAppend
                                    } else if (textToAppend.startsWith("\n") || textToAppend.startsWith("।") || textToAppend.startsWith(",") || textToAppend.startsWith("?")) {
                                        "$committedText$textToAppend"
                                    } else {
                                        "$committedText $textToAppend"
                                    }
                                    currentPartialText = ""
                                    val combined = buildLiveText(baseText, committedText, "")
                                    injectStreamingTextToActiveTarget(combined, false)
                                }
                            }
                        }
                    } else if (currentPartialText.isNotBlank()) {
                        val trimmed = currentPartialText.trim()
                        when (val cmdAction = evaluateVoiceCommand(trimmed)) {
                            is VoiceCommandAction.DeleteLastSentence -> deleteLastCommittedSentence()
                            is VoiceCommandAction.RequestClearConfirmation -> requestClearSessionConfirmation()
                            is VoiceCommandAction.AppendText -> {
                                val textToAppend = cmdAction.text
                                if (textToAppend.isNotEmpty()) {
                                    committedText = if (committedText.isEmpty()) textToAppend else "$committedText $textToAppend"
                                }
                            }
                        }
                        currentPartialText = ""
                    }

                    if (isContinuousRecording) {
                        // Keep listening continuously!
                        mainHandler.postDelayed({
                            if (isContinuousRecording) startListeningLoop()
                        }, 50)
                    } else {
                        finishContinuousVoiceTyping()
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                // For all modes (including English translation mode), the user speaks in Bengali!
                val lang = "bn-BD"
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, lang)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra("android.speech.extra.DICTATION_MODE", true)
            }

            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "SpeechRecognizer startListening failed: ${e.message}")
            if (isContinuousRecording) {
                mainHandler.postDelayed({ if (isContinuousRecording) startListeningLoop() }, 200)
            }
        }
    }

    private fun buildLiveText(base: String, committed: String, partial: String): String {
        val parts = mutableListOf<String>()
        if (base.isNotBlank()) parts.add(base)
        if (committed.isNotBlank()) parts.add(committed)
        if (partial.isNotBlank()) parts.add(partial)
        return parts.joinToString(" ")
    }

    private fun stopContinuousVoiceTyping() {
        if (!isContinuousRecording) return
        isContinuousRecording = false
        updateForegroundServiceType(false)
        playAudioCue(false)
        stopPulseAnimation()

        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {}

        finishContinuousVoiceTyping()
    }

    private fun checkVoiceSnippetMatch(spoken: String): String? {
        if (!isProUser()) return null
        val cleaned = spoken.trim().replace(Regex("[.。?!\n]+$"), "").trim()
        val lower = cleaned.lowercase()

        try {
            val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            val jsonStr = prefs.getString("flutter.vf_voice_snippets", null) ?: return null
            val array = org.json.JSONArray(jsonStr)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val trigger = item.optString("trigger", "").trim().replace(Regex("[.。?!\n]+$"), "").trim()
                if (trigger.isNotEmpty() && (trigger.equals(cleaned, ignoreCase = true) || trigger.lowercase() == lower)) {
                    val expansion = item.optString("expansion", "").trim()
                    if (expansion.isNotEmpty()) {
                        Log.i(TAG, "Voice snippet matched: '$trigger' -> '$expansion'")
                        return expansion
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error checking voice snippets: ${e.message}")
        }
        return null
    }

    private fun finishContinuousVoiceTyping() {
        val modeAtFinish = currentMode
        val baseAtFinish = baseText

        val finalSpoken = if (committedText.isNotBlank()) {
            if (currentPartialText.isNotBlank()) "$committedText $currentPartialText" else committedText
        } else {
            currentPartialText
        }.trim()

        if (finalSpoken.isEmpty()) {
            setOrbState("idle")
            toggleModeStrip(false)
            committedText = ""
            currentPartialText = ""
            baseText = ""
            return
        }

        // ⚡ 0. VOICE SNIPPET CHECK (PRO): If whole recognized utterance matches a snippet trigger -> expand!
        val matchedSnippet = checkVoiceSnippetMatch(finalSpoken)
        if (matchedSnippet != null) {
            val fullCombined = buildLiveText(baseAtFinish, matchedSnippet, "")
            injectOrCopyFinalText(fullCombined)
            lastTranscribedText = fullCombined
            MainActivity.notifyTranscriptionCompleted(fullCombined, "snippet")
            setOrbState("success")
            playAudioCue(false)
            showInsertedConfirmation()
            Toast.makeText(this, "শর্টকাট কার্যকর হয়েছে ⚡", Toast.LENGTH_SHORT).show()

            committedText = ""
            currentPartialText = ""
            baseText = ""

            mainHandler.postDelayed({
                if (currentState != "recording") {
                    toggleModeStrip(false)
                }
            }, 1500)
            return
        }

        // 🌐 1. ENGLISH TRANSLATION MODE: Convert spoken Bengali into natural English!
        if (modeAtFinish == "english") {
            setOrbState("processing")
            Thread {
                val englishText = translateBanglaToEnglish(finalSpoken)
                mainHandler.post {
                    val fullCombined = buildLiveText(baseAtFinish, englishText, "")
                    injectOrCopyFinalText(fullCombined)
                    lastTranscribedText = fullCombined
                    MainActivity.notifyTranscriptionCompleted(fullCombined, modeAtFinish)
                    setOrbState("success")
                    playAudioCue(false)
                    showInsertedConfirmation()

                    committedText = ""
                    currentPartialText = ""
                    baseText = ""

                    mainHandler.postDelayed({
                        if (currentState != "recording") {
                            toggleModeStrip(false)
                        }
                    }, 1500)
                }
            }.start()
            return
        }

        // 💼 2. FORMAL, SUPPORT, CASUAL MODES: Specialized AI tone transformation via Gemini
        if (modeAtFinish in listOf("formal", "support", "casual")) {
            setOrbState("processing")
            Thread {
                val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
                val primaryKey = prefs.getString("flutter.vf_primary_gemini_api_key", null)
                    ?: prefs.getString("flutter.vf_gemini_api_key", null)
                val backupKey = prefs.getString("flutter.vf_backup_gemini_api_key", null)

                val validPrimaryKey = if (!primaryKey.isNullOrBlank() && primaryKey != "YOUR_TEST_GEMINI_KEY") primaryKey else null
                val validBackupKey = if (!backupKey.isNullOrBlank() && backupKey != "YOUR_TEST_GEMINI_KEY" && backupKey != validPrimaryKey) backupKey else null

                var transformedText = ""
                if (validPrimaryKey != null) {
                    try {
                        transformedText = callGeminiTextTransform(finalSpoken, modeAtFinish, validPrimaryKey)
                    } catch (e: Exception) {
                        Log.w(TAG, "Primary Gemini tone transformation failed: ${e.message}")
                    }
                }

                if (transformedText.isBlank() && validBackupKey != null) {
                    try {
                        transformedText = callGeminiTextTransform(finalSpoken, modeAtFinish, validBackupKey)
                    } catch (e: Exception) {
                        Log.w(TAG, "Backup Gemini tone transformation failed: ${e.message}")
                    }
                }

                if (transformedText.isBlank()) {
                    if (validPrimaryKey == null && validBackupKey == null) {
                        if (!hasShownNoKeyWarningThisSession) {
                            hasShownNoKeyWarningThisSession = true
                            mainHandler.post {
                                Toast.makeText(
                                    this@FloatingOverlayService,
                                    "এই মোডের জন্য Gemini API key দরকার — সেটিংসে key দিন",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                    transformedText = polishGuchiyeBangla(finalSpoken)
                }

                mainHandler.post {
                    val fullCombined = buildLiveText(baseAtFinish, transformedText, "")
                    injectOrCopyFinalText(fullCombined)
                    lastTranscribedText = fullCombined
                    MainActivity.notifyTranscriptionCompleted(fullCombined, modeAtFinish)
                    setOrbState("success")
                    playAudioCue(false)
                    showInsertedConfirmation()

                    committedText = ""
                    currentPartialText = ""
                    baseText = ""

                    // Auto-collapse mode strip 1.5s after confirmation so user can see it
                    mainHandler.postDelayed({
                        if (currentState != "recording") {
                            toggleModeStrip(false)
                        }
                    }, 1500)
                }
            }.start()
            return
        }

        // ✍️ 3. BANGLA MODE: Polish Bengali speech with natural punctuation & grammar
        setOrbState("processing")
        Thread {
            val polishedBangla = polishGuchiyeBangla(finalSpoken)
            mainHandler.post {
                val fullCombined = buildLiveText(baseAtFinish, polishedBangla, "")
                injectOrCopyFinalText(fullCombined)
                lastTranscribedText = fullCombined
                MainActivity.notifyTranscriptionCompleted(fullCombined, modeAtFinish)
                setOrbState("success")
                playAudioCue(false)
                showInsertedConfirmation()

                committedText = ""
                currentPartialText = ""
                baseText = ""

                // Auto-collapse mode strip 1.5s after confirmation so user can see it
                mainHandler.postDelayed({
                    if (currentState != "recording") {
                        toggleModeStrip(false)
                    }
                }, 1500)
            }
        }.start()
    }

    private fun showInsertedConfirmation() {
        incrementNativeDailyCount()
        mainHandler.post {
            Toast.makeText(this, "✓ লেখা বসানো হয়েছে", Toast.LENGTH_SHORT).show()
        }
    }

    private fun polishGuchiyeBangla(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""

        val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val primaryKey = prefs.getString("flutter.vf_primary_gemini_api_key", null)
            ?: prefs.getString("flutter.vf_gemini_api_key", null)
        val backupKey = prefs.getString("flutter.vf_backup_gemini_api_key", null)
        val validPrimaryKey = if (!primaryKey.isNullOrBlank() && primaryKey != "YOUR_TEST_GEMINI_KEY") primaryKey.trim() else null
        val validBackupKey = if (!backupKey.isNullOrBlank() && backupKey != "YOUR_TEST_GEMINI_KEY" && backupKey != validPrimaryKey) backupKey.trim() else null

        // 1. User's Gemini key (if set) → callGeminiTextTransform (primary, then backup)
        if (validPrimaryKey != null) {
            try {
                val res = callGeminiTextTransform(trimmed, "bangla", validPrimaryKey)
                if (res.isNotBlank() && !res.equals(trimmed, ignoreCase = true)) {
                    Log.i(TAG, "Primary Gemini polish success: '$res'")
                    return res
                }
            } catch (e: Exception) {
                Log.w(TAG, "Primary Gemini polish failed: ${e.message}")
            }
        }
        if (validBackupKey != null) {
            try {
                val res = callGeminiTextTransform(trimmed, "bangla", validBackupKey)
                if (res.isNotBlank() && !res.equals(trimmed, ignoreCase = true)) {
                    Log.i(TAG, "Backup Gemini polish success: '$res'")
                    return res
                }
            } catch (e: Exception) {
                Log.w(TAG, "Backup Gemini polish failed: ${e.message}")
            }
        }

        // 2. Free online engine (pollinations) — ONLY if vf_free_online_engine is true
        val freeEngineEnabled = prefs.getBoolean("flutter.vf_free_online_engine", true)
        if (freeEngineEnabled) {
            try {
                val freeAiResult = callFreeAiPunctuation(trimmed)
                if (freeAiResult.isNotBlank() && !freeAiResult.equals(trimmed, ignoreCase = true)) {
                    Log.i(TAG, "Free AI Bengali punctuation success: '$freeAiResult'")
                    return freeAiResult
                }
            } catch (e: Exception) {
                Log.w(TAG, "Free AI punctuation failed, checking fallbacks: ${e.message}")
            }
        }

        // 3. High-precision rule-based Bengali grammar & punctuation formatter (guaranteed F8)
        return formatBengaliPunctuation(trimmed)
    }

    private fun callFreeAiPunctuation(text: String): String {
        val prompt = "You are an expert Bengali editor. Add proper Bengali punctuation marks (দাঁড়ি '।', কমা ',', প্রশ্নবোধক '?') to the following spoken Bengali text. Do NOT change words. Keep the exact words. Output ONLY the properly punctuated Bengali text without any prefix, explanations, or quotes:\n\n$text"

        val url = java.net.URL("https://text.pollinations.ai/")
        val conn = url.openConnection() as java.net.HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        conn.setRequestProperty("User-Agent", "Talk2Type/1.0.1 (Android)")
        conn.connectTimeout = 2500
        conn.readTimeout = 3000
        conn.doOutput = true

        val jsonBody = org.json.JSONObject().apply {
            val messages = org.json.JSONArray().apply {
                put(org.json.JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                })
            }
            put("messages", messages)
        }

        conn.outputStream.use { os ->
            os.write(jsonBody.toString().toByteArray(Charsets.UTF_8))
        }

        if (conn.responseCode == 200) {
            val response = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
            if (response.isNotEmpty() && !response.startsWith("{") && !response.startsWith("Error")) {
                val cleaned = response.replace(Regex("^```[a-zA-Z]*\\s*"), "")
                    .replace(Regex("\\s*```$"), "")
                    .replace(Regex("^\"|\"$"), "")
                    .trim()
                if (cleaned.isNotEmpty()) {
                    return cleaned
                }
            }
        }
        return ""
    }

    private fun formatBengaliPunctuation(rawText: String): String {
        var text = rawText.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return ""

        val verbEndings = listOf(
            "গেলাম", "গেছে", "গিয়েছে", "গিয়েছিল", "গিয়েছিলাম",
            "করলাম", "করল", "করেছে", "করেছিল", "করব", "করবেন", "করি", "করে",
            "হয়েছে", "হয়েছে", "হয়েছিল", "হবে", "হয়", "হয়",
            "ছিল", "ছিলাম", "ছিলেন",
            "আছেন", "আছি", "আছে",
            "বললাম", "বলল", "বলেছে", "বলেছিল",
            "যাব", "যাবেন", "যাবে",
            "পারি", "পারব", "পারবে", "পারবেন",
            "চাই", "চায়", "চান",
            "দেখলাম", "দেখেছি", "দেখব"
        )

        val questionIndicators = listOf("কি", "কী", "কেন", "কোথায়", "কোথায়", "কিভাবে", "কীভাবে", "কখন", "কবে", "কার", "কারা", "কাকে")
        val conjunctions = listOf("এবং", "কিন্তু", "তবে", "কারণ", "তাই", "অথবা", "কিংবা")

        for (conj in conjunctions) {
            text = text.replace(Regex("([^,।?!\\s])\\s+$conj\\b"), "$1, $conj")
        }

        val words = text.split(" ")
        val sb = StringBuilder()
        var sentenceHasQuestion = false

        for (i in words.indices) {
            val word = words[i].trim()
            if (word.isEmpty()) continue

            if (questionIndicators.contains(word)) {
                sentenceHasQuestion = true
            }

            sb.append(word)

            if (i < words.size - 1) {
                val nextWord = words[i + 1].trim()
                val isVerb = verbEndings.contains(word)
                val nextIsConjunction = conjunctions.contains(nextWord)

                if (isVerb && !nextIsConjunction && !word.endsWith("।") && !word.endsWith("?") && !word.endsWith(",")) {
                    if (sentenceHasQuestion) {
                        sb.append("? ")
                        sentenceHasQuestion = false
                    } else {
                        sb.append("। ")
                    }
                    continue
                }
            }
            sb.append(" ")
        }

        var result = sb.toString().trim()
        if (!result.endsWith("।") && !result.endsWith("?") && !result.endsWith("!")) {
            result = if (sentenceHasQuestion) "$result?" else "$result।"
        }
        return result
    }

    private fun translateBanglaToEnglish(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""

        val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val primaryKey = prefs.getString("flutter.vf_primary_gemini_api_key", null)
            ?: prefs.getString("flutter.vf_gemini_api_key", null)
        val backupKey = prefs.getString("flutter.vf_backup_gemini_api_key", null)
        val validPrimaryKey = if (!primaryKey.isNullOrBlank() && primaryKey != "YOUR_TEST_GEMINI_KEY") primaryKey.trim() else null
        val validBackupKey = if (!backupKey.isNullOrBlank() && backupKey != "YOUR_TEST_GEMINI_KEY" && backupKey != validPrimaryKey) backupKey.trim() else null

        // 1. User's Gemini key (if set) → callGeminiTextTransform (primary, then backup)
        if (validPrimaryKey != null) {
            try {
                val geminiResult = callGeminiTextTransform(trimmed, "english", validPrimaryKey)
                if (geminiResult.isNotBlank() && !geminiResult.equals(trimmed, ignoreCase = true)) {
                    Log.i(TAG, "Primary Gemini translation success: '$geminiResult'")
                    return geminiResult
                }
            } catch (e: Exception) {
                Log.w(TAG, "Primary Gemini translation failed: ${e.message}")
            }
        }
        if (validBackupKey != null) {
            try {
                val geminiResult = callGeminiTextTransform(trimmed, "english", validBackupKey)
                if (geminiResult.isNotBlank() && !geminiResult.equals(trimmed, ignoreCase = true)) {
                    Log.i(TAG, "Backup Gemini translation success: '$geminiResult'")
                    return geminiResult
                }
            } catch (e: Exception) {
                Log.w(TAG, "Backup Gemini translation failed: ${e.message}")
            }
        }

        // 2. Free online engine (Google Translate GTX) — ONLY if vf_free_online_engine is true
        val freeEngineEnabled = prefs.getBoolean("flutter.vf_free_online_engine", true)
        if (freeEngineEnabled) {
            try {
                val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
                val url = java.net.URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=en&dt=t&q=$encoded")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                conn.connectTimeout = 2500
                conn.readTimeout = 3000

                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val jsonArray = org.json.JSONArray(response)
                    val sentences = jsonArray.optJSONArray(0)
                    if (sentences != null && sentences.length() > 0) {
                        val sb = StringBuilder()
                        for (i in 0 until sentences.length()) {
                            val part = sentences.optJSONArray(i)
                            val trans = part?.optString(0)
                            if (!trans.isNullOrEmpty()) {
                                sb.append(trans)
                            }
                        }
                        val result = sb.toString().trim()
                        if (result.isNotEmpty()) {
                            Log.i(TAG, "Google Translate GTX success: '$trimmed' -> '$result'")
                            return result
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Google Translate GTX request failed: ${e.message}")
            }
        }

        // 3. Fallback: prompt for API key and return original Bengali text
        mainHandler.post {
            Toast.makeText(this@FloatingOverlayService, "অনুবাদের জন্য API key দিন", Toast.LENGTH_SHORT).show()
        }
        return trimmed
    }

    private fun callGeminiTextTransform(text: String, mode: String, apiKey: String): String {
        val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val customPrompt = prefs.getString("flutter.vf_custom_prompt_$mode", null)

        val systemPrompt = if (!customPrompt.isNullOrBlank()) {
            "The input below is Bengali text that was transcribed from speech.\n" + customPrompt.trim()
        } else {
            when (mode) {
                "bangla", "guchiye", "sundor" -> "You are an expert Bengali typist and grammar specialist. Format the given spoken Bengali text with precise, natural punctuation marks (দাঁড়ি '।', কমা ',', প্রশ্নবোধক '?'). Add commas between dependent clauses where appropriate, and end completed sentences with দাঁড়ি '।' or '?' for questions. Never omit or cut off any spoken words, numbers, or details. Output ONLY the properly punctuated Bengali text without any explanations, markdown, or quotes."
                "formal" -> "You are an executive Bengali communication assistant. Convert the given Bengali text into polite, elegant, and professional standard Bengali suitable for official corporate emails, formal correspondence, and workplace communication. Add proper punctuation (দাঁড়ি '।', কমা ',', প্রশ্নবোধক '?'). Maintain the original meaning, facts, and numbers precisely. Output ONLY the final formal Bengali text without any explanations, markdown, or quotes."
                "support" -> "You are a polite and helpful Bengali customer support assistant for online businesses. Transform the given Bengali text into a courteous, friendly, and respectful customer reply. Greet appropriately and provide a clear, helpful response based strictly on the text provided without inventing any facts, prices, or policies. Add proper punctuation (দাঁড়ি '।', কমা ',', প্রশ্নবোধক '?'). Output ONLY the final customer support reply without any explanations, markdown, or quotes."
                "casual" -> "You are a friendly Bengali conversational typist. Convert the given Bengali text into warm, casual, and colloquial Bengali as used in friendly social chats, retaining informal and conversational expressions naturally. Remove awkward stutters while keeping the relaxed personal tone. Add proper punctuation (দাঁড়ি '।', কমা ',', প্রশ্নবোধক '?'). Never omit key details, names, or numbers. Output ONLY the final casual Bengali text without any explanations, markdown, or quotes."
                "english" -> "Translate the given Bengali text into natural, fluent, grammatical English. Output ONLY the English text."
                else -> "Format the given Bengali text naturally with proper punctuation. Output ONLY the final text without explanations or quotes."
            }
        }

        val models = getActiveGeminiModels()
        for (model in models) {
            try {
                val url = java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("x-goog-api-key", apiKey.trim())
                conn.connectTimeout = 3000
                conn.readTimeout = 4000
                conn.doOutput = true

                val jsonBody = org.json.JSONObject().apply {
                    put("systemInstruction", org.json.JSONObject().apply {
                        put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", systemPrompt)))
                    })
                    put("contents", org.json.JSONArray().put(org.json.JSONObject().apply {
                        put("parts", org.json.JSONArray().put(org.json.JSONObject().put("text", text)))
                    }))
                    put("generationConfig", org.json.JSONObject().apply {
                        put("temperature", 0.2)
                        put("maxOutputTokens", 1024)
                    })
                }

                conn.outputStream.use { os ->
                    os.write(jsonBody.toString().toByteArray(Charsets.UTF_8))
                }

                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().use { it.readText() }
                    val root = org.json.JSONObject(response)
                    val candidates = root.optJSONArray("candidates")
                    val firstCandidate = candidates?.optJSONObject(0)
                    val content = firstCandidate?.optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    val resultPart = parts?.optJSONObject(0)
                    val resText = resultPart?.optString("text")?.trim()
                    if (!resText.isNullOrBlank()) {
                        return resText
                    }
                } else {
                    if (conn.responseCode == 404) {
                        markModelUnavailable(model)
                    }
                    Log.w(TAG, "Gemini ($model) HTTP response code: ${conn.responseCode}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gemini ($model) request failed: ${e.message}")
            }
        }
        return text
    }

    private fun getActiveGeminiModels(): List<String> {
        val defaultModels = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.1-flash-lite",
            "gemini-flash-lite-latest",
            "gemini-flash-latest",
            "gemini-2.5-flash"
        )
        try {
            val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            val cachedJson = prefs.getString("flutter.vf_gemini_models", null)
            val candidates = mutableListOf<String>()
            if (!cachedJson.isNullOrBlank()) {
                val jsonArray = org.json.JSONArray(cachedJson)
                for (i in 0 until jsonArray.length()) {
                    val m = jsonArray.optString(i)
                    if (!m.isNullOrBlank()) candidates.add(m)
                }
            }
            if (candidates.isEmpty()) {
                candidates.addAll(defaultModels)
            }

            val unavailJson = prefs.getString("flutter.vf_gemini_unavailable_models", null)
            val now = System.currentTimeMillis()
            val unavailMap = mutableMapOf<String, Long>()
            if (!unavailJson.isNullOrBlank()) {
                val obj = org.json.JSONObject(unavailJson)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    unavailMap[k] = obj.optLong(k, 0L)
                }
            }

            val active = mutableListOf<String>()
            for (model in candidates) {
                val until = unavailMap[model] ?: 0L
                if (until <= now) {
                    active.add(model)
                }
            }
            return if (active.isNotEmpty()) active else defaultModels
        } catch (_: Exception) {
            return defaultModels
        }
    }

    private fun markModelUnavailable(model: String) {
        try {
            val prefs = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            val unavailJson = prefs.getString("flutter.vf_gemini_unavailable_models", null)
            val obj = if (!unavailJson.isNullOrBlank()) org.json.JSONObject(unavailJson) else org.json.JSONObject()
            obj.put(model, System.currentTimeMillis() + 86400000L) // 24 hours
            prefs.edit().putString("flutter.vf_gemini_unavailable_models", obj.toString()).apply()
            Log.i(TAG, "Marked model $model unavailable for 24h")
        } catch (_: Exception) {}
    }

    private var silenceCheckRunnable: Runnable? = null
    private var hardLimitRunnable: Runnable? = null
    private var lastSpokenTimeMs: Long = 0L
    private var hasSpokenInSession: Boolean = false
    private val SILENCE_THRESHOLD_AMPLITUDE = 1200
    private val SILENCE_DURATION_MS = 2500L // 2.5 s auto-stop
    private val HARD_LIMIT_RECORDING_MS = 120000L // 2 minutes

    private fun startSilenceDetection() {
        stopSilenceDetection()
        val startTime = System.currentTimeMillis()
        lastSpokenTimeMs = startTime
        hasSpokenInSession = false

        // Hard limit 2 minutes
        hardLimitRunnable = Runnable {
            if (currentState == "recording") {
                Log.i(TAG, "Recording reached 2 minute hard limit. Auto-stopping.")
                stopRecordingAndProcess()
            }
        }
        mainHandler.postDelayed(hardLimitRunnable!!, HARD_LIMIT_RECORDING_MS)

        // Periodic amplitude check every 150ms
        silenceCheckRunnable = object : Runnable {
            override fun run() {
                if (currentState != "recording" || !audioRecorderHelper.isRecording) {
                    return
                }

                val amp = audioRecorderHelper.getMaxAmplitude()
                val now = System.currentTimeMillis()

                if (amp > SILENCE_THRESHOLD_AMPLITUDE) {
                    hasSpokenInSession = true
                    lastSpokenTimeMs = now
                } else if (hasSpokenInSession) {
                    val silenceElapsed = now - lastSpokenTimeMs
                    if (silenceElapsed >= SILENCE_DURATION_MS) {
                        Log.i(TAG, "Silence of 2.5s detected after speech. Auto-stopping recording.")
                        stopRecordingAndProcess()
                        return
                    }
                }

                mainHandler.postDelayed(this, 150)
            }
        }
        mainHandler.postDelayed(silenceCheckRunnable!!, 400)
    }

    private fun stopSilenceDetection() {
        silenceCheckRunnable?.let { mainHandler.removeCallbacks(it) }
        silenceCheckRunnable = null
        hardLimitRunnable?.let { mainHandler.removeCallbacks(it) }
        hardLimitRunnable = null
    }

    private fun startVoiceRecording() {
        updateForegroundServiceType(true)
        playAudioCue(true)
        val audioPath = audioRecorderHelper.startRecording()
        if (audioPath != null) {
            setOrbState("recording")
            startSilenceDetection()
            Toast.makeText(this, "শুনছি... (থামাতে বাটনে চাপুন)", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "মাইক্রোফোন রেকর্ডিং শুরু করা যায়নি", Toast.LENGTH_SHORT).show()
            setOrbState("idle")
        }
    }

    private fun stopRecordingAndProcess() {
        stopSilenceDetection()
        updateForegroundServiceType(false)
        playAudioCue(false)
        stopPulseAnimation()
        setOrbState("processing")

        mainHandler.postDelayed({
            val audioPath = audioRecorderHelper.stopRecording()
            if (audioPath != null) {
                MainActivity.notifyAudioRecorded(audioPath, currentMode)
            } else {
                Toast.makeText(this, "কোনো শব্দ রেকর্ড হয়নি। জোরে কথা বলুন।", Toast.LENGTH_SHORT).show()
                setOrbState("idle")
            }
        }, 150)
    }

    fun showErrorToast(message: String) {
        mainHandler.post {
            mainHandler.removeCallbacks(processingTimeoutRunnable)
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            setOrbState("error")
        }
    }

    fun setOrbState(state: String) {
        currentState = state
        if (state != "confirm_clear") {
            isAwaitingClearConfirmation = false
            clearConfirmationTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        }
        mainHandler.post {
            mainHandler.removeCallbacks(processingTimeoutRunnable)
            when (state) {
                "idle" -> {
                    stopPulseAnimation()
                    if (!isGhostDocked) {
                        orbContainer.alpha = defaultIdleOpacity
                    }
                    orbBg.colors = intArrayOf(
                        Color.parseColor("#C81E2E"), // Crimson Red (matching screenshot)
                        Color.parseColor("#DC2626"),
                        Color.parseColor("#991B1B")
                    )
                    orbBg.setStroke(dpToPx(1), Color.parseColor("#4DFFFFFF"))
                    orbMicView.state = "idle"
                    micGlowHalo.visibility = View.VISIBLE
                    scheduleGhostMode(2000L)
                }
                "recording" -> {
                    wakeFromGhostMode()
                    orbContainer.alpha = 1.0f
                    // Vibrant glowing pulse while listening
                    orbBg.colors = intArrayOf(
                        Color.parseColor("#E11D48"),
                        Color.parseColor("#DC2626"),
                        Color.parseColor("#B91C1C")
                    )
                    orbBg.setStroke(dpToPx(2), Color.WHITE)
                    orbMicView.state = "recording"
                    startPulseAnimation()
                }
                "processing" -> {
                    stopPulseAnimation()
                    orbContainer.alpha = 1.0f
                    orbBg.colors = intArrayOf(
                        Color.parseColor("#F59E0B"),
                        Color.parseColor("#D97706"),
                        Color.parseColor("#8B5CF6")
                    )
                    orbBg.setStroke(dpToPx(2), Color.parseColor("#FDE68A"))
                    orbMicView.state = "processing"
                    mainHandler.postDelayed(processingTimeoutRunnable, 14000)
                }
                "success" -> {
                    stopPulseAnimation()
                    orbContainer.alpha = 1.0f
                    orbBg.colors = intArrayOf(
                        Color.parseColor("#10B981"),
                        Color.parseColor("#059669"),
                        Color.parseColor("#06B6D4")
                    )
                    orbBg.setStroke(dpToPx(2), Color.parseColor("#A7F3D0"))
                    orbMicView.state = "success"
                    mainHandler.postDelayed({ setOrbState("idle") }, 1200)
                }
                "error" -> {
                    stopPulseAnimation()
                    orbContainer.alpha = 1.0f
                    orbBg.colors = intArrayOf(
                        Color.parseColor("#EF4444"),
                        Color.parseColor("#DC2626"),
                        Color.parseColor("#B91C1C")
                    )
                    orbBg.setStroke(dpToPx(2), Color.parseColor("#FCA5A5"))
                    orbMicView.state = "error"
                    mainHandler.postDelayed({ setOrbState("idle") }, 1500)
                }
            }
            orbInnerButton.invalidate()
        }
    }

    private fun startPulseAnimation() {
        stopPulseAnimation()
        micPulseRing.visibility = View.VISIBLE
        micPulseRing.alpha = 0.85f

        val scaleX = ObjectAnimator.ofFloat(micPulseRing, "scaleX", 1.0f, 1.45f)
        val scaleY = ObjectAnimator.ofFloat(micPulseRing, "scaleY", 1.0f, 1.45f)
        val alpha = ObjectAnimator.ofFloat(micPulseRing, "alpha", 0.85f, 0.0f)

        pulseAnimator = AnimatorSet().apply {
            playTogether(scaleX, scaleY, alpha)
            duration = 900
            interpolator = AccelerateDecelerateInterpolator()
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (currentState == "recording") {
                        start()
                    }
                }
            })
            start()
        }
    }

    private fun stopPulseAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        micPulseRing.alpha = 0f
        micPulseRing.scaleX = 1.0f
        micPulseRing.scaleY = 1.0f
        micPulseRing.visibility = View.GONE
    }

    private fun playAudioCue(isStart: Boolean) {
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 75)
            }
            val tone = if (isStart) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_ACK
            toneGenerator?.startTone(tone, 100)
        } catch (_: Exception) {}
    }

    fun setAppearance(sizeDp: Int, opacity: Float) {
        mainHandler.post {
            if (opacity in 0.3f..1.0f) {
                defaultIdleOpacity = opacity
                if (currentState == "idle" && !isGhostDocked) {
                    orbContainer.alpha = opacity
                }
            }
            updateLayout()
            scheduleGhostMode(2000L)
        }
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()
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
}

/**
 * Custom View that draws the crisp white vector microphone matching the modern AI assistant aesthetic.
 */
class SleekMicIconView(context: Context) : View(context) {
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    var state: String = "idle"
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f

        when (state) {
            "recording" -> {
                // Sleek rounded square for active recording state
                val sqSize = w * 0.38f
                val r = sqSize * 0.22f
                val rect = RectF(cx - sqSize / 2f, cy - sqSize / 2f, cx + sqSize / 2f, cy + sqSize / 2f)
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
            "processing" -> {
                // Hourglass during translation/processing
                textPaint.textSize = h * 0.52f
                val yPos = cy - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText("⏳", cx, yPos, textPaint)
            }
            "success", "confirm_clear" -> {
                // Crisp Checkmark
                strokePaint.strokeWidth = w * 0.12f
                val p = Path().apply {
                    moveTo(cx - w * 0.22f, cy)
                    lineTo(cx - w * 0.05f, cy + h * 0.18f)
                    lineTo(cx + w * 0.24f, cy - h * 0.16f)
                }
                canvas.drawPath(p, strokePaint)
            }
            "error" -> {
                // X mark
                strokePaint.strokeWidth = w * 0.12f
                val d = w * 0.18f
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint)
                canvas.drawLine(cx + d, cy - d, cx - d, cy + d, strokePaint)
            }
            else -> {
                // Sleek Pure White Vector Microphone matching user screenshot
                strokePaint.strokeWidth = w * 0.088f

                // 1. Center Capsule (Fill)
                val capW = w * 0.30f
                val capH = h * 0.46f
                val capTop = cy - capH * 0.62f
                val capRect = RectF(cx - capW / 2f, capTop, cx + capW / 2f, capTop + capH)
                val capRadius = capW / 2f
                canvas.drawRoundRect(capRect, capRadius, capRadius, fillPaint)

                // 2. Cradle (U-shape arc around capsule)
                val cradleW = capW + w * 0.18f
                val cradleH = capH * 0.80f
                val cradleTop = capTop + capH * 0.20f
                val cradleRect = RectF(cx - cradleW / 2f, cradleTop, cx + cradleW / 2f, cradleTop + cradleH)
                canvas.drawArc(cradleRect, 0f, 180f, false, strokePaint)

                // 3. Vertical stem
                val stemTop = cradleTop + cradleH
                val stemBottom = stemTop + h * 0.12f
                canvas.drawLine(cx, stemTop, cx, stemBottom, strokePaint)

                // 4. Horizontal base
                val baseW = w * 0.28f
                canvas.drawLine(cx - baseW / 2f, stemBottom, cx + baseW / 2f, stemBottom, strokePaint)
            }
        }
    }
}
