package com.voiceflow.ai.voiceflow_ai.services

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import java.io.File

/**
 * Keyboard theme definitions and SharedPreferences loader for Talk2Type IME.
 * Reads FlutterSharedPreferences ("flutter.vf_kb_*") so theme changes made in
 * the Flutter app apply on the next keyboard open without restarting.
 */
data class KeyboardThemeSpec(
    val id: String,
    val name: String,
    val backgroundColor: Int,
    val keyColor: Int,
    val keyPressedColor: Int,
    val keyShadowColor: Int,
    val keyBorderColor: Int,
    val keyTextColor: Int,
    val hintTextColor: Int,
    val specialKeyColor: Int,
    val specialKeyPressedColor: Int,
    val specialKeyTextColor: Int,
    val accentColor: Int,
    val accentPressedColor: Int,
    val toolbarIconColor: Int,
    val popupBgColor: Int,
    val popupTextColor: Int,
    val isLight: Boolean,
    val neonStyle: NeonStyle = NeonStyle.NONE,
    val isRainbow: Boolean = false
)

data class ResolvedKeyboardTheme(
    val spec: KeyboardThemeSpec,
    val keyBorders: Boolean,
    val customPhotoPath: String?,
    val customPhotoVersion: Long,
    val neonLedEnabled: Boolean = false,
    val neonTapGlowEnabled: Boolean = true,
    val neonSparkleEnabled: Boolean = false,
    val neonGlowIntensity: Float = 0.75f,
    val signature: String
) {
    val isNeon: Boolean get() = spec.neonStyle != NeonStyle.NONE
    val isAnimated: Boolean get() = isNeon && (neonLedEnabled || neonSparkleEnabled)
}

object KeyboardThemeConfig {

    private const val PREFS_NAME = "FlutterSharedPreferences"

    const val KEY_THEME_ID = "flutter.vf_kb_theme_id"
    const val KEY_KEY_BORDERS = "flutter.vf_kb_key_borders"
    const val KEY_BG_PATH = "flutter.vf_kb_theme_bg_path"
    const val KEY_BG_VERSION = "flutter.vf_kb_theme_bg_version"
    const val KEY_CUSTOM_ACCENT = "flutter.vf_kb_theme_accent"
    const val KEY_NEON_LED = "flutter.vf_kb_neon_led"
    const val KEY_NEON_TAP_GLOW = "flutter.vf_kb_neon_tap_glow"
    const val KEY_NEON_SPARKLE = "flutter.vf_kb_neon_sparkle"
    const val KEY_NEON_GLOW = "flutter.vf_kb_neon_glow"

    val PRESETS: Map<String, KeyboardThemeSpec> = listOf(
        KeyboardThemeSpec(
            id = "default_light",
            name = "Default Light",
            backgroundColor = 0xFFECEFF4.toInt(),
            keyColor = 0xFFFFFFFF.toInt(),
            keyPressedColor = 0xFFDCE3EC.toInt(),
            keyShadowColor = 0xFFB8C1CE.toInt(),
            keyBorderColor = 0xFFCBD5E1.toInt(),
            keyTextColor = 0xFF1E293B.toInt(),
            hintTextColor = 0xFF64748B.toInt(),
            specialKeyColor = 0xFFD5DCE6.toInt(),
            specialKeyPressedColor = 0xFFC1CBD8.toInt(),
            specialKeyTextColor = 0xFF334155.toInt(),
            accentColor = 0xFF2563EB.toInt(),
            accentPressedColor = 0xFF1D4ED8.toInt(),
            toolbarIconColor = 0xFF475569.toInt(),
            popupBgColor = 0xFFFFFFFF.toInt(),
            popupTextColor = 0xFF0F172A.toInt(),
            isLight = true
        ),
        KeyboardThemeSpec(
            id = "default_dark",
            name = "Default Dark",
            backgroundColor = 0xFF1B1C1F.toInt(),
            keyColor = 0xFF2E3035.toInt(),
            keyPressedColor = 0xFF40434A.toInt(),
            keyShadowColor = 0xFF101113.toInt(),
            keyBorderColor = 0xFF42454D.toInt(),
            keyTextColor = 0xFFF1F5F9.toInt(),
            hintTextColor = 0xFF94A3B8.toInt(),
            specialKeyColor = 0xFF23252A.toInt(),
            specialKeyPressedColor = 0xFF33363D.toInt(),
            specialKeyTextColor = 0xFFCBD5E1.toInt(),
            accentColor = 0xFF3B82F6.toInt(),
            accentPressedColor = 0xFF2563EB.toInt(),
            toolbarIconColor = 0xFFCBD5E1.toInt(),
            popupBgColor = 0xFF3E4148.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "ayyzan_pink",
            name = "Ayyzan Rose",
            backgroundColor = 0xFF0B1120.toInt(),
            keyColor = 0xFF2E172C.toInt(),
            keyPressedColor = 0xFF4B1F47.toInt(),
            keyShadowColor = 0xFF060912.toInt(),
            keyBorderColor = 0xFF6E225B.toInt(),
            keyTextColor = 0xFFFFFFFF.toInt(),
            hintTextColor = 0xFFF9A8D4.toInt(),
            specialKeyColor = 0xFF1A1E2E.toInt(),
            specialKeyPressedColor = 0xFF293047.toInt(),
            specialKeyTextColor = 0xFFF472B6.toInt(),
            accentColor = 0xFFFF0A7A.toInt(),
            accentPressedColor = 0xFFD90064.toInt(),
            toolbarIconColor = 0xFFF472B6.toInt(),
            popupBgColor = 0xFFFF0A7A.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "ocean_blue",
            name = "Ocean Blue",
            backgroundColor = 0xFF0C192C.toInt(),
            keyColor = 0xFF172B49.toInt(),
            keyPressedColor = 0xFF24416E.toInt(),
            keyShadowColor = 0xFF060E1A.toInt(),
            keyBorderColor = 0xFF2E4E7E.toInt(),
            keyTextColor = 0xFFF8FAFC.toInt(),
            hintTextColor = 0xFF93C5FD.toInt(),
            specialKeyColor = 0xFF11213A.toInt(),
            specialKeyPressedColor = 0xFF1D365C.toInt(),
            specialKeyTextColor = 0xFF93C5FD.toInt(),
            accentColor = 0xFF3B82F6.toInt(),
            accentPressedColor = 0xFF2563EB.toInt(),
            toolbarIconColor = 0xFF93C5FD.toInt(),
            popupBgColor = 0xFF2563EB.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "emerald_green",
            name = "Emerald Green",
            backgroundColor = 0xFF091E16.toInt(),
            keyColor = 0xFF133326.toInt(),
            keyPressedColor = 0xFF1E4E3B.toInt(),
            keyShadowColor = 0xFF04100B.toInt(),
            keyBorderColor = 0xFF26654C.toInt(),
            keyTextColor = 0xFFECFDF5.toInt(),
            hintTextColor = 0xFF6EE7B7.toInt(),
            specialKeyColor = 0xFF0E261C.toInt(),
            specialKeyPressedColor = 0xFF183E2F.toInt(),
            specialKeyTextColor = 0xFF6EE7B7.toInt(),
            accentColor = 0xFF10B981.toInt(),
            accentPressedColor = 0xFF059669.toInt(),
            toolbarIconColor = 0xFF6EE7B7.toInt(),
            popupBgColor = 0xFF059669.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "teal_breeze",
            name = "Teal Breeze",
            backgroundColor = 0xFF0A1D20.toInt(),
            keyColor = 0xFF13343A.toInt(),
            keyPressedColor = 0xFF1E4E57.toInt(),
            keyShadowColor = 0xFF051012.toInt(),
            keyBorderColor = 0xFF265F6A.toInt(),
            keyTextColor = 0xFFF0FDFA.toInt(),
            hintTextColor = 0xFF5EEAD4.toInt(),
            specialKeyColor = 0xFF0E282D.toInt(),
            specialKeyPressedColor = 0xFF173F47.toInt(),
            specialKeyTextColor = 0xFF5EEAD4.toInt(),
            accentColor = 0xFF14B8A6.toInt(),
            accentPressedColor = 0xFF0D9488.toInt(),
            toolbarIconColor = 0xFF5EEAD4.toInt(),
            popupBgColor = 0xFF0D9488.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "royal_purple",
            name = "Royal Purple",
            backgroundColor = 0xFF140E24.toInt(),
            keyColor = 0xFF241A40.toInt(),
            keyPressedColor = 0xFF372861.toInt(),
            keyShadowColor = 0xFF0A0713.toInt(),
            keyBorderColor = 0xFF4A3780.toInt(),
            keyTextColor = 0xFFF5F3FF.toInt(),
            hintTextColor = 0xFFC4B5FD.toInt(),
            specialKeyColor = 0xFF1B1330.toInt(),
            specialKeyPressedColor = 0xFF2B1F4C.toInt(),
            specialKeyTextColor = 0xFFC4B5FD.toInt(),
            accentColor = 0xFF8B5CF6.toInt(),
            accentPressedColor = 0xFF7C3AED.toInt(),
            toolbarIconColor = 0xFFC4B5FD.toInt(),
            popupBgColor = 0xFF7C3AED.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "sunset_orange",
            name = "Sunset Orange",
            backgroundColor = 0xFF20120A.toInt(),
            keyColor = 0xFF361E11.toInt(),
            keyPressedColor = 0xFF522E1A.toInt(),
            keyShadowColor = 0xFF120A05.toInt(),
            keyBorderColor = 0xFF693C23.toInt(),
            keyTextColor = 0xFFFFF7ED.toInt(),
            hintTextColor = 0xFFFDBA74.toInt(),
            specialKeyColor = 0xFF2A170D.toInt(),
            specialKeyPressedColor = 0xFF412415.toInt(),
            specialKeyTextColor = 0xFFFDBA74.toInt(),
            accentColor = 0xFFF97316.toInt(),
            accentPressedColor = 0xFFEA580C.toInt(),
            toolbarIconColor = 0xFFFDBA74.toInt(),
            popupBgColor = 0xFFEA580C.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "amoled_black",
            name = "AMOLED Black",
            backgroundColor = 0xFF000000.toInt(),
            keyColor = 0xFF18181B.toInt(),
            keyPressedColor = 0xFF2A2A2F.toInt(),
            keyShadowColor = 0xFF000000.toInt(),
            keyBorderColor = 0xFF2E2E36.toInt(),
            keyTextColor = 0xFFFFFFFF.toInt(),
            hintTextColor = 0xFFA1A1AA.toInt(),
            specialKeyColor = 0xFF0E0E11.toInt(),
            specialKeyPressedColor = 0xFF202026.toInt(),
            specialKeyTextColor = 0xFFE4E4E7.toInt(),
            accentColor = 0xFFE11D48.toInt(),
            accentPressedColor = 0xFFBE123C.toInt(),
            toolbarIconColor = 0xFFE4E4E7.toInt(),
            popupBgColor = 0xFF27272A.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        KeyboardThemeSpec(
            id = "slate_grey",
            name = "Slate Grey",
            backgroundColor = 0xFF27272A.toInt(),
            keyColor = 0xFF3F3F46.toInt(),
            keyPressedColor = 0xFF52525B.toInt(),
            keyShadowColor = 0xFF18181B.toInt(),
            keyBorderColor = 0xFF63636E.toInt(),
            keyTextColor = 0xFFFAFAFA.toInt(),
            hintTextColor = 0xFFD4D4D8.toInt(),
            specialKeyColor = 0xFF323238.toInt(),
            specialKeyPressedColor = 0xFF474750.toInt(),
            specialKeyTextColor = 0xFFE4E4E7.toInt(),
            accentColor = 0xFF0EA5E9.toInt(),
            accentPressedColor = 0xFF0284C7.toInt(),
            toolbarIconColor = 0xFFE4E4E7.toInt(),
            popupBgColor = 0xFF52525B.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false
        ),
        // =====================================================================
        // NEON / RGB PRESETS
        // =====================================================================
        KeyboardThemeSpec(
            id = "neon_outline",
            name = "Neon Outline",
            backgroundColor = 0xFF06091A.toInt(),
            keyColor = 0x10000000.toInt(),
            keyPressedColor = 0x44FFFFFF.toInt(),
            keyShadowColor = 0xFF030510.toInt(),
            keyBorderColor = 0xFF00E5FF.toInt(),
            keyTextColor = 0xFFFFFFFF.toInt(),
            hintTextColor = 0xCC93C5FD.toInt(),
            specialKeyColor = 0x260F172A.toInt(),
            specialKeyPressedColor = 0x55334155.toInt(),
            specialKeyTextColor = 0xFFE0F2FE.toInt(),
            accentColor = 0xFF00E5FF.toInt(),
            accentPressedColor = 0xFF0284C7.toInt(),
            toolbarIconColor = 0xFF38BDF8.toInt(),
            popupBgColor = 0xFF0F172A.toInt(),
            popupTextColor = 0xFF00F0FF.toInt(),
            isLight = false,
            neonStyle = NeonStyle.NEON_OUTLINE,
            isRainbow = true
        ),
        KeyboardThemeSpec(
            id = "neon_pink_blue",
            name = "Neon Outline Pink-Blue",
            backgroundColor = 0xFF08081C.toInt(),
            keyColor = 0x10000000.toInt(),
            keyPressedColor = 0x44FF1E8A.toInt(),
            keyShadowColor = 0xFF040410.toInt(),
            keyBorderColor = 0xFFFF1E8A.toInt(),
            keyTextColor = 0xFFFFFFFF.toInt(),
            hintTextColor = 0xCCF9A8D4.toInt(),
            specialKeyColor = 0x291E1B4B.toInt(),
            specialKeyPressedColor = 0x554C1D95.toInt(),
            specialKeyTextColor = 0xFFF5D0FE.toInt(),
            accentColor = 0xFFFF1E8A.toInt(),
            accentPressedColor = 0xFFDB2777.toInt(),
            toolbarIconColor = 0xFF38BDF8.toInt(),
            popupBgColor = 0xFF1E1B4B.toInt(),
            popupTextColor = 0xFFFF4DA6.toInt(),
            isLight = false,
            neonStyle = NeonStyle.NEON_PINK_BLUE,
            isRainbow = false
        ),
        KeyboardThemeSpec(
            id = "glossy_jelly",
            name = "Glossy Jelly",
            backgroundColor = 0xFF09071A.toInt(),
            keyColor = 0xFF7C3AED.toInt(),
            keyPressedColor = 0xFFA855F7.toInt(),
            keyShadowColor = 0xFF050310.toInt(),
            keyBorderColor = 0x80FFFFFF.toInt(),
            keyTextColor = 0xFFFFFFFF.toInt(),
            hintTextColor = 0xE6FFFFFF.toInt(),
            specialKeyColor = 0xFF3B0764.toInt(),
            specialKeyPressedColor = 0xFF581C87.toInt(),
            specialKeyTextColor = 0xFFFFFFFF.toInt(),
            accentColor = 0xFFEC4899.toInt(),
            accentPressedColor = 0xFFDB2777.toInt(),
            toolbarIconColor = 0xFFF472B6.toInt(),
            popupBgColor = 0xFF6D28D9.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false,
            neonStyle = NeonStyle.GLOSSY_JELLY,
            isRainbow = true
        ),
        KeyboardThemeSpec(
            id = "rgb_glow",
            name = "RGB Glow",
            backgroundColor = 0xFF05050A.toInt(),
            keyColor = 0xFF0A0B10.toInt(),
            keyPressedColor = 0xFF1F2437.toInt(),
            keyShadowColor = 0xFF000000.toInt(),
            keyBorderColor = 0xFF22D3EE.toInt(),
            keyTextColor = 0xFFFFFFFF.toInt(),
            hintTextColor = 0xCCCBD5E1.toInt(),
            specialKeyColor = 0xFF0E1018.toInt(),
            specialKeyPressedColor = 0xFF23273A.toInt(),
            specialKeyTextColor = 0xFFF1F5F9.toInt(),
            accentColor = 0xFFFF0A7A.toInt(),
            accentPressedColor = 0xFFDB0064.toInt(),
            toolbarIconColor = 0xFFE2E8F0.toInt(),
            popupBgColor = 0xFF11131C.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false,
            neonStyle = NeonStyle.RGB_GLOW,
            isRainbow = true
        ),
        KeyboardThemeSpec(
            id = "rgb_glow_photo",
            name = "RGB Glow on Photo",
            backgroundColor = 0xFF08090E.toInt(),
            keyColor = 0xCC0A0B10.toInt(),
            keyPressedColor = 0xE61F2437.toInt(),
            keyShadowColor = 0x99000000.toInt(),
            keyBorderColor = 0xFF22D3EE.toInt(),
            keyTextColor = 0xFFFFFFFF.toInt(),
            hintTextColor = 0xCCFFFFFF.toInt(),
            specialKeyColor = 0xD90E1018.toInt(),
            specialKeyPressedColor = 0xEE23273A.toInt(),
            specialKeyTextColor = 0xFFF1F5F9.toInt(),
            accentColor = 0xFFFF0A7A.toInt(),
            accentPressedColor = 0xFFDB0064.toInt(),
            toolbarIconColor = 0xFFFFFFFF.toInt(),
            popupBgColor = 0xE611131C.toInt(),
            popupTextColor = 0xFFFFFFFF.toInt(),
            isLight = false,
            neonStyle = NeonStyle.RGB_GLOW_PHOTO,
            isRainbow = true
        ),
        KeyboardThemeSpec(
            id = "cyber_blue",
            name = "Cyber Blue",
            backgroundColor = 0xFF090D2B.toInt(),
            keyColor = 0x6B0A1436.toInt(),
            keyPressedColor = 0xAA00F0FF.toInt(),
            keyShadowColor = 0xFF040618.toInt(),
            keyBorderColor = 0xFF00F0FF.toInt(),
            keyTextColor = 0xFFE6FCFF.toInt(),
            hintTextColor = 0xCC00F0FF.toInt(),
            specialKeyColor = 0xAD13224A.toInt(),
            specialKeyPressedColor = 0xCC1E3A8A.toInt(),
            specialKeyTextColor = 0xFF7DD3FC.toInt(),
            accentColor = 0xFF00D4FF.toInt(),
            accentPressedColor = 0xFF0284C7.toInt(),
            toolbarIconColor = 0xFF00F0FF.toInt(),
            popupBgColor = 0xFF0C1A40.toInt(),
            popupTextColor = 0xFF00F0FF.toInt(),
            isLight = false,
            neonStyle = NeonStyle.CYBER_BLUE,
            isRainbow = false
        )
    ).associateBy { it.id }

    private fun customPhotoSpec(accentColor: Int): KeyboardThemeSpec {
        return KeyboardThemeSpec(
            id = "custom_photo",
            name = "Custom Photo",
            backgroundColor = Color.parseColor("#121318"),
            keyColor = Color.parseColor("#88181A22"),
            keyPressedColor = Color.parseColor("#CC2D3140"),
            keyShadowColor = Color.parseColor("#66000000"),
            keyBorderColor = Color.parseColor("#40FFFFFF"),
            keyTextColor = Color.WHITE,
            hintTextColor = Color.parseColor("#CCFFFFFF"),
            specialKeyColor = Color.parseColor("#A612141B"),
            specialKeyPressedColor = Color.parseColor("#CC252834"),
            specialKeyTextColor = Color.parseColor("#E2E8F0"),
            accentColor = accentColor,
            accentPressedColor = darkenColor(accentColor, 0.85f),
            toolbarIconColor = Color.WHITE,
            popupBgColor = Color.parseColor("#E6222530"),
            popupTextColor = Color.WHITE,
            isLight = false
        )
    }

    fun load(context: Context): ResolvedKeyboardTheme {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themeId = prefs.getString(KEY_THEME_ID, "default_dark") ?: "default_dark"
        val keyBorders = prefs.getBoolean(KEY_KEY_BORDERS, true)
        val bgPath = prefs.getString(KEY_BG_PATH, null)?.takeIf { it.isNotBlank() }
        val bgVersion = readLongPref(prefs, KEY_BG_VERSION)
        val accentStr = prefs.getString(KEY_CUSTOM_ACCENT, null)
        val customAccent = try {
            if (!accentStr.isNullOrBlank()) Color.parseColor(accentStr) else Color.parseColor("#FF0A7A")
        } catch (_: Exception) {
            Color.parseColor("#FF0A7A")
        }

        val hasPhoto = (themeId == "custom_photo" || themeId == "rgb_glow_photo") &&
                bgPath != null && File(bgPath).exists()
        val spec = if (themeId == "custom_photo" && hasPhoto) {
            customPhotoSpec(customAccent)
        } else {
            PRESETS[themeId] ?: PRESETS.getValue("default_dark")
        }

        val neonLed = prefs.getBoolean(KEY_NEON_LED, false)
        val neonTapGlow = prefs.getBoolean(KEY_NEON_TAP_GLOW, true)
        val neonSparkle = prefs.getBoolean(KEY_NEON_SPARKLE, false)
        val neonGlow = readFloatPref(prefs, KEY_NEON_GLOW, 0.75f).coerceIn(0.15f, 1.0f)

        val sig = "$themeId|$keyBorders|${if (hasPhoto) bgPath else ""}|$bgVersion|$customAccent|$neonLed|$neonTapGlow|$neonSparkle|$neonGlow"
        return ResolvedKeyboardTheme(
            spec = spec,
            keyBorders = keyBorders,
            customPhotoPath = if (hasPhoto) bgPath else null,
            customPhotoVersion = bgVersion,
            neonLedEnabled = neonLed,
            neonTapGlowEnabled = neonTapGlow,
            neonSparkleEnabled = neonSparkle,
            neonGlowIntensity = neonGlow,
            signature = sig
        )
    }

    private const val DOUBLE_PREFIX = "VGhpcyBpcyB0aGUgcHJlZml4IGZvciBEb3VibGUu"

    private fun readFloatPref(prefs: SharedPreferences, key: String, defaultVal: Float): Float {
        return try {
            val raw = prefs.all[key] ?: return defaultVal
            when (raw) {
                is Float -> raw
                is Double -> raw.toFloat()
                is Number -> raw.toFloat()
                is String -> {
                    val numStr = if (raw.startsWith(DOUBLE_PREFIX)) raw.removePrefix(DOUBLE_PREFIX) else raw
                    numStr.toFloatOrNull() ?: defaultVal
                }
                else -> defaultVal
            }
        } catch (_: Exception) {
            defaultVal
        }
    }

    private fun readLongPref(prefs: SharedPreferences, key: String): Long {
        return try {
            prefs.getLong(key, 0L)
        } catch (_: ClassCastException) {
            try {
                prefs.getInt(key, 0).toLong()
            } catch (_: Exception) {
                0L
            }
        }
    }

    fun decodePhotoBackground(context: Context, path: String): Drawable? {
        return try {
            val file = File(path)
            if (!file.exists()) return null
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            BitmapDrawable(context.resources, bmp)
        } catch (_: Exception) {
            null
        }
    }

    fun createKeyDrawable(
        theme: ResolvedKeyboardTheme,
        isSpecial: Boolean,
        isAccent: Boolean,
        isSpaceBar: Boolean,
        radiusPx: Float,
        shadowPx: Int,
        borderPx: Int
    ): StateListDrawable {
        val spec = theme.spec
        val hasPhoto = theme.customPhotoPath != null

        if (isAccent) {
            val normal = GradientDrawable().apply {
                setColor(spec.accentColor)
                cornerRadius = radiusPx
            }
            val pressed = GradientDrawable().apply {
                setColor(spec.accentPressedColor)
                cornerRadius = radiusPx
            }
            return StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), pressed)
                addState(intArrayOf(), normal)
            }
        }

        val faceColor = if (isSpecial) spec.specialKeyColor else spec.keyColor
        val pressedColor = if (isSpecial) spec.specialKeyPressedColor else spec.keyPressedColor

        if (!theme.keyBorders) {
            val normalDrawable = GradientDrawable().apply {
                cornerRadius = radiusPx
                when {
                    hasPhoto && isSpaceBar -> setColor(Color.parseColor("#66181A22"))
                    hasPhoto -> setColor(Color.parseColor("#38000000"))
                    isSpaceBar -> setColor(if (spec.isLight) Color.parseColor("#1F000000") else Color.parseColor("#26FFFFFF"))
                    isSpecial -> setColor(Color.TRANSPARENT)
                    else -> setColor(Color.TRANSPARENT)
                }
            }
            val pressedDrawable = GradientDrawable().apply {
                cornerRadius = radiusPx
                setColor(pressedColor)
            }
            return StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
                addState(intArrayOf(), normalDrawable)
            }
        }

        // Key borders ON: Gboard-style rounded key with subtle bottom lip shadow + border
        val shadowLayer = GradientDrawable().apply {
            setColor(spec.keyShadowColor)
            cornerRadius = radiusPx
        }
        val faceLayer = GradientDrawable().apply {
            setColor(faceColor)
            cornerRadius = radiusPx
            if (borderPx > 0) {
                setStroke(borderPx, spec.keyBorderColor)
            }
        }
        val normalLayer = LayerDrawable(arrayOf(shadowLayer, faceLayer)).apply {
            setLayerInset(0, 0, shadowPx, 0, 0)
            setLayerInset(1, 0, 0, 0, shadowPx)
        }
        val pressedDrawable = GradientDrawable().apply {
            setColor(pressedColor)
            cornerRadius = radiusPx
            if (borderPx > 0) {
                setStroke(borderPx, spec.keyBorderColor)
            }
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
            addState(intArrayOf(), normalLayer)
        }
    }

    fun createPillDrawable(normalColor: Int, pressedColor: Int, radiusPx: Float, strokeColor: Int? = null, strokePx: Int = 0): StateListDrawable {
        val normal = GradientDrawable().apply {
            setColor(normalColor)
            cornerRadius = radiusPx
            if (strokeColor != null && strokePx > 0) setStroke(strokePx, strokeColor)
        }
        val pressed = GradientDrawable().apply {
            setColor(pressedColor)
            cornerRadius = radiusPx
            if (strokeColor != null && strokePx > 0) setStroke(strokePx, strokeColor)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    fun darkenColor(color: Int, factor: Float): Int {
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }
}
