package com.voiceflow.ai.voiceflow_ai.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardThemeConfigTest {

    @Test
    fun allSixteenThemePresetsExist() {
        val expectedIds = listOf(
            "default_light",
            "default_dark",
            "ayyzan_pink",
            "ocean_blue",
            "emerald_green",
            "teal_breeze",
            "royal_purple",
            "sunset_orange",
            "amoled_black",
            "slate_grey",
            "neon_outline",
            "neon_pink_blue",
            "glossy_jelly",
            "rgb_glow",
            "rgb_glow_photo",
            "cyber_blue"
        )
        assertEquals(16, KeyboardThemeConfig.PRESETS.size)
        for (id in expectedIds) {
            assertTrue("Missing preset: $id", KeyboardThemeConfig.PRESETS.containsKey(id))
        }
        assertTrue(KeyboardThemeConfig.PRESETS.getValue("default_light").isLight)
        assertFalse(KeyboardThemeConfig.PRESETS.getValue("default_dark").isLight)
    }

    @Test
    fun neonPresetsHaveExpectedStylesAndFlags() {
        val neonOutline = KeyboardThemeConfig.PRESETS.getValue("neon_outline")
        assertEquals(NeonStyle.NEON_OUTLINE, neonOutline.neonStyle)
        assertTrue(neonOutline.isRainbow)

        val pinkBlue = KeyboardThemeConfig.PRESETS.getValue("neon_pink_blue")
        assertEquals(NeonStyle.NEON_PINK_BLUE, pinkBlue.neonStyle)
        assertFalse(pinkBlue.isRainbow)

        val glossy = KeyboardThemeConfig.PRESETS.getValue("glossy_jelly")
        assertEquals(NeonStyle.GLOSSY_JELLY, glossy.neonStyle)
        assertTrue(glossy.isRainbow)

        val rgbGlow = KeyboardThemeConfig.PRESETS.getValue("rgb_glow")
        assertEquals(NeonStyle.RGB_GLOW, rgbGlow.neonStyle)
        assertTrue(rgbGlow.isRainbow)

        val rgbPhoto = KeyboardThemeConfig.PRESETS.getValue("rgb_glow_photo")
        assertEquals(NeonStyle.RGB_GLOW_PHOTO, rgbPhoto.neonStyle)
        assertTrue(rgbPhoto.isRainbow)

        val cyber = KeyboardThemeConfig.PRESETS.getValue("cyber_blue")
        assertEquals(NeonStyle.CYBER_BLUE, cyber.neonStyle)
        assertFalse(cyber.isRainbow)

        val standard = KeyboardThemeConfig.PRESETS.getValue("default_dark")
        assertEquals(NeonStyle.NONE, standard.neonStyle)
        assertFalse(standard.isRainbow)

        val resolvedStatic = ResolvedKeyboardTheme(
            spec = neonOutline,
            keyBorders = true,
            customPhotoPath = null,
            customPhotoVersion = 0L,
            neonLedEnabled = false,
            neonTapGlowEnabled = true,
            neonSparkleEnabled = false,
            neonGlowIntensity = 0.8f,
            signature = "test"
        )
        assertTrue(resolvedStatic.isNeon)
        assertFalse(resolvedStatic.isAnimated)
        assertTrue(resolvedStatic.neonTapGlowEnabled)
        assertEquals(0.8f, resolvedStatic.neonGlowIntensity, 0.0001f)

        val resolvedLed = resolvedStatic.copy(neonLedEnabled = true)
        assertTrue(resolvedLed.isAnimated)

        val resolvedSparkle = resolvedStatic.copy(neonSparkleEnabled = true)
        assertTrue(resolvedSparkle.isAnimated)

        val resolvedStandard = ResolvedKeyboardTheme(
            spec = standard,
            keyBorders = true,
            customPhotoPath = null,
            customPhotoVersion = 0L,
            neonLedEnabled = true,
            signature = "std"
        )
        assertFalse(resolvedStandard.isNeon)
        assertFalse(resolvedStandard.isAnimated)
    }

    @Test
    fun huePerKeyProgressesLeftToRightAndWrapsWithLedPhase() {
        val leftHue = NeonColorEngine.computeKeyHue(0.0f, rowIndex = 1, ledPhase = 0f, style = NeonStyle.NEON_OUTLINE)
        val midHue = NeonColorEngine.computeKeyHue(0.5f, rowIndex = 1, ledPhase = 0f, style = NeonStyle.NEON_OUTLINE)
        val rightHue = NeonColorEngine.computeKeyHue(1.0f, rowIndex = 1, ledPhase = 0f, style = NeonStyle.NEON_OUTLINE)

        assertTrue("Left hue should be < mid hue ($leftHue vs $midHue)", leftHue < midHue)
        assertTrue("Mid hue should be < right hue ($midHue vs $rightHue)", midHue < rightHue)

        // All hues stay within [0, 360) even when LED phase shifts near boundary
        val shifted = NeonColorEngine.computeKeyHue(0.9f, rowIndex = 3, ledPhase = 0.75f, style = NeonStyle.RGB_GLOW)
        assertTrue("Hue must stay in [0, 360): $shifted", shifted >= 0f && shifted < 360f)

        // Pink-blue stays in 195..332 range and Cyber Blue stays in 186..220 range
        val pbHue = NeonColorEngine.computeKeyHue(0.35f, rowIndex = 2, ledPhase = 0.2f, style = NeonStyle.NEON_PINK_BLUE)
        assertTrue("Pink-Blue hue out of range: $pbHue", pbHue in 195f..332f)

        val cyberHue = NeonColorEngine.computeKeyHue(0.6f, rowIndex = 1, ledPhase = 0.4f, style = NeonStyle.CYBER_BLUE)
        assertTrue("Cyber Blue hue out of range: $cyberHue", cyberHue in 186f..220f)
    }

    @Test
    fun computeKeyPaletteProducesVisibleTextAndBrighterTapBoost() {
        val styles = listOf(
            NeonStyle.NEON_OUTLINE,
            NeonStyle.NEON_PINK_BLUE,
            NeonStyle.GLOSSY_JELLY,
            NeonStyle.RGB_GLOW,
            NeonStyle.RGB_GLOW_PHOTO,
            NeonStyle.CYBER_BLUE
        )
        for (style in styles) {
            val normal = NeonColorEngine.computeKeyPalette(
                style = style,
                colFraction = 0.4f,
                rowIndex = 2,
                ledPhase = 0f,
                glowIntensity = 0.75f,
                tapBoost = 0f,
                isSpecial = false,
                isAccent = false
            )
            val tapped = NeonColorEngine.computeKeyPalette(
                style = style,
                colFraction = 0.4f,
                rowIndex = 2,
                ledPhase = 0f,
                glowIntensity = 0.75f,
                tapBoost = 1.0f,
                isSpecial = false,
                isAccent = false
            )
            // Text and border must always have non-zero opacity for legibility
            val textAlpha = (normal.textColor ushr 24) and 0xFF
            val borderAlpha = (normal.borderColor ushr 24) and 0xFF
            assertTrue("Text alpha too low for $style: $textAlpha", textAlpha >= 200)
            assertTrue("Border alpha too low for $style: $borderAlpha", borderAlpha >= 140)

            // Tap boost increases glow alpha or maintains peak
            val glowNormal = (normal.glowColor ushr 24) and 0xFF
            val glowTapped = (tapped.glowColor ushr 24) and 0xFF
            assertTrue("Tap boost should not lower glow ($style: $glowNormal -> $glowTapped)", glowTapped >= glowNormal)
        }
    }
}
