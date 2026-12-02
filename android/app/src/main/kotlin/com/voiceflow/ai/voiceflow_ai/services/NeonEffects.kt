package com.voiceflow.ai.voiceflow_ai.services

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.sin

/**
 * Custom Canvas/Paint drawable for Neon / RGB / Glossy Jelly / Cyber Blue keys.
 * Draws outer glow (BlurMaskFilter on API 28+ hardware canvas, multi-pass soft halo fallback below),
 * 2dp neon borders, vertical LinearGradient + glossy top highlight + sparkle dots (Glossy Jelly),
 * and updates bound key text/icon colors in sync with LED phase and tap glow.
 */
class NeonKeyDrawable(
    private val style: NeonStyle,
    private val colFraction: Float,
    private val rowIndex: Int,
    private val isSpecial: Boolean,
    private val isAccent: Boolean,
    private val radiusPx: Float,
    private val borderWidthPx: Float,
    private val glowMaxPx: Float,
    private var glowIntensity: Float,
    private var textGlowRadiusPx: Float
) : Drawable() {

    var ledPhase: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                paletteDirty = true
                invalidateSelf()
            }
        }

    var tapBoost: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                paletteDirty = true
                invalidateSelf()
            }
        }

    var boundTextView: TextView? = null
    var boundHintView: TextView? = null
    var boundIconView: ImageView? = null

    private var paletteDirty = true
    private var cachedPalette: NeonKeyPalette = NeonColorEngine.computeKeyPalette(
        style, colFraction, rowIndex, ledPhase, glowIntensity, tapBoost, isSpecial, isAccent
    )

    private val keyRect = RectF()
    private val glossRect = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
    }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }

    private var cachedHeight = -1
    private var cachedTopColor = 0
    private var cachedBotColor = 0
    private var cachedFillShader: LinearGradient? = null
    private var cachedGlossShader: LinearGradient? = null
    private var cachedBlurRadius = -1f
    private var cachedBlurMask: BlurMaskFilter? = null

    private fun resolvePalette(): NeonKeyPalette {
        if (paletteDirty) {
            cachedPalette = NeonColorEngine.computeKeyPalette(
                style = style,
                colFraction = colFraction,
                rowIndex = rowIndex,
                ledPhase = ledPhase,
                glowIntensity = glowIntensity,
                tapBoost = tapBoost,
                isSpecial = isSpecial,
                isAccent = isAccent
            )
            paletteDirty = false
            syncBoundViews(cachedPalette)
        }
        return cachedPalette
    }

    fun syncBoundViewsNow() {
        paletteDirty = true
        resolvePalette()
    }

    private fun syncBoundViews(pal: NeonKeyPalette) {
        boundTextView?.let { tv ->
            tv.setTextColor(pal.textColor)
            if (textGlowRadiusPx > 0f && (style != NeonStyle.GLOSSY_JELLY)) {
                tv.setShadowLayer(textGlowRadiusPx * (0.5f + 0.5f * glowIntensity + 0.4f * tapBoost), 0f, 0f, pal.glowColor)
            } else {
                tv.setShadowLayer(0f, 0f, 0f, 0)
            }
        }
        boundHintView?.setTextColor(pal.hintColor)
        boundIconView?.setColorFilter(pal.textColor)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val inset = borderWidthPx * 0.5f + (glowMaxPx * 0.25f)
        keyRect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        glossRect.set(
            keyRect.left + borderWidthPx,
            keyRect.top + borderWidthPx * 0.8f,
            keyRect.right - borderWidthPx,
            keyRect.top + keyRect.height() * 0.44f
        )
        cachedHeight = -1
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val pal = resolvePalette()
        val effRadius = radiusPx

        // 1. Outer Glow (hardware BlurMaskFilter on API 28+, soft multi-stroke fallback on API 26-27)
        val glowStrength = (glowIntensity + 0.5f * tapBoost).coerceIn(0.15f, 1.35f)
        val isRgbHalo = (style == NeonStyle.RGB_GLOW || style == NeonStyle.RGB_GLOW_PHOTO)
        val blurRad = (glowMaxPx * (if (isRgbHalo) 1.45f else 1.0f) * glowStrength).coerceAtLeast(1f)

        if (isRgbHalo || style == NeonStyle.NEON_OUTLINE || style == NeonStyle.NEON_PINK_BLUE ||
            style == NeonStyle.CYBER_BLUE
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (cachedBlurMask == null || kotlin.math.abs(cachedBlurRadius - blurRad) > 1.2f) {
                    cachedBlurRadius = blurRad
                    cachedBlurMask = BlurMaskFilter(blurRad, BlurMaskFilter.Blur.NORMAL)
                }
                glowPaint.maskFilter = cachedBlurMask
                glowPaint.color = pal.glowColor
                glowPaint.strokeWidth = borderWidthPx * (if (isRgbHalo) 2.6f else 1.5f)
                canvas.drawRoundRect(keyRect, effRadius, effRadius, glowPaint)
            } else {
                glowPaint.maskFilter = null
                glowPaint.color = NeonColorEngine.withAlpha(pal.glowColor, 70)
                glowPaint.strokeWidth = borderWidthPx + blurRad * 0.7f
                canvas.drawRoundRect(keyRect, effRadius, effRadius, glowPaint)
            }
        }

        // 2. Key Fill
        if (style == NeonStyle.GLOSSY_JELLY) {
            val h = keyRect.height().toInt()
            if (cachedFillShader == null || cachedHeight != h ||
                cachedTopColor != pal.fillTopColor || cachedBotColor != pal.fillBottomColor
            ) {
                cachedHeight = h
                cachedTopColor = pal.fillTopColor
                cachedBotColor = pal.fillBottomColor
                cachedFillShader = LinearGradient(
                    0f, keyRect.top, 0f, keyRect.bottom,
                    pal.fillTopColor, pal.fillBottomColor, Shader.TileMode.CLAMP
                )
                cachedGlossShader = LinearGradient(
                    0f, glossRect.top, 0f, glossRect.bottom,
                    0x75FFFFFF, 0x08FFFFFF, Shader.TileMode.CLAMP
                )
            }
            fillPaint.shader = cachedFillShader
            canvas.drawRoundRect(keyRect, effRadius, effRadius, fillPaint)

            // Glossy top specular highlight
            glossPaint.shader = cachedGlossShader
            canvas.drawRoundRect(glossRect, effRadius * 0.75f, effRadius * 0.75f, glossPaint)

            // Small sparkle dots at bottom of each key
            sparklePaint.color = pal.sparkleColor
            val dotY = keyRect.bottom - borderWidthPx * 2.2f
            val dotR1 = (keyRect.width() * 0.032f).coerceIn(1.5f, 3.2f)
            val dotR2 = dotR1 * 0.7f
            canvas.drawCircle(keyRect.centerX() - dotR1 * 2.6f, dotY, dotR1, sparklePaint)
            sparklePaint.color = NeonColorEngine.withAlpha(pal.sparkleColor, 150)
            canvas.drawCircle(keyRect.centerX() + dotR1 * 2.4f, dotY - dotR2 * 0.5f, dotR2, sparklePaint)
        } else {
            fillPaint.shader = null
            fillPaint.color = pal.fillTopColor
            if (Color.alpha(pal.fillTopColor) > 0) {
                canvas.drawRoundRect(keyRect, effRadius, effRadius, fillPaint)
            }
        }

        // 3. Crisp Border
        if (borderWidthPx > 0f) {
            borderPaint.color = pal.borderColor
            val borderFactor = if (isRgbHalo) 0.65f else 1.0f
            borderPaint.strokeWidth = borderWidthPx * borderFactor * (1f + 0.25f * tapBoost)
            canvas.drawRoundRect(keyRect, effRadius, effRadius, borderPaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        borderPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Lightweight Canvas backdrop behind keyboard keys for Cyber Blue gradient,
 * Glossy Jelly starry night, and optional twinkling star particles ("ঝিকিমিকি").
 */
class NeonBackdropView(ctx: Context) : View(ctx) {

    var style: NeonStyle = NeonStyle.NONE
        set(value) {
            if (field != value) {
                field = value
                cachedBgShader = null
                invalidate()
            }
        }

    var sparkleEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var animPhase: Float = 0f
        set(value) {
            field = value
            if (sparkleEnabled || style == NeonStyle.GLOSSY_JELLY) {
                invalidate()
            }
        }

    private val bgPaint = Paint()
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1800F0FF
        strokeWidth = 1.5f
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
    }
    private var cachedBgShader: LinearGradient? = null
    private var cachedW = 0
    private var cachedH = 0

    // Fixed pre-allocated star coordinates (xFrac, yFrac, baseRadius, phaseOffset)
    private val stars = floatArrayOf(
        0.07f, 0.14f, 1.6f, 0.0f,
        0.15f, 0.48f, 1.2f, 0.9f,
        0.22f, 0.24f, 2.0f, 1.7f,
        0.29f, 0.78f, 1.4f, 2.4f,
        0.35f, 0.36f, 1.8f, 3.1f,
        0.42f, 0.12f, 1.3f, 0.5f,
        0.48f, 0.66f, 2.1f, 4.0f,
        0.55f, 0.28f, 1.5f, 1.2f,
        0.61f, 0.84f, 1.7f, 2.8f,
        0.68f, 0.19f, 1.9f, 5.1f,
        0.74f, 0.55f, 1.3f, 3.7f,
        0.81f, 0.32f, 2.0f, 0.4f,
        0.88f, 0.72f, 1.5f, 2.1f,
        0.93f, 0.16f, 1.8f, 4.6f,
        0.12f, 0.88f, 1.4f, 1.5f,
        0.52f, 0.91f, 1.6f, 5.6f,
        0.84f, 0.90f, 1.3f, 3.3f,
        0.26f, 0.58f, 1.5f, 4.9f
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = getDefaultSize(suggestedMinimumWidth, widthMeasureSpec)
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(heightMeasureSpec)
        } else {
            0
        }
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        // Background gradient for Cyber Blue or Glossy Jelly
        if (style == NeonStyle.CYBER_BLUE) {
            if (cachedBgShader == null || cachedW != w || cachedH != h) {
                cachedW = w
                cachedH = h
                cachedBgShader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(0xFF070C28.toInt(), 0xFF13124A.toInt(), 0xFF220A42.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            bgPaint.shader = cachedBgShader
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

            // Subtle tech diagonal accent lines
            val step = w / 6f
            var x = -h * 0.4f
            while (x < w + h) {
                canvas.drawLine(x, 0f, x + h * 0.45f, h.toFloat(), gridPaint)
                x += step
            }
        } else if (style == NeonStyle.GLOSSY_JELLY) {
            if (cachedBgShader == null || cachedW != w || cachedH != h) {
                cachedW = w
                cachedH = h
                cachedBgShader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    0xFF09071A.toInt(), 0xFF150E36.toInt(),
                    Shader.TileMode.CLAMP
                )
            }
            bgPaint.shader = cachedBgShader
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        }

        // Starry backdrop (always subtle on Glossy Jelly, or active when ঝিকিমিকি is ON)
        if (style == NeonStyle.GLOSSY_JELLY || sparkleEnabled) {
            val twopi = (Math.PI * 2.0).toFloat()
            val density = resources.displayMetrics.density
            var i = 0
            while (i < stars.size) {
                val sx = stars[i] * w
                val sy = stars[i + 1] * h
                val sr = stars[i + 2] * density * 0.75f
                val off = stars[i + 3]
                val twinkle = if (sparkleEnabled) {
                    0.30f + 0.70f * ((sin((animPhase * twopi + off).toDouble()).toFloat() + 1f) * 0.5f)
                } else {
                    0.55f
                }
                val alpha = (twinkle * (if (sparkleEnabled) 225f else 135f)).toInt().coerceIn(30, 240)
                starPaint.color = Color.argb(alpha, 235, 248, 255)
                canvas.drawCircle(sx, sy, sr * (0.85f + 0.3f * twinkle), starPaint)
                i += 4
            }
        }
    }
}

/**
 * Coordinates Neon LED & Sparkle animations at <= 30fps only while visible,
 * auto-disabled in Battery Saver mode, and handles 150ms tap glow bursts.
 */
class NeonAnimationCoordinator(private val context: Context) {

    companion object {
        private const val CYCLE_DURATION_MS = 6000L
        private const val MIN_FRAME_INTERVAL_MS = 33L // max 30 fps
        private const val TAP_GLOW_DURATION_MS = 150L
    }

    private val trackedDrawables = mutableListOf<NeonKeyDrawable>()
    private var backdropView: NeonBackdropView? = null
    private var animator: ValueAnimator? = null
    private var lastFrameMs: Long = 0L

    fun isPowerSaveMode(): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }
    }

    fun registerDrawable(drawable: NeonKeyDrawable) {
        trackedDrawables.add(drawable)
    }

    fun clearDrawables() {
        trackedDrawables.clear()
    }

    fun attachBackdrop(view: NeonBackdropView?) {
        backdropView = view
    }

    fun syncForTheme(theme: ResolvedKeyboardTheme, isVisible: Boolean) {
        stop()
        if (!isVisible || !theme.isAnimated || isPowerSaveMode()) {
            return
        }
        val animateLed = theme.neonLedEnabled
        val animateSparkle = theme.neonSparkleEnabled
        if (!animateLed && !animateSparkle) return

        lastFrameMs = 0L
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = CYCLE_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val now = SystemClock.uptimeMillis()
                if (now - lastFrameMs < MIN_FRAME_INTERVAL_MS) return@addUpdateListener
                lastFrameMs = now

                val phase = anim.animatedFraction
                if (animateLed) {
                    for (i in 0 until trackedDrawables.size) {
                        trackedDrawables[i].ledPhase = phase
                    }
                }
                if (animateSparkle) {
                    backdropView?.animPhase = phase
                }
            }
            start()
        }
    }

    fun triggerTapGlow(drawable: NeonKeyDrawable, enabled: Boolean) {
        if (!enabled || isPowerSaveMode()) return
        drawable.tapBoost = 1f
        ValueAnimator.ofFloat(1f, 0f).apply {
            duration = TAP_GLOW_DURATION_MS
            addUpdateListener { anim ->
                drawable.tapBoost = anim.animatedValue as Float
            }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
        animator = null
    }
}
