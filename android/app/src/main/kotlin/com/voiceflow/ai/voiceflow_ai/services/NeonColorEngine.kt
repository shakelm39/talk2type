package com.voiceflow.ai.voiceflow_ai.services

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class NeonStyle {
    NONE,
    NEON_OUTLINE,
    NEON_PINK_BLUE,
    GLOSSY_JELLY,
    RGB_GLOW,
    RGB_GLOW_PHOTO,
    CYBER_BLUE
}

data class NeonKeyPalette(
    val fillTopColor: Int,
    val fillBottomColor: Int,
    val borderColor: Int,
    val glowColor: Int,
    val textColor: Int,
    val hintColor: Int,
    val sparkleColor: Int
)

/**
 * Pure-Kotlin color & hue engine for Neon / RGB keyboard themes.
 * Uses pure math (no android.graphics.Color) so it is 100% JVM unit-testable.
 */
object NeonColorEngine {

    const val PINK_NEON: Int = 0xFFFF1E8A.toInt()
    const val CYAN_NEON: Int = 0xFF00D4FF.toInt()
    const val VIOLET_NEON: Int = 0xFF8B5CF6.toInt()
    const val CYBER_CYAN: Int = 0xFF00F0FF.toInt()
    const val CYBER_BLUE: Int = 0xFF38BDF8.toInt()

    fun styleForThemeId(themeId: String): NeonStyle = when (themeId) {
        "neon_outline" -> NeonStyle.NEON_OUTLINE
        "neon_pink_blue" -> NeonStyle.NEON_PINK_BLUE
        "glossy_jelly" -> NeonStyle.GLOSSY_JELLY
        "rgb_glow" -> NeonStyle.RGB_GLOW
        "rgb_glow_photo" -> NeonStyle.RGB_GLOW_PHOTO
        "cyber_blue" -> NeonStyle.CYBER_BLUE
        else -> NeonStyle.NONE
    }

    /**
     * Computes the hue in [0, 360) for a key at horizontal [colFraction] in [0, 1]
     * and [rowIndex] (0 = number row, 1..3 = QWERTY rows, 4 = bottom row), shifted by [ledPhase] in [0, 1).
     */
    fun computeKeyHue(
        colFraction: Float,
        rowIndex: Int,
        ledPhase: Float,
        style: NeonStyle
    ): Float {
        val x = colFraction.coerceIn(0f, 1f)
        val phase = ((ledPhase % 1f) + 1f) % 1f
        return when (style) {
            NeonStyle.NEON_OUTLINE,
            NeonStyle.GLOSSY_JELLY,
            NeonStyle.RGB_GLOW,
            NeonStyle.RGB_GLOW_PHOTO -> {
                val raw = (x * 300f) + (rowIndex * 18f) + (phase * 360f)
                ((raw % 360f) + 360f) % 360f
            }
            NeonStyle.NEON_PINK_BLUE -> {
                val wave = triangleWave(x * 0.85f + rowIndex * 0.08f + phase)
                // Oscillate hue smoothly from Cyan-Blue (195°) through Violet (270°) to Neon Pink (332°)
                195f + wave * (332f - 195f)
            }
            NeonStyle.CYBER_BLUE -> {
                val wave = triangleWave(x * 0.7f + rowIndex * 0.1f + phase)
                186f + wave * 34f // 186°..220° cyan-electric blue
            }
            NeonStyle.NONE -> 210f
        }
    }

    /**
     * Computes primary neon color for a key according to [style], [colFraction], [rowIndex], [ledPhase].
     */
    fun computePrimaryColor(
        colFraction: Float,
        rowIndex: Int,
        ledPhase: Float,
        style: NeonStyle
    ): Int {
        val x = colFraction.coerceIn(0f, 1f)
        val phase = ((ledPhase % 1f) + 1f) % 1f
        return when (style) {
            NeonStyle.NEON_PINK_BLUE -> {
                val t = triangleWave(x + rowIndex * 0.08f + phase)
                if (t < 0.5f) {
                    lerpArgb(PINK_NEON, VIOLET_NEON, t * 2f)
                } else {
                    lerpArgb(VIOLET_NEON, CYAN_NEON, (t - 0.5f) * 2f)
                }
            }
            NeonStyle.CYBER_BLUE -> {
                val t = triangleWave(x * 0.8f + rowIndex * 0.1f + phase)
                lerpArgb(CYBER_CYAN, CYBER_BLUE, t)
            }
            else -> {
                val hue = computeKeyHue(x, rowIndex, phase, style)
                hsvToArgb(hue, 0.92f, 1.0f)
            }
        }
    }

    /**
     * Resolves full per-key palette for drawing in Canvas/Paint and TextView.
     */
    fun computeKeyPalette(
        style: NeonStyle,
        colFraction: Float,
        rowIndex: Int,
        ledPhase: Float,
        glowIntensity: Float,
        tapBoost: Float,
        isSpecial: Boolean,
        isAccent: Boolean
    ): NeonKeyPalette {
        val intensity = glowIntensity.coerceIn(0.15f, 1.0f)
        val boost = tapBoost.coerceIn(0f, 1f)
        val primary = computePrimaryColor(colFraction, rowIndex, ledPhase, style)
        val hue = computeKeyHue(colFraction, rowIndex, ledPhase, style)

        val borderAlpha = ((0.72f + 0.28f * intensity + 0.25f * boost).coerceIn(0.35f, 1.0f) * 255).roundToInt()
        val glowAlpha = ((0.38f + 0.52f * intensity + 0.35f * boost).coerceIn(0.2f, 1.0f) * 255).roundToInt()

        return when (style) {
            NeonStyle.NEON_OUTLINE,
            NeonStyle.NEON_PINK_BLUE -> {
                val fillAlpha = when {
                    isAccent -> (0.28f + 0.25f * boost)
                    isSpecial -> (0.16f + 0.22f * boost)
                    else -> (0.06f + 0.22f * boost)
                }
                val fill = withAlpha(primary, (fillAlpha.coerceIn(0f, 0.7f) * 255).roundToInt())
                val text = if (isAccent || isSpecial) lerpArgb(primary, 0xFFFFFFFF.toInt(), 0.45f) else lerpArgb(primary, 0xFFFFFFFF.toInt(), 0.2f)
                NeonKeyPalette(
                    fillTopColor = fill,
                    fillBottomColor = fill,
                    borderColor = withAlpha(lerpArgb(primary, 0xFFFFFFFF.toInt(), boost * 0.45f), borderAlpha),
                    glowColor = withAlpha(primary, glowAlpha),
                    textColor = text,
                    hintColor = withAlpha(text, 210),
                    sparkleColor = 0xCCFFFFFF.toInt()
                )
            }
            NeonStyle.CYBER_BLUE -> {
                val fill = when {
                    isAccent -> withAlpha(CYBER_CYAN, ((0.30f + 0.25f * boost) * 255).roundToInt())
                    isSpecial -> withAlpha(0xFF13224A.toInt(), ((0.68f + 0.2f * boost) * 255).roundToInt())
                    else -> withAlpha(0xFF0A1436.toInt(), ((0.42f + 0.25f * boost) * 255).roundToInt())
                }
                val border = withAlpha(lerpArgb(primary, 0xFFFFFFFF.toInt(), boost * 0.5f), borderAlpha)
                val text = if (isAccent) 0xFFFFFFFF.toInt() else 0xFFE6FCFF.toInt()
                NeonKeyPalette(
                    fillTopColor = fill,
                    fillBottomColor = fill,
                    borderColor = border,
                    glowColor = withAlpha(primary, glowAlpha),
                    textColor = text,
                    hintColor = withAlpha(CYBER_CYAN, 220),
                    sparkleColor = 0xCCFFFFFF.toInt()
                )
            }
            NeonStyle.GLOSSY_JELLY -> {
                val topSat = if (isSpecial) 0.78f else 0.88f
                val topVal = (0.86f + 0.14f * boost).coerceAtMost(1f)
                val botVal = (0.50f + 0.18f * boost).coerceAtMost(0.85f)
                val topColor = hsvToArgb(hue, topSat, topVal, if (isSpecial) 235 else 242)
                val botColor = hsvToArgb(hue, (topSat + 0.08f).coerceAtMost(1f), botVal, 245)
                val border = withAlpha(lerpArgb(topColor, 0xFFFFFFFF.toInt(), 0.55f), borderAlpha)
                NeonKeyPalette(
                    fillTopColor = topColor,
                    fillBottomColor = botColor,
                    borderColor = border,
                    glowColor = withAlpha(topColor, glowAlpha),
                    textColor = 0xFFFFFFFF.toInt(),
                    hintColor = 0xE6FFFFFF.toInt(),
                    sparkleColor = 0xE6FFFFFF.toInt()
                )
            }
            NeonStyle.RGB_GLOW,
            NeonStyle.RGB_GLOW_PHOTO -> {
                val isPhoto = (style == NeonStyle.RGB_GLOW_PHOTO)
                val baseFillAlpha = when {
                    isPhoto && isAccent -> 220
                    isPhoto -> 205
                    isAccent -> 240
                    else -> 245
                }
                val fill = if (boost > 0.01f) {
                    withAlpha(lerpArgb(0xFF0A0B10.toInt(), primary, 0.22f * boost), baseFillAlpha)
                } else {
                    withAlpha(0xFF090A0F.toInt(), baseFillAlpha)
                }
                val border = withAlpha(primary, ((0.45f + 0.45f * intensity + 0.2f * boost).coerceIn(0.3f, 1f) * 255).roundToInt())
                val text = lerpArgb(primary, 0xFFFFFFFF.toInt(), if (isSpecial) 0.40f else 0.18f)
                NeonKeyPalette(
                    fillTopColor = fill,
                    fillBottomColor = fill,
                    borderColor = border,
                    glowColor = withAlpha(primary, glowAlpha),
                    textColor = text,
                    hintColor = withAlpha(text, 200),
                    sparkleColor = 0xCCFFFFFF.toInt()
                )
            }
            NeonStyle.NONE -> {
                NeonKeyPalette(
                    fillTopColor = 0xFF2E3035.toInt(),
                    fillBottomColor = 0xFF2E3035.toInt(),
                    borderColor = 0xFF42454D.toInt(),
                    glowColor = 0,
                    textColor = 0xFFF1F5F9.toInt(),
                    hintColor = 0xFF94A3B8.toInt(),
                    sparkleColor = 0xFFFFFFFF.toInt()
                )
            }
        }
    }

    fun triangleWave(t: Float): Float {
        val m = ((t % 1f) + 1f) % 1f
        return if (m < 0.5f) m * 2f else (1f - m) * 2f
    }

    fun hsvToArgb(hue: Float, saturation: Float, value: Float, alpha: Int = 255): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val a = alpha.coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun lerpArgb(colorA: Int, colorB: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val aA = (colorA ushr 24) and 0xFF
        val rA = (colorA ushr 16) and 0xFF
        val gA = (colorA ushr 8) and 0xFF
        val bA = colorA and 0xFF

        val aB = (colorB ushr 24) and 0xFF
        val rB = (colorB ushr 16) and 0xFF
        val gB = (colorB ushr 8) and 0xFF
        val bB = colorB and 0xFF

        val a = (aA + (aB - aA) * f).roundToInt().coerceIn(0, 255)
        val r = (rA + (rB - rA) * f).roundToInt().coerceIn(0, 255)
        val g = (gA + (gB - gA) * f).roundToInt().coerceIn(0, 255)
        val b = (bA + (bB - bA) * f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun withAlpha(color: Int, alpha: Int): Int {
        val a = max(0, min(255, alpha))
        return (a shl 24) or (color and 0x00FFFFFF)
    }
}
