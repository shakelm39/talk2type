package com.voiceflow.ai.voiceflow_ai.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardThemeConfigTest {

    @Test
    fun allTenThemePresetsExist() {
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
            "slate_grey"
        )
        assertEquals(10, KeyboardThemeConfig.PRESETS.size)
        for (id in expectedIds) {
            assertTrue("Missing preset: $id", KeyboardThemeConfig.PRESETS.containsKey(id))
        }
        assertTrue(KeyboardThemeConfig.PRESETS.getValue("default_light").isLight)
        assertFalse(KeyboardThemeConfig.PRESETS.getValue("default_dark").isLight)
    }
}
